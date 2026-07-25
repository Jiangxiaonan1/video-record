package com.videorecord.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.videorecord.app.recorder.AudioSourceMode
import com.videorecord.app.recorder.QualityPresets
import com.videorecord.app.recorder.RecordingConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "recording_settings")

class SettingsRepository(private val context: Context) {
    private val qualityKey = stringPreferencesKey("quality_id")
    private val audioKey = stringPreferencesKey("audio_source")

    val configFlow: Flow<RecordingConfig> = context.dataStore.data.map { prefs ->
        RecordingConfig(
            qualityId = prefs[qualityKey] ?: QualityPresets.standard.id,
            audioSource = AudioSourceMode.fromId(prefs[audioKey] ?: AudioSourceMode.MICROPHONE.name)
        )
    }

    suspend fun setQualityId(id: String) {
        context.dataStore.edit { it[qualityKey] = id }
    }

    suspend fun setAudioSource(mode: AudioSourceMode) {
        context.dataStore.edit { it[audioKey] = mode.name }
    }
}
