package com.project

import dev.langchain4j.model.ollama.OllamaChatModel
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.Serializable
import java.time.Duration

@Serializable
data class ChatRequest(val message: String)

@Serializable
data class ChatResponse(val response: String)

fun main() {
    val model = OllamaChatModel.builder()
        .baseUrl("http://localhost:11434")
        .modelName("llama3.2")
        .timeout(Duration.ofSeconds(120))
        .build()

    embeddedServer(Netty, port = 8080) {
        install(ContentNegotiation) {
            json()
        }

        routing {
            get("/") {
                val html = this::class.java.classLoader
                    .getResource("static/index.html")!!
                    .readText()
                call.respondText(html, ContentType.Text.Html)
            }

            post("/api/chat") {
                val request = call.receive<ChatRequest>()
                val answer = model.chat(request.message)
                call.respond(ChatResponse(response = answer))
            }
        }
    }.start(wait = true)
}
