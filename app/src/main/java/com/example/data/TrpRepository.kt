package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.AppSettings
import com.example.model.DnsMode
import com.example.model.PayloadProfile
import com.example.model.PayloadProtocol
import com.example.model.PayloadServerProtocol
import com.example.model.ServerProfile
import com.example.model.ServerProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class TrpRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("trp_shield_prefs", Context.MODE_PRIVATE)

    private val _servers = MutableStateFlow<List<ServerProfile>>(emptyList())
    val servers: StateFlow<List<ServerProfile>> = _servers.asStateFlow()

    private val _payloads = MutableStateFlow<List<PayloadProfile>>(emptyList())
    val payloads: StateFlow<List<PayloadProfile>> = _payloads.asStateFlow()

    private val _selectedServerId = MutableStateFlow("")
    val selectedServerId: StateFlow<String> = _selectedServerId.asStateFlow()

    private val _selectedPayloadId = MutableStateFlow("")
    val selectedPayloadId: StateFlow<String> = _selectedPayloadId.asStateFlow()

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    init {
        loadAll()
    }

    private fun loadAll() {
        val loadedServers = loadServers()
        val loadedPayloads = loadPayloads()

        _servers.value = loadedServers
        _payloads.value = loadedPayloads

        val savedServerId = prefs.getString(KEY_SELECTED_SERVER, null)
        _selectedServerId.value = loadedServers.firstOrNull { it.id == savedServerId }?.id
            ?: loadedServers.firstOrNull()?.id.orEmpty()

        val savedPayloadId = prefs.getString(KEY_SELECTED_PAYLOAD, null)
        _selectedPayloadId.value = loadedPayloads.firstOrNull { it.id == savedPayloadId }?.id
            ?: loadedPayloads.firstOrNull()?.id.orEmpty()

        _settings.value = AppSettings(
            autoReplaceHeaderFixed = prefs.getBoolean(KEY_AUTO_REPLACE, true),
            multiIpAutoRotate = prefs.getBoolean(KEY_MULTI_IP_ROTATE, true),
            dnsPrimary = prefs.getString(KEY_DNS_1, "1.1.1.1") ?: "1.1.1.1",
            dnsSecondary = prefs.getString(KEY_DNS_2, "8.8.8.8") ?: "8.8.8.8"
        )
    }

    fun selectServer(id: String) {
        _selectedServerId.value = id
        prefs.edit().putString(KEY_SELECTED_SERVER, id).apply()
    }

    fun selectPayload(id: String) {
        _selectedPayloadId.value = id
        prefs.edit().putString(KEY_SELECTED_PAYLOAD, id).apply()
    }

    fun upsertServer(profile: ServerProfile): ServerProfile {
        val target = if (profile.id.isBlank()) {
            profile.copy(id = "srv_${UUID.randomUUID().toString().take(8)}")
        } else {
            profile
        }
        val updated = _servers.value.toMutableList()
        val idx = updated.indexOfFirst { it.id == target.id }
        if (idx >= 0) updated[idx] = target else updated.add(0, target)
        _servers.value = updated
        saveServers(updated)
        selectServer(target.id)
        return target
    }

    fun deleteServer(id: String) {
        val updated = _servers.value.filterNot { it.id == id }
        _servers.value = updated
        saveServers(updated)
        if (_selectedServerId.value == id) {
            selectServer(updated.firstOrNull()?.id.orEmpty())
        }
    }

    fun upsertPayload(profile: PayloadProfile): PayloadProfile {
        val target = if (profile.id.isBlank()) {
            profile.copy(id = "pay_${UUID.randomUUID().toString().take(8)}")
        } else {
            profile
        }
        val updated = _payloads.value.toMutableList()
        val idx = updated.indexOfFirst { it.id == target.id }
        if (idx >= 0) updated[idx] = target else updated.add(0, target)
        _payloads.value = updated
        savePayloads(updated)
        selectPayload(target.id)
        return target
    }

    fun deletePayload(id: String) {
        val updated = _payloads.value.filterNot { it.id == id }
        _payloads.value = updated
        savePayloads(updated)
        if (_selectedPayloadId.value == id) {
            selectPayload(updated.firstOrNull()?.id.orEmpty())
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit()
            .putBoolean(KEY_AUTO_REPLACE, next.autoReplaceHeaderFixed)
            .putBoolean(KEY_MULTI_IP_ROTATE, next.multiIpAutoRotate)
            .putString(KEY_DNS_1, next.dnsPrimary)
            .putString(KEY_DNS_2, next.dnsSecondary)
            .apply()
    }

    fun clearAllConfigs() {
        _servers.value = emptyList()
        _payloads.value = emptyList()
        _selectedServerId.value = ""
        _selectedPayloadId.value = ""
        prefs.edit()
            .remove(KEY_SERVERS_JSON)
            .remove(KEY_PAYLOADS_JSON)
            .remove(KEY_SELECTED_SERVER)
            .remove(KEY_SELECTED_PAYLOAD)
            .apply()
    }

    private fun loadServers(): List<ServerProfile> {
        val raw = prefs.getString(KEY_SERVERS_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.getJSONObject(i)
                val id = obj.optString("id")
                val hostExpr = obj.optString("hostExpression")
                if (id.isBlank() || hostExpr.isBlank()) return@mapNotNull null
                ServerProfile(
                    id = id,
                    name = obj.optString("name", hostExpr),
                    subname = obj.optString("subname", ""),
                    hostExpression = hostExpr,
                    countryCode = obj.optString("countryCode", ""),
                    countryName = obj.optString("countryName", ""),
                    serverProtocol = runCatching {
                        ServerProtocol.valueOf(obj.optString("serverProtocol"))
                    }.getOrDefault(ServerProtocol.OVPN_TCP),
                    useCustomCert = obj.optBoolean("useCustomCert", false),
                    customCert = obj.optString("customCert", ""),
                    port1 = obj.optInt("port1", 1194),
                    port2 = obj.optInt("port2", 443),
                    obfs = obj.optString("obfs", ""),
                    username = obj.optString("username", ""),
                    password = obj.optString("password", "")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveServers(list: List<ServerProfile>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("subname", s.subname)
                    .put("hostExpression", s.hostExpression)
                    .put("countryCode", s.countryCode)
                    .put("countryName", s.countryName)
                    .put("serverProtocol", s.serverProtocol.name)
                    .put("useCustomCert", s.useCustomCert)
                    .put("customCert", s.customCert)
                    .put("port1", s.port1)
                    .put("port2", s.port2)
                    .put("obfs", s.obfs)
                    .put("username", s.username)
                    .put("password", s.password)
            )
        }
        prefs.edit().putString(KEY_SERVERS_JSON, arr.toString()).apply()
    }

    private fun loadPayloads(): List<PayloadProfile> {
        val raw = prefs.getString(KEY_PAYLOADS_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.getJSONObject(i)
                val id = obj.optString("id")
                if (id.isBlank()) return@mapNotNull null
                PayloadProfile(
                    id = id,
                    name = obj.optString("name", "Custom Payload"),
                    protocol = runCatching {
                        PayloadProtocol.valueOf(obj.optString("protocol"))
                    }.getOrDefault(PayloadProtocol.OVPN_DIRECT),
                    serverProtocol = runCatching {
                        PayloadServerProtocol.valueOf(obj.optString("serverProtocol"))
                    }.getOrDefault(PayloadServerProtocol.OPENVPN_TCP),
                    dnsMode = runCatching {
                        DnsMode.valueOf(obj.optString("dnsMode"))
                    }.getOrDefault(DnsMode.NORMAL_DNS),
                    template = obj.optString("template", ""),
                    proxyHost = obj.optString("proxyHost", ""),
                    proxyPort = obj.optString("proxyPort", ""),
                    autoReplace = obj.optBoolean("autoReplace", true),
                    useDefaultProxy = obj.optBoolean("useDefaultProxy", true),
                    infoMessage = obj.optString("infoMessage", "")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun savePayloads(list: List<PayloadProfile>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("protocol", p.protocol.name)
                    .put("serverProtocol", p.serverProtocol.name)
                    .put("dnsMode", p.dnsMode.name)
                    .put("template", p.template)
                    .put("proxyHost", p.proxyHost)
                    .put("proxyPort", p.proxyPort)
                    .put("autoReplace", p.autoReplace)
                    .put("useDefaultProxy", p.useDefaultProxy)
                    .put("infoMessage", p.infoMessage)
            )
        }
        prefs.edit().putString(KEY_PAYLOADS_JSON, arr.toString()).apply()
    }

    companion object {
        private const val KEY_SERVERS_JSON = "servers_v2_json"
        private const val KEY_PAYLOADS_JSON = "payloads_v2_json"
        private const val KEY_SELECTED_SERVER = "selected_server_id"
        private const val KEY_SELECTED_PAYLOAD = "selected_payload_id"
        private const val KEY_AUTO_REPLACE = "auto_replace_header_fixed"
        private const val KEY_MULTI_IP_ROTATE = "multi_ip_auto_rotate"
        private const val KEY_DNS_1 = "dns_primary"
        private const val KEY_DNS_2 = "dns_secondary"
    }
}
