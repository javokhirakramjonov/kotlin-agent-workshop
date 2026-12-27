import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlinx.serialization.json.*

// One shared HTTP client for the whole program.
val http: HttpClient = HttpClient.newHttpClient()

// Send the WHOLE history to Ollama and return the assistant's reply text.
// The model is stateless, so every call must carry the full conversation.
fun chat(messages: List<JsonObject>): String {
    val body = buildJsonObject {
        put("model", "gpt-oss:20b")
        put("stream", false)
        put("messages", JsonArray(messages))
    }
    val request = HttpRequest.newBuilder()
        .uri(URI.create("http://localhost:11434/api/chat"))
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
        .build()
    val response = http.send(request, HttpResponse.BodyHandlers.ofString())
    val json = Json.parseToJsonElement(response.body()).jsonObject
    return json["message"]!!.jsonObject["content"]!!.jsonPrimitive.content
}

// Small helper to build a message object of a given role.
fun message(role: String, content: String) = buildJsonObject {
    put("role", role)
    put("content", content)
}

fun main() {
    // THIS list is the conversation's memory. It lives across turns.
    val messages = mutableListOf<JsonObject>()

    println("Chat with gpt-oss:20b. Type 'exit' to quit.")
    while (true) {
        print("\nyou> ")
        val line = readLine() ?: break        // null = end of input (Ctrl-D)
        if (line.trim() == "exit") break
        if (line.isBlank()) continue

        messages.add(message("user", line))        // 1. remember what the user said
        val reply = chat(messages)                  // 2. send the WHOLE history
        messages.add(message("assistant", reply))   // 3. remember the reply too

        println("ai> $reply")
    }
}
