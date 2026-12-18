package com.example.vpn

import android.net.VpnService
import com.jcraft.jsch.ChannelDirectTCPIP
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.SocketFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

class SshTunnelManager(
    private val vpnService: VpnService,
    private val scope: CoroutineScope
) {
    private var session: Session? = null
    private var socksServer: ServerSocket? = null
    private var acceptJob: Job? = null

    val localSocksPort: Int = 10808

    fun connect(
        sshHost: String,
        sshPort: Int,
        username: String,
        password: String,
        payloadSegments: List<String>,
        injectBeforeSsh: Boolean,
        useTls: Boolean,
        sniHost: String,
        proxyHost: String?,
        proxyPort: Int?
    ) {
        disconnect()

        val targetConnectHost = proxyHost?.takeIf { it.isNotBlank() } ?: sshHost
        val targetConnectPort = proxyPort?.takeIf { it in 1..65535 } ?: sshPort
        val effectiveSni = sniHost.ifBlank { targetConnectHost }

        val jsch = JSch()
        val newSession = jsch.getSession(username, sshHost, sshPort).apply {
            setPassword(password)
            setConfig("StrictHostKeyChecking", "no")
            setConfig("PreferredAuthentications", "password,keyboard-interactive")
            timeout = 15000
            setServerAliveInterval(15000)
            setServerAliveCountMax(4)
            setSocketFactory(object : SocketFactory {
                private var wrappedInput: InputStream? = null

                override fun createSocket(host: String?, port: Int): Socket {
                    val rawSock = Socket()
                    vpnService.protect(rawSock)
                    rawSock.tcpNoDelay = true
                    rawSock.connect(InetSocketAddress(targetConnectHost, targetConnectPort), 9000)

                    val activeSock: Socket = if (useTls) {
                        val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
                        val sslSock = sslFactory.createSocket(
                            rawSock,
                            effectiveSni,
                            targetConnectPort,
                            true
                        ) as SSLSocket
                        runCatching {
                            val params = sslSock.sslParameters
                            params.serverNames = listOf(SNIHostName(effectiveSni))
                            sslSock.sslParameters = params
                        }
                        sslSock.startHandshake()
                        TrpLogStore.tunnel("SSH TLS handshake OK (SNI: $effectiveSni, cipher: ${sslSock.session.cipherSuite})")
                        sslSock
                    } else {
                        rawSock
                    }

                    val pbIn = PushbackInputStream(activeSock.getInputStream(), 8192)
                    wrappedInput = pbIn

                    if ((injectBeforeSsh || !proxyHost.isNullOrBlank()) && payloadSegments.isNotEmpty()) {
                        val out = activeSock.getOutputStream()
                        payloadSegments.forEachIndexed { idx, seg ->
                            val bytes = seg.toByteArray(Charsets.UTF_8)
                            out.write(bytes)
                            out.flush()
                            TrpLogStore.payload(
                                "SSH tunnel injected payload segment ${idx + 1}/${payloadSegments.size} (${bytes.size} B)"
                            )
                            if (idx < payloadSegments.lastIndex) Thread.sleep(160)
                        }
                        consumeHttpHandshakeIfPresent(pbIn)
                    }
                    return activeSock
                }

                override fun getInputStream(socket: Socket): InputStream =
                    wrappedInput ?: socket.getInputStream()

                override fun getOutputStream(socket: Socket): OutputStream = socket.getOutputStream()
            })
        }

        TrpLogStore.tunnel("Authenticating SSH2 session as '$username' -> $sshHost:$sshPort")
        newSession.connect(15000)
        session = newSession
        TrpLogStore.tunnel("SSH2 connected (Server: ${newSession.serverVersion})")

        startLocalSocks5Server(newSession)
    }

    private fun consumeHttpHandshakeIfPresent(pbIn: PushbackInputStream) {
        val peekBuf = ByteArray(5)
        var readTotal = 0
        while (readTotal < peekBuf.size) {
            val n = pbIn.read(peekBuf, readTotal, peekBuf.size - readTotal)
            if (n <= 0) break
            readTotal += n
        }
        if (readTotal <= 0) return

        val prefix = String(peekBuf, 0, readTotal, Charsets.US_ASCII)
        if (!prefix.startsWith("HTTP/", ignoreCase = true)) {
            // Direct SSH banner ("SSH-...") — push bytes back so JSch reads the banner cleanly
            pbIn.unread(peekBuf, 0, readTotal)
            return
        }

        val buf = ByteArrayOutputStream().apply { write(peekBuf, 0, readTotal) }
        var prev3 = 0
        var prev2 = 0
        var prev1 = 0
        while (buf.size() < 8192) {
            val b = pbIn.read()
            if (b == -1) break
            buf.write(b)
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                break
            }
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }
        val responseText = buf.toString("UTF-8")
        val statusLine = responseText.lineSequence().firstOrNull().orEmpty().trim()
        if (statusLine.isNotBlank()) {
            TrpLogStore.tunnel("Handshake response: $statusLine")
            val code = statusLine.split(" ").getOrNull(1)?.toIntOrNull()
            if (code != null && code >= 400) {
                throw IllegalStateException("Remote rejected handshake: $statusLine")
            }
        }
    }

    private fun startLocalSocks5Server(activeSession: Session) {
        val server = ServerSocket()
        server.reuseAddress = true
        server.bind(InetSocketAddress("127.0.0.1", localSocksPort))
        socksServer = server
        TrpLogStore.tunnel("Local SOCKS5 TCP+DNS relay active at 127.0.0.1:$localSocksPort")

        acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive && !server.isClosed && activeSession.isConnected) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                launch(Dispatchers.IO) {
                    handleSocks5Client(client, activeSession)
                }
            }
        }
    }

    private fun handleSocks5Client(client: Socket, activeSession: Session) {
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
            val methods = ByteArray(nMethods)
            inp.readFully(methods)
            // Reply: SOCKS5, No Auth (0x00)
            out.write(byteArrayOf(0x05, 0x00))
            out.flush()

            val reqVer = inp.readUnsignedByte()
            val cmd = inp.readUnsignedByte()
            inp.readUnsignedByte() // RSV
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
                0x01 -> { // CONNECT (TCP)
                    if (destHost.isBlank() || destPort !in 1..65535) {
                        out.write(byteArrayOf(0x05, 0x04, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                        client.close()
                        return
                    }
                    val channel = activeSession.openChannel("direct-tcpip") as ChannelDirectTCPIP
                    channel.setHost(destHost)
                    channel.setPort(destPort)
                    val chIn = channel.inputStream
                    val chOut = channel.outputStream
                    channel.connect(10000)

                    out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                    out.flush()

                    val upstream = scope.launch(Dispatchers.IO) {
                        runCatching { inp.copyTo(chOut) }
                        runCatching { chOut.close() }
                    }
                    runCatching { chIn.copyTo(out) }
                    upstream.cancel()
                    runCatching { channel.disconnect() }
                }
                0x03 -> { // UDP ASSOCIATE (tunnels DNS port 53 as RFC-1035 DNS-over-TCP via SSH)
                    handleUdpAssociate(client, inp, out, activeSession)
                }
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

    private fun handleUdpAssociate(
        tcpControl: Socket,
        ctrlIn: DataInputStream,
        ctrlOut: OutputStream,
        activeSession: Session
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

            // Monitor TCP control connection; SOCKS5 spec closes UDP relay when TCP control closes
            val controlWatcher = scope.launch(Dispatchers.IO) {
                runCatching {
                    while (isActive && !tcpControl.isClosed && activeSession.isConnected) {
                        if (ctrlIn.read() == -1) break
                    }
                }
                runCatching { udpSock.close() }
            }

            val buf = ByteArray(4096)
            while (!udpSock.isClosed && activeSession.isConnected) {
                val packet = DatagramPacket(buf, buf.size)
                udpSock.receive(packet)
                val len = packet.length
                val data = packet.data
                if (len < 10 || data[2].toInt() != 0) continue // Ignore fragmented UDP

                val atyp = data[3].toInt() and 0xFF
                var offset = 4
                val dstHost: String
                when (atyp) {
                    0x01 -> {
                        if (len < offset + 6) continue
                        dstHost = InetAddress.getByAddress(data.copyOfRange(offset, offset + 4)).hostAddress.orEmpty()
                        offset += 4
                    }
                    0x03 -> {
                        val dLen = data[offset].toInt() and 0xFF
                        offset++
                        if (len < offset + dLen + 2) continue
                        dstHost = String(data, offset, dLen, Charsets.UTF_8)
                        offset += dLen
                    }
                    0x04 -> {
                        if (len < offset + 18) continue
                        dstHost = InetAddress.getByAddress(data.copyOfRange(offset, offset + 16)).hostAddress.orEmpty()
                        offset += 16
                    }
                    else -> continue
                }
                val dstPort = ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
                offset += 2
                val payloadLen = len - offset
                if (payloadLen <= 0 || dstHost.isBlank()) continue

                // Tunnel DNS queries (port 53) via RFC 1035 DNS-over-TCP inside SSH direct-tcpip
                if (dstPort == 53) {
                    val dnsQuery = data.copyOfRange(offset, len)
                    val headerPrefix = data.copyOfRange(0, offset)
                    val clientAddr = packet.address
                    val clientPort = packet.port
                    scope.launch(Dispatchers.IO) {
                        val dnsReply = forwardDnsOverTcpViaSsh(activeSession, dstHost, dnsQuery)
                        if (dnsReply != null && !udpSock.isClosed) {
                            val replyPacket = ByteArray(headerPrefix.size + dnsReply.size)
                            System.arraycopy(headerPrefix, 0, replyPacket, 0, headerPrefix.size)
                            System.arraycopy(dnsReply, 0, replyPacket, headerPrefix.size, dnsReply.size)
                            runCatching {
                                udpSock.send(DatagramPacket(replyPacket, replyPacket.size, clientAddr, clientPort))
                            }
                        }
                    }
                }
            }
            controlWatcher.cancel()
        } finally {
            runCatching { udpSock.close() }
        }
    }

    private fun forwardDnsOverTcpViaSsh(
        activeSession: Session,
        dnsHost: String,
        dnsQuery: ByteArray
    ): ByteArray? {
        var channel: ChannelDirectTCPIP? = null
        return runCatching {
            channel = activeSession.openChannel("direct-tcpip") as ChannelDirectTCPIP
            channel!!.setHost(dnsHost)
            channel!!.setPort(53)
            val chIn = DataInputStream(channel!!.inputStream)
            val chOut = DataOutputStream(channel!!.outputStream)
            channel!!.connect(6000)

            chOut.writeShort(dnsQuery.size)
            chOut.write(dnsQuery)
            chOut.flush()

            val respLen = chIn.readUnsignedShort()
            if (respLen <= 0 || respLen > 8192) return null
            ByteArray(respLen).also { chIn.readFully(it) }
        }.getOrNull().also {
            runCatching { channel?.disconnect() }
        }
    }

    fun disconnect() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { socksServer?.close() }
        socksServer = null
        runCatching { session?.disconnect() }
        session = null
    }
}
