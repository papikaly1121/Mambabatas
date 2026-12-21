package com.example.vpn

import android.os.ParcelFileDescriptor
import com.example.model.PayloadProfile
import com.example.model.PayloadProtocol
import com.example.model.ServerProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Local HTTP CONNECT bridge (`http-proxy 127.0.0.1 <port>`) for OpenVPN TCP.
 * Wraps OpenVPN's outbound TCP socket in TLS/SNI and/or injects TRP payloads
 * before OpenVPN runs its own encrypted handshake across the relay.
 */
class OpenVpnPayloadProxy(
    private val scope: CoroutineScope,
    private val socketProtector: (Int) -> Boolean
) {
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    var boundPort: Int = 0
        private set

    fun start(
        server: ServerProfile,
        payload: PayloadProfile,
        endpointHost: String,
        endpointPort: Int,
        autoReplaceFixed: Boolean
    ): Int {
        stop()

        val srv = ServerSocket()
        srv.reuseAddress = true
        srv.bind(InetSocketAddress("127.0.0.1", 0))
        serverSocket = srv
        boundPort = srv.localPort

        TrpLogStore.tunnel("Listening to localport $boundPort")
        TrpLogStore.tunnel("Listening for incoming connection")

        acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive && !srv.isClosed) {
                val ovpnClient = runCatching { srv.accept() }.getOrNull() ?: break
                launch(Dispatchers.IO) {
                    handleOpenVpnConnection(
                        ovpnClient = ovpnClient,
                        server = server,
                        payload = payload,
                        endpointHost = endpointHost,
                        endpointPort = endpointPort,
                        autoReplaceFixed = autoReplaceFixed
                    )
                }
            }
        }
        return boundPort
    }

    private fun handleOpenVpnConnection(
        ovpnClient: Socket,
        server: ServerProfile,
        payload: PayloadProfile,
        endpointHost: String,
        endpointPort: Int,
        autoReplaceFixed: Boolean
    ) {
        var remoteSocket: Socket? = null
        try {
            ovpnClient.soTimeout = 15000
            ovpnClient.tcpNoDelay = true
            ovpnClient.keepAlive = true

            val localIn = ovpnClient.getInputStream()
            val localOut = ovpnClient.getOutputStream()

            // Consume OpenVPN's local "CONNECT host:port HTTP/1.1\r\n...\r\n\r\n"
            val connectRequest = readHttpHeaderBlock(localIn)
            if (connectRequest.isBlank()) {
                ovpnClient.close()
                return
            }

            val usesExternalProxy = !payload.useDefaultProxy && payload.proxyHost.isNotBlank() &&
                (payload.protocol == PayloadProtocol.HTTP_PROXY_PAYLOAD ||
                    payload.protocol == PayloadProtocol.SSL_PROXY_PAYLOAD ||
                    payload.protocol == PayloadProtocol.OVPN_DIRECT)

            val targetHost = if (usesExternalProxy) payload.proxyHost.trim() else endpointHost
            val targetPort = if (usesExternalProxy) {
                payload.proxyPort.toIntOrNull()?.takeIf { it in 1..65535 } ?: 8080
            } else {
                endpointPort
            }

            val maskedHost = "*".repeat(endpointHost.length.coerceIn(10, 17))
            val transportDesc = if (usesExternalProxy) "$targetHost:$targetPort via HTTP-Proxy" else "(127.0.0.1) via TCPv4-via-HTTP"
            TrpLogStore.tunnel("Connecting to [$maskedHost]:$endpointPort $transportDesc")

            val resolvedAddr = InetAddress.getByName(targetHost)
            val rawSock = Socket()
            val protectedOk = protectSocket(rawSock)
            if (protectedOk) {
                TrpLogStore.info("Socket Protected!")
            } else {
                TrpLogStore.warn("Socket protect skipped (not yet bound)")
            }
            rawSock.tcpNoDelay = true
            rawSock.keepAlive = true
            rawSock.connect(InetSocketAddress(resolvedAddr, targetPort), 10000)

            val useTls = payload.protocol == PayloadProtocol.SSL_DIRECT ||
                payload.protocol == PayloadProtocol.SSL_DIRECT_PAYLOAD ||
                payload.protocol == PayloadProtocol.SSL_PROXY_PAYLOAD ||
                payload.protocol == PayloadProtocol.SSL_INJECT_WS

            val sock: Socket = if (useTls) {
                val sniHost = server.obfs.trim().ifBlank { endpointHost }
                TrpLogStore.info("Using Custom (SNI) Host: $sniHost")
                val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
                val ssl = sslFactory.createSocket(rawSock, sniHost, targetPort, true) as SSLSocket
                runCatching {
                    val params = ssl.sslParameters
                    params.serverNames = listOf(SNIHostName(sniHost))
                    ssl.sslParameters = params
                }
                val enabledProtoText = ssl.enabledProtocols?.joinToString(", ").orEmpty()
                if (enabledProtoText.isNotBlank()) {
                    TrpLogStore.info("Enabled Protocols: $enabledProtoText")
                }
                ssl.startHandshake()
                val cipherSuite = ssl.session?.cipherSuite.orEmpty()
                if (cipherSuite.isNotBlank()) {
                    TrpLogStore.info("Cipher Suite: $cipherSuite")
                }
                TrpLogStore.info("HandshakeCompleted!")
                ssl
            } else {
                rawSock
            }
            remoteSocket = sock

            val shouldInjectPayload = payload.protocol != PayloadProtocol.SSL_DIRECT &&
                (payload.template.isNotBlank() || payload.protocol != PayloadProtocol.OVPN_DIRECT || usesExternalProxy)

            if (shouldInjectPayload) {
                val processed = PayloadProcessor.processPayload(
                    payload = payload,
                    server = server,
                    activeHost = endpointHost,
                    activePort = endpointPort,
                    autoReplaceFixed = autoReplaceFixed
                )
                val rOut = sock.getOutputStream()
                processed.segments.forEachIndexed { idx, seg ->
                    rOut.write(seg.toByteArray(Charsets.UTF_8))
                    rOut.flush()
                    if (idx < processed.segments.lastIndex) {
                        Thread.sleep(100)
                    }
                }

                sock.soTimeout = 10000
                val sockIn = sock.getInputStream()
                var response = readHttpHeaderBlock(sockIn)
                var statusLine = response.lineSequence().firstOrNull().orEmpty().trim()
                var statusCode = statusLine.split(" ").getOrNull(1)?.toIntOrNull()
                var statusReason = statusLine.split(" ", limit = 3).getOrNull(2).orEmpty().trim()
                TrpLogStore.payload(
                    if (statusCode != null && statusReason.isNotBlank()) {
                        "Status: $statusCode ($statusReason)"
                    } else {
                        "Remote proxy/server response: ${statusLine.ifBlank { "<EOF>" }}"
                    }
                )

                // For split HTTP/WS payloads (e.g. GET /cdn-cgi -> 301, then ACL / -> 101/200),
                // drain any Content-Length body on an intermediate 3xx response and check for the follow-up header.
                if (processed.segments.size > 1 && statusCode != null && statusCode in 300..399) {
                    val contentLength = extractContentLength(response)
                    if (contentLength > 0 && contentLength <= 65536) {
                        drainExactBytes(sockIn, contentLength)
                    }
                    runCatching {
                        sock.soTimeout = 1500
                        val nextResponse = readHttpHeaderBlock(sockIn)
                        if (nextResponse.startsWith("HTTP/")) {
                            val nextLine = nextResponse.lineSequence().firstOrNull().orEmpty().trim()
                            val nextCode = nextLine.split(" ").getOrNull(1)?.toIntOrNull()
                            val nextReason = nextLine.split(" ", limit = 3).getOrNull(2).orEmpty().trim()
                            if (nextCode != null) {
                                statusLine = nextLine
                                statusCode = nextCode
                                statusReason = nextReason
                                TrpLogStore.payload(
                                    if (nextReason.isNotBlank()) "Status: $nextCode ($nextReason)"
                                    else "Remote proxy/server response: $nextLine"
                                )
                            }
                        }
                    }
                }

                if (statusCode == null || statusCode >= 400) {
                    val errReply = if (statusLine.startsWith("HTTP/")) {
                        "$statusLine\r\n\r\n"
                    } else {
                        "HTTP/1.1 502 Bad Gateway\r\n\r\n"
                    }
                    localOut.write(errReply.toByteArray(Charsets.UTF_8))
                    localOut.flush()
                    return
                }
                sock.soTimeout = 0
            }

            // Signal to OpenVPN that the TCP stream is ready for OpenVPN TLS/packet exchange
            localOut.write("HTTP/1.1 200 Connection established\r\n\r\n".toByteArray(Charsets.UTF_8))
            localOut.flush()
            ovpnClient.soTimeout = 0

            val rIn = sock.getInputStream()
            val rOut = sock.getOutputStream()
            val uploadJob = scope.launch(Dispatchers.IO) {
                runCatching { copyStream(localIn, rOut) }
                runCatching { rOut.close() }
            }
            runCatching { copyStream(rIn, localOut) }
            runCatching { localOut.flush() }
            uploadJob.cancel()
        } catch (e: Exception) {
            TrpLogStore.warn("OpenVPN Payload Proxy relay error: ${e.message ?: e.javaClass.simpleName}")
            runCatching {
                ovpnClient.getOutputStream().write("HTTP/1.1 502 Proxy Error\r\n\r\n".toByteArray(Charsets.UTF_8))
            }
        } finally {
            runCatching { remoteSocket?.close() }
            runCatching { ovpnClient.close() }
        }
    }

    private fun protectSocket(sock: Socket): Boolean {
        return runCatching {
            ParcelFileDescriptor.fromSocket(sock).use { pfd ->
                socketProtector(pfd.fd)
            }
        }.getOrDefault(false)
    }

    private fun readHttpHeaderBlock(inp: InputStream): String {
        val buf = ByteArrayOutputStream()
        var p3 = 0
        var p2 = 0
        var p1 = 0
        while (buf.size() < 8192) {
            val b = inp.read()
            if (b == -1) break
            buf.write(b)
            if (p3 == '\r'.code && p2 == '\n'.code && p1 == '\r'.code && b == '\n'.code) break
            if (p1 == '\n'.code && b == '\n'.code) break
            p3 = p2
            p2 = p1
            p1 = b
        }
        return buf.toString("UTF-8")
    }

    private fun copyStream(inp: InputStream, out: OutputStream) {
        val buf = ByteArray(16384)
        while (true) {
            val n = inp.read(buf)
            if (n == -1) break
            out.write(buf, 0, n)
            out.flush()
        }
    }

    private fun extractContentLength(headers: String): Int {
        return headers.lineSequence()
            .firstOrNull { it.trimStart().startsWith("Content-Length:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.trim()
            ?.toIntOrNull()
            ?: 0
    }

    private fun drainExactBytes(inp: InputStream, count: Int) {
        var remaining = count
        val discard = ByteArray(minOf(count, 4096))
        while (remaining > 0) {
            val n = inp.read(discard, 0, minOf(remaining, discard.size))
            if (n <= 0) break
            remaining -= n
        }
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        boundPort = 0
        runCatching { serverSocket?.close() }
        serverSocket = null
    }
}
