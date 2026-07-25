package com.videorecord.app.recorder

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.util.Log

object EncoderCapability {
    private const val TAG = "EncoderCapability"
    private const val MIME = MediaFormat.MIMETYPE_VIDEO_AVC

    fun resolve(displayWidth: Int, displayHeight: Int, preferred: QualityPreset): ResolvedVideoParams {
        val ordered = buildFallbackChain(preferred)
        for ((index, preset) in ordered.withIndex()) {
            val (width, height) = QualityPresets.resolveSize(
                displayWidth,
                displayHeight,
                preset.maxLongEdge
            )
            if (supports(width, height, preset.fps)) {
                val downgraded = index > 0
                return ResolvedVideoParams(
                    width = width,
                    height = height,
                    fps = preset.fps,
                    bitrate = preset.videoBitrate,
                    iFrameInterval = preset.iFrameInterval,
                    audioBitrate = preset.audioBitrate,
                    appliedPreset = preset,
                    downgraded = downgraded,
                    downgradeMessage = if (downgraded) {
                        "设备不支持「${preferred.label}」，已降为「${preset.label}」(${width}x${height}@${preset.fps})"
                    } else null
                )
            }
            Log.w(TAG, "Unsupported preset ${preset.id} at ${width}x${height}@${preset.fps}")
        }

        val fallback = QualityPresets.smooth
        val (width, height) = QualityPresets.resolveSize(
            displayWidth,
            displayHeight,
            fallback.maxLongEdge
        )
        return ResolvedVideoParams(
            width = width,
            height = height,
            fps = fallback.fps,
            bitrate = fallback.videoBitrate,
            iFrameInterval = fallback.iFrameInterval,
            audioBitrate = fallback.audioBitrate,
            appliedPreset = fallback,
            downgraded = true,
            downgradeMessage = "编码器能力有限，已使用「${fallback.label}」"
        )
    }

    private fun buildFallbackChain(preferred: QualityPreset): List<QualityPreset> {
        val all = QualityPresets.all
        val start = all.indexOfFirst { it.id == preferred.id }.coerceAtLeast(0)
        return all.subList(0, start + 1).asReversed()
    }

    private fun supports(width: Int, height: Int, fps: Int): Boolean {
        return try {
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            list.codecInfos
                .filter { it.isEncoder }
                .any { info ->
                    if (!info.supportedTypes.any { it.equals(MIME, ignoreCase = true) }) {
                        return@any false
                    }
                    val caps = info.getCapabilitiesForType(MIME)
                    val videoCaps = caps.videoCapabilities ?: return@any false
                    videoCaps.isSizeSupported(width, height) &&
                        videoCaps.getSupportedFrameRatesFor(width, height).contains(fps.toDouble())
                }
        } catch (t: Throwable) {
            Log.e(TAG, "Capability check failed", t)
            // Be optimistic if probing fails — encoder configure will still catch hard failures.
            true
        }
    }

    fun prefersSurfaceColorFormat(codecInfo: MediaCodecInfo?): Boolean {
        if (codecInfo == null) return true
        return try {
            val caps = codecInfo.getCapabilitiesForType(MIME)
            caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        } catch (_: Throwable) {
            true
        }
    }
}
