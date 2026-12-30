package com.blitzmas.app.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogLevel { INFO, SUCCESS, WARNING, ERROR }

data class LogEntry(
    val id: Long,
    val timestamp: String,
    val level: LogLevel,
    val tag: String,
    val message: String
)

class AppLogger(context: Context) {
    private val logFile = File(context.filesDir, "blitz_mas.log")
    private val formatter = SimpleDateFormat("HH:mm:ss", Locale.US)
    private var nextId = 1L

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    @Synchronized
    fun log(level: LogLevel, tag: String, message: String) {
        val time = formatter.format(Date())
        val entry = LogEntry(
            id = nextId++,
            timestamp = time,
            level = level,
            tag = tag,
            message = message
        )
        _logs.value = listOf(entry) + _logs.value.take(299)
        runCatching {
            logFile.appendText("[$time] [${level.name}] [$tag] $message\n")
        }
    }

    fun info(tag: String, message: String) = log(LogLevel.INFO, tag, message)
    fun success(tag: String, message: String) = log(LogLevel.SUCCESS, tag, message)
    fun warn(tag: String, message: String) = log(LogLevel.WARNING, tag, message)
    fun error(tag: String, message: String) = log(LogLevel.ERROR, tag, message)

    @Synchronized
    fun clear() {
        _logs.value = emptyList()
        runCatching {
            if (logFile.exists()) logFile.writeText("")
        }
    }

    fun exportText(): String = _logs.value.asReversed().joinToString("\n") {
        "[${it.timestamp}] [${it.level.name}] [${it.tag}] ${it.message}"
    }
}
