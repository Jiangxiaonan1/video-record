package com.videorecord.app.recorder

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.util.Log
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

class AudioEncoder(
    private val sampleRate: Int,
    private val channelCount: Int,
    private val bitrate: Int,
    private val onEncoded: (ByteBuffer, MediaCodec.BufferInfo) -> Unit,
    private val onFormatChanged: (MediaFormat) -> Unit
) {
    companion object {
        private const val TAG = "AudioEncoder"
        private const val MIME = MediaFormat.MIMETYPE_AUDIO_AAC
        private const val TIMEOUT_US = 10_000L
    }

    private var codec: MediaCodec? = null
    private val running = AtomicBoolean(false)
    private var presentationTimeUs = 0L

    fun start() {
        val format = MediaFormat.createAudioFormat(MIME, sampleRate, channelCount).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, sampleRate)
        }
        val mediaCodec = MediaCodec.createEncoderByType(MIME)
        mediaCodec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        mediaCodec.start()
        codec = mediaCodec
        running.set(true)
        presentationTimeUs = 0L
    }

    fun encodePcm(pcm: ByteArray, size: Int) {
        if (!running.get() || size <= 0) return
        val mediaCodec = codec ?: return
        val inIndex = mediaCodec.dequeueInputBuffer(TIMEOUT_US)
        if (inIndex >= 0) {
            val input = mediaCodec.getInputBuffer(inIndex) ?: return
            input.clear()
            input.put(pcm, 0, size)
            val pts = presentationTimeUs
            val frameSamples = size / (2 * channelCount)
            presentationTimeUs += frameSamples * 1_000_000L / sampleRate
            mediaCodec.queueInputBuffer(inIndex, 0, size, pts, 0)
        }
        drain()
    }

    fun stop() {
        running.set(false)
        val mediaCodec = codec ?: return
        try {
            val inIndex = mediaCodec.dequeueInputBuffer(TIMEOUT_US)
            if (inIndex >= 0) {
                mediaCodec.queueInputBuffer(
                    inIndex,
                    0,
                    0,
                    presentationTimeUs,
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                )
            }
            drain(forceUntilEos = true)
        } catch (t: Throwable) {
            Log.w(TAG, "stop drain failed", t)
        }
        try {
            mediaCodec.stop()
        } catch (_: Throwable) {
        }
        try {
            mediaCodec.release()
        } catch (_: Throwable) {
        }
        codec = null
    }

    private fun drain(forceUntilEos: Boolean = false) {
        val mediaCodec = codec ?: return
        val info = MediaCodec.BufferInfo()
        var loops = 0
        while (loops < 64) {
            loops++
            val outIndex = try {
                mediaCodec.dequeueOutputBuffer(info, if (forceUntilEos) TIMEOUT_US else 0)
            } catch (t: Throwable) {
                Log.e(TAG, "dequeueOutputBuffer", t)
                break
            }
            when {
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!forceUntilEos) break
                }
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    onFormatChanged(mediaCodec.outputFormat)
                }
                outIndex >= 0 -> {
                    val buffer = mediaCodec.getOutputBuffer(outIndex)
                    if (buffer != null && info.size > 0) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        onEncoded(buffer, info)
                    }
                    mediaCodec.releaseOutputBuffer(outIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        break
                    }
                }
            }
        }
    }
}
