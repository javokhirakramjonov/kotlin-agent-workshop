import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlinx.serialization.json.*

// One shared HTTP client for the whole program.
val http: HttpClient = HttpClient.newHttpClient()

fun main() {
    // 1. Build the request body as JSON. Ollama's /api/chat wants a model,
    //    a list of messages, and (so we get the whole answer at once) stream=false.
    val body = buildJsonObject {
        put("model", "gpt-oss:20b")
        put("stream", false)
        putJsonArray("messages") {
            addJsonObject {
                put("role", "user")
                put("content", "In one sentence, what is an AI agent?")
            }
        }
    }

    // 2. POST it to Ollama and wait for the reply.
    val request = HttpRequest.newBuilder()
        .uri(URI.create("http://localhost:11434/api/chat"))
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
        .build()
    val response = http.send(request, HttpResponse.BodyHandlers.ofString())

    // 3. The reply is JSON. The model's text sits at message.content.
    val json = Json.parseToJsonElement(response.body()).jsonObject
    val content = json["message"]!!.jsonObject["content"]!!.jsonPrimitive.content

    println(content)
}
