package com.videorecord.app.ui.record

import android.app.Activity
import android.media.projection.MediaProjectionManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.videorecord.app.log.AppLogger
import com.videorecord.app.recorder.RecordingConfig
import com.videorecord.app.service.RecordingForegroundService
import com.videorecord.app.util.PermissionHelper

@Composable
fun RecordScreen(
    config: RecordingConfig,
    onOpenSettings: () -> Unit,
    onOpenLogs: () -> Unit
) {
    val context = LocalContext.current
    val state by RecordingForegroundService.state.collectAsStateWithLifecycle()
    val lastMessage by RecordingForegroundService.lastMessage.collectAsStateWithLifecycle()

    LaunchedEffect(lastMessage) {
        val msg = lastMessage
        if (!msg.isNullOrBlank()) {
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val denied = result.filterValues { !it }.keys
        if (denied.isNotEmpty()) {
            AppLogger.w("RecordScreen", "permissions denied: $denied")
            Toast.makeText(context, "需要授予权限才能录制", Toast.LENGTH_SHORT).show()
        } else {
            AppLogger.i("RecordScreen", "permissions granted")
        }
    }

    val projectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            AppLogger.i(
                "RecordScreen",
                "projection granted, start quality=${config.qualityId} audio=${config.audioSource.name}"
            )
            RecordingForegroundService.start(
                context = context,
                resultCode = result.resultCode,
                resultData = result.data!!,
                config = config
            )
        } else {
            AppLogger.w("RecordScreen", "projection denied resultCode=${result.resultCode}")
            Toast.makeText(context, "未授权屏幕录制", Toast.LENGTH_SHORT).show()
        }
    }

    val isRecording = state is RecordingForegroundService.RecordingState.Recording

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "录屏助手",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "选择画质与声音来源后开始录制，文件保存到「影片/ScreenRecords」。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f)
        )

        Spacer(modifier = Modifier.height(8.dp))

        StatusCard(state = state, config = config)

        Spacer(modifier = Modifier.weight(1f))

        if (!isRecording) {
            Button(
                onClick = {
                    val missing = PermissionHelper.missingPermissions(context, config.audioSource)
                    if (missing.isNotEmpty()) {
                        permissionLauncher.launch(missing.toTypedArray())
                        return@Button
                    }
                    if (config.audioSource.needsInternal && !PermissionHelper.supportsInternalAudio()) {
                        Toast.makeText(context, "当前系统不支持内录，请改用麦克风或无声", Toast.LENGTH_LONG).show()
                        return@Button
                    }
                    val mpm = context.getSystemService(MediaProjectionManager::class.java)
                    projectionLauncher.launch(mpm.createScreenCaptureIntent())
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error
                )
            ) {
                Text("开始录制", fontWeight = FontWeight.SemiBold)
            }
        } else {
            Button(
                onClick = { RecordingForegroundService.stop(context) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("停止录制", fontWeight = FontWeight.SemiBold)
            }
        }

        OutlinedButton(
            onClick = onOpenSettings,
            enabled = !isRecording,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("画质与声音设置")
        }

        OutlinedButton(
            onClick = onOpenLogs,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("运行日志")
        }
    }
}

@Composable
private fun StatusCard(
    state: RecordingForegroundService.RecordingState,
    config: RecordingConfig
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surface,
                RoundedCornerShape(16.dp)
            )
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = when (state) {
                is RecordingForegroundService.RecordingState.Idle -> "待命"
                is RecordingForegroundService.RecordingState.Recording -> "录制中"
                is RecordingForegroundService.RecordingState.Finished ->
                    if (state.success) "已保存" else "已结束"
                is RecordingForegroundService.RecordingState.Error -> "出错"
            },
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )
        Text("画质：${config.quality.label}（${config.quality.maxLongEdge}p / ${config.quality.fps}fps）")
        Text("声音：${config.audioSource.label}")

        when (state) {
            is RecordingForegroundService.RecordingState.Recording -> {
                val p = state.params
                Text("输出：${state.outputName}")
                Text("实际：${p.width}x${p.height} @ ${p.fps}fps / ${p.bitrate / 1_000_000}Mbps")
            }
            is RecordingForegroundService.RecordingState.Finished -> {
                Text(state.message ?: if (state.success) "录制完成" else "录制未完成")
            }
            is RecordingForegroundService.RecordingState.Error -> {
                Text(state.message, color = MaterialTheme.colorScheme.error)
            }
            else -> Unit
        }
    }
}
