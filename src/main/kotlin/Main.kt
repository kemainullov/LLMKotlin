package com.project

import dev.langchain4j.model.ollama.OllamaChatModel
import java.time.Duration

fun main() {
    val model = OllamaChatModel.builder()
        .baseUrl("http://localhost:11434")
        .modelName("llama3.2")
        .timeout(Duration.ofSeconds(120))
        .build()

    println("Чат с llama3.2. Введите 'выход' для завершения.")
    println("─".repeat(50))

    while (true) {
        print("\nВы: ")
        val input = readLine()?.trim() ?: break
        if (input.isBlank()) continue
        if (input.lowercase() == "выход") break

        println("llama3.2: ${model.chat(input)}")
    }

    println("До свидания!")
}
