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
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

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
        proxyHost: String?,
        proxyPort: Int?
    ) {
        disconnect()

        val targetConnectHost = proxyHost?.takeIf { it.isNotBlank() } ?: sshHost
        val targetConnectPort = proxyPort?.takeIf { it in 1..65535 } ?: sshPort

        val jsch = JSch()
        val newSession = jsch.getSession(username, sshHost, sshPort).apply {
            setPassword(password)
            setConfig("StrictHostKeyChecking", "no")
            setConfig("PreferredAuthentications", "password,keyboard-interactive")
            timeout = 12000
            setSocketFactory(object : SocketFactory {
                override fun createSocket(host: String?, port: Int): Socket {
                    val sock = Socket()
                    vpnService.protect(sock)
                    sock.connect(InetSocketAddress(targetConnectHost, targetConnectPort), 8000)

                    if (injectBeforeSsh && payloadSegments.isNotEmpty()) {
                        val out = sock.getOutputStream()
                        payloadSegments.forEachIndexed { idx, seg ->
                            val bytes = seg.toByteArray(Charsets.UTF_8)
                            out.write(bytes)
                            out.flush()
                            TrpLogStore.payload("SSH tunnel injected payload segment ${idx + 1}/${payloadSegments.size} (${bytes.size} B)")
                            if (idx < payloadSegments.lastIndex) Thread.sleep(160)
                        }
                        if (!proxyHost.isNullOrBlank()) {
                            readHttpConnectHeader(sock.getInputStream())
                        }
                    }
                    return sock
                }

                override fun getInputStream(socket: Socket): InputStream = socket.getInputStream()
                override fun getOutputStream(socket: Socket): OutputStream = socket.getOutputStream()
            })
        }

        TrpLogStore.tunnel("Authenticating SSH2 session as '$username' -> $sshHost:$sshPort")
        newSession.connect(12000)
        session = newSession
        TrpLogStore.tunnel("SSH2 connected (Server version: ${newSession.serverVersion})")

        startLocalSocks5Server(newSession)
    }

    private fun readHttpConnectHeader(input: InputStream) {
        val buf = ByteArrayOutputStream()
        var prev3 = 0; var prev2 = 0; var prev1 = 0
        while (buf.size() < 8192) {
            val b = input.read()
            if (b == -1) break
            buf.write(b)
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                break
            }
            prev3 = prev2; prev2 = prev1; prev1 = b
        }
        val statusLine = buf.toString("UTF-8").lineSequence().firstOrNull().orEmpty()
        if (statusLine.isNotBlank()) {
            TrpLogStore.tunnel("Proxy handshake response: $statusLine")
        }
    }

    private fun startLocalSocks5Server(activeSession: Session) {
        val server = ServerSocket()
        server.reuseAddress = true
        server.bind(InetSocketAddress("127.0.0.1", localSocksPort))
        socksServer = server
        TrpLogStore.tunnel("Local SOCKS5 listener bound at 127.0.0.1:$localSocksPort")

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
            client.soTimeout = 30000
            val inp = BufferedInputStream(client.getInputStream())
            val out = client.getOutputStream()

            val ver = inp.read()
            val nMethods = inp.read()
            if (ver != 5 || nMethods <= 0) {
                client.close()
                return
            }
            val methods = ByteArray(nMethods)
            inp.read(methods)
            // Reply: SOCKS5, No Auth (0x00)
            out.write(byteArrayOf(0x05, 0x00))
            out.flush()

            val reqVer = inp.read()
            val cmd = inp.read()
            inp.read() // RSV
            val atyp = inp.read()
            if (reqVer != 5 || cmd != 1) {
                out.write(byteArrayOf(0x05, 0x07, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                client.close()
                return
            }

            val destHost = when (atyp) {
                0x01 -> {
                    val addr = ByteArray(4)
                    inp.read(addr)
                    InetAddress.getByAddress(addr).hostAddress.orEmpty()
                }
                0x03 -> {
                    val len = inp.read()
                    val domain = ByteArray(len)
                    inp.read(domain)
                    String(domain, Charsets.UTF_8)
                }
                0x04 -> {
                    val addr = ByteArray(16)
                    inp.read(addr)
                    InetAddress.getByAddress(addr).hostAddress.orEmpty()
                }
                else -> ""
            }

            val portHi = inp.read()
            val portLo = inp.read()
            val destPort = ((portHi and 0xFF) shl 8) or (portLo and 0xFF)

            if (destHost.isBlank() || destPort !in 1..65535) {
                client.close()
                return
            }

            val channel = activeSession.openChannel("direct-tcpip") as ChannelDirectTCPIP
            channel.setHost(destHost)
            channel.setPort(destPort)
            val chIn = channel.inputStream
            val chOut = channel.outputStream
            channel.connect(8000)

            // Reply success
            out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
            out.flush()

            val upstream = scope.launch(Dispatchers.IO) {
                runCatching { inp.copyTo(chOut) }
                runCatching { chOut.close() }
            }
            runCatching { chIn.copyTo(out) }
            upstream.cancel()
            runCatching { channel.disconnect() }
        } catch (_: Exception) {
        } finally {
            runCatching { client.close() }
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
