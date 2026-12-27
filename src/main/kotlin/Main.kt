import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlinx.serialization.json.*

// One shared HTTP client for the whole program.
val http: HttpClient = HttpClient.newHttpClient()

// ---- MCP client over stdio --------------------------------------------------
// We launch the MCP server as a child process and talk to it with JSON-RPC:
// one JSON message per line into its stdin, one reply per line from its stdout.
// (Its stderr is just logging, so we let it flow to our own stderr.)
class McpClient(command: List<String>) {
    private val process = ProcessBuilder(command)
        .redirectError(ProcessBuilder.Redirect.INHERIT)
        .start()
    private val writer = process.outputStream.bufferedWriter()
    private val reader = process.inputStream.bufferedReader()
    private var nextId = 1

    // Send one request, read one reply, return its "result". Throws on error.
    fun request(method: String, params: JsonObject): JsonObject {
        val req = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", nextId++)
            put("method", method)
            put("params", params)
        }
        writer.write(req.toString()); writer.newLine(); writer.flush()

        val line = reader.readLine() ?: error("MCP server closed the connection")
        val msg = Json.parseToJsonElement(line).jsonObject
        msg["error"]?.let { error("MCP error: $it") }   // e.g. unknown tool
        return msg["result"]!!.jsonObject
    }
}

// Set up in main(): the running MCP server.
lateinit var mcp: McpClient

// ---- Running a tool = asking the MCP server to run it -----------------------
// This replaces the old hardcoded runTool. We no longer know or care what the
// tools DO — the server owns them. We just forward name + arguments.
fun runTool(name: String, args: JsonObject): String {
    val result = mcp.request("tools/call", buildJsonObject {
        put("name", name)
        put("arguments", args)
    })
    // MCP results come back as content: [{type:"text", text:"..."}].
    val text = result["content"]!!.jsonArray
        .joinToString("\n") { it.jsonObject["text"]?.jsonPrimitive?.content ?: "" }
    val isError = result["isError"]?.jsonPrimitive?.booleanOrNull ?: false
    return if (isError) "ERROR: $text" else text
}

// Step 6's safety net, unchanged: never let an exception or hang escape.
fun safeTool(name: String, args: JsonObject): String {
    val pool = Executors.newSingleThreadExecutor()
    try {
        val future = pool.submit<String> { runTool(name, args) }
        return try {
            future.get(5, TimeUnit.SECONDS)
        } catch (e: TimeoutException) {
            future.cancel(true)
            "ERROR: tool '$name' timed out after 5 seconds"
        } catch (e: Exception) {
            val cause = e.cause ?: e
            "ERROR: tool '$name' failed: ${cause.message ?: cause}"
        }
    } finally {
        pool.shutdownNow()
    }
}

// ---- Talking to the model ---------------------------------------------------
// chat() now takes the tool list as a parameter, because it comes from the
// server at runtime instead of being a hardcoded constant.
fun chat(messages: List<JsonObject>, tools: JsonArray): JsonObject {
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

// Convert the MCP tool list into the shape Ollama's /api/chat expects.
// MCP:    {name, description, inputSchema}
// Ollama: {type:"function", function:{name, description, parameters}}
fun mcpToolsToOllama(mcpTools: JsonArray): JsonArray = buildJsonArray {
    for (t in mcpTools) {
        val obj = t.jsonObject
        addJsonObject {
            put("type", "function")
            putJsonObject("function") {
                put("name", obj["name"]!!)
                put("description", obj["description"]!!)
                put("parameters", obj["inputSchema"]!!)  // inputSchema IS the params schema
            }
        }
    }
}

fun main() {
    val home = System.getProperty("user.home")
    // Launch the MCP server. The extra argument is the root folder list_files sees.
    mcp = McpClient(listOf(
        "$home/code/mcp-scratch/build/install/mcp-scratch/bin/mcp-scratch",
        "$home/code/mcp-scratch",
    ))

    // 1. Handshake, then ask the server what tools it has.
    mcp.request("initialize", buildJsonObject { put("protocolVersion", "2024-11-05") })
    val mcpTools = mcp.request("tools/list", JsonObject(emptyMap()))["tools"]!!.jsonArray
    val tools = mcpToolsToOllama(mcpTools)

    val toolNames = mcpTools.map { it.jsonObject["name"]!!.jsonPrimitive.content }
    println("Connected to MCP server. Tools: $toolNames")
    println("Type 'exit' to quit.")

    val messages = mutableListOf<JsonObject>()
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
            val reply = chat(messages, tools)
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
                    val result = safeTool(name, args)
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
