package com.videorecord.app.recorder

enum class AudioSourceMode {
    NONE,
    MICROPHONE,
    INTERNAL,
    MIX;

    val needsMicrophone: Boolean
        get() = this == MICROPHONE || this == MIX

    val needsInternal: Boolean
        get() = this == INTERNAL || this == MIX

    val label: String
        get() = when (this) {
            NONE -> "无声"
            MICROPHONE -> "仅麦克风"
            INTERNAL -> "仅系统内录"
            MIX -> "麦克风 + 内录"
        }

    companion object {
        fun fromId(id: String): AudioSourceMode =
            entries.firstOrNull { it.name == id } ?: NONE
    }
}

data class RecordingConfig(
    val qualityId: String = QualityPresets.standard.id,
    val audioSource: AudioSourceMode = AudioSourceMode.MICROPHONE
) {
    val quality: QualityPreset get() = QualityPresets.byId(qualityId)
}

data class ResolvedVideoParams(
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrate: Int,
    val iFrameInterval: Int,
    val audioBitrate: Int,
    val appliedPreset: QualityPreset,
    val downgraded: Boolean,
    val downgradeMessage: String? = null
)
