package com.tareia.app.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

@Composable
internal fun VoiceTaskCard(onReview: (String) -> Unit) {
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    var feedback by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    val recognizer = remember(context) { if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null }
    DisposableEffect(recognizer) { onDispose { recognizer?.cancel(); recognizer?.destroy() } }
    fun start() {
        val engine = recognizer
        if (engine == null) { feedback = "El dictado no está disponible. Puedes escribir el texto."; return }
        engine.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { listening = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { listening = false }
            override fun onError(error: Int) { listening = false; feedback = "No se reconoció el audio. Intenta otra vez o escribe el texto." }
            override fun onResults(results: Bundle?) { listening = false; text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty() }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        runCatching { engine.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-PE")); listening = true }
            .onFailure { feedback = "No se pudo iniciar el dictado. Puedes escribir el texto." }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) start() else feedback = "Micrófono denegado. Puedes escribir la actividad." }
    SurfaceCard {
        Icon(Icons.Outlined.Mic,null,Modifier.size(40.dp),tint=MaterialTheme.colorScheme.primary)
        Text("Crear tareas por audio", style = MaterialTheme.typography.titleMedium)
        Text("Dicta o escribe y revisa antes de guardar.")
        Text("El servicio de voz del teléfono puede necesitar Internet.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton({ if (listening) { recognizer?.stopListening(); listening = false }
            else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start()
            else permission.launch(Manifest.permission.RECORD_AUDIO) }, Modifier.fillMaxWidth()) { Icon(if(listening) Icons.Outlined.StopCircle else Icons.Outlined.Mic,null);Spacer(Modifier.size(8.dp));Text(if (listening) "Detener dictado" else "Dictar actividad") }
        OutlinedTextField(text, { text = it }, label = { Text("Texto dictado o escrito") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
        if (feedback.isNotBlank()) Text(feedback)
        AppButton("Revisar tareas dictadas", { onReview(text) }, enabled = text.isNotBlank() && !listening)
    }
}
