package com.gnssrtk.app.domain.usecase

import com.gnssrtk.app.domain.model.RtcmFrame
import com.gnssrtk.app.domain.model.RtcmStats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ParseRtcmStreamUseCase @Inject constructor() {

    private val buffer = ByteArray(4096)
    private var bufferPos = 0
    private var startTime = System.currentTimeMillis()

    private val _stats = MutableStateFlow(RtcmStats())
    val stats: StateFlow<RtcmStats> = _stats.asStateFlow()

    private var totalBytes = 0L
    private var totalFrames = 0
    private val messageCounts = mutableMapOf<Int, Int>()
    private var lastUpdateTime = System.currentTimeMillis()

    fun parse(data: ByteArray): List<RtcmFrame> {
        val frames = mutableListOf<RtcmFrame>()
        totalBytes += data.size

        for (byte in data) {
            if (bufferPos >= buffer.size) {
                timber.log.Timber.w("RTCM parser buffer overflow — resetting (data loss)")
                bufferPos = 0
            }
            buffer[bufferPos++] = byte

            if (bufferPos >= 3) {
                // Check for RTCM3 preamble at start
                if (buffer[0] != 0xD3.toByte()) {
                    // Shift: try to find 0xD3
                    val idx = findPreamble()
                    if (idx < 0) {
                        bufferPos = 0
                        continue
                    }
                    // Shift buffer to preamble
                    System.arraycopy(buffer, idx, buffer, 0, bufferPos - idx)
                    bufferPos -= idx
                }

                if (bufferPos >= 3) {
                    val length = ((buffer[1].toInt() and 0x03) shl 8) or
                            (buffer[2].toInt() and 0xFF)
                    val totalLength = 3 + length + 3 // header + data + CRC

                    if (totalLength > 1029) {
                        // Invalid frame, skip preamble
                        System.arraycopy(buffer, 1, buffer, 0, bufferPos - 1)
                        bufferPos--
                        continue
                    }

                    if (bufferPos >= totalLength) {
                        val frameData = buffer.copyOf(totalLength)

                        if (verifyCrc24q(frameData, totalLength)) {
                            val messageType = ((frameData[3].toInt() and 0xFF) shl 4) or
                                    ((frameData[4].toInt() and 0xF0) ushr 4)

                            val frame = RtcmFrame(
                                messageType = messageType,
                                length = length,
                                rawData = frameData
                            )
                            frames.add(frame)

                            totalFrames++
                            messageCounts[messageType] =
                                (messageCounts[messageType] ?: 0) + 1
                        }

                        // Remove processed frame
                        if (bufferPos > totalLength) {
                            System.arraycopy(
                                buffer, totalLength,
                                buffer, 0,
                                bufferPos - totalLength
                            )
                        }
                        bufferPos -= totalLength
                    }
                }
            }
        }

        updateStats()
        return frames
    }

    private fun findPreamble(): Int {
        for (i in 1 until bufferPos) {
            if (buffer[i] == 0xD3.toByte()) return i
        }
        return -1
    }

    private fun verifyCrc24q(data: ByteArray, length: Int): Boolean {
        var crc = 0
        for (i in 0 until length - 3) {
            crc = crc xor (data[i].toInt() and 0xFF shl 16)
            for (j in 0 until 8) {
                crc = crc shl 1
                if (crc and 0x1000000 != 0) {
                    crc = crc xor 0x1864CFB
                }
            }
        }
        crc = crc and 0xFFFFFF
        val frameCrc = ((data[length - 3].toInt() and 0xFF) shl 16) or
                ((data[length - 2].toInt() and 0xFF) shl 8) or
                (data[length - 1].toInt() and 0xFF)
        return crc == frameCrc
    }

    private fun updateStats() {
        val now = System.currentTimeMillis()
        val elapsed = (now - startTime) / 1000.0
        val bytesPerSec = if (elapsed > 0) totalBytes / elapsed else 0.0

        _stats.value = RtcmStats(
            bytesReceived = totalBytes,
            bytesPerSecond = bytesPerSec,
            messageCountByType = messageCounts.toMap(),
            lastReceivedTime = now,
            totalFrames = totalFrames
        )
    }

    fun reset() {
        bufferPos = 0
        totalBytes = 0
        totalFrames = 0
        messageCounts.clear()
        startTime = System.currentTimeMillis()
        _stats.value = RtcmStats()
    }
}
