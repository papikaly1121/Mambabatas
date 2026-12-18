package com.example.vpn

import android.net.VpnService
import com.example.model.PayloadProfile
import com.example.model.ServerProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Local SOCKS5 relay (TCP CONNECT + UDP-53 DNS-over-TCP) that tunnels every outbound
 * connection through a remote HTTP/SSL CONNECT proxy with TRP payload header injection.
 */
class HttpProxyTunnelManager(
    private val vpnService: VpnService,
    private val scope: CoroutineScope
) {
    private var socksServer: ServerSocket? = null
    private var acceptJob: Job? = null

    val localSocksPort: Int = 10808

    fun connectAndVerify(
        proxyHost: String,
        proxyPort: Int,
        probeDestHost: String,
        probeDestPort: Int,
        payload: PayloadProfile,
        server: ServerProfile,
        useTls: Boolean,
        sniHost: String,
        autoReplaceFixed: Boolean
    ) {
        stop()

        // Verify the HTTP proxy accepts CONNECT + payload before opening tun0
        val probeSock = openProxyConnectSocket(
            proxyHost = proxyHost,
            proxyPort = proxyPort,
            destHost = probeDestHost,
            destPort = probeDestPort,
            payload = payload,
            server = server,
            useTls = useTls,
            sniHost = sniHost,
            autoReplaceFixed = autoReplaceFixed,
            logHandshake = true
        )
        runCatching { probeSock.close() }

        val serverSock = ServerSocket()
        serverSock.reuseAddress = true
        serverSock.bind(InetSocketAddress("127.0.0.1", localSocksPort))
        socksServer = serverSock
        TrpLogStore.tunnel("HTTP Proxy SOCKS5 relay active at 127.0.0.1:$localSocksPort -> $proxyHost:$proxyPort")

        acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive && !serverSock.isClosed) {
                val client = runCatching { serverSock.accept() }.getOrNull() ?: break
                launch(Dispatchers.IO) {
                    handleSocks5Client(
                        client = client,
                        proxyHost = proxyHost,
                        proxyPort = proxyPort,
                        payload = payload,
                        server = server,
                        useTls = useTls,
                        sniHost = sniHost,
                        autoReplaceFixed = autoReplaceFixed
                    )
                }
            }
        }
    }

    private fun openProxyConnectSocket(
        proxyHost: String,
        proxyPort: Int,
        destHost: String,
        destPort: Int,
        payload: PayloadProfile,
        server: ServerProfile,
        useTls: Boolean,
        sniHost: String,
        autoReplaceFixed: Boolean,
        logHandshake: Boolean
    ): Socket {
        val raw = Socket()
        vpnService.protect(raw)
        raw.tcpNoDelay = true
        raw.connect(InetSocketAddress(proxyHost, proxyPort), 8000)

        val sock: Socket = if (useTls) {
            val effectiveSni = sniHost.ifBlank { proxyHost }
            val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val ssl = sslFactory.createSocket(raw, effectiveSni, proxyPort, true) as SSLSocket
            runCatching {
                val params = ssl.sslParameters
                params.serverNames = listOf(SNIHostName(effectiveSni))
                ssl.sslParameters = params
            }
            ssl.startHandshake()
            ssl
        } else {
            raw
        }

        val processed = PayloadProcessor.processPayload(
            payload = payload,
            server = server,
            activeHost = destHost,
            activePort = destPort,
            autoReplaceFixed = autoReplaceFixed
        )

        val out = sock.getOutputStream()
        processed.segments.forEachIndexed { idx, seg ->
            out.write(seg.toByteArray(Charsets.UTF_8))
            out.flush()
            if (idx < processed.segments.lastIndex) Thread.sleep(100)
        }

        sock.soTimeout = 10000
        val buf = ByteArrayOutputStream()
        val inp = sock.getInputStream()
        var p3 = 0
        var p2 = 0
        var p1 = 0
        while (buf.size() < 8192) {
            val b = inp.read()
            if (b == -1) break
            buf.write(b)
            if (p3 == '\r'.code && p2 == '\n'.code && p1 == '\r'.code && b == '\n'.code) break
            p3 = p2; p2 = p1; p1 = b
        }
        val statusLine = buf.toString("UTF-8").lineSequence().firstOrNull().orEmpty().trim()
        if (logHandshake) {
            TrpLogStore.tunnel("HTTP Proxy CONNECT response: ${statusLine.ifBlank { "<EOF>" }}")
        }
        val statusCode = statusLine.split(" ").getOrNull(1)?.toIntOrNull()
        if (statusCode == null || statusCode >= 400) {
            runCatching { sock.close() }
            throw IllegalStateException("HTTP proxy rejected CONNECT ($statusLine)")
        }
        sock.soTimeout = 45000
        return sock
    }

    private fun handleSocks5Client(
        client: Socket,
        proxyHost: String,
        proxyPort: Int,
        payload: PayloadProfile,
        server: ServerProfile,
        useTls: Boolean,
        sniHost: String,
        autoReplaceFixed: Boolean
    ) {
        try {
            client.soTimeout = 45000
            client.tcpNoDelay = true
            val inp = DataInputStream(BufferedInputStream(client.getInputStream()))
            val out = client.getOutputStream()

            val ver = inp.readUnsignedByte()
            val nMethods = inp.readUnsignedByte()
            if (ver != 5 || nMethods <= 0) {
                client.close()
                return
            }
            inp.readFully(ByteArray(nMethods))
            out.write(byteArrayOf(0x05, 0x00))
            out.flush()

            val reqVer = inp.readUnsignedByte()
            val cmd = inp.readUnsignedByte()
            inp.readUnsignedByte()
            val atyp = inp.readUnsignedByte()
            if (reqVer != 5) {
                client.close()
                return
            }

            val destHost = when (atyp) {
                0x01 -> {
                    val addr = ByteArray(4)
                    inp.readFully(addr)
                    InetAddress.getByAddress(addr).hostAddress.orEmpty()
                }
                0x03 -> {
                    val len = inp.readUnsignedByte()
                    val domain = ByteArray(len)
                    inp.readFully(domain)
                    String(domain, Charsets.UTF_8)
                }
                0x04 -> {
                    val addr = ByteArray(16)
                    inp.readFully(addr)
                    InetAddress.getByAddress(addr).hostAddress.orEmpty()
                }
                else -> ""
            }
            val destPort = inp.readUnsignedShort()

            when (cmd) {
                0x01 -> {
                    val remote = openProxyConnectSocket(
                        proxyHost = proxyHost,
                        proxyPort = proxyPort,
                        destHost = destHost,
                        destPort = destPort,
                        payload = payload,
                        server = server,
                        useTls = useTls,
                        sniHost = sniHost,
                        autoReplaceFixed = autoReplaceFixed,
                        logHandshake = false
                    )
                    out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                    out.flush()

                    val rIn = remote.getInputStream()
                    val rOut = remote.getOutputStream()
                    val up = scope.launch(Dispatchers.IO) {
                        runCatching { inp.copyTo(rOut) }
                        runCatching { rOut.close() }
                    }
                    runCatching { rIn.copyTo(out) }
                    up.cancel()
                    runCatching { remote.close() }
                }
                0x03 -> handleUdpDnsViaProxy(
                    tcpControl = client,
                    ctrlIn = inp,
                    ctrlOut = out,
                    proxyHost = proxyHost,
                    proxyPort = proxyPort,
                    payload = payload,
                    server = server,
                    useTls = useTls,
                    sniHost = sniHost,
                    autoReplaceFixed = autoReplaceFixed
                )
                else -> {
                    out.write(byteArrayOf(0x05, 0x07, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                    out.flush()
                }
            }
        } catch (_: Exception) {
        } finally {
            runCatching { client.close() }
        }
    }

    private fun handleUdpDnsViaProxy(
        tcpControl: Socket,
        ctrlIn: DataInputStream,
        ctrlOut: OutputStream,
        proxyHost: String,
        proxyPort: Int,
        payload: PayloadProfile,
        server: ServerProfile,
        useTls: Boolean,
        sniHost: String,
        autoReplaceFixed: Boolean
    ) {
        val udpSock = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        udpSock.soTimeout = 45000
        try {
            val localPort = udpSock.localPort
            ctrlOut.write(
                byteArrayOf(
                    0x05, 0x00, 0x00, 0x01,
                    127, 0, 0, 1,
                    ((localPort ushr 8) and 0xFF).toByte(),
                    (localPort and 0xFF).toByte()
                )
            )
            ctrlOut.flush()

            val watcher = scope.launch(Dispatchers.IO) {
                runCatching {
                    while (isActive && !tcpControl.isClosed) {
                        if (ctrlIn.read() == -1) break
                    }
                }
                runCatching { udpSock.close() }
            }

            val buf = ByteArray(4096)
            while (!udpSock.isClosed) {
                val pkt = DatagramPacket(buf, buf.size)
                udpSock.receive(pkt)
                val len = pkt.length
                val data = pkt.data
                if (len < 10 || data[2].toInt() != 0) continue

                val atyp = data[3].toInt() and 0xFF
                var offset = 4
                val dstHost = when (atyp) {
                    0x01 -> {
                        if (len < offset + 6) continue
                        val h = InetAddress.getByAddress(data.copyOfRange(offset, offset + 4)).hostAddress.orEmpty()
                        offset += 4
                        h
                    }
                    0x03 -> {
                        val dLen = data[offset].toInt() and 0xFF
                        offset++
                        if (len < offset + dLen + 2) continue
                        val h = String(data, offset, dLen, Charsets.UTF_8)
                        offset += dLen
                        h
                    }
                    0x04 -> {
                        if (len < offset + 18) continue
                        val h = InetAddress.getByAddress(data.copyOfRange(offset, offset + 16)).hostAddress.orEmpty()
                        offset += 16
                        h
                    }
                    else -> continue
                }
                val dstPort = ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
                offset += 2
                if (dstPort == 53 && len > offset && dstHost.isNotBlank()) {
                    val dnsQuery = data.copyOfRange(offset, len)
                    val prefix = data.copyOfRange(0, offset)
                    val cAddr = pkt.address
                    val cPort = pkt.port
                    scope.launch(Dispatchers.IO) {
                        var remote: Socket? = null
                        val reply = runCatching {
                            remote = openProxyConnectSocket(
                                proxyHost = proxyHost,
                                proxyPort = proxyPort,
                                destHost = dstHost,
                                destPort = 53,
                                payload = payload,
                                server = server,
                                useTls = useTls,
                                sniHost = sniHost,
                                autoReplaceFixed = autoReplaceFixed,
                                logHandshake = false
                            )
                            val rOut = DataOutputStream(remote!!.getOutputStream())
                            val rIn = DataInputStream(remote!!.getInputStream())
                            rOut.writeShort(dnsQuery.size)
                            rOut.write(dnsQuery)
                            rOut.flush()
                            val respLen = rIn.readUnsignedShort()
                            if (respLen in 1..8192) ByteArray(respLen).also { rIn.readFully(it) } else null
                        }.getOrNull()
                        runCatching { remote?.close() }
                        if (reply != null && !udpSock.isClosed) {
                            val outPkt = ByteArray(prefix.size + reply.size)
                            System.arraycopy(prefix, 0, outPkt, 0, prefix.size)
                            System.arraycopy(reply, 0, outPkt, prefix.size, reply.size)
                            runCatching { udpSock.send(DatagramPacket(outPkt, outPkt.size, cAddr, cPort)) }
                        }
                    }
                }
            }
            watcher.cancel()
        } finally {
            runCatching { udpSock.close() }
        }
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { socksServer?.close() }
        socksServer = null
    }
}
