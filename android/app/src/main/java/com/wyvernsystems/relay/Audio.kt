package com.wyvernsystems.relay

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.util.Log
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Audio format shared with The Keep: 16 kHz, mono, signed 16-bit PCM,
 * sent in 20 ms frames (640 bytes). Uncompressed for now (about 256 kbit/s).
 */
object VoiceFormat {
    const val SAMPLE_RATE = 16_000
    const val FRAME_MS = 20
    const val BYTES_PER_SAMPLE = 2
    const val FRAME_BYTES = SAMPLE_RATE * FRAME_MS / 1000 * BYTES_PER_SAMPLE // 640
}

/**
 * Plays incoming audio frames. Frames are queued from the network thread and
 * written to an [AudioTrack] on a dedicated thread. If more than [MAX_QUEUED]
 * frames pile up, the oldest are dropped to keep latency low.
 */
class VoicePlayer {
    private companion object {
        const val TAG = "VoicePlayer"
        const val MAX_QUEUED = 25 // half a second
    }

    private val queue = LinkedBlockingQueue<ByteArray>()
    @Volatile private var running = false
    private var thread: Thread? = null

    fun start() {
        if (running) return
        running = true
        thread = Thread({ playLoop() }, "voice-player").apply { start() }
    }

    fun stop() {
        running = false
        thread?.interrupt()
        thread = null
        queue.clear()
    }

    fun enqueue(frame: ByteArray) {
        if (!running) return
        queue.offer(frame)
        while (queue.size > MAX_QUEUED) queue.poll()
    }

    private fun playLoop() {
        val minBuf = AudioTrack.getMinBufferSize(
            VoiceFormat.SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(VoiceFormat.SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build(),
            )
            .setBufferSizeInBytes(maxOf(minBuf, VoiceFormat.FRAME_BYTES * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        try {
            track.play()
            while (running) {
                val frame = try {
                    queue.poll(200, TimeUnit.MILLISECONDS)
                } catch (e: InterruptedException) {
                    break
                } ?: continue
                track.write(frame, 0, frame.size)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Playback stopped: $e")
        } finally {
            track.stop()
            track.release()
        }
    }
}

/**
 * Captures the microphone in 20 ms frames while running and hands each frame
 * to [onFrame] on a dedicated thread. Needs the RECORD_AUDIO permission.
 */
class VoiceRecorder(private val onFrame: (ByteArray, Int) -> Unit) {
    private companion object {
        const val TAG = "VoiceRecorder"
    }

    @Volatile private var running = false
    private var thread: Thread? = null

    val isRunning: Boolean get() = running

    fun start() {
        if (running) return
        running = true
        thread = Thread({ recordLoop() }, "voice-recorder").apply { start() }
    }

    fun stop() {
        running = false
        thread = null
    }

    @SuppressLint("MissingPermission") // Checked by the caller before start().
    private fun recordLoop() {
        val minBuf = AudioRecord.getMinBufferSize(
            VoiceFormat.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                VoiceFormat.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf, VoiceFormat.FRAME_BYTES * 4),
            )
        } catch (e: Exception) {
            Log.w(TAG, "Microphone unavailable: $e")
            running = false
            return
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            Log.w(TAG, "Microphone did not initialize")
            record.release()
            running = false
            return
        }
        val buf = ByteArray(VoiceFormat.FRAME_BYTES)
        try {
            record.startRecording()
            while (running) {
                // Fill a whole frame so every frame sent is exactly 20 ms.
                var filled = 0
                while (running && filled < buf.size) {
                    val n = record.read(buf, filled, buf.size - filled)
                    if (n < 0) throw IllegalStateException("read error $n")
                    filled += n
                }
                if (filled == buf.size) onFrame(buf.copyOf(), buf.size)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Recording stopped: $e")
        } finally {
            running = false
            record.stop()
            record.release()
        }
    }
}

/** Short radio-style sounds: a chirp when you get the floor, a busy tone when you don't. */
class RadioTones {
    private val tones: ToneGenerator? = try {
        ToneGenerator(AudioManager.STREAM_MUSIC, 70)
    } catch (e: RuntimeException) {
        null // Some devices refuse; sounds are optional.
    }

    fun talkPermit() { tones?.startTone(ToneGenerator.TONE_PROP_BEEP, 120) }
    fun busy() { tones?.startTone(ToneGenerator.TONE_SUP_BUSY, 600) }
    fun endOfTransmission() { tones?.startTone(ToneGenerator.TONE_PROP_ACK, 150) }
    fun release() { tones?.release() }
}
