package com.example

import com.example.model.AppSettings
import com.example.model.DnsMode
import com.example.model.InjectionMethod
import com.example.model.PayloadProfile
import com.example.model.PayloadProtocol
import com.example.model.PayloadServerProtocol
import com.example.model.QueryMode
import com.example.model.ServerProfile
import com.example.model.ServerProtocol
import com.example.model.SplitMode
import com.example.ui.screens.buildGeneratedPayload
import com.example.vpn.OpenVpnConfigBuilder
import com.example.vpn.PayloadProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrpLogicTest {

    @Test
    fun `multi ip server expression parses server1~server2 correctly`() {
        val server = ServerProfile(
            id = "s1",
            name = "Dual Node",
            hostExpression = "server1~server2:8080~10.0.0.5",
            serverProtocol = ServerProtocol.OVPN_TCP,
            port1 = 1194,
            port2 = 443
        )

        val endpoints = server.resolvedEndpoints()
        assertEquals(3, endpoints.size)
        assertEquals("server1", endpoints[0].host)
        assertEquals(443, endpoints[0].port)
        assertEquals("server2", endpoints[1].host)
        assertEquals(8080, endpoints[1].port)
        assertEquals("10.0.0.5", endpoints[2].host)
        assertEquals(443, endpoints[2].port)
    }

    @Test
    fun `payload generator builds expected headers and split tags`() {
        val generated = buildGeneratedPayload(
            urlHost = "cdn.example.com",
            splitMode = SplitMode.DELAY,
            requestMethod = "GET",
            injectionMethod = InjectionMethod.FRONT_INJECT,
            queryMode = QueryMode.FRONT_QUERY,
            onlineHost = true,
            forwardHost = false,
            reverseProxy = false,
            keepAlive = true,
            proxyAuth = false,
            dualConnect = false
        )

        assertTrue(generated.contains("[delay_split]"))
        assertTrue(generated.contains("cdn.example.com@[host_port]"))
        assertTrue(generated.contains("X-Online-Host: cdn.example.com[crlf]"))
        assertTrue(generated.contains("Connection: Keep-Alive[crlf]"))
    }

    @Test
    fun `auto replace header fixed normalizes crlf and repairs missing host`() {
        val server = ServerProfile(
            id = "s2",
            name = "Edge Node",
            hostExpression = "edge1.example.com~edge2.example.com",
            serverProtocol = ServerProtocol.OVPN_TCP,
            port1 = 1194,
            port2 = 443
        )
        val payload = PayloadProfile(
            id = "p1",
            name = "WS Inject",
            protocol = PayloadProtocol.HTTP_INJECT_WS,
            template = "GET / HTTP/1.1\nUpgrade: websocket",
            autoReplace = true
        )

        val processed = PayloadProcessor.processPayload(
            payload = payload,
            server = server,
            activeHost = "edge1.example.com",
            activePort = 443,
            autoReplaceFixed = true
        )

        val raw = processed.segments.first()
        assertTrue(raw.contains("Host: edge1.example.com\r\n"))
        assertTrue(raw.contains("Connection: Upgrade\r\n"))
        assertTrue(raw.endsWith("\r\n\r\n"))
        assertTrue(processed.appliedFixes.isNotEmpty())
    }

    @Test
    fun `payload processor handles rotate sni and instant split tags`() {
        val server = ServerProfile(
            id = "s3",
            name = "WS TLS",
            hostExpression = "vpn.example.com",
            serverProtocol = ServerProtocol.OVPN3,
            port2 = 443,
            obfs = "cdn.example.net"
        )
        val payload = PayloadProfile(
            id = "p2",
            name = "CDN Split",
            protocol = PayloadProtocol.SSL_INJECT_WS,
            template = "GET / HTTP/1.1[crlf]Host: [rotate=bug1.net;bug2.net][crlf]X-SNI: [sni][instant_split]CONNECT [ssh] HTTP/1.1[crlf][crlf]",
            autoReplace = true
        )

        val processed = PayloadProcessor.processPayload(
            payload = payload,
            server = server,
            activeHost = "vpn.example.com",
            activePort = 443,
            autoReplaceFixed = true
        )

        assertEquals(2, processed.segments.size)
        assertTrue(processed.segments[0].contains("Host: bug1.net\r\n"))
        assertTrue(processed.segments[0].contains("X-Sni: cdn.example.net"))
        assertTrue(processed.segments[1].startsWith("CONNECT vpn.example.com:443 HTTP/1.1"))
    }

    @Test
    fun `openvpn config builder generates direct udp config and tcp proxy config cleanly`() {
        val udpServer = ServerProfile(
            id = "s4",
            name = "UDP Direct",
            hostExpression = "ovpn.example.com",
            serverProtocol = ServerProtocol.OVPN_UDP,
            port1 = 1194,
            port2 = 443,
            useCustomCert = true,
            customCert = "-----BEGIN CERTIFICATE-----\nTESTCERT\n-----END CERTIFICATE-----",
            username = "alice",
            password = "secret"
        )
        val directPayload = PayloadProfile(
            id = "p3",
            name = "Direct",
            protocol = PayloadProtocol.OVPN_DIRECT,
            serverProtocol = PayloadServerProtocol.OPENVPN_UDP,
            dnsMode = DnsMode.CLOUDFLARE_DNS
        )
        val endpoint = udpServer.resolvedEndpoints().first()
        val directBuilt = OpenVpnConfigBuilder.build(
            server = udpServer,
            payload = directPayload,
            endpoint = endpoint,
            settings = AppSettings(),
            localHttpProxyPort = null
        )

        assertFalse(directBuilt.usesLocalHttpProxy)
        assertTrue(directBuilt.configText.contains("proto udp"))
        assertTrue(directBuilt.configText.contains("remote ovpn.example.com 1194"))
        assertTrue(directBuilt.configText.contains("dhcp-option DNS 1.1.1.1"))
        assertTrue(directBuilt.configText.contains("<ca>"))
        assertTrue(directBuilt.configText.contains("auth-user-pass"))

        val proxyPayload = PayloadProfile(
            id = "p4",
            name = "HTTP Inject",
            protocol = PayloadProtocol.HTTP_PROXY_PAYLOAD,
            serverProtocol = PayloadServerProtocol.OPENVPN_TCP,
            template = "CONNECT [host_port] [protocol][crlf]Host: bug.example.net[crlf][crlf]"
        )
        val proxyBuilt = OpenVpnConfigBuilder.build(
            server = udpServer.copy(serverProtocol = ServerProtocol.OVPN_TCP),
            payload = proxyPayload,
            endpoint = udpServer.copy(serverProtocol = ServerProtocol.OVPN_TCP).resolvedEndpoints().first(),
            settings = AppSettings(),
            localHttpProxyPort = 45123
        )

        assertTrue(proxyBuilt.usesLocalHttpProxy)
        assertTrue(proxyBuilt.configText.contains("proto tcp-client"))
        assertTrue(proxyBuilt.configText.contains("http-proxy 127.0.0.1 45123"))
        assertFalse(proxyBuilt.useOvpn3Core)
    }

    @Test
    fun `pending intent compat fix adds FLAG_IMMUTABLE when missing and preserves existing flags`() {
        val flagMutable = 1 shl 25
        val flagImmutable = 1 shl 26
        val flagUpdateCurrent = 1 shl 27

        val zeroFixed = com.example.vpn.PendingIntentCompatFix.ensureMutabilityFlag(0)
        assertTrue((zeroFixed and flagImmutable) != 0)
        assertTrue((zeroFixed and flagMutable) == 0)

        val updateFixed = com.example.vpn.PendingIntentCompatFix.ensureMutabilityFlag(flagUpdateCurrent)
        assertTrue((updateFixed and flagImmutable) != 0)
        assertTrue((updateFixed and flagUpdateCurrent) != 0)

        val alreadyMutable = com.example.vpn.PendingIntentCompatFix.ensureMutabilityFlag(flagMutable or flagUpdateCurrent)
        assertEquals(flagMutable or flagUpdateCurrent, alreadyMutable)
    }

    @Test
    fun `payload processor replaces rlb with server ip and fixes split cdn-cgi websocket payload`() {
        val server = ServerProfile(
            id = "s5",
            name = "WS-Server1",
            hostExpression = "203.0.113.10",
            serverProtocol = ServerProtocol.OVPN_TCP,
            port2 = 80
        )
        val payload = PayloadProfile(
            id = "p5",
            name = "CDN Split RLB",
            protocol = PayloadProtocol.HTTP_INJECT_WS,
            template = "GET /cdn-cgi HTTP/1.1 [lf]Host: video.pscp.tv[lf][lf][split]ACL / HTTP/1.1 [lf]Host: [rlb][crlf]Connection:[lf]Upgrade: Websocket[lf][lf]",
            autoReplace = true
        )

        val processed = PayloadProcessor.processPayload(
            payload = payload,
            server = server,
            activeHost = "203.0.113.10",
            activePort = 80,
            autoReplaceFixed = true
        )

        assertEquals(2, processed.segments.size)
        assertEquals(
            "GET /cdn-cgi HTTP/1.1\r\nHost: video.pscp.tv\r\n\r\n",
            processed.segments[0]
        )
        assertTrue(processed.segments[1].startsWith("ACL / HTTP/1.1\r\n"))
        assertTrue(processed.segments[1].contains("Host: 203.0.113.10\r\n"))
        assertFalse(processed.segments[1].contains("[rlb]", ignoreCase = true))
        assertTrue(processed.segments[1].contains("Connection: Upgrade\r\n"))
        assertTrue(processed.segments[1].contains("Upgrade: Websocket\r\n"))
        assertTrue(processed.segments[1].endsWith("\r\n\r\n"))
        assertTrue(processed.appliedFixes.any { it.contains("[rlb]") })
    }
}
