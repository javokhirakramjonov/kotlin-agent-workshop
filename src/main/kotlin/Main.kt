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

// The SCHEMA we send to the model: what the tool is called, what it does, and
// what arguments it takes. The model reads this to decide when and how to call
// it. Shape follows Ollama's docs.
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

// The ACTUAL implementation, with fake data. (Not called yet in Step 3 — that's
// Step 4. It's here so the tool is complete.)
fun countSales(startDate: String, endDate: String): Int {
    // Pretend we queried a database. Fake, but deterministic.
    return 42
}

// ---- Talking to the model ---------------------------------------------------

// Send the whole history plus our tool list. Return the reply MESSAGE object
// (role, content, and possibly tool_calls) so the caller can inspect it.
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

fun main() {
    val messages = mutableListOf<JsonObject>()

    println("Ask about sales. Type 'exit' to quit.")
    while (true) {
        print("\nyou> ")
        val line = readLine() ?: break
        if (line.trim() == "exit") break
        if (line.isBlank()) continue

        messages.add(message("user", line))
        val reply = chat(messages)
        messages.add(reply)  // keep the assistant message in history as-is

        val toolCalls = reply["tool_calls"]
        if (toolCalls != null) {
            // Step 3's whole point: SEE what the model asked for, raw.
            println("ai wants to call a tool. Raw tool_calls JSON:")
            println(pretty.encodeToString(JsonElement.serializer(), toolCalls))
        } else {
            val content = reply["content"]?.jsonPrimitive?.content ?: ""
            println("ai> $content")
        }
    }
}
