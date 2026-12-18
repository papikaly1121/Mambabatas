package com.example.vpn

import com.example.model.PayloadProfile
import com.example.model.PayloadProtocol
import com.example.model.ServerProfile

data class ProcessedPayload(
    val segments: List<String>,
    val fullPreview: String,
    val appliedFixes: List<String>
)

object PayloadProcessor {

    private const val DEFAULT_UA =
        "Mozilla/5.0 (Linux; Android 14; TRPShield) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    fun processPayload(
        payload: PayloadProfile,
        server: ServerProfile,
        activeHost: String,
        activePort: Int,
        autoReplaceFixed: Boolean
    ): ProcessedPayload {
        val effectiveHost = activeHost.ifBlank { "localhost" }
        val fixes = mutableListOf<String>()

        val baseTemplate = payload.template.ifBlank {
            when (payload.protocol) {
                PayloadProtocol.HTTP_INJECT_WS, PayloadProtocol.SSL_INJECT_WS ->
                    "GET / HTTP/1.1[crlf]Host: [host][crlf]Upgrade: websocket[crlf]Connection: Upgrade[crlf][crlf]"
                PayloadProtocol.SSL_DIRECT, PayloadProtocol.OVPN_DIRECT ->
                    "CONNECT [host_port] [protocol][crlf]Host: [host][crlf][crlf]"
                else ->
                    "CONNECT [host_port] [protocol][crlf]Host: [host][crlf]Connection: Keep-Alive[crlf][crlf]"
            }
        }

        val rotatedTemplate = Regex("\\[rotate=([^\\]]+)]", RegexOption.IGNORE_CASE)
            .replace(baseTemplate) { match ->
                val choices = match.groupValues[1].split(";", ",").map { it.trim() }.filter { it.isNotEmpty() }
                if (choices.isEmpty()) effectiveHost else choices.first()
            }

        val expanded = rotatedTemplate
            .replace("[host_port]", "$effectiveHost:$activePort", ignoreCase = true)
            .replace("[host]", effectiveHost, ignoreCase = true)
            .replace("[port]", activePort.toString(), ignoreCase = true)
            .replace("[sni]", server.obfs.ifBlank { effectiveHost }, ignoreCase = true)
            .replace("[ssh]", "$effectiveHost:$activePort", ignoreCase = true)
            .replace("[protocol]", "HTTP/1.1", ignoreCase = true)
            .replace("[ua]", DEFAULT_UA, ignoreCase = true)
            .replace("[raw]", "CONNECT $effectiveHost:$activePort HTTP/1.1", ignoreCase = true)
            .replace("[netdata]", "CONNECT $effectiveHost:$activePort HTTP/1.1", ignoreCase = true)
            .replace("[crlf*2]", "\r\n\r\n", ignoreCase = true)
            .replace("[crlf]", "\r\n", ignoreCase = true)
            .replace("[lfcr]", "\r\n", ignoreCase = true)
            .replace("[cr]", "\r", ignoreCase = true)
            .replace("[lf]", "\n", ignoreCase = true)

        val rawSegments = expanded
            .split(Regex("\\[(delay_split|instant_split|splitNoDelay|delay|split)]", RegexOption.IGNORE_CASE))
            .map { it.trimEnd() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf("CONNECT $effectiveHost:$activePort HTTP/1.1\r\nHost: $effectiveHost\r\n\r\n") }

        val shouldFixHeaders = autoReplaceFixed && payload.autoReplace
        val processedSegments = if (shouldFixHeaders) {
            rawSegments.mapIndexed { idx, seg ->
                fixHttpHeaders(
                    segment = seg,
                    targetHost = effectiveHost,
                    targetPort = activePort,
                    isLast = idx == rawSegments.lastIndex,
                    fixes = fixes
                )
            }
        } else {
            rawSegments.mapIndexed { idx, seg ->
                val normalized = seg.replace("\r\n", "\n").replace("\r", "\n").replace("\n", "\r\n")
                if (idx == rawSegments.lastIndex && !normalized.endsWith("\r\n\r\n")) {
                    normalized.trimEnd('\r', '\n') + "\r\n\r\n"
                } else {
                    normalized
                }
            }
        }

        val preview = processedSegments.joinToString("\n--- [SPLIT] ---\n") { seg ->
            seg.replace("\r\n", "\\r\\n\n")
        }

        return ProcessedPayload(
            segments = processedSegments,
            fullPreview = preview.trim(),
            appliedFixes = fixes.distinct()
        )
    }

    private fun fixHttpHeaders(
        segment: String,
        targetHost: String,
        targetPort: Int,
        isLast: Boolean,
        fixes: MutableList<String>
    ): String {
        val rawLines = segment
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .split("\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (segment.contains("\n") && !segment.contains("\r\n")) {
            fixes += "Normalized LF to CRLF line endings"
        }

        val requestLine = rawLines.firstOrNull().orEmpty().let { first ->
            when {
                first.isBlank() -> {
                    fixes += "Generated missing HTTP request line"
                    "CONNECT $targetHost:$targetPort HTTP/1.1"
                }
                !first.contains("HTTP/", ignoreCase = true) -> {
                    fixes += "Appended HTTP/1.1 protocol to request line"
                    "$first HTTP/1.1"
                }
                else -> first
            }
        }

        val headers = linkedMapOf<String, String>()
        var hasUpgradeWebsocket = false

        for (line in rawLines.drop(1)) {
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val keyRaw = line.substring(0, colon).trim()
            val valRaw = line.substring(colon + 1).trim()
            val canonicalKey = canonicalHeaderName(keyRaw)

            if (canonicalKey.equals("Upgrade", ignoreCase = true) &&
                valRaw.equals("websocket", ignoreCase = true)
            ) {
                hasUpgradeWebsocket = true
            }

            if (canonicalKey.equals("Host", ignoreCase = true)) {
                val hostValue = valRaw.ifBlank { targetHost }
                if (valRaw.isBlank()) {
                    fixes += "Auto-replaced empty Host header -> $targetHost"
                }
                headers["Host"] = hostValue
            } else {
                if (headers.containsKey(canonicalKey)) {
                    fixes += "Deduplicated $canonicalKey header"
                }
                headers[canonicalKey] = valRaw
            }
        }

        if (!headers.containsKey("Host")) {
            val ordered = linkedMapOf<String, String>()
            ordered["Host"] = targetHost
            ordered.putAll(headers)
            headers.clear()
            headers.putAll(ordered)
            fixes += "Injected missing Host: $targetHost"
        }

        if (hasUpgradeWebsocket) {
            val currentConn = headers["Connection"]
            if (currentConn == null || !currentConn.contains("Upgrade", ignoreCase = true)) {
                headers["Connection"] = "Upgrade"
                fixes += "Fixed Connection: Upgrade for WebSocket"
            }
        } else if (!headers.containsKey("Connection")) {
            headers["Connection"] = "Keep-Alive"
            fixes += "Normalized Connection: Keep-Alive"
        }

        if (!headers.containsKey("User-Agent") || headers["User-Agent"].isNullOrBlank()) {
            headers["User-Agent"] = DEFAULT_UA
            fixes += "Injected valid User-Agent header"
        }

        val sb = StringBuilder()
        sb.append(requestLine).append("\r\n")
        for ((k, v) in headers) {
            sb.append(k).append(": ").append(v).append("\r\n")
        }
        if (isLast) {
            sb.append("\r\n")
            fixes += "Ensured double CRLF header terminator"
        }
        return sb.toString()
    }

    private fun canonicalHeaderName(name: String): String {
        return name.split("-").joinToString("-") { part ->
            part.lowercase().replaceFirstChar { ch -> ch.uppercase() }
        }
    }
}
