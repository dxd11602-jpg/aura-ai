package com.aura.ai.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.aura.ai.R
import com.aura.ai.ui.MainActivity

/** Wake phrases, matched against on-device speech recognition results. */
object WakeWordMatcher {
    private val phrases = listOf(
        "hey zerkso", "hi zerkso", "zerkso",
        "هاي زيركسو", "يا زيركسو", "زيركسو", "زيركزو", "زيركسوا",
    )

    fun matches(heard: List<String>): Boolean {
        val normalized = heard.map { it.lowercase().trim().replace(Regex("[^\\p{L}\\p{N} ]"), " ") }
        return normalized.any { text -> phrases.any { text.contains(it) } }
    }
}

/**
 * Optional "Hey Zerkso" listening. Off by default; when the user turns it
 * on it runs as a foreground service with a permanent visible notification
 * and a stop action. Recognition uses the phone's speech recognizer and
 * only the wake phrase opens the voice screen; nothing is recorded or sent.
 */
class WakeWordService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var listening = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            setEnabled(this, false)
            stopSelf()
            return START_NOT_STICKY
        }
        showNotification()
        isRunning = true
        handler.post { startListening() }
        return START_STICKY
    }

    private fun startListening() {
        if (!isEnabled(this)) { stopSelf(); return }
        if (recognizer == null) {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) { stopSelf(); return }
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(listener)
            }
        }
        if (listening) return
        listening = true
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        runCatching { recognizer?.startListening(intent) }
            .onFailure { listening = false; scheduleRestart(1500) }
    }

    private fun scheduleRestart(delayMs: Long) {
        handler.postDelayed({ startListening() }, delayMs)
    }

    private val listener = object : RecognitionListener {
        override fun onResults(results: Bundle?) {
            listening = false
            val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            if (WakeWordMatcher.matches(heard)) onWake() else scheduleRestart(300)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val heard = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            if (WakeWordMatcher.matches(heard)) {
                recognizer?.cancel()
                listening = false
                onWake()
            }
        }

        override fun onError(error: Int) {
            listening = false
            // No match / timeout are normal in a quiet room: keep listening.
            scheduleRestart(if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 2000 else 600)
        }

        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun onWake() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_WAKE, true),
        )
        // Pause while the voice screen owns the microphone, then resume:
        // saying the wake phrase again interrupts and restarts listening.
        scheduleRestart(8000)
    }

    private fun showNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Zerkso AI", NotificationManager.IMPORTANCE_LOW),
        )
        val stopIntent = PendingIntent.getService(
            this, 0, Intent(this, WakeWordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openIntent = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setContentTitle(getString(R.string.wake_title))
            .setContentText(getString(R.string.wake_listening))
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.wake_stop), stopIntent)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        ServiceCompat.startForeground(this, 1002, notification, type)
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL = "aura_wake"
        private const val ACTION_STOP = "com.aura.ai.WAKE_STOP"
        const val EXTRA_WAKE = "wake_word"

        @Volatile var isRunning = false
            private set

        fun isEnabled(context: Context): Boolean =
            context.getSharedPreferences("zerkso_ui", Context.MODE_PRIVATE)
                .getBoolean("wake_word_on", false)

        fun setEnabled(context: Context, on: Boolean) {
            context.getSharedPreferences("zerkso_ui", Context.MODE_PRIVATE)
                .edit().putBoolean("wake_word_on", on).apply()
            if (on) {
                ContextCompat.startForegroundService(context, Intent(context, WakeWordService::class.java))
            } else {
                context.stopService(Intent(context, WakeWordService::class.java))
            }
        }
    }
}
