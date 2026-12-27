import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.LocalDate
import kotlinx.serialization.json.*

// One shared HTTP client for the whole program.
val http: HttpClient = HttpClient.newHttpClient()

// For printing JSON nicely so we can read what the model sends.
val pretty = Json { prettyPrint = true }

// ---- Fake data (our pretend database) ---------------------------------------

// Total sales per month. Notice the drop from October to November.
val monthlySales = mapOf(
    "2026-10" to 120,
    "2026-11" to 75,   // <-- the drop we want the agent to explain
    "2026-12" to 90,
)

// Sales broken down by product category per month. The totals match the
// numbers above. The story: gadgets collapsed in November (40 -> 5).
val categoryData = mapOf(
    "2026-10" to mapOf("widgets" to 80, "gadgets" to 40),
    "2026-11" to mapOf("widgets" to 70, "gadgets" to 5),
    "2026-12" to mapOf("widgets" to 72, "gadgets" to 18),
)

// ---- Tool implementations ---------------------------------------------------

fun countSales(startDate: String, endDate: String): Int {
    val month = startDate.take(7)            // "2026-11-01" -> "2026-11"
    return monthlySales[month] ?: 0
}

fun salesByCategory(month: String): String {
    val data = categoryData[month] ?: return "no data for $month"
    return data.entries.joinToString(", ") { "${it.key}: ${it.value}" }
}

// Run a tool by name using the arguments the model gave us.
fun runTool(name: String, args: JsonObject): String {
    return when (name) {
        "count_sales" -> {
            val start = args["start_date"]!!.jsonPrimitive.content
            val end = args["end_date"]!!.jsonPrimitive.content
            countSales(start, end).toString()
        }
        "sales_by_category" -> {
            val month = args["month"]!!.jsonPrimitive.content
            salesByCategory(month)
        }
        else -> "ERROR: unknown tool '$name'"  // handled properly in Step 6
    }
}

// ---- Tool schemas we advertise to the model ---------------------------------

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
    addJsonObject {
        put("type", "function")
        putJsonObject("function") {
            put("name", "sales_by_category")
            put("description", "Break down total sales into product categories for one month.")
            putJsonObject("parameters") {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("month") {
                        put("type", "string")
                        put("description", "Month in YYYY-MM format")
                    }
                }
                putJsonArray("required") { add("month") }
            }
        }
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

fun toolMessage(toolName: String, content: String) = buildJsonObject {
    put("role", "tool")
    put("tool_name", toolName)
    put("content", content)
}

fun main() {
    val messages = mutableListOf<JsonObject>()

    // Give the model today's date so it can resolve words like "last month".
    val today = LocalDate.now()
    messages.add(message("system",
        "You are a sales analyst. Today's date is $today. " +
        "Use the tools to answer questions about sales. " +
        "Months are in YYYY-MM and dates in YYYY-MM-DD."))

    println("Ask about sales (today is $today). Type 'exit' to quit.")
    while (true) {
        print("\nyou> ")
        val line = readLine() ?: break
        if (line.trim() == "exit") break
        if (line.isBlank()) continue

        messages.add(message("user", line))

        var cnt = 0
        var finished = false
        while (cnt < 10) {
            cnt++
            val reply = chat(messages)
            messages.add(reply)
            val calls = reply["tool_calls"]
            if (calls == null) {
                println("ai> " + (reply["content"]?.jsonPrimitive?.content ?: ""))
                finished = true
                break
            } else {
                for (call in calls.jsonArray) {
                    val fn = call.jsonObject["function"]!!.jsonObject
                    val name = fn["name"]!!.jsonPrimitive.content
                    val args = fn["arguments"]!!.jsonObject
                    val result = runTool(name, args)
                    println("  [tool] $name($args) -> $result")   // see the chain
                    messages.add(toolMessage(name, result))
                }
            }
        }

        if (!finished) {
            println("ai> (gave up after 10 tool rounds without a final answer)")
        }
    }
}
