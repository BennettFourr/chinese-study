package io.github.chinesestudy

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/** Pronunciation through the phone's text-to-speech engine, with a Mandarin (zh-CN) voice. */
object Speech {
    enum class State { Starting, Ready, NoVoice, NoEngine }

    var state by mutableStateOf(State.Starting)
        private set
    /** Set when the user tried to play audio without a voice; shows the help dialog. */
    var showHelp by mutableStateOf(false)

    private var tts: TextToSpeech? = null
    private val zh = Locale.SIMPLIFIED_CHINESE

    fun init(context: Context) {
        if (tts != null) return
        tts = TextToSpeech(context.applicationContext) { status ->
            state = if (status != TextToSpeech.SUCCESS) State.NoEngine else configure()
        }
    }

    /** Re-checks after the user installs a voice. */
    fun recheck(context: Context) {
        tts?.shutdown()
        tts = null
        state = State.Starting
        init(context)
    }

    private fun configure(): State {
        val t = tts ?: return State.NoEngine
        val r = t.setLanguage(zh)
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) return State.NoVoice
        // Prefer a voice that works offline.
        runCatching {
            t.voices?.filter { it.locale.language == "zh" && (it.locale.country == "CN" || it.locale.country.isEmpty()) }
                ?.sortedWith(compareBy({ it.isNetworkConnectionRequired }, { -it.quality }))
                ?.firstOrNull()?.let { t.voice = it }
        }
        return State.Ready
    }

    fun speak(text: String, rate: Float = Store.data.settings.speechRate) {
        if (state != State.Ready) { showHelp = true; return }
        tts?.setSpeechRate(rate)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "cs")
    }
}

@Composable
fun SpeechHelpDialog() {
    if (!Speech.showHelp) return
    val ctx = LocalContext.current
    fun open(intent: Intent) = try { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: ActivityNotFoundException) {}
    AlertDialog(
        onDismissRequest = { Speech.showHelp = false },
        title = { Text(if (Speech.state == Speech.State.Starting) "Speech is starting" else "No Chinese voice installed") },
        text = {
            Text(
                when (Speech.state) {
                    Speech.State.Starting -> "The text-to-speech engine is still loading. Try again in a moment."
                    Speech.State.NoEngine -> "This phone has no text-to-speech engine. Install one (for example Speech Services by Google, or the open source RHVoice or eSpeak NG) and come back."
                    else -> "Audio uses your phone's text-to-speech engine, which needs a Chinese (Mandarin, China) voice.\n\n" +
                        "To add one: Settings › System › Languages › Text-to-speech output › tap the gear next to your engine › Install voice data › Chinese (Mandarin). " +
                        "Downloaded voices then work offline. This app itself never connects to the internet."
                },
            )
        },
        confirmButton = {
            TextButton(onClick = {
                open(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
                Speech.showHelp = false
            }) { Text("Install voice") }
        },
        dismissButton = {
            TextButton(onClick = { Speech.recheck(ctx); Speech.showHelp = false }) { Text("Check again") }
        },
    )
}
