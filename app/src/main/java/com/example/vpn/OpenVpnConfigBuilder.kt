package com.example.vpn

import com.example.model.AppSettings
import com.example.model.DnsMode
import com.example.model.PayloadProfile
import com.example.model.PayloadProtocol
import com.example.model.PayloadServerProtocol
import com.example.model.ResolvedEndpoint
import com.example.model.ServerProfile
import com.example.model.ServerProtocol

data class BuiltOvpnConfig(
    val configText: String,
    val usesLocalHttpProxy: Boolean,
    val dnsPrimary: String,
    val dnsSecondary: String,
    val useOvpn3Core: Boolean
)

object OpenVpnConfigBuilder {

    fun requiresLocalProxy(payload: PayloadProfile): Boolean {
        if (payload.protocol != PayloadProtocol.OVPN_DIRECT) return true
        if (payload.template.isNotBlank()) return true
        return !payload.useDefaultProxy && payload.proxyHost.isNotBlank()
    }

    fun resolveDnsPair(payload: PayloadProfile, settings: AppSettings): Pair<String, String> {
        return when (payload.dnsMode) {
            DnsMode.CLOUDFLARE_DNS -> "1.1.1.1" to "1.0.0.1"
            DnsMode.GOOGLE_DNS -> "8.8.8.8" to "8.8.4.4"
            else -> settings.dnsPrimary.ifBlank { "1.1.1.1" } to settings.dnsSecondary.ifBlank { "8.8.8.8" }
        }
    }

    fun build(
        server: ServerProfile,
        payload: PayloadProfile,
        endpoint: ResolvedEndpoint,
        settings: AppSettings,
        localHttpProxyPort: Int?
    ): BuiltOvpnConfig {
        val usesProxy = localHttpProxyPort != null && requiresLocalProxy(payload)
        val useTcp = usesProxy ||
            server.serverProtocol == ServerProtocol.OVPN_TCP ||
            server.serverProtocol == ServerProtocol.OVPN3 ||
            payload.serverProtocol == PayloadServerProtocol.OPENVPN_TCP

        val protoLine = if (useTcp) "proto tcp-client" else "proto udp"
        val (dns1, dns2) = resolveDnsPair(payload, settings)
        val useOvpn3 = !usesProxy && server.serverProtocol == ServerProtocol.OVPN3

        val customText = if (server.useCustomCert) server.customCert.trim() else ""
        val looksLikeFullOvpn = customText.isNotBlank() &&
            (customText.contains("\nremote ", ignoreCase = true) ||
                customText.startsWith("remote ", ignoreCase = true) ||
                customText.contains("\nclient", ignoreCase = true) ||
                customText.startsWith("client", ignoreCase = true))

        val configText = if (looksLikeFullOvpn) {
            patchExistingOvpnConfig(
                rawOvpn = customText,
                endpoint = endpoint,
                useTcp = useTcp,
                localHttpProxyPort = if (usesProxy) localHttpProxyPort else null,
                dns1 = dns1,
                dns2 = dns2,
                hasCredentials = server.username.isNotBlank() || server.password.isNotBlank()
            )
        } else {
            buildGeneratedOvpnConfig(
                server = server,
                endpoint = endpoint,
                protoLine = protoLine,
                localHttpProxyPort = if (usesProxy) localHttpProxyPort else null,
                dns1 = dns1,
                dns2 = dns2,
                certBlock = customText
            )
        }

        return BuiltOvpnConfig(
            configText = configText,
            usesLocalHttpProxy = usesProxy,
            dnsPrimary = dns1,
            dnsSecondary = dns2,
            useOvpn3Core = useOvpn3
        )
    }

    private fun patchExistingOvpnConfig(
        rawOvpn: String,
        endpoint: ResolvedEndpoint,
        useTcp: Boolean,
        localHttpProxyPort: Int?,
        dns1: String,
        dns2: String,
        hasCredentials: Boolean
    ): String {
        val out = mutableListOf<String>()
        var replacedRemote = false
        var insideBlock = false
        var hasAuthUserPass = false
        var hasRedirectGateway = false

        rawOvpn.replace("\r\n", "\n").replace("\r", "\n").lines().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("<") && !trimmed.startsWith("</")) {
                insideBlock = true
                out += line
                return@forEach
            }
            if (trimmed.startsWith("</")) {
                insideBlock = false
                out += line
                return@forEach
            }
            if (insideBlock) {
                out += line
                return@forEach
            }

            val lower = trimmed.lowercase()
            when {
                lower.startsWith("remote ") -> {
                    if (!replacedRemote) {
                        out += "remote ${endpoint.host} ${endpoint.port}"
                        replacedRemote = true
                    }
                }
                lower.startsWith("proto ") -> {
                    out += if (useTcp) "proto tcp-client" else "proto udp"
                }
                lower.startsWith("http-proxy") -> {
                    // Strip existing http-proxy lines when managing transport dynamically
                }
                lower.startsWith("auth-user-pass") -> {
                    hasAuthUserPass = true
                    out += "auth-user-pass"
                }
                lower.startsWith("redirect-gateway") -> {
                    hasRedirectGateway = true
                    out += line
                }
                else -> out += line
            }
        }

        if (!replacedRemote) {
            out += "remote ${endpoint.host} ${endpoint.port}"
        }
        if (localHttpProxyPort != null) {
            out += "http-proxy 127.0.0.1 $localHttpProxyPort"
            out += "http-proxy-retry"
        }
        if (hasCredentials && !hasAuthUserPass) {
            out += "auth-user-pass"
        }
        if (!hasRedirectGateway) {
            out += "redirect-gateway def1 bypass-dhcp"
        }
        out += "dhcp-option DNS $dns1"
        out += "dhcp-option DNS $dns2"
        return out.joinToString("\n")
    }

    private fun buildGeneratedOvpnConfig(
        server: ServerProfile,
        endpoint: ResolvedEndpoint,
        protoLine: String,
        localHttpProxyPort: Int?,
        dns1: String,
        dns2: String,
        certBlock: String
    ): String {
        val sb = StringBuilder()
        sb.appendLine("client")
        sb.appendLine("dev tun")
        sb.appendLine(protoLine)
        sb.appendLine("remote ${endpoint.host} ${endpoint.port}")
        if (localHttpProxyPort != null) {
            sb.appendLine("http-proxy 127.0.0.1 $localHttpProxyPort")
            sb.appendLine("http-proxy-retry")
        }
        sb.appendLine("resolv-retry infinite")
        sb.appendLine("nobind")
        sb.appendLine("persist-key")
        sb.appendLine("persist-tun")
        sb.appendLine("remote-cert-tls server")
        sb.appendLine("cipher AES-256-GCM")
        sb.appendLine("auth SHA256")
        sb.appendLine("verb 3")
        sb.appendLine("redirect-gateway def1 bypass-dhcp")
        sb.appendLine("dhcp-option DNS $dns1")
        sb.appendLine("dhcp-option DNS $dns2")
        if (server.username.isNotBlank() || server.password.isNotBlank()) {
            sb.appendLine("auth-user-pass")
        }
        if (certBlock.isNotBlank()) {
            if (certBlock.contains("<ca>", ignoreCase = true) ||
                certBlock.contains("<cert>", ignoreCase = true) ||
                certBlock.contains("<tls-auth>", ignoreCase = true) ||
                certBlock.contains("<tls-crypt>", ignoreCase = true)
            ) {
                sb.appendLine(certBlock)
            } else {
                sb.appendLine("<ca>")
                sb.appendLine(certBlock)
                sb.appendLine("</ca>")
            }
        }
        return sb.toString()
    }
}
