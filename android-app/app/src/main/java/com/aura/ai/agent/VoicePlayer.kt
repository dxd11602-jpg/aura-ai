package com.aura.ai.agent

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.aura.ai.security.SecureSettings
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Natural AI voice: the server turns text into 24 kHz mono 16-bit PCM, and this plays it. */
class VoicePlayer(private val settings: SecureSettings) {
    @Volatile private var track: AudioTrack? = null

    /** Only the signed-in server mode has a voice; with a personal API key the phone's own voice is used. */
    fun available(): Boolean = !settings.hasKey() && settings.idToken().isNotEmpty()

    suspend fun fetch(text: String): ByteArray? = withContext(Dispatchers.IO) {
        val c = URL(SecureSettings.TTS_URL).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.doOutput = true
            c.setRequestProperty("Authorization", "Bearer " + settings.idToken())
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(JSONObject().put("text", text).toString().toByteArray()) }
            if (c.responseCode != 200) null else c.inputStream.use { it.readBytes() }.takeIf { it.size > 1000 }
        } catch (e: IOException) {
            null
        } finally {
            c.disconnect()
        }
    }

    /** Returns when the clip has finished, or throws CancellationException (and stops) if cancelled. */
    suspend fun play(pcm: ByteArray) {
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(pcm.size)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        track = t
        try {
            val frames = pcm.size / 2
            t.write(pcm, 0, pcm.size)
            t.play()
            val limit = frames * 1000L / RATE + 3000
            var waited = 0L
            while (t.playState == AudioTrack.PLAYSTATE_PLAYING && t.playbackHeadPosition < frames && waited < limit) {
                delay(80)
                waited += 80
            }
        } finally {
            runCatching { t.stop() }
            t.release()
            if (track === t) track = null
        }
    }

    fun stop() { runCatching { track?.stop() } }

    companion object { const val RATE = 24000 }
}
