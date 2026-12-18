package com.example.vpn

import com.example.model.LogLevel
import com.example.model.VpnLogEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

object TrpLogStore {
    private const val MAX_LOGS = 500
    private val seq = AtomicLong(1L)
    private val timeFormat = SimpleDateFormat("hh:mm:ss a", Locale.US)

    private val _logs = MutableStateFlow<List<VpnLogEntry>>(
        listOf(
            VpnLogEntry(
                id = 0L,
                timestamp = timeFormat.format(Date()),
                level = LogLevel.INFO,
                message = "TRP Shield OpenVPN engine ready. Select Server & Payload and tap Connect."
            )
        )
    )
    val logs: StateFlow<List<VpnLogEntry>> = _logs.asStateFlow()

    fun log(level: LogLevel, message: String) {
        val entry = VpnLogEntry(
            id = seq.getAndIncrement(),
            timestamp = synchronized(timeFormat) { timeFormat.format(Date()) },
            level = level,
            message = message
        )
        _logs.update { current ->
            (current + entry).takeLast(MAX_LOGS)
        }
    }

    fun info(msg: String) = log(LogLevel.INFO, msg)
    fun payload(msg: String) = log(LogLevel.PAYLOAD, msg)
    fun header(msg: String) = log(LogLevel.HEADER, msg)
    fun tunnel(msg: String) = log(LogLevel.TUNNEL, msg)
    fun success(msg: String) = log(LogLevel.SUCCESS, msg)
    fun warn(msg: String) = log(LogLevel.WARN, msg)
    fun error(msg: String) = log(LogLevel.ERROR, msg)

    fun clear() {
        _logs.value = emptyList()
        info("Log buffer cleared.")
    }

    fun exportText(): String = _logs.value.joinToString("\n") { entry ->
        "[${entry.timestamp}]: ${entry.message}"
    }
}
