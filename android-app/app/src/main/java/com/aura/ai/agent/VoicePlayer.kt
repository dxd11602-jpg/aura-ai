package com.aura.ai.agent

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.aura.ai.security.SecureSettings
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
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
            c.outputStream.use { it.write(JSONObject().put("text", text).put("voice", settings.voiceId).toString().toByteArray()) }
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

    /**
     * Streams speech: playback starts as soon as the first bit arrives from the server.
     * Returns false if nothing could be played (the caller then uses the phone's own voice).
     */
    suspend fun stream(text: String, onLevel: (Float) -> Unit, voice: String = settings.voiceId): Boolean = withContext(Dispatchers.IO) {
        val c = URL(SecureSettings.TTS_URL).openConnection() as HttpURLConnection
        var t: AudioTrack? = null
        var total = 0L
        try {
            c.requestMethod = "POST"
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.doOutput = true
            c.setRequestProperty("Authorization", "Bearer " + settings.idToken())
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(JSONObject().put("text", text).put("voice", voice).toString().toByteArray()) }
            if (c.responseCode != 200) return@withContext false
            val track = AudioTrack.Builder()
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
                .setBufferSizeInBytes(RATE * 2) // one second
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            t = track
            this@VoicePlayer.track = track
            val input = c.inputStream
            val buf = ByteArray(4096)
            val pending = ByteArrayOutputStream()
            var started = false
            var carry = -1
            while (true) {
                ensureActive()
                val n = input.read(buf)
                if (n < 0) break
                var data = buf
                var len = n
                if (carry >= 0) {
                    data = ByteArray(n + 1)
                    data[0] = carry.toByte()
                    System.arraycopy(buf, 0, data, 1, n)
                    len = n + 1
                    carry = -1
                }
                if (len % 2 == 1) { carry = data[len - 1].toInt() and 0xFF; len-- }
                if (len == 0) continue
                onLevel(levelOf(data, len))
                if (!started) {
                    pending.write(data, 0, len)
                    if (pending.size() >= PREBUFFER) {
                        val b = pending.toByteArray()
                        track.write(b, 0, b.size)
                        total += b.size
                        track.play()
                        started = true
                    }
                } else {
                    track.write(data, 0, len)
                    total += len
                }
            }
            if (!started && pending.size() > 0) {
                val b = pending.toByteArray()
                track.write(b, 0, b.size)
                total += b.size
                track.play()
            }
            if (total > 0) {
                val frames = (total / 2).toInt()
                val limit = total * 1000L / (RATE * 2) + 3000
                var waited = 0L
                while (track.playState == AudioTrack.PLAYSTATE_PLAYING && track.playbackHeadPosition < frames && waited < limit) {
                    delay(60)
                    waited += 60
                }
            }
            total > 0
        } catch (e: IOException) {
            total > 0
        } finally {
            onLevel(0f)
            runCatching { t?.stop() }
            t?.release()
            if (track === t) track = null
            c.disconnect()
        }
    }

    private fun levelOf(d: ByteArray, len: Int): Float {
        var sum = 0.0
        var n = 0
        var i = 0
        while (i + 1 < len) {
            val s = ((d[i + 1].toInt() shl 8) or (d[i].toInt() and 0xFF)).toShort().toInt()
            sum += s.toDouble() * s
            n++
            i += 2
        }
        if (n == 0) return 0f
        return (Math.sqrt(sum / n) / 6000.0).toFloat().coerceIn(0f, 1f)
    }

    fun stop() { runCatching { track?.stop() } }

    companion object {
        const val RATE = 24000
        private const val PREBUFFER = RATE * 2 * 3 / 10 // 0.3 s of audio before playing, avoids stutter
    }
}
