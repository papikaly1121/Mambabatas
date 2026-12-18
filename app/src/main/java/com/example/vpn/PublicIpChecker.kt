package com.example.vpn

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL

data class ExitIpResult(
    val ip: String,
    val detail: String
)

object PublicIpChecker {

    suspend fun fetchPublicIp(socksPort: Int? = null, viaVpn: Boolean = false): ExitIpResult? = withContext(Dispatchers.IO) {
        val proxy = socksPort?.let { port ->
            Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))
        } ?: Proxy.NO_PROXY

        // 1. Primary rich geo-IP lookup (ip-api.com over HTTP; clean & lightweight)
        val geoResult = runCatching {
            val conn = (URL("http://ip-api.com/json/?fields=status,country,countryCode,isp,query")
                .openConnection(proxy) as HttpURLConnection).apply {
                connectTimeout = 7000
                readTimeout = 7000
                requestMethod = "GET"
            }
            conn.useAndReadText()?.let { body ->
                val json = JSONObject(body)
                if (json.optString("status") == "success") {
                    val ip = json.optString("query")
                    val cc = json.optString("countryCode")
                    val country = json.optString("country")
                    val isp = json.optString("isp")
                    if (ip.isNotBlank()) {
                        val parts = listOfNotNull(
                            country.takeIf { it.isNotBlank() }?.let { if (cc.isNotBlank()) "$it ($cc)" else it },
                            isp.takeIf { it.isNotBlank() }
                        )
                        ExitIpResult(ip = ip, detail = parts.joinToString(" · "))
                    } else null
                } else null
            }
        }.getOrNull()

        if (geoResult != null) return@withContext geoResult

        // 2. Fallback HTTPS IP lookup via api.ipify.org
        runCatching {
            val conn = (URL("https://api.ipify.org?format=json")
                .openConnection(proxy) as HttpURLConnection).apply {
                connectTimeout = 7000
                readTimeout = 7000
                requestMethod = "GET"
            }
            conn.useAndReadText()?.let { body ->
                val ip = JSONObject(body).optString("ip")
                if (ip.isNotBlank()) {
                    ExitIpResult(
                        ip = ip,
                        detail = if (socksPort != null || viaVpn) "Verified via OpenVPN" else "Direct Network"
                    )
                } else null
            }
        }.getOrNull()
    }

    private fun HttpURLConnection.useAndReadText(): String? {
        return try {
            if (responseCode in 200..299) {
                inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
        } finally {
            disconnect()
        }
    }
}
