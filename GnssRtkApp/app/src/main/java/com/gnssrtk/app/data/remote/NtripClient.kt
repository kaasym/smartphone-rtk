package com.gnssrtk.app.data.remote

import android.util.Log
import com.gnssrtk.app.domain.model.NtripConfig
import com.gnssrtk.app.domain.model.NtripState
import com.gnssrtk.app.domain.model.NtripVersion
import com.gnssrtk.app.domain.model.SourceTableEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NtripClient @Inject constructor() {

    companion object {
        private const val TAG = "NtripClient"
    }

    private val _state = MutableStateFlow<NtripState>(NtripState.Disconnected)
    val state: StateFlow<NtripState> = _state.asStateFlow()

    private val _dataFlow = MutableSharedFlow<ByteArray>(extraBufferCapacity = 256)
    val dataFlow: Flow<ByteArray> = _dataFlow

    private var socket: Socket? = null
    private var outputStream: OutputStream? = null

    @Volatile
    private var running = false

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun connect(config: NtripConfig) = withContext(Dispatchers.IO) {
        disconnect()
        running = true
        _state.value = NtripState.Connecting

        if (config.ntripVersion == NtripVersion.TCP_DIRECT) {
            connectTcpDirect(config)
            return@withContext
        }

        Log.i(TAG, "Connecting to ${config.host}:${config.port}/${config.mountpoint}")

        try {
            val sock = Socket()
            sock.connect(InetSocketAddress(config.host, config.port), config.timeout * 1000)
            sock.soTimeout = 30_000 // 120s read timeout - RTCM data can arrive infrequently
            sock.keepAlive = true
            socket = sock
            outputStream = sock.getOutputStream()
            Log.i(TAG, "Socket connected to ${config.host}:${config.port}")

            val request = buildNtripRequest(config)
            Log.i(TAG, "Sending request:\n$request")
            outputStream?.write(request.toByteArray())
            outputStream?.flush()

            val input = BufferedInputStream(sock.getInputStream())
            val headerResponse = readHttpResponse(input)
            Log.i(TAG, "NTRIP response: $headerResponse")

            if (!isValidResponse(headerResponse)) {
                val msg = "Server rejected: ${headerResponse.take(200)}"
                Log.e(TAG, msg)
                _state.value = NtripState.Error(msg)
                disconnect()
                return@withContext
            }

            _state.value = NtripState.Connected(config.mountpoint)
            Log.i(TAG, "Connected! Reading RTCM stream...")

            val buffer = ByteArray(4096)
            while (running && coroutineContext.isActive) {
                try {
                    val bytesRead = input.read(buffer)
                    if (bytesRead == -1) {
                        Log.w(TAG, "Connection closed by server")
                        _state.value = NtripState.Error("Connection closed by server")
                        break
                    }
                    if (bytesRead > 0) {
                        val data = buffer.copyOf(bytesRead)
                        _dataFlow.emit(data)
                    }
                } catch (e: SocketTimeoutException) {
                    // Timeout is not fatal — RTCM data may arrive infrequently
                    Log.d(TAG, "Read timeout, waiting for data...")
                    continue
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "NTRIP connection error: ${e.javaClass.simpleName}: ${e.message}", e)
            if (running) {
                _state.value = NtripState.Error("${e.javaClass.simpleName}: ${e.message}")
            }
        } finally {
            closeSocket()
            if (_state.value is NtripState.Connected) {
                _state.value = NtripState.Disconnected
            }
        }
    }

    private suspend fun connectTcpDirect(config: NtripConfig) = withContext(Dispatchers.IO) {
        Log.i(TAG, "TCP Direct connecting to ${config.host}:${config.port}")
        try {
            val sock = Socket()
            sock.connect(InetSocketAddress(config.host, config.port), config.timeout * 1000)
            sock.soTimeout = 30_000
            sock.keepAlive = true
            socket = sock
            outputStream = sock.getOutputStream()

            _state.value = NtripState.Connected("TCP:${config.port}")
            Log.i(TAG, "TCP Direct connected! Reading RTCM stream...")

            val input = BufferedInputStream(sock.getInputStream())
            val buffer = ByteArray(4096)
            while (running && coroutineContext.isActive) {
                try {
                    val bytesRead = input.read(buffer)
                    if (bytesRead == -1) {
                        Log.w(TAG, "TCP connection closed")
                        _state.value = NtripState.Error("Connection closed")
                        break
                    }
                    if (bytesRead > 0) {
                        _dataFlow.emit(buffer.copyOf(bytesRead))
                    }
                } catch (e: SocketTimeoutException) {
                    Log.d(TAG, "TCP read timeout, waiting...")
                    continue
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "TCP Direct error: ${e.message}", e)
            if (running) {
                _state.value = NtripState.Error("${e.javaClass.simpleName}: ${e.message}")
            }
        } finally {
            closeSocket()
            if (_state.value is NtripState.Connected) {
                _state.value = NtripState.Disconnected
            }
        }
    }

    fun sendGga(gga: String) {
        try {
            outputStream?.write(gga.toByteArray())
            outputStream?.flush()
            Log.d(TAG, "GGA sent: ${gga.trim()}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send GGA: ${e.message}")
        }
    }

    suspend fun disconnect() {
        running = false
        closeSocket()
        _state.value = NtripState.Disconnected
    }

    private fun closeSocket() {
        try {
            outputStream?.close()
            socket?.close()
        } catch (_: Exception) {}
        outputStream = null
        socket = null
    }

    suspend fun fetchSourceTable(host: String, port: Int): List<SourceTableEntry> =
        withContext(Dispatchers.IO) {
            try {
                Log.i(TAG, "Fetching source table from $host:$port")
                val request = Request.Builder()
                    .url("http://$host:$port/")
                    .header("User-Agent", "NTRIP GnssRtkApp/1.0")
                    .header("Ntrip-Version", "Ntrip/2.0")
                    .build()

                val response = httpClient.newCall(request).execute()
                val body = response.body?.string() ?: return@withContext emptyList()
                val entries = parseSourceTable(body)
                Log.i(TAG, "Source table: ${entries.size} mountpoints found")
                entries
            } catch (e: Exception) {
                Log.e(TAG, "Failed to fetch source table: ${e.message}", e)
                emptyList()
            }
        }

    private fun buildNtripRequest(config: NtripConfig): String {
        val sb = StringBuilder()
        when (config.ntripVersion) {
            NtripVersion.V1, NtripVersion.AUTO, NtripVersion.TCP_DIRECT -> {
                sb.append("GET /${config.mountpoint} HTTP/1.0\r\n")
                sb.append("User-Agent: NTRIP GnssRtkApp/1.0\r\n")
            }
            NtripVersion.V2 -> {
                sb.append("GET /${config.mountpoint} HTTP/1.1\r\n")
                sb.append("Host: ${config.host}:${config.port}\r\n")
                sb.append("Ntrip-Version: Ntrip/2.0\r\n")
                sb.append("User-Agent: NTRIP GnssRtkApp/1.0\r\n")
            }
        }
        sb.append("Accept: */*\r\n")

        if (config.username.isNotEmpty()) {
            val credentials = Base64.getEncoder()
                .encodeToString("${config.username}:${config.password}".toByteArray())
            sb.append("Authorization: Basic $credentials\r\n")
        }
        sb.append("\r\n")
        return sb.toString()
    }

    private fun readHttpResponse(input: BufferedInputStream): String {
        val sb = StringBuilder()
        var prev = 0
        var count = 0
        var foundFirstLine = false
        while (count < 4096) {
            val b = input.read()
            if (b == -1) break
            sb.append(b.toChar())
            count++
            if (prev == '\r'.code && b == '\n'.code) {
                // Check for end of headers: \r\n\r\n or first \r\n for ICY responses
                if (sb.endsWith("\r\n\r\n")) break
                if (!foundFirstLine) {
                    foundFirstLine = true
                    val firstLine = sb.toString().trim()
                    // str2str sends only "ICY 200 OK\r\n" with no further headers
                    if (firstLine.startsWith("ICY", ignoreCase = true)) {
                        Log.i(TAG, "ICY response detected, no further headers expected")
                        break
                    }
                }
            }
            prev = b
        }
        return sb.toString()
    }

    private fun isValidResponse(response: String): Boolean {
        return response.contains("ICY 200 OK", ignoreCase = true) ||
                response.contains("HTTP/1.1 200", ignoreCase = true) ||
                response.contains("HTTP/1.0 200", ignoreCase = true)
    }

    private fun parseSourceTable(body: String): List<SourceTableEntry> {
        return body.lines()
            .filter { it.startsWith("STR;") }
            .mapNotNull { line ->
                val parts = line.split(";")
                if (parts.size >= 10) {
                    SourceTableEntry(
                        type = parts[0],
                        mountpoint = parts[1],
                        identifier = parts.getOrElse(2) { "" },
                        format = parts.getOrElse(3) { "" },
                        formatDetails = parts.getOrElse(4) { "" },
                        carrier = parts.getOrElse(5) { "0" }.toIntOrNull() ?: 0,
                        navSystem = parts.getOrElse(6) { "" },
                        network = parts.getOrElse(7) { "" },
                        country = parts.getOrElse(8) { "" },
                        latitude = parts.getOrElse(9) { "0" }.toDoubleOrNull() ?: 0.0,
                        longitude = parts.getOrElse(10) { "0" }.toDoubleOrNull() ?: 0.0,
                        nmea = parts.getOrElse(11) { "0" } == "1",
                        solution = parts.getOrElse(12) { "" },
                        generator = parts.getOrElse(13) { "" },
                        compression = parts.getOrElse(14) { "" },
                        authentication = parts.getOrElse(15) { "N" },
                        fee = parts.getOrElse(16) { "N" } == "Y",
                        bitrate = parts.getOrElse(17) { "0" }.toIntOrNull() ?: 0
                    )
                } else null
            }
    }
}
