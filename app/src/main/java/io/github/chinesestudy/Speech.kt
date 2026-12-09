package io.github.chinesestudy

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/**
 * Pronunciation. Words play native-speaker recordings bundled in the APK (audio-cmn): a whole-word
 * recording for HSK words, otherwise the word's syllables one after another. This works on any phone,
 * including GrapheneOS, whose speech service has no Mandarin voice.
 * Sentences use the phone's text-to-speech engine when it has a Mandarin voice, and are otherwise
 * stitched together from the recordings word by word.
 */
object Speech {
    enum class State { Starting, Ready, NoVoice, NoEngine }

    /** State of the optional text-to-speech voice, used for sentences only. */
    var ttsState by mutableStateOf(State.Starting)
        private set
    var showHelp by mutableStateOf(false)

    private lateinit var app: Context
    private var tts: TextToSpeech? = null
    private var player: MediaPlayer? = null
    private val queue = ArrayDeque<String>()

    fun init(context: Context) {
        app = context.applicationContext
        if (tts != null) return
        tts = TextToSpeech(app) { status -> ttsState = if (status != TextToSpeech.SUCCESS) State.NoEngine else configureTts() }
    }

    fun recheck() {
        tts?.shutdown()
        tts = null
        ttsState = State.Starting
        init(app)
    }

    private fun configureTts(): State {
        val t = tts ?: return State.NoEngine
        val r = t.setLanguage(Locale.SIMPLIFIED_CHINESE)
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) return State.NoVoice
        runCatching {
            t.voices?.filter { it.locale.language == "zh" && (it.locale.country == "CN" || it.locale.country.isEmpty()) }
                ?.sortedWith(compareBy({ it.isNetworkConnectionRequired }, { -it.quality }))
                ?.firstOrNull()?.let { t.voice = it }
        }
        return State.Ready
    }

    // ---------- Recordings ----------

    private fun has(name: String) = name in Dict.audio

    /** Asset paths for one syllable like "zhong1"; neutral tone falls back to the first-tone recording. */
    private fun syllableClip(numbered: String, toneOverride: Int? = null): String? {
        val s = numbered.lowercase().replace("u:", "v").replace("ü", "v")
        val base = s.trimEnd { it.isDigit() }
        val tone = toneOverride ?: Pinyin.toneOf(s)
        return listOf("$base$tone", "${base}1").firstOrNull { has("s:$it") }?.let { "audio/s/$it.mp3" }
    }

    /** Applies the common tone sandhi rules when stitching syllables: 3+3, 不 and 一. */
    private fun sandhi(hanzi: String, syls: List<String>): List<Int> {
        val tones = syls.map { Pinyin.toneOf(it) }.toMutableList()
        val chars = hanzi.codePoints().toArray().map { String(Character.toChars(it)) }
        for (i in 0 until tones.size - 1) {
            val next = tones[i + 1]
            val ch = chars.getOrNull(i)
            when {
                ch == "不" && tones[i] == 4 && next == 4 -> tones[i] = 2
                ch == "一" && tones[i] == 1 -> tones[i] = if (next == 4) 2 else if (next in 1..3) 4 else 1
                tones[i] == 3 && next == 3 -> tones[i] = 2
            }
        }
        return tones
    }

    /** Clips for a dictionary word key ("simp\tpinyin"). */
    fun clipsFor(key: String): List<String> {
        val simp = keySimp(key)
        // Whole-word recordings are of the HSK reading, so only use them for that reading.
        if (key in Dict.hskKeys && has("w:$simp")) {
            // Word files are named by hex code points (see tools/build_assets.py).
            return listOf("audio/w/" + simp.codePoints().toArray().joinToString("-") { Integer.toHexString(it) } + ".mp3")
        }
        val syls = Pinyin.syllablesOf(key.substringAfter('\t'))
        val tones = sandhi(simp, syls)
        return syls.mapIndexedNotNull { i, s -> syllableClip(s, tones[i]) }
    }

    private fun play(clips: List<String>) {
        stop()
        queue.addAll(clips)
        next()
    }

    private fun stop() {
        queue.clear()
        tts?.stop()
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
    }

    private fun next() {
        val path = queue.removeFirstOrNull() ?: return
        try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            app.assets.openFd(path).use { mp.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            mp.setOnPreparedListener { it.start() }
            mp.setOnCompletionListener { done ->
                done.release()
                if (player === done) player = null
                next()
            }
            mp.setOnErrorListener { bad, _, _ -> bad.release(); if (player === bad) player = null; next(); true }
            player = mp
            mp.prepareAsync()
        } catch (e: Exception) {
            Log.w("ChineseStudy", "Could not play $path", e)
            next()
        }
    }

    // ---------- Public API ----------

    /** Plays a word from its key. */
    fun key(key: String) {
        val clips = clipsFor(key)
        if (clips.isNotEmpty()) play(clips) else sentence(keySimp(key))
    }

    fun word(w: Word) = key(w.key)

    /** Plays one syllable with tone, e.g. "ma3". */
    fun syllable(numbered: String) {
        syllableClip(numbered)?.let { play(listOf(it)) }
    }

    /** Plays any Chinese text: the TTS voice if there is one, otherwise recordings word by word. */
    fun sentence(text: String) {
        if (ttsState == State.Ready) {
            stop()
            tts?.setSpeechRate(Store.data.settings.speechRate)
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "cs")
            return
        }
        val clips = Dict.segment(text).flatMap { clipsFor(it) }
        if (clips.isNotEmpty()) play(clips) else showHelp = true
    }
}

@Composable
fun SpeechHelpDialog() {
    if (!Speech.showHelp) return
    val ctx = LocalContext.current
    fun open(intent: Intent) = try { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: ActivityNotFoundException) {}
    AlertDialog(
        onDismissRequest = { Speech.showHelp = false },
        title = { Text("No recording for this") },
        text = {
            Text(
                "Words and syllables play recordings built into the app. Sentences play best with a Mandarin text-to-speech voice, " +
                    "which this phone doesn't have" + (if (Speech.ttsState == Speech.State.NoEngine) " (there is no speech engine)." else ".") +
                    "\n\nOptional: install an offline engine with a Mandarin voice, for example SherpaTTS or eSpeak NG from F-Droid, " +
                    "then choose it in Settings › System › Languages › Text-to-speech output. Without one, sentences are stitched together from the word recordings.",
            )
        },
        confirmButton = { TextButton(onClick = { Speech.recheck(); Speech.showHelp = false }) { Text("Check again") } },
        dismissButton = {
            TextButton(onClick = { open(Intent("com.android.settings.TTS_SETTINGS")); Speech.showHelp = false }) { Text("Speech settings") }
        },
    )
}
