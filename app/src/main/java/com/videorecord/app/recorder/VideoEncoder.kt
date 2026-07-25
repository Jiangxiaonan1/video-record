package com.videorecord.app.recorder

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Bundle
import android.util.Log
import android.view.Surface
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

class VideoEncoder(
    private val width: Int,
    private val height: Int,
    private val bitrate: Int,
    private val fps: Int,
    private val iFrameInterval: Int,
    private val onEncoded: (ByteBuffer, MediaCodec.BufferInfo) -> Unit,
    private val onFormatChanged: (MediaFormat) -> Unit
) {
    companion object {
        private const val TAG = "VideoEncoder"
        private const val MIME = MediaFormat.MIMETYPE_VIDEO_AVC
        private const val TIMEOUT_US = 10_000L
    }

    private var codec: MediaCodec? = null
    private var inputSurface: Surface? = null
    private val running = AtomicBoolean(false)
    private var drainThread: Thread? = null

    fun createInputSurface(): Surface {
        val format = MediaFormat.createVideoFormat(MIME, width, height).apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
            )
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, iFrameInterval)
            setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
        }
        val mediaCodec = MediaCodec.createEncoderByType(MIME)
        mediaCodec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val surface = mediaCodec.createInputSurface()
        codec = mediaCodec
        inputSurface = surface
        return surface
    }

    fun start() {
        val mediaCodec = codec ?: error("createInputSurface() must be called first")
        running.set(true)
        mediaCodec.start()
        drainThread = Thread({ drainLoop() }, "VideoEncoder-Drain").also { it.start() }
    }

    fun requestKeyFrame() {
        val params = Bundle().apply {
            putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
        }
        try {
            codec?.setParameters(params)
        } catch (t: Throwable) {
            Log.w(TAG, "requestKeyFrame failed", t)
        }
    }

    fun stop() {
        running.set(false)
        try {
            codec?.signalEndOfInputStream()
        } catch (t: Throwable) {
            Log.w(TAG, "signalEndOfInputStream", t)
        }
        drainThread?.join(3_000)
        drainThread = null
        try {
            codec?.stop()
        } catch (_: Throwable) {
        }
        try {
            codec?.release()
        } catch (_: Throwable) {
        }
        codec = null
        try {
            inputSurface?.release()
        } catch (_: Throwable) {
        }
        inputSurface = null
    }

    private fun drainLoop() {
        val bufferInfo = MediaCodec.BufferInfo()
        var idleAfterStop = 0
        while (true) {
            val mediaCodec = codec ?: break
            val outIndex = try {
                mediaCodec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
            } catch (t: Throwable) {
                Log.e(TAG, "dequeueOutputBuffer failed", t)
                break
            }
            when {
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!running.get()) {
                        idleAfterStop++
                        if (idleAfterStop > 50) break
                    }
                }
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    onFormatChanged(mediaCodec.outputFormat)
                }
                outIndex >= 0 -> {
                    idleAfterStop = 0
                    val encoded = mediaCodec.getOutputBuffer(outIndex)
                    if (encoded != null && bufferInfo.size > 0) {
                        encoded.position(bufferInfo.offset)
                        encoded.limit(bufferInfo.offset + bufferInfo.size)
                        onEncoded(encoded, bufferInfo)
                    }
                    mediaCodec.releaseOutputBuffer(outIndex, false)
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        break
                    }
                }
            }
        }
    }
}
