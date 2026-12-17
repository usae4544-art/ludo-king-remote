package com.ludoking.remote.pro

import com.ludoking.remote.pro.network.MqttCodec
import com.ludoking.remote.pro.network.MqttPacket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MqttCodecTest {

    @Test
    fun encodesAndParsesFragmentedPackets() {
        val topic = "ludoking-antigem-v1/492817/state"
        val bigPayload = """{"type":"SYNC_STATE","pad":"${"x".repeat(220)}"}"""
        val p1 = MqttCodec.encodePublish(topic, """{"type":"HELLO"}""")
        val p2 = MqttCodec.encodePublish(topic, bigPayload)
        val stream = p1 + p2

        val part1 = MqttCodec.parseBuffer(stream.copyOfRange(0, 22))
        assertTrue(part1.packets.isEmpty())

        val part2 = MqttCodec.parseBuffer(part1.rest + stream.copyOfRange(22, stream.size))
        assertEquals(0, part2.rest.size)
        assertEquals(2, part2.packets.size)

        val pub1 = part2.packets[0] as MqttPacket.Publish
        val pub2 = part2.packets[1] as MqttPacket.Publish
        assertEquals("""{"type":"HELLO"}""", pub1.payload)
        assertEquals(bigPayload, pub2.payload)
    }

    @Test
    fun parsesControlPackets() {
        val stream = byteArrayOf(
            0x20, 0x02, 0x00, 0x00,
            0x90.toByte(), 0x03, 0x00, 0x01, 0x00,
            0xD0.toByte(), 0x00
        )
        val res = MqttCodec.parseBuffer(stream)
        assertEquals(3, res.packets.size)
        assertTrue(res.packets[0] is MqttPacket.ConnAck)
        assertTrue(res.packets[1] is MqttPacket.SubAck)
        assertTrue(res.packets[2] is MqttPacket.PingResp)
    }
}
