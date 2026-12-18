package com.example.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsPacketCodecTest {

    @Test
    fun decodesDnsQuestionAndBuildsNxDomainResponse() {
        val query = dnsQuery("example.com")
        val packet = ipv4UdpPacket(query)
        val request = DnsPacketCodec.decode(packet)

        assertNotNull(request)
        assertEquals("example.com", request!!.host)

        val errorResponse = DnsPacketCodec.buildNxDomain(request)
        assertEquals(0x8183, readU16(errorResponse, 2))
        assertEquals(1, readU16(errorResponse, 4))
        assertEquals(0, readU16(errorResponse, 6))

        val wrapped = DnsPacketCodec.wrapResponse(request, errorResponse)
        assertNotNull(wrapped)
        assertEquals(0x45, wrapped!![0].toInt() and 0xFF)
        assertEquals(17, wrapped[9].toInt() and 0xFF)
        assertEquals(53, readU16(wrapped, 20))
        assertEquals(53000, readU16(wrapped, 22))
    }

    @Test
    fun ignoresNonUdpAndFragmentedPackets() {
        val nonUdp = ipv4UdpPacket(dnsQuery("example.com")).apply { this[9] = 6 }
        assertNull(DnsPacketCodec.decode(nonUdp))

        val fragmented = ipv4UdpPacket(dnsQuery("example.com")).apply { this[7] = 1 }
        assertNull(DnsPacketCodec.decode(fragmented))

        val firstFragmentWithMore = ipv4UdpPacket(dnsQuery("example.com")).apply {
            this[6] = 0x20
        }
        assertNull(DnsPacketCodec.decode(firstFragmentWithMore))
    }

    @Test
    fun reversesAddressesAndPortsForUpstreamResponses() {
        val request = DnsPacketCodec.decode(ipv4UdpPacket(dnsQuery("example.org")))!!
        val upstreamResponse = request.dnsMessage.copyOf().apply {
            this[2] = 0x81.toByte()
            this[3] = 0x80.toByte()
        }
        val wrapped = DnsPacketCodec.wrapResponse(request, upstreamResponse)!!

        assertTrue(wrapped.copyOfRange(12, 16).contentEquals(byteArrayOf(10, 0xD7.toByte(), 0, 2)))
        assertTrue(wrapped.copyOfRange(16, 20).contentEquals(byteArrayOf(10, 0, 0, 2)))
        assertEquals(53, readU16(wrapped, 20))
        assertEquals(53000, readU16(wrapped, 22))
    }

    private fun dnsQuery(host: String): ByteArray {
        val question = buildList<Byte> {
            host.split('.').forEach { label ->
                add(label.length.toByte())
                label.toByteArray(Charsets.US_ASCII).forEach(::add)
            }
            add(0)
            add(0)
            add(1)
            add(0)
            add(1)
        }.toByteArray()

        return ByteArray(12 + question.size).apply {
            this[0] = 0x12
            this[1] = 0x34
            this[2] = 0x01
            this[3] = 0
            this[5] = 1
            question.copyInto(this, 12)
        }
    }

    private fun ipv4UdpPacket(dnsMessage: ByteArray): ByteArray {
        val udpLength = 8 + dnsMessage.size
        return ByteArray(20 + udpLength).apply {
            this[0] = 0x45
            this[2] = (size ushr 8).toByte()
            this[3] = size.toByte()
            this[8] = 64
            this[9] = 17
            byteArrayOf(10, 0, 0, 2).copyInto(this, 12)
            byteArrayOf(10, 0xD7.toByte(), 0, 2).copyInto(this, 16)
            this[20] = 0xCF.toByte()
            this[21] = 0x08
            this[22] = 0
            this[23] = 53
            this[24] = (udpLength ushr 8).toByte()
            this[25] = udpLength.toByte()
            dnsMessage.copyInto(this, 28)
        }
    }

    private fun readU16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
}
