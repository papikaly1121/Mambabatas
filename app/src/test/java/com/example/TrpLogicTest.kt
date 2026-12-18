package com.example

import com.example.model.InjectionMethod
import com.example.model.PayloadProfile
import com.example.model.PayloadProtocol
import com.example.model.QueryMode
import com.example.model.ServerProfile
import com.example.model.ServerProtocol
import com.example.model.SplitMode
import com.example.ui.screens.buildGeneratedPayload
import com.example.vpn.PayloadProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrpLogicTest {

    @Test
    fun `multi ip server expression parses server1~server2 correctly`() {
        val server = ServerProfile(
            id = "s1",
            name = "Dual Node",
            hostExpression = "server1~server2:8080~10.0.0.5",
            serverProtocol = ServerProtocol.OVPN3,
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
            serverProtocol = ServerProtocol.SSH,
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
}
