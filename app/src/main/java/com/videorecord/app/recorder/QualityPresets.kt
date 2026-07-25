package com.videorecord.app.recorder

data class QualityPreset(
    val id: String,
    val label: String,
    val maxLongEdge: Int,
    val fps: Int,
    val videoBitrate: Int,
    val iFrameInterval: Int = 1,
    val audioBitrate: Int = 128_000
)

object QualityPresets {
    val smooth = QualityPreset(
        id = "smooth",
        label = "流畅",
        maxLongEdge = 720,
        fps = 24,
        videoBitrate = 4_000_000,
        audioBitrate = 96_000
    )

    val standard = QualityPreset(
        id = "standard",
        label = "标准",
        maxLongEdge = 1080,
        fps = 30,
        videoBitrate = 8_000_000,
        audioBitrate = 128_000
    )

    val high = QualityPreset(
        id = "high",
        label = "高清",
        maxLongEdge = 1440,
        fps = 30,
        videoBitrate = 16_000_000,
        audioBitrate = 160_000
    )

    val ultra = QualityPreset(
        id = "ultra",
        label = "超清",
        maxLongEdge = 1440,
        fps = 60,
        videoBitrate = 24_000_000,
        audioBitrate = 192_000
    )

    val all: List<QualityPreset> = listOf(smooth, standard, high, ultra)

    fun byId(id: String): QualityPreset =
        all.firstOrNull { it.id == id } ?: standard

    /**
     * Scale display size so the long edge fits [maxLongEdge], keep aspect ratio,
     * and align both sides to multiples of 16 for hardware encoders.
     */
    fun resolveSize(displayWidth: Int, displayHeight: Int, maxLongEdge: Int): Pair<Int, Int> {
        val longEdge = maxOf(displayWidth, displayHeight)
        val shortEdge = minOf(displayWidth, displayHeight)
        val scale = if (longEdge > maxLongEdge) maxLongEdge.toFloat() / longEdge else 1f
        var outLong = align16((longEdge * scale).toInt())
        var outShort = align16((shortEdge * scale).toInt())
        if (outLong <= 0) outLong = 16
        if (outShort <= 0) outShort = 16
        return if (displayWidth >= displayHeight) {
            outLong to outShort
        } else {
            outShort to outLong
        }
    }

    private fun align16(value: Int): Int {
        val aligned = (value / 16) * 16
        return aligned.coerceAtLeast(16)
    }
}
