package com.videorecord.app.log

import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight counters for one recording session.
 */
class RecordingStats {
    private val startElapsedMs = android.os.SystemClock.elapsedRealtime()
    private val videoFrames = AtomicLong(0)
    private val audioFrames = AtomicLong(0)
    private val videoBytes = AtomicLong(0)
    private val audioBytes = AtomicLong(0)
    private val droppedPending = AtomicLong(0)
    private val writeErrors = AtomicLong(0)

    private var lastReportElapsedMs = startElapsedMs
    private var lastVideoFrames = 0L
    private var lastVideoBytes = 0L
    private var lastAudioFrames = 0L
    private var lastAudioBytes = 0L

    fun onVideoSample(size: Int) {
        videoFrames.incrementAndGet()
        videoBytes.addAndGet(size.toLong())
    }

    fun onAudioSample(size: Int) {
        audioFrames.incrementAndGet()
        audioBytes.addAndGet(size.toLong())
    }

    fun onPendingDropped() {
        droppedPending.incrementAndGet()
    }

    fun onWriteError() {
        writeErrors.incrementAndGet()
    }

    /** Returns a periodic perf line roughly once per [intervalMs], or null if not due. */
    fun maybePerfLine(intervalMs: Long = 5_000L): String? {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastReportElapsedMs < intervalMs) return null

        val vFrames = videoFrames.get()
        val vBytes = videoBytes.get()
        val aFrames = audioFrames.get()
        val aBytes = audioBytes.get()
        val dtSec = (now - lastReportElapsedMs).coerceAtLeast(1L) / 1000.0

        val fps = (vFrames - lastVideoFrames) / dtSec
        val videoMbps = (vBytes - lastVideoBytes) * 8.0 / dtSec / 1_000_000.0
        val audioKbps = (aBytes - lastAudioBytes) * 8.0 / dtSec / 1_000.0
        val audioFps = (aFrames - lastAudioFrames) / dtSec

        lastReportElapsedMs = now
        lastVideoFrames = vFrames
        lastVideoBytes = vBytes
        lastAudioFrames = aFrames
        lastAudioBytes = aBytes

        return "fps=%.1f videoMbps=%.2f audioKbps=%.1f audioPkt/s=%.1f dropped=%d writeErr=%d".format(
            fps, videoMbps, audioKbps, audioFps, droppedPending.get(), writeErrors.get()
        )
    }

    fun summary(): String {
        val elapsedSec = (android.os.SystemClock.elapsedRealtime() - startElapsedMs)
            .coerceAtLeast(1L) / 1000.0
        val vFrames = videoFrames.get()
        val vBytes = videoBytes.get()
        val aFrames = audioFrames.get()
        val aBytes = audioBytes.get()
        val avgFps = vFrames / elapsedSec
        val avgVideoMbps = vBytes * 8.0 / elapsedSec / 1_000_000.0
        val avgAudioKbps = aBytes * 8.0 / elapsedSec / 1_000.0
        return "duration=%.1fs frames(v/a)=%d/%d avgFps=%.1f avgVideoMbps=%.2f avgAudioKbps=%.1f dropped=%d writeErr=%d".format(
            elapsedSec, vFrames, aFrames, avgFps, avgVideoMbps, avgAudioKbps,
            droppedPending.get(), writeErrors.get()
        )
    }
}
