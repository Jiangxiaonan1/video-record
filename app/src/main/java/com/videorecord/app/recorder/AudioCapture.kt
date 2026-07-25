package com.videorecord.app.recorder

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi

object AudioCapture {
    private const val TAG = "AudioCapture"
    const val SAMPLE_RATE = 44_100
    const val CHANNEL_COUNT = 1
    const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
    const val AUDIO_ENCODING = AudioFormat.ENCODING_PCM_16BIT

    fun minBufferSize(): Int {
        val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_ENCODING)
        return if (min > 0) min * 2 else SAMPLE_RATE
    }

    fun createMicrophoneRecorder(): AudioRecord {
        val bufferSize = minBufferSize()
        return AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            CHANNEL_CONFIG,
            AUDIO_ENCODING,
            bufferSize
        ).also { ensureInitialized(it, "microphone") }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    fun createInternalRecorder(projection: MediaProjection): AudioRecord {
        val config = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()

        val audioFormat = AudioFormat.Builder()
            .setEncoding(AUDIO_ENCODING)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(CHANNEL_CONFIG)
            .build()

        val bufferSize = minBufferSize()
        return AudioRecord.Builder()
            .setAudioFormat(audioFormat)
            .setBufferSizeInBytes(bufferSize)
            .setAudioPlaybackCaptureConfig(config)
            .build()
            .also { ensureInitialized(it, "internal") }
    }

    private fun ensureInitialized(record: AudioRecord, label: String) {
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw IllegalStateException("AudioRecord ($label) failed to initialize")
        }
        Log.i(TAG, "AudioRecord ready: $label")
    }
}
