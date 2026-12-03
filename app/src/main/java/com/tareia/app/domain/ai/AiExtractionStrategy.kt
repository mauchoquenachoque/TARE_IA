package com.tareia.app.domain.ai

import com.tareia.app.AiClient
import com.tareia.app.CourseItem
import com.tareia.app.TaskDraft
import com.tareia.app.TaskExtractor

/**
 * Estrategia de extracción de propuestas de tareas desde texto académico (Strategy Pattern).
 * Permite intercambiar extracción heurística local sin red y extracción remota con Gemini IA.
 */
interface TaskExtractionStrategy {
    val originLabel: String
    suspend fun extract(text: String, courses: List<CourseItem>, source: String): List<TaskDraft>
}

internal class LocalHeuristicExtractionStrategy : TaskExtractionStrategy {
    override val originLabel: String = "Local"

    override suspend fun extract(text: String, courses: List<CourseItem>, source: String): List<TaskDraft> =
        TaskExtractor.extract(text, courses, source)
}

internal class GeminiExtractionStrategy : TaskExtractionStrategy {
    override val originLabel: String = "Gemini"

    override suspend fun extract(text: String, courses: List<CourseItem>, source: String): List<TaskDraft> =
        AiClient.extractTasks(text, courses.map { it.name })
}
