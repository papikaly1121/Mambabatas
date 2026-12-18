package com.example.vpn

import android.content.Context
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Base64
import com.example.model.PayloadProfile
import com.example.model.PayloadProtocol
import com.example.model.ServerProfile
import com.wgtunnel.hevtunnel.HevTunnelConfig
import com.wgtunnel.hevtunnel.TProxyService
import libXray.DialerController
import libXray.LibXray
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

data class NativeBinaryStatus(
    val nativeDir: String,
    val hasTun2Socks: Boolean,
    val hasOpenVpn: Boolean,
    val hasV2Ray: Boolean,
    val hasDnstt: Boolean,
    val hasHysteria: Boolean
)

class NativeBinaryBridge(private val context: Context) {

    private val processes = mutableListOf<Process>()
    private val tun2SocksStarted = AtomicBoolean(false)
    private var tun2SocksThread: Thread? = null

    fun inspectBinaries(): NativeBinaryStatus {
        val dir = File(context.applicationInfo.nativeLibraryDir)
        return NativeBinaryStatus(
            nativeDir = dir.absolutePath,
            hasTun2Socks = File(dir, "libhev-socks5-tunnel.so").exists(),
            hasOpenVpn = File(dir, "libovpnexec.so").exists() || File(dir, "libopenvpn.so").exists(),
            hasV2Ray = File(dir, "libgojni.so").exists() || File(dir, "libv2ray.so").exists(),
            hasDnstt = File(dir, "libdnstt.so").exists(),
            hasHysteria = File(dir, "libhysteria.so").exists()
        )
    }

    fun startTun2SocksIfPresent(
        tunFd: ParcelFileDescriptor,
        socksHost: String,
        socksPort: Int,
        @Suppress("UNUSED_PARAMETER") dnsServer: String
    ): Boolean {
        val bin = File(context.applicationInfo.nativeLibraryDir, "libhev-socks5-tunnel.so")
        if (!bin.exists()) {
            TrpLogStore.warn("libhev-socks5-tunnel.so not found in ${context.applicationInfo.nativeLibraryDir}")
            return false
        }

        return runCatching {
            val configDir = File(context.cacheDir, "hev_tunnel").apply { mkdirs() }
            val cfg = HevTunnelConfig(
                mtu = 1500,
                ipv4 = "10.8.0.2",
                ipv6 = "",
                address = socksHost,
                port = socksPort,
                username = "",
                password = ""
            )
            val configFile = TProxyService.createHevTunnelConfig(cfg, configDir)
            if (TProxyService.TProxyIsRunning()) {
                TProxyService.TProxyStopService()
            }
            val fdInt = tunFd.fd
            tun2SocksStarted.set(true)
            tun2SocksThread = Thread({
                runCatching {
                    val ok = TProxyService.TProxyStartService(configFile.absolutePath, fdInt)
                    if (!ok && tun2SocksStarted.get()) {
                        TrpLogStore.warn("TProxyService exited with false")
                    }
                }.onFailure { e ->
                    if (tun2SocksStarted.get()) {
                        TrpLogStore.warn("TProxyService thread error: ${e.message}")
                    }
                }
            }, "trp-hev-tun2socks").apply {
                isDaemon = true
                start()
            }
            TrpLogStore.tunnel("Started JNI libhev-socks5-tunnel.so (SOCKS5 $socksHost:$socksPort)")
            true
        }.onFailure { e ->
            tun2SocksStarted.set(false)
            TrpLogStore.warn("Could not start JNI libhev-socks5-tunnel.so: ${e.message}")
        }.getOrDefault(false)
    }

    fun startXrayIfPresent(
        vpnService: VpnService,
        server: ServerProfile,
        endpointHost: String,
        endpointPort: Int,
        payload: PayloadProfile,
        socksPort: Int
    ): Boolean {
        val bin = File(context.applicationInfo.nativeLibraryDir, "libgojni.so")
        if (!bin.exists()) return false

        return runCatching {
            LibXray.registerDialerController(DialerController { fd ->
                vpnService.protect(fd.toInt())
            })

            val datDir = File(context.filesDir, "xray_dat").apply { mkdirs() }.absolutePath
            val configJson = buildXrayConfigJson(
                server = server,
                endpointHost = endpointHost,
                endpointPort = endpointPort,
                payload = payload,
                socksPort = socksPort
            )
            val requestB64 = LibXray.newXrayRunFromJSONRequest(datDir, configJson)
            val rawResponse = LibXray.runXrayFromJSON(requestB64)
            val decoded = decodeXrayResponse(rawResponse)
            val success = decoded?.optBoolean("success", false) == true
            if (success) {
                TrpLogStore.tunnel(
                    "Started JNI libgojni.so (Xray ${decodeXrayData(LibXray.xrayVersion()) ?: "core"}) -> $endpointHost:$endpointPort"
                )
                true
            } else {
                val err = decoded?.optString("error").orEmpty().ifBlank { "Unknown Xray error" }
                TrpLogStore.warn("Xray start rejected: $err")
                false
            }
        }.onFailure { e ->
            TrpLogStore.warn("Could not start Xray JNI (libgojni.so): ${e.message}")
        }.getOrDefault(false)
    }

    private fun buildXrayConfigJson(
        server: ServerProfile,
        endpointHost: String,
        endpointPort: Int,
        payload: PayloadProfile,
        socksPort: Int
    ): String {
        val obfsTrimmed = server.obfs.trim()
        if (obfsTrimmed.startsWith("{")) {
            return obfsTrimmed
        }

        val shareCandidate = when {
            obfsTrimmed.startsWith("vless://") ||
                obfsTrimmed.startsWith("vmess://") ||
                obfsTrimmed.startsWith("trojan://") ||
                obfsTrimmed.startsWith("ss://") -> obfsTrimmed
            server.hostExpression.trim().startsWith("vless://") ||
                server.hostExpression.trim().startsWith("vmess://") ||
                server.hostExpression.trim().startsWith("trojan://") ||
                server.hostExpression.trim().startsWith("ss://") -> server.hostExpression.trim()
            else -> null
        }

        if (shareCandidate != null) {
            val req = Base64.encodeToString(shareCandidate.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            val resp = decodeXrayResponse(LibXray.convertShareLinksToXrayJson(req))
            val converted = resp?.optString("data").orEmpty()
            if (converted.startsWith("{")) {
                return runCatching {
                    val obj = JSONObject(converted)
                    val inbound = JSONObject().apply {
                        put("listen", "127.0.0.1")
                        put("port", socksPort)
                        put("protocol", "socks")
                        put("settings", JSONObject().apply { put("udp", true) })
                    }
                    obj.put("inbounds", JSONArray().put(inbound))
                    obj.toString()
                }.getOrDefault(converted)
            }
        }

        val useTls = payload.protocol == PayloadProtocol.SSL_DIRECT ||
            payload.protocol == PayloadProtocol.SSL_DIRECT_PAYLOAD ||
            payload.protocol == PayloadProtocol.SSL_PROXY_PAYLOAD ||
            payload.protocol == PayloadProtocol.SSL_INJECT_WS
        val useWs = payload.protocol == PayloadProtocol.HTTP_INJECT_WS ||
            payload.protocol == PayloadProtocol.SSL_INJECT_WS

        val uuid = server.username.ifBlank { server.password }.ifBlank { "00000000-0000-0000-0000-000000000000" }
        val sniOrHost = obfsTrimmed.ifBlank { endpointHost }

        val streamSettings = JSONObject().apply {
            put("network", if (useWs) "ws" else "tcp")
            put("security", if (useTls) "tls" else "none")
            if (useTls) {
                put("tlsSettings", JSONObject().apply {
                    put("serverName", sniOrHost)
                    put("allowInsecure", false)
                })
            }
            if (useWs) {
                put("wsSettings", JSONObject().apply {
                    put("path", "/")
                    put("headers", JSONObject().apply {
                        put("Host", sniOrHost)
                    })
                })
            }
        }

        val outbound = JSONObject().apply {
            put("protocol", "vless")
            put("settings", JSONObject().apply {
                put("vnext", JSONArray().put(JSONObject().apply {
                    put("address", endpointHost)
                    put("port", endpointPort)
                    put("users", JSONArray().put(JSONObject().apply {
                        put("id", uuid)
                        put("encryption", "none")
                    }))
                }))
            })
            put("streamSettings", streamSettings)
        }

        val inbound = JSONObject().apply {
            put("listen", "127.0.0.1")
            put("port", socksPort)
            put("protocol", "socks")
            put("settings", JSONObject().apply {
                put("udp", true)
            })
        }

        return JSONObject().apply {
            put("inbounds", JSONArray().put(inbound))
            put("outbounds", JSONArray().put(outbound))
        }.toString()
    }

    private fun decodeXrayResponse(raw: String?): JSONObject? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val trimmed = raw.trim()
            val jsonText = if (trimmed.startsWith("{")) {
                trimmed
            } else {
                String(Base64.decode(trimmed, Base64.DEFAULT), Charsets.UTF_8)
            }
            JSONObject(jsonText)
        }.getOrNull()
    }

    private fun decodeXrayData(raw: String?): String? =
        decodeXrayResponse(raw)?.optString("data")?.takeIf { it.isNotBlank() }

    fun startHysteriaIfPresent(server: ServerProfile, socksPort: Int): Boolean {
        val bin = File(context.applicationInfo.nativeLibraryDir, "libhysteria.so")
        if (!bin.exists() || !bin.canExecute()) return false

        val endpoint = server.resolvedEndpoints().firstOrNull() ?: return false
        val cfgFile = File(context.cacheDir, "hysteria.json").apply {
            writeText(
                """
                {
                  "server": "${endpoint.host}:${endpoint.port}",
                  "auth": "${server.password.ifBlank { server.obfs }}",
                  "tls": { "insecure": true },
                  "socks5": { "listen": "127.0.0.1:$socksPort" }
                }
                """.trimIndent()
            )
        }
        return runCatching {
            val proc = ProcessBuilder(bin.absolutePath, "client", "-c", cfgFile.absolutePath)
                .redirectErrorStream(true)
                .start()
            processes += proc
            TrpLogStore.tunnel("Started native libhysteria.so -> ${endpoint.host}:${endpoint.port}")
            true
        }.onFailure { e ->
            TrpLogStore.warn("Could not start libhysteria.so: ${e.message}")
        }.getOrDefault(false)
    }

    fun getTunnelStats(): Pair<Long, Long>? {
        if (!tun2SocksStarted.get()) return null
        return runCatching {
            val stats = TProxyService.TProxyGetStats() ?: return null
            // [txPackets, txBytes, rxPackets, rxBytes]
            if (stats.size >= 4) stats[3] to stats[1] else null
        }.getOrNull()
    }

    fun stopAll() {
        tun2SocksStarted.set(false)
        runCatching {
            if (TProxyService.TProxyIsRunning()) {
                TProxyService.TProxyStopService()
            }
        }
        tun2SocksThread?.interrupt()
        tun2SocksThread = null

        runCatching {
            if (LibXray.getXrayState()) {
                LibXray.stopXray()
            }
        }

        processes.forEach { proc ->
            runCatching { proc.destroy() }
        }
        processes.clear()
    }
}
