package com.videorecord.app.log

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

enum class LogLevel(val label: String, val priority: Int) {
    DEBUG("D", 1),
    INFO("I", 2),
    PERF("P", 3),
    WARN("W", 4),
    ERROR("E", 5)
}

data class LogEntry(
    val id: Long,
    val timeMs: Long,
    val level: LogLevel,
    val tag: String,
    val message: String,
    val throwableText: String? = null
) {
    fun formatLine(): String {
        val time = TIME_FMT.format(Date(timeMs))
        val base = "$time ${level.label}/$tag: $message"
        return if (throwableText.isNullOrBlank()) base else "$base\n$throwableText"
    }

    companion object {
        private val TIME_FMT = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }
}

/**
 * In-memory ring buffer + file append for runtime diagnostics.
 */
object AppLogger {
    private const val MAX_ENTRIES = 800
    private const val LOG_FILE_NAME = "runtime.log"
    private const val MAX_FILE_BYTES = 2L * 1024L * 1024L

    private val idGen = AtomicLong(0)
    private val lock = Any()
    private val entries = ArrayDeque<LogEntry>(MAX_ENTRIES)
    private val _snapshot = MutableStateFlow<List<LogEntry>>(emptyList())
    val snapshot: StateFlow<List<LogEntry>> = _snapshot.asStateFlow()

    private var logDir: File? = null
    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "AppLogger-IO").apply { isDaemon = true }
    }

    fun init(context: Context) {
        val dir = File(context.filesDir, "logs").also { it.mkdirs() }
        logDir = dir
        i("App", "logger ready dir=${dir.absolutePath}")
    }

    fun d(tag: String, message: String) = log(LogLevel.DEBUG, tag, message)
    fun i(tag: String, message: String) = log(LogLevel.INFO, tag, message)
    fun p(tag: String, message: String) = log(LogLevel.PERF, tag, message)
    fun w(tag: String, message: String, t: Throwable? = null) = log(LogLevel.WARN, tag, message, t)
    fun e(tag: String, message: String, t: Throwable? = null) = log(LogLevel.ERROR, tag, message, t)

    fun clear() {
        synchronized(lock) {
            entries.clear()
            publishLocked()
        }
        io.execute {
            logFile()?.let { file ->
                runCatching { FileOutputStream(file, false).use { } }
            }
        }
        i("App", "logs cleared")
    }

    fun exportText(minLevel: LogLevel = LogLevel.DEBUG): String {
        val list = synchronized(lock) { entries.toList() }
        return buildString {
            appendLine("=== VideoRecord runtime log ===")
            appendLine("exportedAt=${DATE_FMT.format(Date())}")
            appendLine()
            list.filter { it.level.priority >= minLevel.priority }
                .forEach { appendLine(it.formatLine()) }
        }
    }

    fun logFile(): File? = logDir?.let { File(it, LOG_FILE_NAME) }

    private fun log(level: LogLevel, tag: String, message: String, t: Throwable? = null) {
        val throwableText = t?.let { stackTraceOf(it) }
        when (level) {
            LogLevel.DEBUG -> Log.d(tag, message, t)
            LogLevel.INFO -> Log.i(tag, message, t)
            LogLevel.PERF -> Log.i(tag, "[PERF] $message", t)
            LogLevel.WARN -> Log.w(tag, message, t)
            LogLevel.ERROR -> Log.e(tag, message, t)
        }
        val entry = LogEntry(
            id = idGen.incrementAndGet(),
            timeMs = System.currentTimeMillis(),
            level = level,
            tag = tag,
            message = message,
            throwableText = throwableText
        )
        synchronized(lock) {
            if (entries.size >= MAX_ENTRIES) entries.removeFirst()
            entries.addLast(entry)
            publishLocked()
        }
        persist(entry)
    }

    private fun publishLocked() {
        _snapshot.value = entries.toList()
    }

    private fun persist(entry: LogEntry) {
        val file = logFile() ?: return
        io.execute {
            runCatching {
                if (file.exists() && file.length() > MAX_FILE_BYTES) {
                    rotate(file)
                }
                file.appendText(entry.formatLine() + "\n")
            }
        }
    }

    private fun rotate(file: File) {
        val bak = File(file.parentFile, "runtime.prev.log")
        if (bak.exists()) bak.delete()
        file.renameTo(bak)
    }

    private fun stackTraceOf(t: Throwable): String {
        val sw = StringWriter()
        t.printStackTrace(PrintWriter(sw))
        return sw.toString().take(4000)
    }

    private val DATE_FMT = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
}
