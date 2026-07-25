package com.videorecord.app.recorder

object AudioMixer {
    /**
     * Mix two mono PCM16 buffers with weights, clip to Short range.
     * If one side has fewer samples, remaining samples use the longer side only.
     */
    fun mixPcm16(
        mic: ShortArray,
        micFrames: Int,
        internal: ShortArray,
        internalFrames: Int,
        micWeight: Float = 0.7f,
        internalWeight: Float = 1.0f,
        out: ShortArray
    ): Int {
        val frames = maxOf(micFrames, internalFrames).coerceAtMost(out.size)
        for (i in 0 until frames) {
            val m = if (i < micFrames) mic[i] * micWeight else 0f
            val s = if (i < internalFrames) internal[i] * internalWeight else 0f
            val mixed = (m + s).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[i] = mixed.toShort()
        }
        return frames
    }
}
