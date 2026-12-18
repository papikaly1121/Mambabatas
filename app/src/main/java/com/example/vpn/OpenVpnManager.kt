package com.example.vpn

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import com.example.model.AppSettings
import com.example.model.ConnectionPhase
import com.example.model.LogLevel
import com.example.model.PayloadProfile
import com.example.model.ServerProfile
import com.example.model.VpnUiState
import de.blinkt.openvpn.VpnProfile
import de.blinkt.openvpn.core.ConfigParser
import de.blinkt.openvpn.core.ConnectionStatus
import de.blinkt.openvpn.core.IOpenVPNServiceInternal
import de.blinkt.openvpn.core.LogItem
import de.blinkt.openvpn.core.OpenVPNService
import de.blinkt.openvpn.core.ProfileManager
import de.blinkt.openvpn.core.VPNLaunchHelper
import de.blinkt.openvpn.core.VpnStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.StringReader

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
                txRateBps = 0L,
                exitIp = "",
                exitIpDetail = "",
                isCheckingIp = false
            )
        }
    }
}

class OpenVpnManager(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connectJob: Job? = null

    @Volatile
    private var ovpnServiceInternal: IOpenVPNServiceInternal? = null
    private var isBound = false

    @Volatile
    private var pendingAttemptDeferred: CompletableDeferred<Result<Unit>>? = null

    private val payloadProxy = OpenVpnPayloadProxy(scope) { fd ->
        runCatching { ovpnServiceInternal?.protect(fd) ?: false }.getOrDefault(false)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            ovpnServiceInternal = IOpenVPNServiceInternal.Stub.asInterface(service)
            isBound = true
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            ovpnServiceInternal = null
            isBound = false
        }
    }

    private val stateListener = object : VpnStatus.StateListener {
        override fun updateState(
            state: String?,
            logmessage: String?,
            localizedResId: Int,
            level: ConnectionStatus?,
            intent: Intent?
        ) {
            val detail = logmessage?.takeIf { it.isNotBlank() } ?: state.orEmpty()
            when (level) {
                ConnectionStatus.LEVEL_CONNECTED -> {
                    pendingAttemptDeferred?.complete(Result.success(Unit))
                    val cur = VpnEngineState.uiState.value
                    val now = if (cur.connectedSinceMs > 0L) cur.connectedSinceMs else System.currentTimeMillis()
                    VpnEngineState.update {
                        it.copy(
                            phase = ConnectionPhase.CONNECTED,
                            connectedSinceMs = now,
                            statusMessage = "OpenVPN Connected · ${cur.activeNodeHost}",
                            localTunnelIp = "tun0"
                        )
                    }
                }
                ConnectionStatus.LEVEL_AUTH_FAILED -> {
                    pendingAttemptDeferred?.complete(Result.failure(IllegalStateException("OpenVPN authentication failed")))
                }
                ConnectionStatus.LEVEL_NONETWORK -> {
                    TrpLogStore.warn("OpenVPN waiting for network: $detail")
                }
                ConnectionStatus.LEVEL_NOTCONNECTED -> {
                    val curPhase = VpnEngineState.uiState.value.phase
                    if (curPhase == ConnectionPhase.CONNECTED) {
                        payloadProxy.stop()
                        VpnEngineState.resetToDisconnected("OpenVPN disconnected")
                    } else {
                        pendingAttemptDeferred?.complete(
                            Result.failure(IllegalStateException(detail.ifBlank { "OpenVPN disconnected" }))
                        )
                    }
                }
                ConnectionStatus.LEVEL_START,
                ConnectionStatus.LEVEL_CONNECTING_NO_SERVER_REPLY_YET,
                ConnectionStatus.LEVEL_CONNECTING_SERVER_REPLIED -> {
                    if (detail.isNotBlank()) {
                        VpnEngineState.update {
                            if (it.phase == ConnectionPhase.CONNECTING) {
                                it.copy(statusMessage = "OpenVPN: $detail")
                            } else {
                                it
                            }
                        }
                    }
                }
                else -> {}
            }
        }

        override fun setConnectedVPN(uuid: String?) {}
    }

    private val byteCountListener = VpnStatus.ByteCountListener { inBytes, outBytes, diffIn, diffOut ->
        VpnEngineState.update {
            it.copy(
                rxBytes = inBytes.coerceAtLeast(0L),
                txBytes = outBytes.coerceAtLeast(0L),
                rxRateBps = diffIn.coerceAtLeast(0L),
                txRateBps = diffOut.coerceAtLeast(0L)
            )
        }
    }

    private val logListener = VpnStatus.LogListener { item: LogItem? ->
        if (item == null) return@LogListener
        val text = runCatching { item.getString(appContext) }.getOrNull().orEmpty().trim()
        if (text.isBlank()) return@LogListener
        val mapped = when (item.logLevel) {
            VpnStatus.LogLevel.ERROR -> LogLevel.ERROR
            VpnStatus.LogLevel.WARNING -> LogLevel.WARN
            VpnStatus.LogLevel.INFO -> LogLevel.TUNNEL
            else -> LogLevel.INFO
        }
        TrpLogStore.log(mapped, text)
    }

    init {
        VpnStatus.addStateListener(stateListener)
        VpnStatus.addByteCountListener(byteCountListener)
        VpnStatus.addLogListener(logListener)
        ensureServiceBound()
    }

    private fun ensureServiceBound() {
        if (isBound) return
        runCatching {
            val intent = Intent(appContext, OpenVPNService::class.java).apply {
                action = "de.blinkt.openvpn.START_SERVICE"
            }
            appContext.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
        }
    }

    fun connect(
        server: ServerProfile,
        payload: PayloadProfile,
        settings: AppSettings
    ) {
        connectJob?.cancel()
        ensureServiceBound()

        val nativeDir = File(appContext.applicationInfo.nativeLibraryDir)
        val hasOvpn2 = File(nativeDir, "libovpnexec.so").exists() || File(nativeDir, "libopenvpn.so").exists()
        val hasOvpn3 = File(nativeDir, "libovpn3.so").exists()
        TrpLogStore.info("Native OpenVPN dir ${nativeDir.absolutePath}: ovpn2=$hasOvpn2, ovpn3=$hasOvpn3")
        if (!hasOvpn2 && !hasOvpn3) {
            TrpLogStore.error("OpenVPN native binaries (libovpnexec.so / libovpn3.so) missing.")
            VpnEngineState.update {
                it.copy(
                    phase = ConnectionPhase.ERROR,
                    statusMessage = "OpenVPN native binary missing"
                )
            }
            return
        }

        val endpoints = server.resolvedEndpoints()
        if (endpoints.isEmpty()) {
            TrpLogStore.error("Server IP/Host is empty. Add a valid OpenVPN server first.")
            VpnEngineState.update {
                it.copy(
                    phase = ConnectionPhase.ERROR,
                    statusMessage = "No valid server host configured"
                )
            }
            return
        }

        val candidates = if (settings.multiIpAutoRotate) endpoints else listOf(endpoints.first())
        if (payload.infoMessage.isNotBlank()) {
            TrpLogStore.info("Payload Info: ${payload.infoMessage}")
        }

        connectJob = scope.launch {
            var lastError = "OpenVPN handshake failed"
            var connected = false

            for ((index, endpoint) in candidates.withIndex()) {
                if (!isActive) return@launch

                stopNativeOpenVpnOnly()
                payloadProxy.stop()

                VpnEngineState.update {
                    it.copy(
                        phase = ConnectionPhase.CONNECTING,
                        activeServerName = server.name,
                        activePayloadName = payload.name,
                        activeNodeHost = endpoint.host,
                        activeNodeIndex = index + 1,
                        totalNodes = candidates.size,
                        statusMessage = "Connecting OpenVPN node ${index + 1}/${candidates.size}: ${endpoint.host}",
                        rxBytes = 0L,
                        txBytes = 0L,
                        rxRateBps = 0L,
                        txRateBps = 0L,
                        exitIp = "",
                        exitIpDetail = "",
                        isCheckingIp = false
                    )
                }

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

                val attemptStart = System.currentTimeMillis()
                try {
                    val localProxyPort = if (OpenVpnConfigBuilder.requiresLocalProxy(payload)) {
                        payloadProxy.start(
                            server = server,
                            payload = payload,
                            endpointHost = endpoint.host,
                            endpointPort = endpoint.port,
                            autoReplaceFixed = settings.autoReplaceHeaderFixed
                        )
                    } else {
                        null
                    }

                    TrpLogStore.info("—— TRP Shield Start ——")
                    val abi = android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"
                    val coreLabel = if (server.serverProtocol == com.example.model.ServerProtocol.OVPN3 && localProxyPort == null) {
                        "OpenVPN 3 core android $abi"
                    } else {
                        "OpenVPN core android $abi"
                    }
                    TrpLogStore.info(coreLabel)
                    if (localProxyPort != null) {
                        TrpLogStore.info("Contacting 127.0.0.1:$localProxyPort via HTTP Proxy")
                    }
                    TrpLogStore.info("Selected Server: ${server.name} [${index + 1}]")
                    TrpLogStore.info("Tunnel Type > ${payload.protocol.label}")
                    if (payload.template.isNotBlank()) {
                        TrpLogStore.info("Custom Payload Enabled")
                        if (settings.autoReplaceHeaderFixed && payload.autoReplace && processed.appliedFixes.isNotEmpty()) {
                            TrpLogStore.header("Auto-Replace Header Fixed (${processed.appliedFixes.size} rule(s))")
                        }
                    }
                    if (server.username.isNotBlank() || server.password.isNotBlank()) {
                        TrpLogStore.info("Creds: Username/Password")
                    }

                    val built = OpenVpnConfigBuilder.build(
                        server = server,
                        payload = payload,
                        endpoint = endpoint,
                        settings = settings,
                        localHttpProxyPort = localProxyPort
                    )

                    setOvpn3Preference(built.useOvpn3Core)

                    val parser = ConfigParser()
                    parser.parseConfig(StringReader(built.configText))
                    val profile: VpnProfile = parser.convertProfile().apply {
                        mName = server.name.ifBlank { endpoint.host }
                        mTemporaryProfile = true
                        mOverrideDNS = true
                        mDNS1 = built.dnsPrimary
                        mDNS2 = built.dnsSecondary
                        mUseDefaultRoute = true
                        mUseDefaultRoutev6 = true
                        if (server.username.isNotBlank()) {
                            mUsername = server.username
                        }
                        if (server.password.isNotBlank()) {
                            mPassword = server.password
                        }
                    }

                    ProfileManager.setTemporaryProfile(appContext, profile)
                    val deferred = CompletableDeferred<Result<Unit>>()
                    pendingAttemptDeferred = deferred

                    VPNLaunchHelper.startOpenVpn(profile, appContext)

                    val result = withTimeoutOrNull(22_000L) { deferred.await() }
                    pendingAttemptDeferred = null

                    if (result != null && result.isSuccess) {
                        val ping = (System.currentTimeMillis() - attemptStart).coerceAtLeast(1L)
                        VpnEngineState.update {
                            it.copy(
                                phase = ConnectionPhase.CONNECTED,
                                pingMs = ping,
                                statusMessage = "Protected via OpenVPN (${endpoint.host}:${endpoint.port})",
                                isCheckingIp = true
                            )
                        }
                        TrpLogStore.success("Connected via tun TRP Shield ready to use:)")
                        connected = true
                        verifyTunnelExitIp()
                        break
                    } else {
                        lastError = result?.exceptionOrNull()?.message
                            ?: "${endpoint.host}:${endpoint.port} handshake timeout"
                        TrpLogStore.warn("OpenVPN node ${index + 1} failed: $lastError")
                    }
                } catch (e: Exception) {
                    lastError = "${endpoint.host}: ${e.message ?: e.javaClass.simpleName}"
                    TrpLogStore.warn("OpenVPN node ${index + 1} exception: $lastError")
                }

                stopNativeOpenVpnOnly()
                payloadProxy.stop()
                if (index < candidates.lastIndex) {
                    TrpLogStore.info("Rotating to next OpenVPN server IP code...")
                    delay(400)
                }
            }

            if (!connected) {
                TrpLogStore.error("OpenVPN connection failed: $lastError")
                VpnEngineState.update {
                    it.copy(
                        phase = ConnectionPhase.ERROR,
                        statusMessage = lastError
                    )
                }
            }
        }
    }

    private fun verifyTunnelExitIp() {
        scope.launch {
            delay(500)
            val result = PublicIpChecker.fetchPublicIp(null)
            if (VpnEngineState.uiState.value.phase != ConnectionPhase.CONNECTED) return@launch
            if (result != null) {
                TrpLogStore.tunnel("Verified OpenVPN Exit IP: ${result.ip} (${result.detail})")
                VpnEngineState.update {
                    it.copy(
                        exitIp = result.ip,
                        exitIpDetail = result.detail,
                        isCheckingIp = false
                    )
                }
            } else {
                TrpLogStore.warn("Exit IP lookup timed out; OpenVPN tunnel remains active.")
                VpnEngineState.update {
                    it.copy(
                        exitIp = "",
                        exitIpDetail = "Lookup timed out",
                        isCheckingIp = false
                    )
                }
            }
        }
    }

    fun disconnect() {
        connectJob?.cancel()
        pendingAttemptDeferred?.cancel()
        pendingAttemptDeferred = null
        stopNativeOpenVpnOnly()
        payloadProxy.stop()
        TrpLogStore.info("OpenVPN disconnected by user.")
        VpnEngineState.resetToDisconnected("Disconnected by user")
    }

    private fun stopNativeOpenVpnOnly() {
        runCatching {
            ovpnServiceInternal?.stopVPN(false)
        }
        runCatching {
            appContext.stopService(Intent(appContext, OpenVPNService::class.java))
        }
    }

    private fun setOvpn3Preference(enabled: Boolean) {
        runCatching {
            val prefsName = "${appContext.packageName}_preferences"
            appContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
                .edit()
                .putBoolean("ovpn3", enabled)
                .apply()
        }
    }

    fun release() {
        VpnStatus.removeStateListener(stateListener)
        VpnStatus.removeByteCountListener(byteCountListener)
        VpnStatus.removeLogListener(logListener)
        if (isBound) {
            runCatching { appContext.unbindService(serviceConnection) }
            isBound = false
        }
    }
}
