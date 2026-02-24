package com.project

import dev.langchain4j.data.message.SystemMessage
import dev.langchain4j.data.message.UserMessage
import dev.langchain4j.model.ollama.OllamaChatModel
import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Duration

private const val MAX_DATA_CHARS = 6000

private var loadedData = ""
private var loadedFileName = ""
private val profile = loadProfile()

// ── День 31: Персонализация ──────────────────────────────────────────────────

@Serializable
data class UserProfile(
    val name: String = "",
    val about: String = "",
    val language: String = "",
    val style: String = "",
    val interests: List<String> = emptyList()
)

fun loadProfile(): UserProfile {
    val file = File("profile.json")
    if (!file.exists()) {
        println("profile.json not found — running without personalization")
        return UserProfile()
    }
    return try {
        val result = Json { ignoreUnknownKeys = true }.decodeFromString<UserProfile>(file.readText())
        println("Profile loaded: ${result.name.ifBlank { "(no name)" }}")
        result
    } catch (e: Exception) {
        println("Warning: could not parse profile.json — ${e.message}")
        UserProfile()
    }
}

fun buildProfileSystemPrompt(profile: UserProfile): String {
    if (profile.name.isBlank() && profile.about.isBlank() && profile.language.isBlank()) return ""
    return buildString {
        append("You are a personal AI assistant")
        if (profile.name.isNotBlank()) append(" for ${profile.name}")
        append(".")
        if (profile.about.isNotBlank()) append(" About the user: ${profile.about}.")
        if (profile.language.isNotBlank()) append(" Always respond in ${profile.language}.")
        if (profile.style.isNotBlank()) append(" Communication style: ${profile.style}.")
        if (profile.interests.isNotEmpty()) append(" User's interests: ${profile.interests.joinToString(", ")}.")
    }
}

// ────────────────────────────────────────────────────────────────────────────

@Serializable
data class ChatRequest(
    val message: String,
    val temperature: Double = 0.7,
    val maxTokens: Int = 500,
    val systemPrompt: String = ""
)

@Serializable
data class ChatResponse(val response: String)

@Serializable
data class UploadResponse(val fileName: String, val rows: Int)

fun main() {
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

            get("/api/profile") {
                call.respond(profile)
            }

            post("/api/upload") {
                val multipart = call.receiveMultipart()
                multipart.forEachPart { part ->
                    if (part is PartData.FileItem) {
                        loadedFileName = part.originalFileName ?: "file"
                        val raw = part.streamProvider().bufferedReader().readText()
                        loadedData = if (raw.length > MAX_DATA_CHARS)
                            raw.take(MAX_DATA_CHARS) + "\n[данные усечены до $MAX_DATA_CHARS символов]"
                        else
                            raw
                    }
                    part.dispose()
                }
                val rows = loadedData.lines().count { it.isNotBlank() }
                call.respond(UploadResponse(fileName = loadedFileName, rows = rows))
            }

            post("/api/clear") {
                loadedData = ""
                loadedFileName = ""
                call.respond(HttpStatusCode.OK)
            }

            post("/api/chat") {
                val request = call.receive<ChatRequest>()
                val hasData = loadedData.isNotBlank()

                val systemMessage = if (hasData) {
                    """You are a data analyst. The user has provided the following data for analysis.

FILE: $loadedFileName
DATA:
$loadedData

Answer questions about this data concisely and accurately. Point out patterns, anomalies, or statistics when relevant. If asked for a summary, be structured."""
                } else {
                    val profilePrompt = buildProfileSystemPrompt(profile)
                    val userSystemPrompt = request.systemPrompt
                    when {
                        profilePrompt.isBlank() -> userSystemPrompt
                        userSystemPrompt.isBlank() -> profilePrompt
                        else -> "$profilePrompt\n\n$userSystemPrompt"
                    }
                }

                val model = OllamaChatModel.builder()
                    .baseUrl("http://localhost:11434")
                    .modelName("llama3.2")
                    .temperature(request.temperature)
                    .numPredict(request.maxTokens)
                    .numCtx(if (hasData) 8192 else 2048)
                    .timeout(Duration.ofSeconds(120))
                    .build()

                val messages = buildList {
                    if (systemMessage.isNotBlank()) {
                        add(SystemMessage.from(systemMessage))
                    }
                    add(UserMessage.from(request.message))
                }

                val answer = model.chat(messages).aiMessage().text()
                call.respond(ChatResponse(response = answer))
            }
        }
    }.start(wait = true)
}
