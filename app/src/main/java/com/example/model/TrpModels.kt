package com.example.model

enum class ServerProtocol(val label: String) {
    OVPN3("OVPN3"),
    SSH("SSH"),
    UDP("UDP"),
    UDP_PRO("UDP PRO"),
    V2RAY("V2Ray")
}

enum class PayloadProtocol(val label: String) {
    HTTP_DIRECT("HTTP DIRECT"),
    HTTP_DIRECT_PAYLOAD("HTTP > DIRECT PAYLOAD"),
    HTTP_PROXY_PAYLOAD("HTTP PROXY > PAYLOAD"),
    SSL_DIRECT("SSL DIRECT"),
    SSL_DIRECT_PAYLOAD("SSL > DIRECT PAYLOAD"),
    SSL_PROXY_PAYLOAD("SSL PROXY > PAYLOAD"),
    HTTP_INJECT_WS("HTTP INJECT > WS"),
    SSL_INJECT_WS("SSL INJECT > WS"),
    UDP("UDP"),
    UDP_PRO("UDP PRO"),
    V2RAY("V2Ray"),
    SLOW_DNS("Slow DNS")
}

enum class PayloadServerProtocol(val label: String) {
    OPENVPN("OpenVPN"),
    SSH("SSH")
}

enum class DnsMode(val label: String) {
    NORMAL_DNS("Normal DNS"),
    CUSTOM_DNS("Custom DNS"),
    CLOUDFLARE_DNS("Cloudflare DNS (1.1.1.1)"),
    GOOGLE_DNS("Google DNS (8.8.8.8)"),
    SLOW_DNS("Slow DNS")
}

enum class SplitMode(val label: String) {
    INSTANT("Instant"),
    DELAY("Delay"),
    NORMAL("Normal")
}

enum class InjectionMethod(val label: String) {
    NORMAL("Normal"),
    FRONT_INJECT("Front Inject"),
    BACK_INJECT("Back Inject")
}

enum class QueryMode(val label: String) {
    NORMAL("Normal"),
    FRONT_QUERY("Front Query"),
    BACK_QUERY("Back Query")
}

data class CountryFlag(
    val code: String,
    val name: String
) {
    val flagEmoji: String
        get() {
            val c = code.uppercase()
            if (c.length != 2 || !c.all { it in 'A'..'Z' }) return "🌐"
            return String(Character.toChars(0x1F1E6 + (c[0] - 'A'))) +
                String(Character.toChars(0x1F1E6 + (c[1] - 'A')))
        }
}

val SUPPORTED_FLAGS = listOf(
    CountryFlag("SG", "Singapore"),
    CountryFlag("US", "United States"),
    CountryFlag("PH", "Philippines"),
    CountryFlag("JP", "Japan"),
    CountryFlag("GB", "United Kingdom"),
    CountryFlag("DE", "Germany"),
    CountryFlag("CA", "Canada"),
    CountryFlag("NL", "Netherlands"),
    CountryFlag("FR", "France"),
    CountryFlag("KR", "South Korea"),
    CountryFlag("ID", "Indonesia"),
    CountryFlag("IN", "India"),
    CountryFlag("MY", "Malaysia"),
    CountryFlag("AU", "Australia"),
    CountryFlag("BR", "Brazil"),
    CountryFlag("HK", "Hong Kong"),
    CountryFlag("TW", "Taiwan"),
    CountryFlag("VN", "Vietnam"),
    CountryFlag("TH", "Thailand"),
    CountryFlag("CH", "Switzerland")
)

data class ResolvedEndpoint(
    val host: String,
    val port: Int
)

data class ServerProfile(
    val id: String,
    val name: String,
    val subname: String = "",
    val hostExpression: String,
    val countryCode: String = "",
    val countryName: String = "",
    val serverProtocol: ServerProtocol = ServerProtocol.OVPN3,
    val useCustomCert: Boolean = false,
    val customCert: String = "",
    val port1: Int = 1194,
    val port2: Int = 443,
    val obfs: String = "",
    val username: String = "",
    val password: String = ""
) {
    val primaryPort: Int
        get() = when (serverProtocol) {
            ServerProtocol.OVPN3 -> if (port2 > 0) port2 else port1
            ServerProtocol.SSH -> if (port2 > 0) port2 else 22
            ServerProtocol.UDP, ServerProtocol.UDP_PRO -> if (port1 > 0) port1 else port2
            ServerProtocol.V2RAY -> if (port2 > 0) port2 else 443
        }

    fun flagEmoji(): String {
        val c = countryCode.uppercase()
        if (c.length != 2 || !c.all { it in 'A'..'Z' }) return "🌐"
        return String(Character.toChars(0x1F1E6 + (c[0] - 'A'))) +
            String(Character.toChars(0x1F1E6 + (c[1] - 'A')))
    }

    fun resolvedEndpoints(): List<ResolvedEndpoint> {
        val rawTokens = hostExpression
            .split("~")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (rawTokens.isEmpty()) return emptyList()
        val fallbackPort = primaryPort.takeIf { it in 1..65535 } ?: 443
        return rawTokens.map { token ->
            val lastColon = token.lastIndexOf(':')
            if (lastColon > 0 && !token.contains(']')) {
                val parsedPort = token.substring(lastColon + 1).toIntOrNull()
                if (parsedPort != null && parsedPort in 1..65535) {
                    ResolvedEndpoint(token.substring(0, lastColon).trim(), parsedPort)
                } else {
                    ResolvedEndpoint(token, fallbackPort)
                }
            } else {
                ResolvedEndpoint(token, fallbackPort)
            }
        }
    }
}

data class PayloadProfile(
    val id: String,
    val name: String,
    val protocol: PayloadProtocol = PayloadProtocol.HTTP_PROXY_PAYLOAD,
    val serverProtocol: PayloadServerProtocol = PayloadServerProtocol.OPENVPN,
    val dnsMode: DnsMode = DnsMode.NORMAL_DNS,
    val template: String = "",
    val proxyHost: String = "",
    val proxyPort: String = "",
    val autoReplace: Boolean = true,
    val useDefaultProxy: Boolean = true,
    val infoMessage: String = ""
)

enum class LogLevel(val tag: String) {
    INFO("INFO"),
    PAYLOAD("PAYLOAD"),
    HEADER("HEADER"),
    TUNNEL("TUNNEL"),
    WARN("WARN"),
    ERROR("ERROR")
}

data class VpnLogEntry(
    val id: Long,
    val timestamp: String,
    val level: LogLevel,
    val message: String
)

enum class ConnectionPhase {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

data class VpnUiState(
    val phase: ConnectionPhase = ConnectionPhase.DISCONNECTED,
    val activeServerName: String = "",
    val activePayloadName: String = "",
    val activeNodeHost: String = "",
    val activeNodeIndex: Int = 0,
    val totalNodes: Int = 0,
    val statusMessage: String = "Add a Server & Payload to connect",
    val connectedSinceMs: Long = 0L,
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val rxRateBps: Long = 0L,
    val txRateBps: Long = 0L,
    val pingMs: Long = 0L,
    val lastFixedHeaderPreview: String = "",
    val appliedHeaderFixes: List<String> = emptyList(),
    val localTunnelIp: String = "10.8.0.2",
    val exitIp: String = "",
    val exitIpDetail: String = "",
    val isCheckingIp: Boolean = false
)

data class AppSettings(
    val autoReplaceHeaderFixed: Boolean = true,
    val multiIpAutoRotate: Boolean = true,
    val dnsPrimary: String = "1.1.1.1",
    val dnsSecondary: String = "8.8.8.8"
)
