package com.videorecord.app.ui.settings

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.videorecord.app.recorder.AudioSourceMode
import com.videorecord.app.recorder.QualityPresets
import com.videorecord.app.recorder.RecordingConfig
import com.videorecord.app.util.PermissionHelper

@Composable
fun SettingsScreen(
    config: RecordingConfig,
    onQualitySelected: (String) -> Unit,
    onAudioSelected: (AudioSourceMode) -> Unit,
    onBack: () -> Unit
) {
    val internalSupported = PermissionHelper.supportsInternalAudio()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
    ) {
        TextButton(onClick = onBack) {
            Text("← 返回")
        }
        Text(
            text = "录制设置",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "画质对应分辨率 / 帧率 / 码率预设；不支持时会自动降档。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp)
        )

        SectionTitle("画质档位")
        QualityPresets.all.forEach { preset ->
            OptionRow(
                selected = config.qualityId == preset.id,
                title = preset.label,
                subtitle = "${preset.maxLongEdge}p · ${preset.fps}fps · ${preset.videoBitrate / 1_000_000}Mbps",
                onClick = { onQualitySelected(preset.id) }
            )
        }

        Spacer(modifier = Modifier.height(20.dp))
        SectionTitle("声音来源")

        AudioSourceMode.entries.forEach { mode ->
            val disabled = mode.needsInternal && !internalSupported
            OptionRow(
                selected = config.audioSource == mode,
                title = mode.label,
                subtitle = when {
                    disabled -> "需要 Android 10+（当前 API ${Build.VERSION.SDK_INT}）"
                    mode == AudioSourceMode.INTERNAL || mode == AudioSourceMode.MIX ->
                        "使用 AudioPlaybackCapture；部分 App 可禁止被录"
                    mode == AudioSourceMode.MICROPHONE -> "需要麦克风权限"
                    else -> "不写入音频轨"
                },
                enabled = !disabled,
                onClick = { if (!disabled) onAudioSelected(mode) }
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

@Composable
private fun OptionRow(
    selected: Boolean,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(
                MaterialTheme.colorScheme.surface,
                RoundedCornerShape(12.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        RadioButton(selected = selected, onClick = onClick, enabled = enabled)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontWeight = FontWeight.Medium,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                }
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 0.65f else 0.35f)
            )
        }
    }
}
