package me.magnum.melonds.multiplayer

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Tunnels local Nintendo DS Wi-Fi / LAN wireless packets and room announcements over
 * SGW Relay (https://stormgamesworld.ru/api/emulator/netplay, mode="local_over_internet")
 * and bridges them directly into MultiplayerSession via local UDP loopback sockets.
 */
object StormLocalOverInternetBridge {

    const val DEFAULT_ENDPOINT = "https://stormgamesworld.ru/api/emulator/netplay"
    const val EMULATOR_NAME = "STORM DS"
    const val MODE_LOCAL_OVER_INTERNET = "local_over_internet"
    const val DS_LAN_PORT = 7064

    private const val PACKET_KIND_CONTROL: Byte = 0x01
    private const val PACKET_KIND_UDP_DATA: Byte = 0x02
    private const val HEARTBEAT_INTERVAL_MS = 4_000L
    private const val CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val B64_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    data class InternetRoom(
        val roomCode: String,
        val gameTitle: String,
        val hostPeerId: String,
        val playerCount: Int,
        val maxPlayers: Int,
    )

    fun interface HttpTransport {
        fun postJson(url: String, jsonBody: String): String
    }

    private object DefaultHttpTransport : HttpTransport {
        override fun postJson(url: String, jsonBody: String): String {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
            }
            return try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(jsonBody)
                    writer.flush()
                }
                val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
                if (stream == null) "" else BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
    }

    private val jsonParser = Json { ignoreUnknownKeys = true; isLenient = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val seqCounter = AtomicLong(0L)
    private val lastPulledSeq = AtomicLong(0L)
    private val running = AtomicBoolean(false)

    private val mutableInternetRooms = MutableStateFlow<List<InternetRoom>>(emptyList())
    val internetRooms: StateFlow<List<InternetRoom>> = mutableInternetRooms.asStateFlow()

    @Volatile
    var transport: HttpTransport = DefaultHttpTransport

    @Volatile
    var endpointUrl: String = DEFAULT_ENDPOINT

    @Volatile
    var active: Boolean = false
        private set

    @Volatile
    var isHost: Boolean = false
        private set

    @Volatile
    var activeRoomCode: String = ""
        private set

    @Volatile
    var activePeerId: String = ""
        private set

    @Volatile
    var hostPeerId: String = ""
        private set

    private var pullJob: Job? = null
    private var guestBridgeJob: Job? = null
    private var guestRelaySocket: DatagramSocket? = null
    @Volatile
    private var guestEnetPort: Int = 0
    private val hostPeerSockets = ConcurrentHashMap<String, DatagramSocket>()
    private val hostPeerJobs = ConcurrentHashMap<String, Job>()

    private var onControlMessage: ((senderPeerId: String, jsonLine: String) -> Unit)? = null

    fun newRoomCode(): String {
        val random = SecureRandom()
        return (1..4).map { CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)] }.joinToString("")
    }

    fun newPeerId(prefix: String = "ds"): String {
        val random = SecureRandom()
        val suffix = (1..8).map { CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)] }.joinToString("")
        return "$prefix-$suffix"
    }

    fun encodeEnvelope(kind: Byte, payload: ByteArray): String {
        val buf = ByteArray(1 + payload.size)
        buf[0] = kind
        if (payload.isNotEmpty()) {
            System.arraycopy(payload, 0, buf, 1, payload.size)
        }
        return base64Encode(buf)
    }

    fun decodeEnvelope(base64Text: String): Pair<Byte, ByteArray>? {
        val raw = base64Decode(base64Text) ?: return null
        if (raw.isEmpty()) return null
        return raw[0] to raw.copyOfRange(1, raw.size)
    }

    fun listRooms(): List<InternetRoom> {
        val body = buildJsonObject {
            put("action", "LIST_ROOMS")
            put("emulator", EMULATOR_NAME)
            put("mode", MODE_LOCAL_OVER_INTERNET)
        }.toString()
        val obj = runCatching { parseObject(transport.postJson(endpointUrl, body)) }.getOrNull() ?: return emptyList()
        val arr = obj["rooms"]?.jsonArray ?: return emptyList()
        val rooms = arr.mapNotNull { el ->
            val item = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val code = item.str("roomCode").ifBlank { item.str("room_code") }
            if (code.isBlank()) return@mapNotNull null
            InternetRoom(
                roomCode = code,
                gameTitle = item.str("gameTitle").ifBlank { item.str("game_title") },
                hostPeerId = item.str("hostPeerId").ifBlank { item.str("host_peer_id") },
                playerCount = item.int("playerCount") ?: item.int("player_count") ?: 1,
                maxPlayers = item.int("maxPlayers") ?: item.int("max_players") ?: 8,
            )
        }
        mutableInternetRooms.value = rooms
        return rooms
    }

    fun refreshRoomsAsync() {
        scope.launch { runCatching { listRooms() } }
    }

    fun createAndStartHost(
        roomCode: String,
        gameTitle: String,
        maxPlayers: Int,
        controlHandler: (senderPeerId: String, jsonLine: String) -> Unit,
    ): Boolean {
        stop()
        val peerId = newPeerId("dshost")
        val body = buildJsonObject {
            put("action", "CREATE_ROOM")
            put("emulator", EMULATOR_NAME)
            put("mode", MODE_LOCAL_OVER_INTERNET)
            put("roomCode", roomCode)
            put("gameTitle", gameTitle)
            put("maxPlayers", maxPlayers.coerceIn(2, 16))
            put("hostPeerId", peerId)
        }.toString()
        val resp = runCatching { parseObject(transport.postJson(endpointUrl, body)) }.getOrNull() ?: return false
        if (resp["ok"]?.jsonPrimitive?.booleanOrNull != true) return false

        active = true
        isHost = true
        activeRoomCode = roomCode
        activePeerId = peerId
        hostPeerId = peerId
        onControlMessage = controlHandler
        seqCounter.set(0L)
        lastPulledSeq.set(0L)
        running.set(true)
        startPullLoop()
        return true
    }

    fun prepareGuestSocketAndJoin(
        roomCode: String,
        knownHostPeerId: String = "",
        controlHandler: (senderPeerId: String, jsonLine: String) -> Unit,
    ): Boolean {
        stop()
        val sock = runCatching {
            DatagramSocket(null).apply {
                reuseAddress = true
                soTimeout = 200
                bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), DS_LAN_PORT))
            }
        }.getOrNull() ?: return false

        val peerId = newPeerId("dsguest")
        val body = buildJsonObject {
            put("action", "JOIN_ROOM")
            put("roomCode", roomCode)
            put("guestPeerId", peerId)
        }.toString()
        val resp = runCatching { parseObject(transport.postJson(endpointUrl, body)) }.getOrNull()
        if (resp == null || resp["ok"]?.jsonPrimitive?.booleanOrNull != true) {
            runCatching { sock.close() }
            return false
        }

        val resolvedHost = resp.str("hostPeerId").ifBlank { knownHostPeerId }
        guestRelaySocket = sock
        guestEnetPort = 0
        active = true
        isHost = false
        activeRoomCode = roomCode
        activePeerId = peerId
        hostPeerId = resolvedHost
        onControlMessage = controlHandler
        seqCounter.set(0L)
        lastPulledSeq.set(0L)
        running.set(true)
        startGuestUdpReadLoop(sock)
        startPullLoop()
        return true
    }

    fun sendControlMessage(jsonLine: String, targetPeerId: String? = null) {
        if (!active || activeRoomCode.isBlank() || activePeerId.isBlank()) return
        val encoded = encodeEnvelope(PACKET_KIND_CONTROL, jsonLine.toByteArray(Charsets.UTF_8))
        pushEncoded(encoded, targetPeerId)
    }

    fun stop() {
        val wasHost = isHost
        val code = activeRoomCode
        val peer = activePeerId

        running.set(false)
        active = false
        isHost = false
        activeRoomCode = ""
        activePeerId = ""
        hostPeerId = ""
        onControlMessage = null

        pullJob?.cancel()
        pullJob = null
        guestBridgeJob?.cancel()
        guestBridgeJob = null
        runCatching { guestRelaySocket?.close() }
        guestRelaySocket = null
        guestEnetPort = 0

        hostPeerJobs.values.forEach { it.cancel() }
        hostPeerJobs.clear()
        hostPeerSockets.values.forEach { runCatching { it.close() } }
        hostPeerSockets.clear()

        if (wasHost && code.isNotBlank() && peer.isNotBlank()) {
            scope.launch {
                val body = buildJsonObject {
                    put("action", "CLOSE_ROOM")
                    put("roomCode", code)
                    put("hostPeerId", peer)
                }.toString()
                runCatching { transport.postJson(endpointUrl, body) }
            }
        }
    }

    private fun startGuestUdpReadLoop(sock: DatagramSocket) {
        guestBridgeJob = scope.launch {
            val buf = ByteArray(4096)
            val packet = DatagramPacket(buf, buf.size)
            while (isActive && running.get()) {
                val received = try {
                    sock.receive(packet)
                    true
                } catch (_: SocketTimeoutException) {
                    false
                } catch (_: Throwable) {
                    break
                }
                if (!received || packet.length <= 0) continue
                guestEnetPort = packet.port
                val bytes = packet.data.copyOfRange(0, packet.length)
                val encoded = encodeEnvelope(PACKET_KIND_UDP_DATA, bytes)
                pushEncoded(encoded, hostPeerId.takeIf { it.isNotBlank() })
            }
        }
    }

    private fun getOrCreateHostPeerSocket(guestPeerId: String): DatagramSocket? {
        hostPeerSockets[guestPeerId]?.let { return it }
        val sock = runCatching {
            DatagramSocket(0, InetAddress.getByName("127.0.0.1")).apply {
                soTimeout = 200
            }
        }.getOrNull() ?: return null
        val prev = hostPeerSockets.putIfAbsent(guestPeerId, sock)
        if (prev != null) {
            runCatching { sock.close() }
            return prev
        }
        hostPeerJobs[guestPeerId] = scope.launch {
            val buf = ByteArray(4096)
            val packet = DatagramPacket(buf, buf.size)
            while (isActive && running.get()) {
                val received = try {
                    sock.receive(packet)
                    true
                } catch (_: SocketTimeoutException) {
                    false
                } catch (_: Throwable) {
                    break
                }
                if (!received || packet.length <= 0) continue
                val bytes = packet.data.copyOfRange(0, packet.length)
                val encoded = encodeEnvelope(PACKET_KIND_UDP_DATA, bytes)
                pushEncoded(encoded, guestPeerId)
            }
        }
        return sock
    }

    private fun startPullLoop() {
        pullJob = scope.launch {
            var lastHeartbeatMs = 0L
            val lanHostAddress = InetAddress.getByName("127.0.0.1")
            while (isActive && running.get()) {
                val code = activeRoomCode
                val peer = activePeerId
                if (code.isBlank() || peer.isBlank()) break
                val now = System.currentTimeMillis()
                if (now - lastHeartbeatMs >= HEARTBEAT_INTERVAL_MS) {
                    val hb = buildJsonObject {
                        put("action", "HEARTBEAT")
                        put("roomCode", code)
                        put("peerId", peer)
                    }.toString()
                    runCatching { transport.postJson(endpointUrl, hb) }
                    lastHeartbeatMs = now
                }
                val after = lastPulledSeq.get()
                val pullBody = buildJsonObject {
                    put("action", "RELAY_PULL")
                    put("roomCode", code)
                    put("peerId", peer)
                    put("afterSeq", after)
                }.toString()
                val resp = runCatching { parseObject(transport.postJson(endpointUrl, pullBody)) }.getOrNull()
                val arr = resp?.get("packets")?.jsonArray
                var maxSeq = after
                var gotPackets = false
                if (arr != null) {
                    for (el in arr) {
                        val item = runCatching { el.jsonObject }.getOrNull() ?: continue
                        val seq = item["seq"]?.jsonPrimitive?.longOrNull ?: continue
                        if (seq > maxSeq) maxSeq = seq
                        val sender = item.str("senderPeerId").ifBlank { item.str("sender_peer_id") }
                        if (sender == peer) continue
                        val decoded = decodeEnvelope(item.str("payload")) ?: continue
                        gotPackets = true
                        when (decoded.first) {
                            PACKET_KIND_CONTROL -> {
                                val line = String(decoded.second, Charsets.UTF_8)
                                onControlMessage?.invoke(sender, line)
                            }
                            PACKET_KIND_UDP_DATA -> {
                                if (isHost) {
                                    val peerSock = getOrCreateHostPeerSocket(sender)
                                    if (peerSock != null) {
                                        runCatching {
                                            peerSock.send(DatagramPacket(decoded.second, decoded.second.size, lanHostAddress, DS_LAN_PORT))
                                        }
                                    }
                                } else {
                                    val port = guestEnetPort
                                    val gSock = guestRelaySocket
                                    if (gSock != null && port > 0) {
                                        runCatching {
                                            gSock.send(DatagramPacket(decoded.second, decoded.second.size, lanHostAddress, port))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (maxSeq > after) {
                        lastPulledSeq.set(maxSeq)
                    }
                }
                delay(if (gotPackets) 15L else 40L)
            }
        }
    }

    private fun pushEncoded(encodedPayload: String, targetPeerId: String?) {
        val code = activeRoomCode
        val sender = activePeerId
        if (code.isBlank() || sender.isBlank()) return
        val seq = seqCounter.incrementAndGet()
        val body = buildJsonObject {
            put("action", "RELAY_PUSH")
            put("roomCode", code)
            put("senderPeerId", sender)
            if (!targetPeerId.isNullOrBlank()) {
                put("targetPeerId", targetPeerId)
            }
            put("seq", seq)
            put("payload", encodedPayload)
        }.toString()
        scope.launch {
            runCatching { transport.postJson(endpointUrl, body) }
        }
    }

    private fun parseObject(raw: String): JsonObject? {
        if (raw.isBlank()) return null
        return runCatching { jsonParser.parseToJsonElement(raw).jsonObject }.getOrNull()
    }

    private fun JsonObject.str(key: String): String =
        runCatching { this[key]?.jsonPrimitive?.content }.getOrNull().orEmpty()

    private fun JsonObject.int(key: String): Int? =
        runCatching { this[key]?.jsonPrimitive?.intOrNull }.getOrNull()

    internal fun base64Encode(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val sb = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val has1 = i + 1 < data.size
            val has2 = i + 2 < data.size
            val b1 = if (has1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (has2) data[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(B64_CHARS[(triple ushr 18) and 0x3F])
            sb.append(B64_CHARS[(triple ushr 12) and 0x3F])
            sb.append(if (has1) B64_CHARS[(triple ushr 6) and 0x3F] else '=')
            sb.append(if (has2) B64_CHARS[triple and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }

    internal fun base64Decode(text: String): ByteArray? {
        val clean = text.trim().filter { !it.isWhitespace() }
        if (clean.isEmpty()) return ByteArray(0)
        if (clean.length % 4 != 0) return null
        val out = ArrayList<Byte>((clean.length / 4) * 3)
        var i = 0
        while (i < clean.length) {
            val c0 = decodeB64Char(clean[i])
            val c1 = decodeB64Char(clean[i + 1])
            if (c0 < 0 || c1 < 0) return null
            val ch2 = clean[i + 2]
            val ch3 = clean[i + 3]
            val c2 = if (ch2 == '=') 0 else decodeB64Char(ch2)
            val c3 = if (ch3 == '=') 0 else decodeB64Char(ch3)
            if (c2 < 0 || c3 < 0) return null
            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            out.add(((triple ushr 16) and 0xFF).toByte())
            if (ch2 != '=') out.add(((triple ushr 8) and 0xFF).toByte())
            if (ch3 != '=') out.add((triple and 0xFF).toByte())
            i += 4
        }
        return out.toByteArray()
    }

    private fun decodeB64Char(ch: Char): Int = when (ch) {
        in 'A'..'Z' -> ch - 'A'
        in 'a'..'z' -> ch - 'a' + 26
        in '0'..'9' -> ch - '0' + 52
        '+' -> 62
        '/' -> 63
        else -> -1
    }
}
