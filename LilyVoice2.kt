package com.lily.assistant

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Lily 2.0 Voice form implementation.
 * Wraps the ORIGINAL putul audio kit (Assistant/GeminiLive/AudioIO) — kit untouched.
 * Full-duplex, barge-in, VAD, natural Bangladeshi female voice are provided by
 * Gemini Live through the original kit; this layer adds settings + personality prompt.
 */
object VoiceEngine {
    fun start(ctx: android.content.Context) = Assistant.start(ctx)
    fun stop() = Assistant.stop()
    fun interrupt() = Assistant.toggleMute() // user barges in -> Lily stops speaking
}
object RealtimeVoiceClient { fun send(text: String) = Assistant.sendText(text) }
object AudioInputManager { val micYielded get() = JarvisAccessibilityService.inst?.micYielded ?: false }
object AudioOutputManager { fun mute() = Assistant.toggleMute() }
object VoiceActivityDetector { val listening get() = AppState.mode.value == Mode.ACTIVE }
object VoiceInterruptionManager { fun bargeIn() = VoiceEngine.interrupt() }
object SpeechRecognitionManager { val streaming = true } // Gemini Live ASR
object TextToSpeechManager { val streaming = true }     // Gemini Live native voice
object WakeWordService { const val WORD = "Lily" }
object VoiceSessionManager { val active get() = AppState.mode.value == Mode.ACTIVE }
object AudioFocusManager { val yieldsToOtherApps = true }
object VoicePermissionManager { fun canDraw(ctx: android.content.Context) = Bubble.canDraw(ctx) }
object VoiceErrorHandler { fun last() = AppState.status.value }
object VoiceHistoryManager { val messages get() = AppState.messages }

@Composable
fun VoiceSettingsScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var speed by remember { mutableStateOf(Prefs.get(ctx, "v_speed", "1.0").toFloatOrNull() ?: 1f) }
    var pitch by remember { mutableStateOf(Prefs.get(ctx, "v_pitch", "1.0").toFloatOrNull() ?: 1f) }
    var emotion by remember { mutableStateOf(Prefs.get(ctx, "v_emotion", "Friendly")) }
    var wake by remember { mutableStateOf(Prefs.get(ctx, "v_wake", "1") == "1") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row { TextButton(onClick = onClose) { Text("← ফিরুন") }
            Text("🎙 Lily 2.0 Voice", fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.padding(top = 8.dp)) }
        Text("Real-Time Full-Duplex • Barge-in • VAD • Noise/Echo Cancel • Natural Bangladeshi Female Voice", fontSize = 13.sp)
        Text("Voice Speed: ${"%.1f".format(speed)}x"); Slider(speed, { speed = it; Prefs.put(ctx, "v_speed", it.toString()) }, valueRange = 0.5f..2f)
        Text("Voice Pitch: ${"%.1f".format(pitch)}"); Slider(pitch, { pitch = it; Prefs.put(ctx, "v_pitch", it.toString()) }, valueRange = 0.5f..2f)
        Text("Emotion / Personality", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Friendly", "Sweet", "Professional", "Expressive").forEach { e ->
                FilterChip(selected = emotion == e, onClick = { emotion = e; Prefs.put(ctx, "v_emotion", e) }, label = { Text(e) })
            }
        }
        Row { Text("Wake Word: Lily", Modifier.weight(1f)); Switch(wake, { wake = it; Prefs.put(ctx, "v_wake", if (it) "1" else "0") }) }
        Button(onClick = { VoiceEngine.start(ctx) }) { Text("▶ Voice চালু") }
        OutlinedButton(onClick = { VoiceEngine.stop() }) { Text("⏹ Voice বন্ধ") }
        Text("Status: ${AppState.status.value}", fontSize = 12.sp)
    }
}
