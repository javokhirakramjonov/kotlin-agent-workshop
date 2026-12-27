import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.LocalDate
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlinx.serialization.json.*

// One shared HTTP client for the whole program.
val http: HttpClient = HttpClient.newHttpClient()

// For printing JSON nicely so we can read what the model sends.
val pretty = Json { prettyPrint = true }

// ---- Fake data (our pretend database) ---------------------------------------

val monthlySales = mapOf(
    "2026-10" to 120,
    "2026-11" to 75,   // <-- the drop we want the agent to explain
    "2026-12" to 90,
)

val categoryData = mapOf(
    "2026-10" to mapOf("widgets" to 80, "gadgets" to 40),
    "2026-11" to mapOf("widgets" to 70, "gadgets" to 5),
    "2026-12" to mapOf("widgets" to 72, "gadgets" to 18),
)

// ---- Tool implementations ---------------------------------------------------

fun countSales(startDate: String, endDate: String): Int {
    val month = startDate.take(7)
    return monthlySales[month] ?: 0
}

fun salesByCategory(month: String): String {
    val data = categoryData[month] ?: return "no data for $month"
    return data.entries.joinToString(", ") { "${it.key}: ${it.value}" }
}

// Two deliberately broken tools, so we have real failures to defend against.
fun flakyTool(): String {
    throw RuntimeException("database connection lost")   // a tool that fails
}

fun slowTool(): String {
    Thread.sleep(60_000)                                 // a tool that hangs
    return "done"
}

// Run a tool by name. May THROW (bad args, flaky_tool) or HANG (slow_tool).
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
        "flaky_tool" -> flakyTool()
        "slow_tool" -> slowTool()
        else -> "ERROR: unknown tool '$name'"
    }
}

// Safe tool execution: nothing escapes — no exception, no hang. Whatever goes
// wrong, return a short "ERROR: ..." string that becomes the tool result the
// model sees, so it can read the error and fix its next call.
//
// We run the tool on a worker thread and wait at most 5 seconds. That gives us
// the timeout (for a hang) AND one place to catch any exception. An unknown
// tool doesn't throw — runTool's `else` returns a string that passes through.
fun safeTool(name: String, args: JsonObject): String {
    val pool = Executors.newSingleThreadExecutor()
    try {
        val future = pool.submit<String> { runTool(name, args) }
        return try {
            future.get(5, TimeUnit.SECONDS)                 // success: the result
        } catch (e: TimeoutException) {
            future.cancel(true)                             // interrupt the hung tool
            "ERROR: tool '$name' timed out after 5 seconds"
        } catch (e: Exception) {
            val cause = e.cause ?: e                         // get() wraps the real cause
            "ERROR: tool '$name' failed: ${cause.message ?: cause}"
        }
    } finally {
        pool.shutdownNow()                                  // never leak the thread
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
    // Two tools that misbehave, for testing error handling.
    addJsonObject {
        put("type", "function")
        putJsonObject("function") {
            put("name", "flaky_tool")
            put("description", "A tool that always fails. For testing only.")
            putJsonObject("parameters") {
                put("type", "object")
                putJsonObject("properties") {}
            }
        }
    }
    addJsonObject {
        put("type", "function")
        putJsonObject("function") {
            put("name", "slow_tool")
            put("description", "A tool that takes a very long time. For testing only.")
            putJsonObject("parameters") {
                put("type", "object")
                putJsonObject("properties") {}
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
                    val result = safeTool(name, args)   // Step 6: never crashes
                    println("  [tool] $name($args) -> $result")
                    messages.add(toolMessage(name, result))
                }
            }
        }

        if (!finished) {
            println("ai> (gave up after 10 tool rounds without a final answer)")
        }
    }
}
