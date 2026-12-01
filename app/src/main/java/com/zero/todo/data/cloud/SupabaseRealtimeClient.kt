package com.zero.todo.data.cloud

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.OutputStream
import java.net.Socket
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

internal object SupabaseRealtimeProtocol {
    fun buildWebSocketUri(baseUrl: String, publishableKey: String): URI? {
        if (baseUrl.isBlank() || publishableKey.isBlank()) return null
        val parsed = runCatching { URI(baseUrl.trim()) }.getOrNull() ?: return null
        val wsScheme = when (parsed.scheme?.lowercase()) {
            "https" -> "wss"
            "http" -> "ws"
            "wss", "ws" -> parsed.scheme.lowercase()
            else -> return null
        }
        val host = parsed.host ?: return null
        val port = parsed.port
        return URI(wsScheme, null, host, port, "/realtime/v1/websocket", "apikey=$publishableKey&vsn=1.0.0", null)
    }

    fun buildJoinMessage(ref: String, accessToken: String): String =
        JSONObject()
            .put("topic", "realtime:public:zero_sync_signals")
            .put("event", "phx_join")
            .put(
                "payload",
                JSONObject()
                    .put(
                        "config",
                        JSONObject()
                            .put("broadcast", JSONObject().put("self", false))
                            .put("presence", JSONObject().put("key", ""))
                            .put(
                                "postgres_changes",
                                JSONArray().put(
                                    JSONObject()
                                        .put("event", "*")
                                        .put("schema", "public")
                                        .put("table", "zero_sync_signals")
                                )
                            )
                    )
                    .put("access_token", accessToken)
            )
            .put("ref", ref)
            .toString()

    fun buildHeartbeatMessage(ref: String): String =
        JSONObject()
            .put("topic", "phoenix")
            .put("event", "heartbeat")
            .put("payload", JSONObject())
            .put("ref", ref)
            .toString()

    fun isJoinOk(rawJson: String, joinRef: String): Boolean {
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return false
        if (obj.optString("event") != "phx_reply") return false
        if (obj.optString("ref") != joinRef) return false
        return obj.optJSONObject("payload")?.optString("status") == "ok"
    }

    fun isSyncSignalEvent(rawJson: String): Boolean {
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return false
        val event = obj.optString("event")
        if (event == "postgres_changes") return true
        if (event in setOf("INSERT", "UPDATE", "DELETE")) {
            val table = obj.optJSONObject("payload")?.optString("table")
            return table.isNullOrEmpty() || table == "zero_sync_signals"
        }
        return false
    }

    fun computeAcceptKey(clientKey: String): String {
        val digest = MessageDigest.getInstance("SHA-1")
            .digest((clientKey + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray(Charsets.US_ASCII))
        return Base64.getEncoder().encodeToString(digest)
    }

    fun encodeMaskedFrame(opcode: Int, payload: ByteArray, maskKey: ByteArray): ByteArray {
        require(maskKey.size == 4)
        val out = ByteArrayOutputStream()
        out.write(0x80 or (opcode and 0x0F))
        val len = payload.size
        when {
            len <= 125 -> out.write(0x80 or len)
            len <= 65535 -> {
                out.write(0x80 or 126)
                out.write((len shr 8) and 0xFF)
                out.write(len and 0xFF)
            }
            else -> {
                out.write(0x80 or 127)
                for (shift in 56 downTo 0 step 8) {
                    out.write(((len.toLong() shr shift) and 0xFF).toInt())
                }
            }
        }
        out.write(maskKey)
        for (i in payload.indices) {
            out.write(payload[i].toInt() xor maskKey[i % 4].toInt())
        }
        return out.toByteArray()
    }
}

/**
 * Lightweight foreground-only Supabase Realtime WebSocket listener (RFC 6455 + Phoenix v1).
 * Connects only while the coroutine scope is active (e.g. lifecycle STARTED) and disconnects on exit.
 */
internal class SupabaseRealtimeClient(
    private val baseUrl: String,
    private val publishableKey: String,
    private val accessTokenProvider: suspend () -> String?,
    private val onConnectionChanged: (Boolean) -> Unit,
    private val onSignal: () -> Unit
) {
    private val random = SecureRandom()

    suspend fun runForever() {
        var backoffMs = 3_000L
        try {
            while (true) {
                val uri = SupabaseRealtimeProtocol.buildWebSocketUri(baseUrl, publishableKey) ?: return
                val token = accessTokenProvider()
                if (token.isNullOrBlank()) {
                    onConnectionChanged(false)
                    delay(backoffMs)
                    backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
                    continue
                }
                val sessionStart = System.currentTimeMillis()
                try {
                    connectOnce(uri, token)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Best-effort foreground signal channel; polling fallback remains active.
                } finally {
                    onConnectionChanged(false)
                }
                val livedMs = System.currentTimeMillis() - sessionStart
                backoffMs = if (livedMs > 30_000L) 3_000L else (backoffMs * 2).coerceAtMost(30_000L)
                delay(backoffMs)
            }
        } finally {
            onConnectionChanged(false)
        }
    }

    private suspend fun connectOnce(uri: URI, token: String) = withContext(Dispatchers.IO) {
        val defaultPort = if (uri.scheme == "wss") 443 else 80
        val port = if (uri.port > 0) uri.port else defaultPort
        val socket: Socket = if (uri.scheme == "wss") {
            (SSLSocketFactory.getDefault().createSocket(uri.host, port) as SSLSocket).apply {
                soTimeout = 70_000
                startHandshake()
            }
        } else {
            Socket(uri.host, port).apply { soTimeout = 70_000 }
        }

        try {
            coroutineScope {
                val cancellationCloser = launch {
                    try {
                        while (isActive) delay(5_000L)
                    } finally {
                        runCatching { socket.close() }
                    }
                }
                try {
                    val out = socket.getOutputStream()
                    val input = DataInputStream(socket.getInputStream())
                    val keyBytes = ByteArray(16).also(random::nextBytes)
                    val wsKey = Base64.getEncoder().encodeToString(keyBytes)
                    val pathWithQuery = buildString {
                        append(uri.rawPath ?: "/")
                        if (!uri.rawQuery.isNullOrBlank()) append('?').append(uri.rawQuery)
                    }
                    val hostHeader = if (uri.port > 0) "${uri.host}:$port" else uri.host
                    val handshake = buildString {
                        append("GET $pathWithQuery HTTP/1.1\r\n")
                        append("Host: $hostHeader\r\n")
                        append("Upgrade: websocket\r\n")
                        append("Connection: Upgrade\r\n")
                        append("Sec-WebSocket-Key: $wsKey\r\n")
                        append("Sec-WebSocket-Version: 13\r\n\r\n")
                    }
                    out.write(handshake.toByteArray(Charsets.US_ASCII))
                    out.flush()

                    val statusLine = readHttpLine(input) ?: error("Handshake EOF")
                    check(statusLine.contains(" 101 ")) { "Unexpected status: $statusLine" }
                    var acceptHeader: String? = null
                    while (true) {
                        val line = readHttpLine(input) ?: break
                        if (line.isEmpty()) break
                        val colon = line.indexOf(':')
                        if (colon > 0 && line.substring(0, colon).trim().equals("Sec-WebSocket-Accept", ignoreCase = true)) {
                            acceptHeader = line.substring(colon + 1).trim()
                        }
                    }
                    check(acceptHeader == SupabaseRealtimeProtocol.computeAcceptKey(wsKey)) { "Invalid WebSocket accept" }

                    val joinRef = "1"
                    var nextRef = 2
                    sendTextFrame(out, SupabaseRealtimeProtocol.buildJoinMessage(joinRef, token))

                    val heartbeatJob = launch(Dispatchers.IO) {
                        while (isActive) {
                            delay(25_000L)
                            val hb = SupabaseRealtimeProtocol.buildHeartbeatMessage((nextRef++).toString())
                            synchronized(out) { sendTextFrame(out, hb) }
                        }
                    }

                    try {
                        val fragmentBuffer = ByteArrayOutputStream()
                        var fragmentOpcode = -1
                        while (isActive) {
                            val b0 = input.readUnsignedByte()
                            val b1 = input.readUnsignedByte()
                            val fin = (b0 and 0x80) != 0
                            val opcode = b0 and 0x0F
                            val masked = (b1 and 0x80) != 0
                            var payloadLen = (b1 and 0x7F).toLong()
                            if (payloadLen == 126L) {
                                payloadLen = input.readUnsignedShort().toLong()
                            } else if (payloadLen == 127L) {
                                payloadLen = input.readLong()
                            }
                            if (payloadLen < 0 || payloadLen > 4 * 1024 * 1024) error("Frame too large")
                            val mask = if (masked) ByteArray(4).also { input.readFully(it) } else null
                            val payload = ByteArray(payloadLen.toInt()).also { input.readFully(it) }
                            if (mask != null) {
                                for (i in payload.indices) {
                                    payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
                                }
                            }

                            when (opcode) {
                                0x8 -> break // Close
                                0x9 -> synchronized(out) { sendControlFrame(out, 0xA, payload) } // Ping -> Pong
                                0xA -> Unit // Pong
                                0x1, 0x0 -> {
                                    if (opcode == 0x1) {
                                        fragmentBuffer.reset()
                                        fragmentOpcode = opcode
                                    }
                                    if (fragmentOpcode == 0x1) {
                                        fragmentBuffer.write(payload)
                                        if (fin) {
                                            val text = fragmentBuffer.toString(Charsets.UTF_8.name())
                                            fragmentBuffer.reset()
                                            fragmentOpcode = -1
                                            if (SupabaseRealtimeProtocol.isJoinOk(text, joinRef)) {
                                                onConnectionChanged(true)
                                            }
                                            if (SupabaseRealtimeProtocol.isSyncSignalEvent(text)) {
                                                onSignal()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } finally {
                        heartbeatJob.cancel()
                    }
                } finally {
                    cancellationCloser.cancel()
                }
            }
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun readHttpLine(input: DataInputStream): String? {
        val bytes = ByteArrayOutputStream()
        var prev = -1
        while (true) {
            val ch = input.read()
            if (ch == -1) return if (bytes.size() == 0) null else bytes.toString(Charsets.US_ASCII.name())
            if (ch == '\n'.code) {
                val raw = bytes.toByteArray()
                val len = if (prev == '\r'.code && raw.isNotEmpty()) raw.size - 1 else raw.size
                return String(raw, 0, len, Charsets.US_ASCII)
            }
            bytes.write(ch)
            prev = ch
        }
    }

    private fun sendTextFrame(out: OutputStream, text: String) {
        sendControlFrame(out, 0x1, text.toByteArray(Charsets.UTF_8))
    }

    private fun sendControlFrame(out: OutputStream, opcode: Int, payload: ByteArray) {
        val mask = ByteArray(4).also(random::nextBytes)
        out.write(SupabaseRealtimeProtocol.encodeMaskedFrame(opcode, payload, mask))
        out.flush()
    }
}
