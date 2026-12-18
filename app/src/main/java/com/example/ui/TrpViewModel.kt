package com.example.ui

import android.app.Application
import android.content.Intent
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.TrpRepository
import com.example.model.AppSettings
import com.example.model.ConnectionPhase
import com.example.model.PayloadProfile
import com.example.model.ServerProfile
import com.example.model.VpnLogEntry
import com.example.model.VpnUiState
import com.example.vpn.PayloadProcessor
import com.example.vpn.ProcessedPayload
import com.example.vpn.PublicIpChecker
import com.example.vpn.TrpLogStore
import com.example.vpn.TrpVpnService
import com.example.vpn.VpnEngineState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TrpViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = TrpRepository(application)

    val servers: StateFlow<List<ServerProfile>> = repository.servers
    val payloads: StateFlow<List<PayloadProfile>> = repository.payloads
    val selectedServerId: StateFlow<String> = repository.selectedServerId
    val selectedPayloadId: StateFlow<String> = repository.selectedPayloadId
    val settings: StateFlow<AppSettings> = repository.settings
    val vpnState: StateFlow<VpnUiState> = VpnEngineState.uiState
    val logs: StateFlow<List<VpnLogEntry>> = TrpLogStore.logs

    val selectedServer: StateFlow<ServerProfile?> = combine(servers, selectedServerId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val selectedPayload: StateFlow<PayloadProfile?> = combine(payloads, selectedPayloadId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val previewProcessedPayload: StateFlow<ProcessedPayload?> = combine(
        selectedServer,
        selectedPayload,
        settings
    ) { srv, pay, cfg ->
        if (srv == null || pay == null) null
        else {
            val firstEndpoint = srv.resolvedEndpoints().firstOrNull()
            val host = firstEndpoint?.host ?: srv.hostExpression.ifBlank { "localhost" }
            val port = firstEndpoint?.port ?: srv.primaryPort
            PayloadProcessor.processPayload(
                payload = pay,
                server = srv,
                activeHost = host,
                activePort = port,
                autoReplaceFixed = cfg.autoReplaceHeaderFixed
            )
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun selectServer(id: String) {
        repository.selectServer(id)
        val srv = servers.value.firstOrNull { it.id == id }
        if (srv != null) {
            TrpLogStore.info("Selected Server: ${srv.name} (${srv.hostExpression}:${srv.primaryPort})")
        }
    }

    fun selectPayload(id: String) {
        repository.selectPayload(id)
        val pay = payloads.value.firstOrNull { it.id == id }
        if (pay != null) {
            TrpLogStore.info("Selected Payload: ${pay.name} [${pay.protocol.label}]")
        }
    }

    fun saveServer(profile: ServerProfile) {
        val saved = repository.upsertServer(profile)
        TrpLogStore.info("Saved server '${saved.name}' (${saved.hostExpression} • ${saved.serverProtocol.label})")
    }

    fun deleteServer(id: String) {
        repository.deleteServer(id)
        TrpLogStore.info("Removed server profile.")
    }

    fun savePayload(profile: PayloadProfile) {
        val saved = repository.upsertPayload(profile)
        TrpLogStore.info("Saved payload '${saved.name}' [${saved.protocol.label}]")
    }

    fun deletePayload(id: String) {
        repository.deletePayload(id)
        TrpLogStore.info("Removed payload profile.")
    }

    fun setAutoReplaceHeaderFixed(enabled: Boolean) {
        repository.updateSettings { it.copy(autoReplaceHeaderFixed = enabled) }
        TrpLogStore.header("Auto-Replace Header Fixed ${if (enabled) "ENABLED" else "DISABLED"}")
    }

    fun setMultiIpAutoRotate(enabled: Boolean) {
        repository.updateSettings { it.copy(multiIpAutoRotate = enabled) }
        TrpLogStore.info("Multi-IP Auto Rotate ${if (enabled) "ENABLED" else "DISABLED"}")
    }

    fun updateDns(primary: String, secondary: String) {
        repository.updateSettings {
            it.copy(
                dnsPrimary = primary.ifBlank { "1.1.1.1" },
                dnsSecondary = secondary.ifBlank { "8.8.8.8" }
            )
        }
        TrpLogStore.info("Updated DNS to ${primary.ifBlank { "1.1.1.1" }} / ${secondary.ifBlank { "8.8.8.8" }}")
    }

    fun clearAllConfigs() {
        repository.clearAllConfigs()
        TrpLogStore.info("Cleared all saved servers and payloads.")
    }

    fun clearLogs() = TrpLogStore.clear()
    fun exportLogs(): String = TrpLogStore.exportText()

    fun startVpnConnection() {
        val srv = selectedServer.value
        val pay = selectedPayload.value
        if (srv == null || pay == null) {
            TrpLogStore.error("Add and select both a Server and a Payload before connecting.")
            return
        }
        val cfg = settings.value
        val app = getApplication<Application>()
        val intent = Intent(app, TrpVpnService::class.java).apply {
            action = TrpVpnService.ACTION_START
            putExtra(TrpVpnService.EXTRA_SERVER_ID, srv.id)
            putExtra(TrpVpnService.EXTRA_SERVER_NAME, srv.name)
            putExtra(TrpVpnService.EXTRA_SERVER_SUBNAME, srv.subname)
            putExtra(TrpVpnService.EXTRA_HOST_EXPR, srv.hostExpression)
            putExtra(TrpVpnService.EXTRA_SERVER_PROTOCOL, srv.serverProtocol.name)
            putExtra(TrpVpnService.EXTRA_PORT_1, srv.port1)
            putExtra(TrpVpnService.EXTRA_PORT_2, srv.port2)
            putExtra(TrpVpnService.EXTRA_OBFS, srv.obfs)
            putExtra(TrpVpnService.EXTRA_USERNAME, srv.username)
            putExtra(TrpVpnService.EXTRA_PASSWORD, srv.password)

            putExtra(TrpVpnService.EXTRA_PAYLOAD_ID, pay.id)
            putExtra(TrpVpnService.EXTRA_PAYLOAD_NAME, pay.name)
            putExtra(TrpVpnService.EXTRA_PAYLOAD_PROTOCOL, pay.protocol.name)
            putExtra(TrpVpnService.EXTRA_PAYLOAD_SRV_PROTO, pay.serverProtocol.name)
            putExtra(TrpVpnService.EXTRA_PAYLOAD_DNS_MODE, pay.dnsMode.name)
            putExtra(TrpVpnService.EXTRA_PAYLOAD_TEMPLATE, pay.template)
            putExtra(TrpVpnService.EXTRA_PROXY_HOST, pay.proxyHost)
            putExtra(TrpVpnService.EXTRA_PROXY_PORT, pay.proxyPort)
            putExtra(TrpVpnService.EXTRA_PAYLOAD_AUTO_REPLACE, pay.autoReplace)
            putExtra(TrpVpnService.EXTRA_USE_DEFAULT_PROXY, pay.useDefaultProxy)
            putExtra(TrpVpnService.EXTRA_PAYLOAD_INFO, pay.infoMessage)

            putExtra(TrpVpnService.EXTRA_AUTO_REPLACE, cfg.autoReplaceHeaderFixed)
            putExtra(TrpVpnService.EXTRA_MULTI_IP_ROTATE, cfg.multiIpAutoRotate)
            putExtra(TrpVpnService.EXTRA_DNS_1, cfg.dnsPrimary)
            putExtra(TrpVpnService.EXTRA_DNS_2, cfg.dnsSecondary)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            app.startForegroundService(intent)
        } else {
            app.startService(intent)
        }
    }

    fun stopVpnConnection() {
        val app = getApplication<Application>()
        val intent = Intent(app, TrpVpnService::class.java).apply {
            action = TrpVpnService.ACTION_STOP
        }
        app.startService(intent)
        if (vpnState.value.phase == ConnectionPhase.ERROR) {
            VpnEngineState.resetToDisconnected("Ready")
        }
    }

    fun checkExitIp() {
        val isConnected = vpnState.value.phase == ConnectionPhase.CONNECTED
        val socksPort = if (isConnected) 10808 else null
        VpnEngineState.update { it.copy(isCheckingIp = true) }
        viewModelScope.launch {
            val result = PublicIpChecker.fetchPublicIp(socksPort)
            if (result != null) {
                val scopeLabel = if (isConnected) "Tunnel Exit IP" else "Direct Network IP"
                TrpLogStore.tunnel("$scopeLabel: ${result.ip} (${result.detail})")
                VpnEngineState.update {
                    it.copy(
                        exitIp = result.ip,
                        exitIpDetail = result.detail,
                        isCheckingIp = false
                    )
                }
            } else {
                TrpLogStore.warn("Public IP check failed or timed out.")
                VpnEngineState.update {
                    it.copy(
                        exitIp = "",
                        exitIpDetail = "Unable to reach IP check endpoint",
                        isCheckingIp = false
                    )
                }
            }
        }
    }
}
