package com.videorecord.app.ui.log

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.videorecord.app.log.AppLogger
import com.videorecord.app.log.LogEntry
import com.videorecord.app.log.LogLevel
import java.io.File

@Composable
fun LogScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val logs by AppLogger.snapshot.collectAsStateWithLifecycle()
    var minLevel by remember { mutableStateOf(LogLevel.DEBUG) }
    val listState = rememberLazyListState()

    val filtered = remember(logs, minLevel) {
        logs.filter { it.level.priority >= minLevel.priority }.asReversed()
    }

    LaunchedEffect(filtered.firstOrNull()?.id) {
        if (filtered.isNotEmpty()) {
            listState.animateScrollToItem(0)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
    ) {
        TextButton(onClick = onBack) {
            Text("← 返回")
        }
        Text(
            text = "运行日志",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "含录制流程、性能指标（P）与异常。最新在上，约保留 ${logs.size} 条。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LevelChip("全部", LogLevel.DEBUG, minLevel) { minLevel = it }
            LevelChip("信息+", LogLevel.INFO, minLevel) { minLevel = it }
            LevelChip("性能+", LogLevel.PERF, minLevel) { minLevel = it }
            LevelChip("警告+", LogLevel.WARN, minLevel) { minLevel = it }
            LevelChip("仅错误", LogLevel.ERROR, minLevel) { minLevel = it }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    AppLogger.clear()
                    Toast.makeText(context, "已清空", Toast.LENGTH_SHORT).show()
                },
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("清空")
            }
            OutlinedButton(
                onClick = {
                    val text = AppLogger.exportText(minLevel)
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "VideoRecord runtime log")
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(Intent.createChooser(share, "导出日志"))
                },
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("分享文本")
            }
            OutlinedButton(
                onClick = {
                    val file = AppLogger.logFile()
                    if (file == null || !file.exists() || file.length() == 0L) {
                        Toast.makeText(context, "暂无日志文件", Toast.LENGTH_SHORT).show()
                        return@OutlinedButton
                    }
                    shareLogFile(context, file)
                },
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("分享文件")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (filtered.isEmpty()) {
            Text(
                text = "暂无日志。开始一次录制后这里会出现流程与性能数据。",
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filtered, key = { it.id }) { entry ->
                    LogRow(entry)
                }
            }
        }
    }
}

@Composable
private fun LevelChip(
    label: String,
    level: LogLevel,
    selected: LogLevel,
    onSelect: (LogLevel) -> Unit
) {
    FilterChip(
        selected = selected == level,
        onClick = { onSelect(level) },
        label = { Text(label) }
    )
}

@Composable
private fun LogRow(entry: LogEntry) {
    val color = when (entry.level) {
        LogLevel.DEBUG -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
        LogLevel.INFO -> MaterialTheme.colorScheme.onSurface
        LogLevel.PERF -> Color(0xFF1565C0)
        LogLevel.WARN -> Color(0xFFEF6C00)
        LogLevel.ERROR -> MaterialTheme.colorScheme.error
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(10.dp))
            .padding(10.dp)
    ) {
        Text(
            text = entry.formatLine(),
            color = color,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            lineHeight = 15.sp
        )
    }
}

private fun shareLogFile(context: android.content.Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "分享日志文件"))
    } catch (t: Throwable) {
        Toast.makeText(context, "分享失败: ${t.message}", Toast.LENGTH_LONG).show()
        AppLogger.e("LogScreen", "share file failed", t)
    }
}
