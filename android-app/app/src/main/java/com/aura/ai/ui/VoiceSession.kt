package com.aura.ai.ui

import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.aura.ai.agent.LlmClient
import com.aura.ai.agent.VoicePlayer
import com.aura.ai.security.SecureSettings
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

enum class VoicePhase { LISTENING, THINKING, SPEAKING }

/**
 * Hands-free voice conversation: listen, think, speak, repeat.
 * Talk only: no tools and no actions, and nothing is saved to the chat database.
 */
class VoiceSession(
    private val activity: ComponentActivity,
    private val settings: SecureSettings,
    private val refreshSession: suspend () -> Unit,
) {
    var active by mutableStateOf(false); private set
    var phase by mutableStateOf(VoicePhase.LISTENING); private set
    var level by mutableFloatStateOf(0f); private set
    var caption by mutableStateOf(""); private set
    var muted by mutableStateOf(false); private set
    var error by mutableStateOf(""); private set

    private val llm = LlmClient(settings)
    private val player = VoicePlayer(settings)
    private val history = ArrayList<Pair<String, String>>()
    private var recognizer: SpeechRecognizer? = null
    private var job: Job? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var failures = 0

    private fun prefs() = activity.getSharedPreferences("zerkso_ui", android.content.Context.MODE_PRIVATE)

    fun start() {
        if (active) return
        active = true
        muted = false
        error = ""
        caption = ""
        failures = 0
        history.clear()
        listen()
    }

    fun stop() {
        active = false
        job?.cancel()
        player.stop()
        tts?.stop()
        destroyRecognizer()
        level = 0f
        caption = ""
    }

    fun release() {
        stop()
        tts?.shutdown()
        tts = null
    }

    fun toggleMute() {
        muted = !muted
        if (muted) {
            destroyRecognizer()
            if (phase == VoicePhase.LISTENING) { level = 0f; caption = "" }
        } else if (active && phase == VoicePhase.LISTENING && job?.isActive != true) {
            listen()
        }
    }

    private fun destroyRecognizer() {
        recognizer?.let { runCatching { it.cancel() }; runCatching { it.destroy() } }
        recognizer = null
    }

    private fun language(): String? {
        val pref = prefs().getString("agent_lang", "")
        return when {
            pref == "ar" -> "ar-EG"
            pref == "en" -> "en-US"
            pref.isNullOrEmpty() && Locale.getDefault().language == "ar" -> "ar-EG"
            else -> null
        }
    }

    private fun retryListen(ms: Long) {
        activity.lifecycleScope.launch { delay(ms); if (active && !muted && phase == VoicePhase.LISTENING) listen() }
    }

    private fun listen() {
        if (!active) return
        phase = VoicePhase.LISTENING
        level = 0f
        caption = ""
        if (muted) return
        destroyRecognizer()
        if (!SpeechRecognizer.isRecognitionAvailable(activity)) {
            error = activity.getString(com.aura.ai.R.string.voice_unavailable)
            return
        }
        val r = SpeechRecognizer.createSpeechRecognizer(activity)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onEndOfSpeech() { level = 0f }
            override fun onRmsChanged(rmsdB: Float) { level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
            override fun onPartialResults(partialResults: Bundle?) {
                val p = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!p.isNullOrBlank() && active && phase == VoicePhase.LISTENING) caption = p
            }
            override fun onResults(results: Bundle?) {
                val said = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                if (!active) return
                if (said.isEmpty()) retryListen(200) else { failures = 0; respond(said) }
            }
            override fun onError(code: Int) {
                if (!active || muted) return
                when (code) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> retryListen(200)
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> retryListen(800)
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        error = activity.getString(com.aura.ai.R.string.voice_unavailable)
                    else -> {
                        failures++
                        if (failures >= 4) error = activity.getString(com.aura.ai.R.string.voice_unavailable)
                        else retryListen(1000)
                    }
                }
            }
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1000L)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
        language()?.let { i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }
        r.startListening(i)
    }

    private fun systemPrompt(): String {
        val lang = when (prefs().getString("agent_lang", "")) {
            "ar" -> " Always reply in Arabic."
            "en" -> " Always reply in English."
            else -> " Reply in the same language and dialect the user speaks (Egyptian Arabic if they do)."
        }
        return "You are Zerkso, a warm, quick-witted friend talking with the user out loud in a real conversation. " +
            "Reply in 1 to 3 short spoken sentences with natural wording, like a person talking, never like a written article. " +
            "No markdown, lists, emojis, links or stage directions. Ask a short follow-up question when it helps the chat flow." +
            lang + " You cannot do any action on the phone in this voice chat; if asked to, say it can be done from the chat screen."
    }

    private fun msg(role: String, content: String) = JSONObject().put("role", role).put("content", content)

    private fun respond(said: String) {
        caption = said
        phase = VoicePhase.THINKING
        level = 0f
        error = ""
        destroyRecognizer()
        job = activity.lifecycleScope.launch {
            try {
                refreshSession()
                val messages = JSONArray().put(msg("system", systemPrompt()))
                history.takeLast(8).forEach { messages.put(msg(it.first, it.second)) }
                messages.put(msg("user", said))
                val m = llm.complete(messages, JSONArray(), voice = true)
                val reply = if (m.isNull("content")) "" else m.getString("content").trim()
                if (reply.isEmpty()) { listen(); return@launch }
                history.add("user" to said)
                history.add("assistant" to reply)
                caption = reply
                speak(reply)
                if (active) listen()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = (e.message ?: "Error").take(140)
                delay(2500)
                if (active) listen()
            }
        }
    }

    private suspend fun speak(text: String) {
        phase = VoicePhase.SPEAKING
        val clean = text.replace(Regex("[*#`_>\\[\\]]"), " ").replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return
        val short = if (clean.length <= 600) clean else {
            val cut = clean.take(600)
            val end = cut.lastIndexOfAny(charArrayOf('.', '!', '?', '؟', '…'))
            if (end > 100) cut.substring(0, end + 1) else cut
        }
        val played = player.available() && player.stream(short, onLevel = { level = it })
        if (!played) speakSystem(clean.take(1500))
        level = 0f
    }

    /** The phone's own voice: only a fallback when the natural voice is unavailable. */
    private suspend fun speakSystem(text: String) = suspendCancellableCoroutine<Unit> { cont ->
        val arabic = text.count { it in '\u0600'..'\u06FF' } > text.length / 4
        val go = {
            tts?.let { t ->
                t.setLanguage(if (arabic) Locale("ar") else Locale.getDefault())
                t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) { if (cont.isActive) cont.resume(Unit) }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { if (cont.isActive) cont.resume(Unit) }
                })
                t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "z")
            }
            Unit
        }
        if (ttsReady && tts != null) go() else {
            tts = TextToSpeech(activity) { st ->
                if (st == TextToSpeech.SUCCESS) { ttsReady = true; go() } else if (cont.isActive) cont.resume(Unit)
            }
        }
        cont.invokeOnCancellation { tts?.stop() }
    }
}
