package com.videorecord.app.recorder

import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.os.Build
import com.videorecord.app.log.AppLogger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Captures PCM according to [AudioSourceMode], optionally mixes, and feeds [AudioEncoder].
 */
class AudioPipeline(
    private val mode: AudioSourceMode,
    private val projection: MediaProjection?,
    private val bitrate: Int,
    private val onEncoded: (ByteBuffer, MediaCodec.BufferInfo) -> Unit,
    private val onFormatChanged: (MediaFormat) -> Unit
) {
    companion object {
        private const val TAG = "AudioPipeline"
    }

    private var micRecord: AudioRecord? = null
    private var internalRecord: AudioRecord? = null
    private var encoder: AudioEncoder? = null
    private val running = AtomicBoolean(false)
    private var captureThread: Thread? = null

    fun start() {
        if (mode == AudioSourceMode.NONE) return

        if (mode.needsMicrophone) {
            micRecord = AudioCapture.createMicrophoneRecorder()
        }
        if (mode.needsInternal) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                throw IllegalStateException("系统内录需要 Android 10+")
            }
            val proj = projection ?: throw IllegalStateException("内录需要 MediaProjection")
            internalRecord = AudioCapture.createInternalRecorder(proj)
        }

        encoder = AudioEncoder(
            sampleRate = AudioCapture.SAMPLE_RATE,
            channelCount = AudioCapture.CHANNEL_COUNT,
            bitrate = bitrate,
            onEncoded = onEncoded,
            onFormatChanged = onFormatChanged
        ).also { it.start() }

        running.set(true)
        micRecord?.startRecording()
        internalRecord?.startRecording()

        captureThread = Thread({ captureLoop() }, "AudioPipeline-Capture").also { it.start() }
    }

    fun stop() {
        running.set(false)
        captureThread?.join(3_000)
        captureThread = null
        try {
            micRecord?.stop()
        } catch (_: Throwable) {
        }
        try {
            internalRecord?.stop()
        } catch (_: Throwable) {
        }
        micRecord?.release()
        internalRecord?.release()
        micRecord = null
        internalRecord = null
        encoder?.stop()
        encoder = null
    }

    private fun captureLoop() {
        val bufferSize = AudioCapture.minBufferSize()
        val byteBuf = ByteArray(bufferSize)
        val micShorts = ShortArray(bufferSize / 2)
        val internalShorts = ShortArray(bufferSize / 2)
        val mixedShorts = ShortArray(bufferSize / 2)
        val mixedBytes = ByteArray(bufferSize)

        while (running.get()) {
            try {
                when (mode) {
                    AudioSourceMode.NONE -> break
                    AudioSourceMode.MICROPHONE -> {
                        val read = micRecord?.read(byteBuf, 0, byteBuf.size) ?: -1
                        if (read > 0) encoder?.encodePcm(byteBuf, read)
                    }
                    AudioSourceMode.INTERNAL -> {
                        val read = internalRecord?.read(byteBuf, 0, byteBuf.size) ?: -1
                        if (read > 0) encoder?.encodePcm(byteBuf, read)
                    }
                    AudioSourceMode.MIX -> {
                        val micRead = micRecord?.read(micShorts, 0, micShorts.size) ?: 0
                        val intRead = internalRecord?.read(internalShorts, 0, internalShorts.size) ?: 0
                        if (micRead > 0 || intRead > 0) {
                            val frames = AudioMixer.mixPcm16(
                                mic = micShorts,
                                micFrames = micRead.coerceAtLeast(0),
                                internal = internalShorts,
                                internalFrames = intRead.coerceAtLeast(0),
                                out = mixedShorts
                            )
                            val bytes = frames * 2
                            ByteBuffer.wrap(mixedBytes, 0, bytes)
                                .order(ByteOrder.LITTLE_ENDIAN)
                                .asShortBuffer()
                                .put(mixedShorts, 0, frames)
                            encoder?.encodePcm(mixedBytes, bytes)
                        }
                    }
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "capture loop error mode=$mode", t)
                break
            }
        }
    }
}
