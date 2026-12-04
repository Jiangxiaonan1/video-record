package com.videorecord.app.recorder

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjection
import android.util.DisplayMetrics
import android.view.WindowManager
import com.videorecord.app.log.AppLogger
import com.videorecord.app.log.RecordingStats
import java.nio.ByteBuffer
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean

class ScreenRecorder(
    private val context: Context,
    private val mediaProjection: MediaProjection,
    private val config: RecordingConfig,
    private val listener: Listener
) {
    interface Listener {
        fun onStarted(params: ResolvedVideoParams, outputName: String)
        fun onStopped(success: Boolean, message: String?)
        fun onError(message: String)
    }

    private data class PendingSample(
        val isVideo: Boolean,
        val data: ByteArray,
        val info: MediaCodec.BufferInfo
    )

    companion object {
        private const val TAG = "ScreenRecorder"
        private const val MAX_PENDING_SAMPLES = 120
    }

    private val lock = Any()
    private var videoEncoder: VideoEncoder? = null
    private var audioPipeline: AudioPipeline? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var muxer: MediaMuxer? = null
    private var output: OutputTarget? = null
    private var videoTrack = -1
    private var audioTrack = -1
    private var muxerStarted = false
    private val running = AtomicBoolean(false)
    private val stats = RecordingStats()

    /** Surface 编码器给出的往往是绝对时间戳，需减去首帧基准归零。 */
    private var videoPtsBaseUs = -1L
    private var audioPtsBaseUs = -1L
    private var lastVideoPtsUs = -1L
    private var lastAudioPtsUs = -1L

    private val pendingSamples = ArrayDeque<PendingSample>()

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            AppLogger.w(TAG, "MediaProjection revoked by system")
            stopInternal(success = false, message = "屏幕录制授权已撤销")
        }
    }

    fun start() {
        if (!running.compareAndSet(false, true)) {
            AppLogger.w(TAG, "start ignored: already running")
            return
        }
        try {
            AppLogger.i(
                TAG,
                "start quality=${config.qualityId} audio=${config.audioSource.name}"
            )
            mediaProjection.registerCallback(projectionCallback, null)

            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)

            AppLogger.d(
                TAG,
                "display=${metrics.widthPixels}x${metrics.heightPixels} dpi=${metrics.densityDpi}"
            )

            val preferred = config.quality
            val params = EncoderCapability.resolve(
                displayWidth = metrics.widthPixels,
                displayHeight = metrics.heightPixels,
                preferred = preferred
            )
            if (params.downgraded) {
                AppLogger.w(TAG, params.downgradeMessage ?: "quality downgraded to ${params.appliedPreset.id}")
            }
            AppLogger.i(
                TAG,
                "resolved ${params.width}x${params.height}@${params.fps}fps " +
                    "vBitrate=${params.bitrate} aBitrate=${params.audioBitrate} preset=${params.appliedPreset.id}"
            )

            val target = OutputFileHelper.create(context)
            output = target
            muxer = MediaMuxer(target.pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            AppLogger.i(TAG, "output=${target.displayName}")

            videoPtsBaseUs = -1L
            audioPtsBaseUs = -1L
            lastVideoPtsUs = -1L
            lastAudioPtsUs = -1L
            pendingSamples.clear()

            val encoder = VideoEncoder(
                width = params.width,
                height = params.height,
                bitrate = params.bitrate,
                fps = params.fps,
                iFrameInterval = params.iFrameInterval,
                onEncoded = { buffer, info -> writeSample(isVideo = true, buffer, info) },
                onFormatChanged = { format -> onVideoFormat(format) }
            )
            videoEncoder = encoder
            val surface = encoder.createInputSurface()

            virtualDisplay = mediaProjection.createVirtualDisplay(
                "ScreenRecorder",
                params.width,
                params.height,
                metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                surface,
                null,
                null
            )
            AppLogger.d(TAG, "VirtualDisplay created")

            encoder.start()
            AppLogger.d(TAG, "VideoEncoder started")

            if (config.audioSource != AudioSourceMode.NONE) {
                audioPipeline = AudioPipeline(
                    mode = config.audioSource,
                    projection = mediaProjection,
                    bitrate = params.audioBitrate,
                    onEncoded = { buffer, info -> writeSample(isVideo = false, buffer, info) },
                    onFormatChanged = { format -> onAudioFormat(format) }
                ).also { it.start() }
                AppLogger.i(TAG, "AudioPipeline started mode=${config.audioSource.name}")
            } else {
                AppLogger.i(TAG, "audio disabled")
            }

            listener.onStarted(params, target.displayName)
        } catch (t: Throwable) {
            AppLogger.e(TAG, "start failed", t)
            stopInternal(success = false, message = t.message ?: "启动录制失败")
            listener.onError(t.message ?: "启动录制失败")
        }
    }

    fun stop() {
        AppLogger.i(TAG, "stop requested")
        stopInternal(success = true, message = null)
    }

    private fun onVideoFormat(format: MediaFormat) {
        synchronized(lock) {
            val m = muxer ?: return
            if (videoTrack < 0) {
                videoTrack = m.addTrack(format)
                AppLogger.i(TAG, "video track=$videoTrack format=$format")
                maybeStartMuxer()
            }
        }
    }

    private fun onAudioFormat(format: MediaFormat) {
        synchronized(lock) {
            val m = muxer ?: return
            if (audioTrack < 0) {
                audioTrack = m.addTrack(format)
                AppLogger.i(TAG, "audio track=$audioTrack format=$format")
                maybeStartMuxer()
            }
        }
    }

    private fun maybeStartMuxer() {
        val m = muxer ?: return
        if (muxerStarted) return
        val needAudio = config.audioSource != AudioSourceMode.NONE
        val videoReady = videoTrack >= 0
        val audioReady = !needAudio || audioTrack >= 0
        if (videoReady && audioReady) {
            m.start()
            muxerStarted = true
            AppLogger.i(TAG, "MediaMuxer started pending=${pendingSamples.size}")
            flushPendingSamples()
            videoEncoder?.requestKeyFrame()
            AppLogger.d(TAG, "requested keyframe after muxer start")
        }
    }

    private fun writeSample(isVideo: Boolean, buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (info.size <= 0) return
        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) return
        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0 && info.size == 0) return

        val data = ByteArray(info.size)
        val dup = buffer.duplicate()
        dup.position(info.offset)
        dup.limit(info.offset + info.size)
        dup.get(data)

        val outInfo = MediaCodec.BufferInfo().apply {
            set(0, info.size, info.presentationTimeUs, info.flags)
        }

        synchronized(lock) {
            if (!muxerStarted) {
                if (pendingSamples.size >= MAX_PENDING_SAMPLES) {
                    val oldest = pendingSamples.peekFirst()
                    if (oldest != null &&
                        oldest.isVideo &&
                        oldest.info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME == 0
                    ) {
                        pendingSamples.removeFirst()
                        stats.onPendingDropped()
                    } else if (pendingSamples.size >= MAX_PENDING_SAMPLES) {
                        pendingSamples.removeFirst()
                        stats.onPendingDropped()
                    }
                }
                pendingSamples.addLast(PendingSample(isVideo, data, outInfo))
                return
            }
            writeNormalizedSample(isVideo, data, outInfo)
        }
    }

    private fun flushPendingSamples() {
        while (pendingSamples.isNotEmpty()) {
            val sample = pendingSamples.removeFirst()
            writeNormalizedSample(sample.isVideo, sample.data, sample.info)
        }
    }

    private fun writeNormalizedSample(isVideo: Boolean, data: ByteArray, info: MediaCodec.BufferInfo) {
        val track = if (isVideo) videoTrack else audioTrack
        if (track < 0) return

        val rawPts = info.presentationTimeUs
        val baseRef = if (isVideo) videoPtsBaseUs else audioPtsBaseUs
        if (baseRef < 0) {
            if (isVideo) videoPtsBaseUs = rawPts else audioPtsBaseUs = rawPts
            AppLogger.d(TAG, "${if (isVideo) "video" else "audio"} ptsBaseUs=$rawPts")
        }
        val base = if (isVideo) videoPtsBaseUs else audioPtsBaseUs
        var pts = (rawPts - base).coerceAtLeast(0L)

        if (isVideo) {
            if (lastVideoPtsUs >= 0 && pts <= lastVideoPtsUs) {
                pts = lastVideoPtsUs + 1
            }
            lastVideoPtsUs = pts
            stats.onVideoSample(info.size)
        } else {
            if (lastAudioPtsUs >= 0 && pts <= lastAudioPtsUs) {
                pts = lastAudioPtsUs + 1
            }
            lastAudioPtsUs = pts
            stats.onAudioSample(info.size)
        }

        stats.maybePerfLine()?.let { AppLogger.p(TAG, it) }

        val normalized = MediaCodec.BufferInfo().apply {
            set(0, info.size, pts, info.flags)
        }
        try {
            muxer?.writeSampleData(track, ByteBuffer.wrap(data), normalized)
        } catch (t: Throwable) {
            stats.onWriteError()
            AppLogger.e(TAG, "writeSampleData failed isVideo=$isVideo size=${info.size} pts=$pts", t)
        }
    }

    private fun stopInternal(success: Boolean, message: String?) {
        if (!running.getAndSet(false) && videoEncoder == null && muxer == null) {
            return
        }
        AppLogger.i(TAG, "stopping success=$success message=${message ?: "-"}")

        try {
            audioPipeline?.stop()
        } catch (t: Throwable) {
            AppLogger.w(TAG, "audio stop", t)
        }
        audioPipeline = null

        try {
            virtualDisplay?.release()
        } catch (t: Throwable) {
            AppLogger.w(TAG, "virtualDisplay release", t)
        }
        virtualDisplay = null

        try {
            videoEncoder?.stop()
        } catch (t: Throwable) {
            AppLogger.w(TAG, "video stop", t)
        }
        videoEncoder = null

        synchronized(lock) {
            val wasStarted = muxerStarted
            try {
                if (wasStarted) {
                    muxer?.stop()
                }
            } catch (t: Throwable) {
                AppLogger.w(TAG, "muxer stop", t)
            }
            try {
                muxer?.release()
            } catch (t: Throwable) {
                AppLogger.w(TAG, "muxer release", t)
            }
            muxer = null
            muxerStarted = false
            videoTrack = -1
            audioTrack = -1
            pendingSamples.clear()

            val out = output
            output = null
            val savedOk = success && wasStarted
            if (out != null) {
                OutputFileHelper.finalize(context, out, success = savedOk)
                AppLogger.i(TAG, "finalize savedOk=$savedOk file=${out.displayName}")
            }
        }

        try {
            mediaProjection.unregisterCallback(projectionCallback)
        } catch (t: Throwable) {
            AppLogger.w(TAG, "unregister projection callback", t)
        }
        try {
            mediaProjection.stop()
        } catch (t: Throwable) {
            AppLogger.w(TAG, "projection stop", t)
        }

        AppLogger.p(TAG, "session summary: ${stats.summary()}")
        listener.onStopped(success, message)
    }
}
