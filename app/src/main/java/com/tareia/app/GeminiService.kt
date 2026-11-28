
package com.tareia.app

import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.generationConfig

object GeminiService {

    private val modelo by lazy {
        Firebase.ai(
            backend = GenerativeBackend.googleAI()
        ).generativeModel(
            modelName = "gemini-3.5-flash-lite"
        )
    }

    private val modeloExtraccion by lazy {

        val esquema = Schema.obj(
            mapOf(
                "items" to Schema.array(
                    Schema.obj(
                        mapOf(
                            "title" to Schema.string(),
                            "course" to Schema.string(),
                            "dueDate" to Schema.string()
                        )
                    )
                )
            )
        )

        Firebase.ai(
            backend = GenerativeBackend.googleAI()
        ).generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = esquema
            }
        )
    }

    suspend fun probarConexion(): String {
        val respuesta = modelo.generateContent(
            "Responde únicamente: Conexion Gemini correcta"
        )

        return respuesta.text ?: "Respuesta vacía"
    }

    suspend fun generarJsonExtraccion(
        prompt: String
    ): String {

        val respuesta = modeloExtraccion.generateContent(prompt)

        return respuesta.text
            ?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException(
                "Gemini no devolvió actividades."
            )
    }
}
