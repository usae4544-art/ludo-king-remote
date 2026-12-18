package com.ludoking.remote.pro.network

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

enum class RelayRole(val key: String) {
    HOST("host"),
    REMOTE("remote")
}

data class RelayChannelConfig(
    val topicPrefix: String = "ludoking-antigem-v1",
    val lanUdpPort: Int = 49281,
    val lanTcpPort: Int = 49282
) {
    companion object {
        val REMOTE_CONTROL = RelayChannelConfig("ludoking-antigem-v1", 49281, 49282)
        val ONLINE_ROOM = RelayChannelConfig("ludoking-online-v1", 49283, 49284)
    }
}

data class RelayStatus(
    val online: Boolean = false,
    val lanConnected: Boolean = false,
    val internetConnected: Boolean = false,
    val transports: List<String> = emptyList()
)

/**
 * Dual-mode cross-phone relay:
 * 1) Offline Wi-Fi / Hotspot LAN Discovery (UDP + TCP Socket Server) with <5ms latency.
 * 2) Online Internet Relay (Dual MQTT-over-WSS via OkHttp WebSockets) for 4G/5G/different Wi-Fi.
 */
class HybridRelayClient(
    private val context: Context?,
    private val role: RelayRole,
    val pairingCode: String,
    private val channelConfig: RelayChannelConfig = RelayChannelConfig.REMOTE_CONTROL,
    private val onMessage: (JSONObject, String) -> Unit,
    private val onStatusChange: (RelayStatus) -> Unit
) {
    companion object {
        private val MQTT_BROKERS = listOf(
            "HiveMQ" to "wss://broker.hivemq.com:8884/mqtt",
            "EMQX" to "wss://broker.emqx.io:8084/mqtt"
        )
    }

    val selfId: String = UUID.randomUUID().toString().take(12)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val closed = AtomicBoolean(false)
    private val seq = AtomicInteger(0)

    private val subTopic = if (role == RelayRole.HOST) {
        "${channelConfig.topicPrefix}/$pairingCode/cmd"
    } else {
        "${channelConfig.topicPrefix}/$pairingCode/state"
    }
    private val pubTopic = if (role == RelayRole.HOST) {
        "${channelConfig.topicPrefix}/$pairingCode/state"
    } else {
        "${channelConfig.topicPrefix}/$pairingCode/cmd"
    }

    private val seenIds = LinkedHashSet<String>()
    private val seenLock = Any()

    // LAN state
    private var udpSocket: DatagramSocket? = null
    private var tcpServer: ServerSocket? = null
    private var actualTcpPort: Int = channelConfig.lanTcpPort
    private val tcpPeers = CopyOnWriteArrayList<TcpPeer>()
    private val lanThreads = CopyOnWriteArrayList<Thread>()
    private val lanWriteExecutor = Executors.newSingleThreadExecutor()
    @Volatile
    private var multicastLock: WifiManager.MulticastLock? = null

    // Internet MQTT state
    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private class MqttConn(val name: String, val url: String) {
        @Volatile var ws: WebSocket? = null
        @Volatile var ready: Boolean = false
        var buf: ByteArray = ByteArray(0)
        var packetId: Int = 10
        var pingRunnable: Runnable? = null
        var failCount: Int = 0
    }

    private val mqttConns = MQTT_BROKERS.mapIndexed { idx, (name, url) ->
        MqttConn(name, url).apply { packetId = 10 + idx }
    }

    private class TcpPeer(val socket: Socket) {
        val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))
        @Volatile var verified = false
        fun sendLine(line: String) {
            synchronized(writer) {
                writer.write(line)
                writer.write("\n")
                writer.flush()
            }
        }
        fun closeQuietly() {
            try { socket.close() } catch (_: Throwable) {}
        }
    }

    init {
        startLanTransport()
        mqttConns.forEach { startMqttConn(it) }
        notifyStatus()
    }

    fun send(payload: JSONObject): Boolean {
        if (closed.get()) return false
        val id = "${selfId}_${System.currentTimeMillis().toString(36)}_${seq.incrementAndGet()}"
        val envelope = JSONObject(payload.toString())
        envelope.put("from", role.key)
        envelope.put("senderId", selfId)
        envelope.put("_code", pairingCode)
        envelope.put("msgId", id)
        envelope.put("ts", System.currentTimeMillis())
        val raw = envelope.toString()

        var sent = false
        for (peer in tcpPeers) {
            if (peer.verified && !peer.socket.isClosed) {
                lanWriteExecutor.execute {
                    try {
                        peer.sendLine(raw)
                    } catch (_: Throwable) {
                        peer.closeQuietly()
                        tcpPeers.remove(peer)
                        notifyStatus()
                    }
                }
                sent = true
            }
        }

        for (conn in mqttConns) {
            val ws = conn.ws
            if (conn.ready && ws != null) {
                val pkt = MqttCodec.encodePublish(pubTopic, raw, retain = false)
                ws.send(pkt.toByteString())
                sent = true
            }
        }
        return sent
    }

    private fun handleIncomingRaw(raw: String, sourceLabel: String) {
        if (closed.get()) return
        try {
            val obj = JSONObject(raw)
            val msgSender = obj.optString("senderId", "")
            if (msgSender.isNotEmpty() && msgSender == selfId) return
            if (msgSender.isEmpty() && obj.optString("from") == role.key) return

            val codeInMsg = obj.optString("_code", "")
            if (codeInMsg.isNotEmpty() && codeInMsg != pairingCode) return

            val msgId = obj.optString("msgId", "")
            if (msgId.isNotEmpty()) {
                synchronized(seenLock) {
                    if (seenIds.contains(msgId)) return
                    seenIds.add(msgId)
                    if (seenIds.size > 300) {
                        val first = seenIds.iterator().next()
                        seenIds.remove(first)
                    }
                }
            }
            mainHandler.post {
                if (!closed.get()) onMessage(obj, sourceLabel)
            }
        } catch (_: Throwable) {
        }
    }

    private fun notifyStatus() {
        if (closed.get()) return
        val lanOk = tcpPeers.any { it.verified && !it.socket.isClosed }
        val activeMqtt = mqttConns.filter { it.ready }.map { it.name }
        val list = mutableListOf<String>()
        if (lanOk) list.add("LAN Offline")
        list.addAll(activeMqtt)
        val status = RelayStatus(
            online = lanOk || activeMqtt.isNotEmpty(),
            lanConnected = lanOk,
            internetConnected = activeMqtt.isNotEmpty(),
            transports = list
        )
        mainHandler.post {
            if (!closed.get()) onStatusChange(status)
        }
    }

    // ================= LAN OFFLINE TRANSPORT (UDP + TCP) =================

    private fun startLanTransport() {
        try {
            val wm = context?.applicationContext?.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            multicastLock = wm?.createMulticastLock("ludo_lan_${channelConfig.lanUdpPort}")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Throwable) {
        }

        if (role == RelayRole.HOST) {
            startLanHost()
        } else {
            startLanRemoteDiscovery()
        }
    }

    private fun startLanHost() {
        val serverThread = Thread({
            try {
                val srv = try {
                    ServerSocket(channelConfig.lanTcpPort).also { actualTcpPort = channelConfig.lanTcpPort }
                } catch (_: Throwable) {
                    ServerSocket(0).also { actualTcpPort = it.localPort }
                }
                tcpServer = srv
                while (!closed.get() && !srv.isClosed) {
                    val sock = srv.accept()
                    sock.tcpNoDelay = true
                    val peer = TcpPeer(sock)
                    tcpPeers.add(peer)
                    spawnTcpReader(peer, isHostSide = true)
                }
            } catch (_: Throwable) {
            }
        }, "ludo-lan-tcp-srv-${channelConfig.lanTcpPort}")
        lanThreads.add(serverThread)
        serverThread.start()

        val udpThread = Thread({
            try {
                val sock = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(channelConfig.lanUdpPort))
                }
                udpSocket = sock
                val buf = ByteArray(512)
                while (!closed.get() && !sock.isClosed) {
                    val pkt = DatagramPacket(buf, buf.size)
                    sock.receive(pkt)
                    val msg = String(pkt.data, 0, pkt.length, StandardCharsets.UTF_8).trim()
                    if (msg == "LUDO_DISCOVER:${channelConfig.topicPrefix}:$pairingCode" ||
                        msg == "LUDO_DISCOVER:$pairingCode"
                    ) {
                        val replyBytes = "LUDO_HOST:${channelConfig.topicPrefix}:$pairingCode:$actualTcpPort"
                            .toByteArray(StandardCharsets.UTF_8)
                        val reply = DatagramPacket(replyBytes, replyBytes.size, pkt.address, pkt.port)
                        sock.send(reply)
                    }
                }
            } catch (_: Throwable) {
            }
        }, "ludo-lan-udp-srv-${channelConfig.lanUdpPort}")
        lanThreads.add(udpThread)
        udpThread.start()
    }

    private fun startLanRemoteDiscovery() {
        val discThread = Thread({
            while (!closed.get()) {
                val hasActiveTcp = tcpPeers.any { it.verified && !it.socket.isClosed }
                if (!hasActiveTcp) {
                    val discovered = discoverHostViaUdp()
                    if (discovered != null) {
                        connectLanTcp(discovered.first, discovered.second)
                    } else {
                        for (ip in candidateGatewayIps()) {
                            if (closed.get()) break
                            if (connectLanTcp(ip, channelConfig.lanTcpPort)) break
                        }
                    }
                }
                try {
                    Thread.sleep(if (hasActiveTcp) 3000 else 1100)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }, "ludo-lan-disc-${channelConfig.lanUdpPort}")
        lanThreads.add(discThread)
        discThread.start()
    }

    private fun discoverHostViaUdp(): Pair<String, Int>? {
        var sock: DatagramSocket? = null
        return try {
            sock = DatagramSocket().apply {
                broadcast = true
                soTimeout = 650
            }
            val probe = "LUDO_DISCOVER:${channelConfig.topicPrefix}:$pairingCode".toByteArray(StandardCharsets.UTF_8)
            for (addr in collectBroadcastAddresses()) {
                try {
                    sock.send(DatagramPacket(probe, probe.size, addr, channelConfig.lanUdpPort))
                } catch (_: Throwable) {
                }
            }
            val buf = ByteArray(512)
            val resp = DatagramPacket(buf, buf.size)
            val deadline = System.currentTimeMillis() + 800
            while (System.currentTimeMillis() < deadline && !closed.get()) {
                sock.receive(resp)
                val txt = String(resp.data, 0, resp.length, StandardCharsets.UTF_8).trim()
                val parts = txt.split(':')
                if (parts.size == 4 && parts[0] == "LUDO_HOST" &&
                    parts[1] == channelConfig.topicPrefix && parts[2] == pairingCode
                ) {
                    val port = parts[3].toIntOrNull() ?: channelConfig.lanTcpPort
                    val hostIp = resp.address.hostAddress ?: continue
                    return hostIp to port
                }
            }
            null
        } catch (_: Throwable) {
            null
        } finally {
            try { sock?.close() } catch (_: Throwable) {}
        }
    }

    private fun connectLanTcp(hostIp: String, port: Int): Boolean {
        return try {
            val sock = Socket()
            sock.connect(InetSocketAddress(hostIp, port), 850)
            sock.tcpNoDelay = true
            val peer = TcpPeer(sock)
            peer.verified = true
            tcpPeers.add(peer)
            val hello = JSONObject()
                .put("type", "LAN_PING")
                .put("_code", pairingCode)
                .put("from", role.key)
                .put("senderId", selfId)
                .put("msgId", "lan_ping_${selfId}_${System.currentTimeMillis()}")
            peer.sendLine(hello.toString())
            notifyStatus()
            spawnTcpReader(peer, isHostSide = false)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun spawnTcpReader(peer: TcpPeer, isHostSide: Boolean) {
        val readerThread = Thread({
            try {
                val br = BufferedReader(InputStreamReader(peer.socket.getInputStream(), StandardCharsets.UTF_8))
                while (!closed.get() && !peer.socket.isClosed) {
                    val line = br.readLine() ?: break
                    val obj = try { JSONObject(line) } catch (_: Throwable) { continue }
                    if (isHostSide && !peer.verified) {
                        if (obj.optString("_code") == pairingCode) {
                            peer.verified = true
                            notifyStatus()
                        } else {
                            peer.closeQuietly()
                            break
                        }
                    }
                    if (obj.optString("type") == "LAN_PING") continue
                    handleIncomingRaw(line, "LAN Offline")
                }
            } catch (_: Throwable) {
            } finally {
                peer.closeQuietly()
                tcpPeers.remove(peer)
                notifyStatus()
            }
        }, "ludo-lan-read-${channelConfig.lanTcpPort}")
        lanThreads.add(readerThread)
        readerThread.start()
    }

    private fun collectBroadcastAddresses(): List<InetAddress> {
        val list = linkedSetOf<InetAddress>()
        try {
            list.add(InetAddress.getByName("255.255.255.255"))
        } catch (_: Throwable) {
        }
        try {
            val ifaces = Collections.list(NetworkInterface.getNetworkInterfaces())
            for (ni in ifaces) {
                if (!ni.isUp || ni.isLoopback) continue
                for (ia in ni.interfaceAddresses) {
                    ia.broadcast?.let { list.add(it) }
                }
            }
        } catch (_: Throwable) {
        }
        return list.toList()
    }

    private fun candidateGatewayIps(): List<String> {
        val ips = linkedSetOf("192.168.43.1", "192.168.49.1", "192.168.137.1", "192.168.1.1", "192.168.0.1")
        try {
            val ifaces = Collections.list(NetworkInterface.getNetworkInterfaces())
            for (ni in ifaces) {
                if (!ni.isUp || ni.isLoopback) continue
                for (ia in ni.interfaceAddresses) {
                    val addr = ia.address
                    if (addr is Inet4Address) {
                        val host = addr.hostAddress ?: continue
                        val parts = host.split('.')
                        if (parts.size == 4) {
                            ips.add("${parts[0]}.${parts[1]}.${parts[2]}.1")
                        }
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return ips.toList()
    }

    // ================= ONLINE INTERNET TRANSPORT (MQTT WSS) =================

    private fun startMqttConn(conn: MqttConn) {
        if (closed.get()) return
        val req = Request.Builder()
            .url(conn.url)
            .header("Sec-WebSocket-Protocol", "mqtt")
            .build()

        conn.ws = okHttp.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (closed.get()) {
                    webSocket.close(1000, null)
                    return
                }
                conn.buf = ByteArray(0)
                val cid = "lk_${selfId.take(6)}_${(100..999).random()}"
                webSocket.send(MqttCodec.encodeConnect(cid, 20).toByteString())
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (closed.get()) return
                conn.buf += bytes.toByteArray()
                val parsed = try {
                    MqttCodec.parseBuffer(conn.buf)
                } catch (_: Throwable) {
                    webSocket.close(1002, null)
                    return
                }
                conn.buf = parsed.rest

                for (pkt in parsed.packets) {
                    when (pkt) {
                        is MqttPacket.ConnAck -> {
                            if (pkt.returnCode == 0) {
                                conn.failCount = 0
                                conn.packetId = (conn.packetId % 60000) + 1
                                webSocket.send(MqttCodec.encodeSubscribe(conn.packetId, subTopic).toByteString())
                                conn.ready = true
                                notifyStatus()
                                startMqttPing(conn)
                            } else {
                                webSocket.close(1000, null)
                            }
                        }
                        is MqttPacket.Publish -> {
                            handleIncomingRaw(pkt.payload, conn.name)
                        }
                        else -> Unit
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                scheduleMqttReconnect(conn)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                scheduleMqttReconnect(conn)
            }
        })
    }

    private fun startMqttPing(conn: MqttConn) {
        conn.pingRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = object : Runnable {
            override fun run() {
                if (closed.get() || !conn.ready) return
                conn.ws?.send(MqttCodec.encodePingReq().toByteString())
                mainHandler.postDelayed(this, 12_000)
            }
        }
        conn.pingRunnable = r
        mainHandler.postDelayed(r, 12_000)
    }

    private fun scheduleMqttReconnect(conn: MqttConn) {
        conn.ready = false
        conn.pingRunnable?.let { mainHandler.removeCallbacks(it) }
        notifyStatus()
        if (!closed.get()) {
            conn.failCount = (conn.failCount + 1).coerceAtMost(4)
            val backoffMs = (2500L * conn.failCount).coerceAtMost(12_000L)
            mainHandler.postDelayed({ startMqttConn(conn) }, backoffMs)
        }
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        mainHandler.removeCallbacksAndMessages(null)
        try { udpSocket?.close() } catch (_: Throwable) {}
        try { tcpServer?.close() } catch (_: Throwable) {}
        tcpPeers.forEach { it.closeQuietly() }
        tcpPeers.clear()
        lanThreads.forEach { it.interrupt() }
        lanThreads.clear()
        lanWriteExecutor.shutdownNow()
        try {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        } catch (_: Throwable) {}

        for (conn in mqttConns) {
            conn.pingRunnable?.let { mainHandler.removeCallbacks(it) }
            try {
                if (conn.ready) conn.ws?.send(MqttCodec.encodeDisconnect().toByteString())
                conn.ws?.close(1000, null)
            } catch (_: Throwable) {
            }
        }
        okHttp.dispatcher.executorService.shutdown()
    }
}
