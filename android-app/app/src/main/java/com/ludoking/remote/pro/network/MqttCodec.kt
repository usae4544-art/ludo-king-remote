package com.ludoking.remote.pro.network

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

sealed interface MqttPacket {
    data class ConnAck(val sessionPresent: Boolean, val returnCode: Int) : MqttPacket
    data class Publish(val topic: String, val payload: String) : MqttPacket
    data object SubAck : MqttPacket
    data object PingResp : MqttPacket
    data class Other(val typeCode: Int) : MqttPacket
}

data class ParseResult(
    val packets: List<MqttPacket>,
    val rest: ByteArray
)

object MqttCodec {

    private fun encodeUtf8String(text: String): ByteArray {
        val utf8 = text.toByteArray(StandardCharsets.UTF_8)
        val out = ByteArray(2 + utf8.size)
        out[0] = ((utf8.size shr 8) and 0xFF).toByte()
        out[1] = (utf8.size and 0xFF).toByte()
        utf8.copyInto(out, 2)
        return out
    }

    private fun encodeRemainingLength(length: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        var x = length
        do {
            var encodedByte = x % 128
            x /= 128
            if (x > 0) encodedByte = encodedByte or 0x80
            baos.write(encodedByte)
        } while (x > 0)
        return baos.toByteArray()
    }

    private fun buildPacket(headerByte: Int, vararg parts: ByteArray): ByteArray {
        val bodyLen = parts.sumOf { it.size }
        val remLen = encodeRemainingLength(bodyLen)
        val out = ByteArray(1 + remLen.size + bodyLen)
        out[0] = headerByte.toByte()
        remLen.copyInto(out, 1)
        var offset = 1 + remLen.size
        for (part in parts) {
            part.copyInto(out, offset)
            offset += part.size
        }
        return out
    }

    fun encodeConnect(clientId: String, keepAliveSec: Int = 20): ByteArray {
        val proto = encodeUtf8String("MQTT")
        val flags = byteArrayOf(
            0x04, // MQTT 3.1.1
            0x02, // Clean session
            ((keepAliveSec shr 8) and 0xFF).toByte(),
            (keepAliveSec and 0xFF).toByte()
        )
        return buildPacket(0x10, proto, flags, encodeUtf8String(clientId))
    }

    fun encodeSubscribe(packetId: Int, topic: String): ByteArray {
        val idBytes = byteArrayOf(
            ((packetId shr 8) and 0xFF).toByte(),
            (packetId and 0xFF).toByte()
        )
        return buildPacket(0x82, idBytes, encodeUtf8String(topic), byteArrayOf(0x00))
    }

    fun encodePublish(topic: String, payload: String, retain: Boolean = false): ByteArray {
        val header = if (retain) 0x31 else 0x30
        return buildPacket(
            header,
            encodeUtf8String(topic),
            payload.toByteArray(StandardCharsets.UTF_8)
        )
    }

    fun encodePingReq(): ByteArray = byteArrayOf(0xC0.toByte(), 0x00)

    fun encodeDisconnect(): ByteArray = byteArrayOf(0xE0.toByte(), 0x00)

    fun parseBuffer(buffer: ByteArray): ParseResult {
        val packets = mutableListOf<MqttPacket>()
        var offset = 0

        while (offset < buffer.size) {
            if (offset + 2 > buffer.size) break
            val firstByte = buffer[offset].toInt() and 0xFF
            val packetType = (firstByte shr 4) and 0x0F
            val qos = (firstByte shr 1) and 0x03

            var multiplier = 1
            var remLen = 0
            var idx = offset + 1
            var completeLenHeader = false

            while (idx < buffer.size) {
                val b = buffer[idx].toInt() and 0xFF
                idx += 1
                remLen += (b and 0x7F) * multiplier
                if ((b and 0x80) == 0) {
                    completeLenHeader = true
                    break
                }
                multiplier *= 128
                require(multiplier <= 128 * 128 * 128) { "Malformed MQTT remaining length" }
            }

            if (!completeLenHeader) break
            val totalLen = (idx - offset) + remLen
            if (offset + totalLen > buffer.size) break

            val bodyStart = idx
            val bodyEnd = idx + remLen

            when (packetType) {
                2 -> {
                    if (remLen >= 2) {
                        val sp = (buffer[bodyStart].toInt() and 0x01) == 1
                        val rc = buffer[bodyStart + 1].toInt() and 0xFF
                        packets.add(MqttPacket.ConnAck(sp, rc))
                    }
                }
                3 -> {
                    val tLen = ((buffer[bodyStart].toInt() and 0xFF) shl 8) or
                        (buffer[bodyStart + 1].toInt() and 0xFF)
                    val tStart = bodyStart + 2
                    val tEnd = tStart + tLen
                    var pStart = tEnd
                    if (qos > 0) pStart += 2
                    val topic = String(buffer, tStart, tLen, StandardCharsets.UTF_8)
                    val payload = String(buffer, pStart, bodyEnd - pStart, StandardCharsets.UTF_8)
                    packets.add(MqttPacket.Publish(topic, payload))
                }
                9 -> packets.add(MqttPacket.SubAck)
                13 -> packets.add(MqttPacket.PingResp)
                else -> packets.add(MqttPacket.Other(packetType))
            }

            offset += totalLen
        }

        return ParseResult(packets, buffer.copyOfRange(offset, buffer.size))
    }
}
