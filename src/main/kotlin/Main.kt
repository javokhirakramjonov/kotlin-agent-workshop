import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlinx.serialization.json.*

// One shared HTTP client for the whole program.
val http: HttpClient = HttpClient.newHttpClient()

// For printing JSON nicely so we can read what the model sends.
val pretty = Json { prettyPrint = true }

// ---- The one tool we expose to the model ------------------------------------

val tools: JsonArray = buildJsonArray {
    addJsonObject {
        put("type", "function")
        putJsonObject("function") {
            put("name", "count_sales")
            put("description", "Count how many sales happened between two dates, inclusive.")
            putJsonObject("parameters") {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("start_date") {
                        put("type", "string")
                        put("description", "Start date in YYYY-MM-DD format")
                    }
                    putJsonObject("end_date") {
                        put("type", "string")
                        put("description", "End date in YYYY-MM-DD format")
                    }
                }
                putJsonArray("required") { add("start_date"); add("end_date") }
            }
        }
    }
}

fun countSales(startDate: String, endDate: String): Int {
    // Pretend we queried a database. Fake, but deterministic.
    return 42
}

// Run a tool by name using the arguments the model gave us. Returns a string,
// because that's what we send back to the model.
fun runTool(name: String, args: JsonObject): String {
    return when (name) {
        "count_sales" -> {
            val start = args["start_date"]!!.jsonPrimitive.content
            val end = args["end_date"]!!.jsonPrimitive.content
            countSales(start, end).toString()
        }
        else -> "ERROR: unknown tool '$name'"  // handled properly in Step 6
    }
}

// ---- Talking to the model ---------------------------------------------------

fun chat(messages: List<JsonObject>): JsonObject {
    val body = buildJsonObject {
        put("model", "gpt-oss:20b")
        put("stream", false)
        put("messages", JsonArray(messages))
        put("tools", tools)
    }
    val request = HttpRequest.newBuilder()
        .uri(URI.create("http://localhost:11434/api/chat"))
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
        .build()
    val response = http.send(request, HttpResponse.BodyHandlers.ofString())
    return Json.parseToJsonElement(response.body()).jsonObject["message"]!!.jsonObject
}

fun message(role: String, content: String) = buildJsonObject {
    put("role", role)
    put("content", content)
}

// A tool-result message. Ollama matches it to the call by tool_name.
fun toolMessage(toolName: String, content: String) = buildJsonObject {
    put("role", "tool")
    put("tool_name", toolName)
    put("content", content)
}

fun main() {
    val messages = mutableListOf<JsonObject>()

    println("Ask about sales. Type 'exit' to quit.")
    while (true) {
        print("\nyou> ")
        val line = readLine() ?: break
        if (line.trim() == "exit") break
        if (line.isBlank()) continue

        messages.add(message("user", line))

        // The agent loop: keep calling the model, running any tools it asks
        // for, until it answers with plain text. Cap at 10 rounds so a
        // misbehaving model can't loop forever.
        var cnt = 0
        var finished = false
        while (cnt < 10) {
            cnt++
            val reply = chat(messages)
            messages.add(reply)                 // keep it in history
            val calls = reply["tool_calls"]     // may be null
            if (calls == null) {
                println("ai> " + (reply["content"]?.jsonPrimitive?.content ?: ""))
                finished = true                 // model answered normally -> done
                break
            } else {
                for (call in calls.jsonArray) {
                    val fn = call.jsonObject["function"]!!.jsonObject
                    val name = fn["name"]!!.jsonPrimitive.content
                    val args = fn["arguments"]!!.jsonObject
                    val result = runTool(name, args)
                    messages.add(toolMessage(name, result))
                }
                // loop again so the model can use the result
            }
        }

        if (!finished) {
            println("ai> (gave up after 10 tool rounds without a final answer)")
        }
    }
}
