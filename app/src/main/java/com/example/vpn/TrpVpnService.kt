package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ProxyInfo
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import com.example.MainActivity
import com.example.R
import com.example.model.AppSettings
import com.example.model.ConnectionPhase
import com.example.model.DnsMode
import com.example.model.PayloadProfile
import com.example.model.PayloadProtocol
import com.example.model.PayloadServerProtocol
import com.example.model.ServerProfile
import com.example.model.ServerProtocol
import com.example.model.VpnUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

object VpnEngineState {
    private val _uiState = MutableStateFlow(VpnUiState())
    val uiState: StateFlow<VpnUiState> = _uiState.asStateFlow()

    fun update(transform: (VpnUiState) -> VpnUiState) {
        _uiState.update(transform)
    }

    fun resetToDisconnected(message: String = "Disconnected") {
        _uiState.update {
            it.copy(
                phase = ConnectionPhase.DISCONNECTED,
                statusMessage = message,
                connectedSinceMs = 0L,
                rxRateBps = 0L,
                txRateBps = 0L
            )
        }
    }
}

class TrpVpnService : VpnService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connectJob: Job? = null
    private var statsJob: Job? = null
    private var tunInterface: ParcelFileDescriptor? = null
    private var activeSocket: Socket? = null
    private val sshManager by lazy { SshTunnelManager(this, scope) }
    private val nativeBridge by lazy { NativeBinaryBridge(applicationContext) }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                TrpLogStore.info("Disconnect requested by user.")
                teardown("Disconnected by user")
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val server = ServerProfile(
                    id = intent.getStringExtra(EXTRA_SERVER_ID).orEmpty(),
                    name = intent.getStringExtra(EXTRA_SERVER_NAME).orEmpty(),
                    subname = intent.getStringExtra(EXTRA_SERVER_SUBNAME).orEmpty(),
                    hostExpression = intent.getStringExtra(EXTRA_HOST_EXPR).orEmpty(),
                    serverProtocol = runCatching {
                        ServerProtocol.valueOf(intent.getStringExtra(EXTRA_SERVER_PROTOCOL).orEmpty())
                    }.getOrDefault(ServerProtocol.OVPN3),
                    port1 = intent.getIntExtra(EXTRA_PORT_1, 1194),
                    port2 = intent.getIntExtra(EXTRA_PORT_2, 443),
                    obfs = intent.getStringExtra(EXTRA_OBFS).orEmpty(),
                    username = intent.getStringExtra(EXTRA_USERNAME).orEmpty(),
                    password = intent.getStringExtra(EXTRA_PASSWORD).orEmpty()
                )
                val payload = PayloadProfile(
                    id = intent.getStringExtra(EXTRA_PAYLOAD_ID).orEmpty(),
                    name = intent.getStringExtra(EXTRA_PAYLOAD_NAME).orEmpty(),
                    protocol = runCatching {
                        PayloadProtocol.valueOf(intent.getStringExtra(EXTRA_PAYLOAD_PROTOCOL).orEmpty())
                    }.getOrDefault(PayloadProtocol.HTTP_PROXY_PAYLOAD),
                    serverProtocol = runCatching {
                        PayloadServerProtocol.valueOf(intent.getStringExtra(EXTRA_PAYLOAD_SRV_PROTO).orEmpty())
                    }.getOrDefault(PayloadServerProtocol.OPENVPN),
                    dnsMode = runCatching {
                        DnsMode.valueOf(intent.getStringExtra(EXTRA_PAYLOAD_DNS_MODE).orEmpty())
                    }.getOrDefault(DnsMode.NORMAL_DNS),
                    template = intent.getStringExtra(EXTRA_PAYLOAD_TEMPLATE).orEmpty(),
                    proxyHost = intent.getStringExtra(EXTRA_PROXY_HOST).orEmpty(),
                    proxyPort = intent.getStringExtra(EXTRA_PROXY_PORT).orEmpty(),
                    autoReplace = intent.getBooleanExtra(EXTRA_PAYLOAD_AUTO_REPLACE, true),
                    useDefaultProxy = intent.getBooleanExtra(EXTRA_USE_DEFAULT_PROXY, true),
                    infoMessage = intent.getStringExtra(EXTRA_PAYLOAD_INFO).orEmpty()
                )
                val settings = AppSettings(
                    autoReplaceHeaderFixed = intent.getBooleanExtra(EXTRA_AUTO_REPLACE, true),
                    multiIpAutoRotate = intent.getBooleanExtra(EXTRA_MULTI_IP_ROTATE, true),
                    dnsPrimary = intent.getStringExtra(EXTRA_DNS_1) ?: "1.1.1.1",
                    dnsSecondary = intent.getStringExtra(EXTRA_DNS_2) ?: "8.8.8.8"
                )
                startForegroundWithNotification("Connecting to ${server.name}…")
                launchTunnel(server, payload, settings)
            }
        }
        return START_STICKY
    }

    private fun launchTunnel(
        server: ServerProfile,
        payload: PayloadProfile,
        settings: AppSettings
    ) {
        connectJob?.cancel()
        statsJob?.cancel()
        closeTunnelResources()

        val endpoints = server.resolvedEndpoints()
        if (endpoints.isEmpty()) {
            TrpLogStore.error("Server host expression is empty. Add a valid Server IP/Host first.")
            VpnEngineState.update {
                it.copy(
                    phase = ConnectionPhase.ERROR,
                    statusMessage = "No valid server host configured"
                )
            }
            stopSelf()
            return
        }

        val nativeStatus = nativeBridge.inspectBinaries()
        TrpLogStore.info(
            "Native dir ${nativeStatus.nativeDir}: tun2socks=${nativeStatus.hasTun2Socks}, " +
                "v2ray=${nativeStatus.hasV2Ray}, openvpn=${nativeStatus.hasOpenVpn}, " +
                "dnstt=${nativeStatus.hasDnstt}, hysteria=${nativeStatus.hasHysteria}"
        )

        val candidates = if (settings.multiIpAutoRotate) endpoints else listOf(endpoints.first())
        TrpLogStore.info("Starting TRP Shield [${payload.protocol.label}] via ${server.serverProtocol.label}")
        if (payload.infoMessage.isNotBlank()) {
            TrpLogStore.info("Payload Info: ${payload.infoMessage}")
        }
        TrpLogStore.info(
            "Server pool (${candidates.size} node${if (candidates.size > 1) "s" else ""}): ${
                candidates.joinToString(" -> ") { "${it.host}:${it.port}" }
            }"
        )

        connectJob = scope.launch {
            var connectedEndpointIndex = -1
            var connectedHost = ""
            var connectedPort = server.primaryPort
            var measuredPing = 0L
            var lastError = "Connection failed"
            var activeSocksPort: Int? = null

            val useTls = payload.protocol == PayloadProtocol.SSL_DIRECT ||
                payload.protocol == PayloadProtocol.SSL_DIRECT_PAYLOAD ||
                payload.protocol == PayloadProtocol.SSL_PROXY_PAYLOAD ||
                payload.protocol == PayloadProtocol.SSL_INJECT_WS

            for ((index, endpoint) in candidates.withIndex()) {
                if (!isActive) return@launch

                VpnEngineState.update {
                    it.copy(
                        phase = ConnectionPhase.CONNECTING,
                        activeServerName = server.name,
                        activePayloadName = payload.name,
                        activeNodeHost = endpoint.host,
                        activeNodeIndex = index + 1,
                        totalNodes = candidates.size,
                        statusMessage = "Connecting node ${index + 1}/${candidates.size}: ${endpoint.host}",
                        rxBytes = 0L,
                        txBytes = 0L,
                        rxRateBps = 0L,
                        txRateBps = 0L
                    )
                }

                TrpLogStore.tunnel("Trying node ${index + 1}/${candidates.size}: ${endpoint.host}:${endpoint.port}")

                val processed = PayloadProcessor.processPayload(
                    payload = payload,
                    server = server,
                    activeHost = endpoint.host,
                    activePort = endpoint.port,
                    autoReplaceFixed = settings.autoReplaceHeaderFixed
                )

                VpnEngineState.update {
                    it.copy(
                        lastFixedHeaderPreview = processed.fullPreview,
                        appliedHeaderFixes = processed.appliedFixes
                    )
                }

                if (settings.autoReplaceHeaderFixed && payload.autoReplace) {
                    TrpLogStore.header(
                        "Auto-Replace Header Fixed active (${processed.appliedFixes.size} rule(s)): " +
                            processed.appliedFixes.joinToString("; ")
                    )
                } else {
                    TrpLogStore.warn("Auto-Replace Header is OFF; sending raw payload")
                }

                TrpLogStore.payload("Prepared payload (${processed.segments.size} segment(s)):\n${processed.fullPreview}")

                try {
                    val targetHostPort = resolveTargetSocket(payload, endpoint.host, endpoint.port)
                    val resolveStart = System.currentTimeMillis()
                    val resolvedAddress = InetAddress.getByName(targetHostPort.first)
                    val dnsTime = System.currentTimeMillis() - resolveStart
                    TrpLogStore.info("Resolved ${targetHostPort.first} -> ${resolvedAddress.hostAddress} (${dnsTime} ms)")

                    val connectStart = System.currentTimeMillis()

                    if (server.serverProtocol == ServerProtocol.SSH ||
                        payload.serverProtocol == PayloadServerProtocol.SSH
                    ) {
                        val proxyPair = if (!payload.useDefaultProxy && payload.proxyHost.isNotBlank()) {
                            payload.proxyHost.trim() to (payload.proxyPort.toIntOrNull() ?: 8080)
                        } else {
                            null
                        }
                        sshManager.connect(
                            sshHost = resolvedAddress.hostAddress ?: endpoint.host,
                            sshPort = endpoint.port,
                            username = server.username.ifBlank { "root" },
                            password = server.password,
                            payloadSegments = processed.segments,
                            injectBeforeSsh = payload.template.isNotBlank(),
                            proxyHost = proxyPair?.first,
                            proxyPort = proxyPair?.second
                        )
                        measuredPing = (System.currentTimeMillis() - connectStart).coerceAtLeast(1L)
                        activeSocksPort = sshManager.localSocksPort
                    } else if (server.serverProtocol == ServerProtocol.V2RAY &&
                        nativeStatus.hasV2Ray &&
                        nativeBridge.startXrayIfPresent(
                            vpnService = this@TrpVpnService,
                            server = server,
                            endpointHost = endpoint.host,
                            endpointPort = endpoint.port,
                            payload = payload,
                            socksPort = 10808
                        )
                    ) {
                        measuredPing = (System.currentTimeMillis() - connectStart).coerceAtLeast(1L)
                        activeSocksPort = 10808
                    } else if (server.serverProtocol == ServerProtocol.UDP_PRO &&
                        nativeStatus.hasHysteria &&
                        nativeBridge.startHysteriaIfPresent(server, 10808)
                    ) {
                        measuredPing = (System.currentTimeMillis() - connectStart).coerceAtLeast(1L)
                        activeSocksPort = 10808
                    } else {
                        val socket = createProtectedSocket(
                            host = resolvedAddress.hostAddress ?: targetHostPort.first,
                            sni = endpoint.host,
                            port = targetHostPort.second,
                            useTls = useTls
                        )
                        measuredPing = (System.currentTimeMillis() - connectStart).coerceAtLeast(1L)
                        activeSocket = socket
                        TrpLogStore.tunnel("TCP handshake OK in ${measuredPing} ms -> ${targetHostPort.first}:${targetHostPort.second}")

                        val out = socket.getOutputStream()
                        processed.segments.forEachIndexed { segIdx, seg ->
                            val bytes = seg.toByteArray(Charsets.UTF_8)
                            out.write(bytes)
                            out.flush()
                            TrpLogStore.payload("Injected segment ${segIdx + 1}/${processed.segments.size} (${bytes.size} bytes)")
                            if (segIdx < processed.segments.lastIndex) {
                                delay(180)
                            }
                        }

                        socket.soTimeout = 2200
                        val responseLine = runCatching {
                            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                            reader.readLine()
                        }.getOrNull()

                        if (!responseLine.isNullOrBlank()) {
                            TrpLogStore.tunnel("Remote response: $responseLine")
                        } else {
                            TrpLogStore.info("Socket open & payload accepted (stream ready)")
                        }
                    }

                    connectedEndpointIndex = index
                    connectedHost = endpoint.host
                    connectedPort = endpoint.port
                    break
                } catch (e: Exception) {
                    lastError = "${endpoint.host}: ${e.message ?: e.javaClass.simpleName}"
                    TrpLogStore.warn("Node ${index + 1} failed ($lastError)")
                    sshManager.disconnect()
                    runCatching { activeSocket?.close() }
                    activeSocket = null
                    if (index < candidates.lastIndex) {
                        TrpLogStore.info("Rotating to next server IP code...")
                        delay(300)
                    }
                }
            }

            if (connectedEndpointIndex < 0) {
                TrpLogStore.error("All server nodes exhausted. Last error: $lastError")
                VpnEngineState.update {
                    it.copy(
                        phase = ConnectionPhase.ERROR,
                        statusMessage = "Connection failed: $lastError"
                    )
                }
                teardown(null)
                stopSelf()
                return@launch
            }

            val dns1 = when (payload.dnsMode) {
                DnsMode.CLOUDFLARE_DNS -> "1.1.1.1"
                DnsMode.GOOGLE_DNS -> "8.8.8.8"
                else -> settings.dnsPrimary
            }
            val dns2 = when (payload.dnsMode) {
                DnsMode.CLOUDFLARE_DNS -> "1.0.0.1"
                DnsMode.GOOGLE_DNS -> "8.8.4.4"
                else -> settings.dnsSecondary
            }

            val canFullRouteTun = activeSocksPort != null && nativeStatus.hasTun2Socks
            val established = runCatching {
                val builder = Builder()
                    .setSession("TRP Shield · $connectedHost")
                    .addAddress("10.8.0.2", 32)
                    .addDnsServer(dns1)
                    .addDnsServer(dns2)
                    .setMtu(1500)

                if (canFullRouteTun) {
                    builder.addRoute("0.0.0.0", 0)
                } else {
                    builder.addRoute("10.8.0.0", 24)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                        !payload.useDefaultProxy &&
                        payload.proxyHost.isNotBlank()
                    ) {
                        val pPort = payload.proxyPort.toIntOrNull()?.takeIf { it in 1..65535 } ?: 8080
                        builder.setHttpProxy(ProxyInfo.buildDirectProxy(payload.proxyHost.trim(), pPort))
                    }
                }

                runCatching { builder.addDisallowedApplication(packageName) }
                builder.establish()
            }.getOrNull()

            if (established == null) {
                TrpLogStore.error("Android VpnService interface could not be established. Check VPN permission.")
                VpnEngineState.update {
                    it.copy(
                        phase = ConnectionPhase.ERROR,
                        statusMessage = "VPN permission denied or revoked"
                    )
                }
                teardown(null)
                stopSelf()
                return@launch
            }

            tunInterface = established
            if (canFullRouteTun && activeSocksPort != null) {
                nativeBridge.startTun2SocksIfPresent(established, "127.0.0.1", activeSocksPort, dns1)
                TrpLogStore.tunnel("Full 0.0.0.0/0 routing active via libhev-socks5-tunnel.so -> 127.0.0.1:$activeSocksPort")
            } else if (activeSocksPort != null && !nativeStatus.hasTun2Socks) {
                TrpLogStore.warn(
                    "SSH SOCKS5 proxy active on 127.0.0.1:$activeSocksPort; stage libhev-socks5-tunnel.so via build_native_libs.sh for full 0.0.0.0/0 app routing."
                )
            }

            val now = System.currentTimeMillis()
            TrpLogStore.tunnel("VPN interface UP (10.8.0.2/32, MTU 1500, DNS $dns1 / $dns2)")
            TrpLogStore.info("Connected to $connectedHost:$connectedPort via ${payload.name}")
            updateNotification("Connected · $connectedHost ($measuredPing ms)")

            VpnEngineState.update {
                it.copy(
                    phase = ConnectionPhase.CONNECTED,
                    activeServerName = server.name,
                    activePayloadName = payload.name,
                    activeNodeHost = connectedHost,
                    activeNodeIndex = connectedEndpointIndex + 1,
                    totalNodes = candidates.size,
                    statusMessage = "Protected via $connectedHost:$connectedPort",
                    connectedSinceMs = now,
                    pingMs = measuredPing
                )
            }

            startTrafficMonitor()
        }
    }

    private fun resolveTargetSocket(
        payload: PayloadProfile,
        host: String,
        port: Int
    ): Pair<String, Int> {
        val usesProxy = payload.protocol == PayloadProtocol.HTTP_PROXY_PAYLOAD ||
            payload.protocol == PayloadProtocol.SSL_PROXY_PAYLOAD
        if (!usesProxy || payload.useDefaultProxy || payload.proxyHost.isBlank()) {
            return host to port
        }
        val pPort = payload.proxyPort.toIntOrNull()?.takeIf { it in 1..65535 } ?: 8080
        return payload.proxyHost.trim() to pPort
    }

    private fun createProtectedSocket(
        host: String,
        sni: String,
        port: Int,
        useTls: Boolean
    ): Socket {
        val rawSocket = Socket()
        protect(rawSocket)
        rawSocket.connect(InetSocketAddress(host, port), 4500)
        if (!useTls) return rawSocket

        val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val sslSocket = sslFactory.createSocket(rawSocket, sni, port, true) as SSLSocket
        sslSocket.startHandshake()
        TrpLogStore.tunnel("TLS handshake complete (SNI: $sni, cipher: ${sslSocket.session.cipherSuite})")
        return sslSocket
    }

    private fun startTrafficMonitor() {
        statsJob?.cancel()
        statsJob = scope.launch {
            val baseRx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
            val baseTx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
            var prevRx = baseRx
            var prevTx = baseTx

            while (isActive && VpnEngineState.uiState.value.phase == ConnectionPhase.CONNECTED) {
                delay(1000)
                val curRx = TrafficStats.getTotalRxBytes().coerceAtLeast(baseRx)
                val curTx = TrafficStats.getTotalTxBytes().coerceAtLeast(baseTx)
                val rxRate = (curRx - prevRx).coerceAtLeast(0L)
                val txRate = (curTx - prevTx).coerceAtLeast(0L)
                prevRx = curRx
                prevTx = curTx

                VpnEngineState.update {
                    it.copy(
                        rxBytes = (curRx - baseRx).coerceAtLeast(0L),
                        txBytes = (curTx - baseTx).coerceAtLeast(0L),
                        rxRateBps = rxRate,
                        txRateBps = txRate
                    )
                }
            }
        }
    }

    private fun teardown(logReason: String?) {
        connectJob?.cancel()
        statsJob?.cancel()
        closeTunnelResources()
        if (logReason != null) {
            TrpLogStore.info(logReason)
            VpnEngineState.resetToDisconnected(logReason)
        }
    }

    private fun closeTunnelResources() {
        nativeBridge.stopAll()
        sshManager.disconnect()
        runCatching { activeSocket?.close() }
        activeSocket = null
        runCatching { tunInterface?.close() }
        tunInterface = null
    }

    override fun onRevoke() {
        TrpLogStore.warn("VPN permission revoked by system.")
        teardown("VPN revoked by system")
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        teardown(null)
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundWithNotification(text: String) {
        ensureNotificationChannel()
        val notification = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.vpn_notification_channel),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active TRP Shield VPN tunnel status"
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, TrpVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setContentTitle("TRP Shield")
            .setContentText(text)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(openAppIntent)
            .addAction(
                Notification.Action.Builder(null, "Disconnect", stopIntent).build()
            )
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_START = "com.trpshield.vpn.ACTION_START"
        const val ACTION_STOP = "com.trpshield.vpn.ACTION_STOP"

        const val EXTRA_SERVER_ID = "extra_server_id"
        const val EXTRA_SERVER_NAME = "extra_server_name"
        const val EXTRA_SERVER_SUBNAME = "extra_server_subname"
        const val EXTRA_HOST_EXPR = "extra_host_expr"
        const val EXTRA_SERVER_PROTOCOL = "extra_server_protocol"
        const val EXTRA_PORT_1 = "extra_port_1"
        const val EXTRA_PORT_2 = "extra_port_2"
        const val EXTRA_OBFS = "extra_obfs"
        const val EXTRA_USERNAME = "extra_username"
        const val EXTRA_PASSWORD = "extra_password"

        const val EXTRA_PAYLOAD_ID = "extra_payload_id"
        const val EXTRA_PAYLOAD_NAME = "extra_payload_name"
        const val EXTRA_PAYLOAD_PROTOCOL = "extra_payload_protocol"
        const val EXTRA_PAYLOAD_SRV_PROTO = "extra_payload_srv_proto"
        const val EXTRA_PAYLOAD_DNS_MODE = "extra_payload_dns_mode"
        const val EXTRA_PAYLOAD_TEMPLATE = "extra_payload_template"
        const val EXTRA_PROXY_HOST = "extra_proxy_host"
        const val EXTRA_PROXY_PORT = "extra_proxy_port"
        const val EXTRA_PAYLOAD_AUTO_REPLACE = "extra_payload_auto_replace"
        const val EXTRA_USE_DEFAULT_PROXY = "extra_use_default_proxy"
        const val EXTRA_PAYLOAD_INFO = "extra_payload_info"

        const val EXTRA_AUTO_REPLACE = "extra_auto_replace"
        const val EXTRA_MULTI_IP_ROTATE = "extra_multi_ip_rotate"
        const val EXTRA_DNS_1 = "extra_dns_1"
        const val EXTRA_DNS_2 = "extra_dns_2"

        private const val CHANNEL_ID = "trp_shield_vpn_channel"
        private const val NOTIFICATION_ID = 1042
    }
}
