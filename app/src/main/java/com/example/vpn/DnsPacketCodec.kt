package com.example.vpn

internal data class DnsTunnelRequest(
    val clientAddress: ByteArray,
    val resolverAddress: ByteArray,
    val clientPort: Int,
    val resolverPort: Int,
    val dnsMessage: ByteArray,
    val host: String,
    val questionEndOffset: Int
)

/**
 * Small IPv4/UDP DNS codec for the VPN TUN interface.
 * Only ordinary IPv4 UDP DNS is supported; TCP, IPv6, DoH and DoT are outside this filter.
 */
internal object DnsPacketCodec {
    fun decode(packet: ByteArray, packetLength: Int = packet.size): DnsTunnelRequest? {
        if (packetLength < 28 || (packet[0].toInt() ushr 4 and 0x0F) != 4) return null
        val ipHeaderLength = (packet[0].toInt() and 0x0F) * 4
        if (ipHeaderLength < 20 || ipHeaderLength > 60 || packetLength < ipHeaderLength + 8) return null

        val totalLength = readU16(packet, 2)
        if (totalLength < ipHeaderLength + 8 || totalLength > packetLength) return null
        if ((packet[9].toInt() and 0xFF) != IP_PROTOCOL_UDP) return null
        if ((readU16(packet, 6) and IPV4_FRAGMENT_FLAGS_AND_OFFSET_MASK) != 0) return null

        val udpOffset = ipHeaderLength
        val clientPort = readU16(packet, udpOffset)
        val resolverPort = readU16(packet, udpOffset + 2)
        if (resolverPort != DNS_PORT) return null

        val udpLength = readU16(packet, udpOffset + 4)
        if (udpLength < UDP_HEADER_SIZE + DNS_HEADER_SIZE || udpOffset + udpLength > totalLength) return null
        val dns = packet.copyOfRange(udpOffset + UDP_HEADER_SIZE, udpOffset + udpLength)
        if ((readU16(dns, 2) and DNS_RESPONSE_FLAG) != 0 || readU16(dns, 4) != 1) return null

        val question = parseQuestion(dns) ?: return null
        return DnsTunnelRequest(
            clientAddress = packet.copyOfRange(12, 16),
            resolverAddress = packet.copyOfRange(16, 20),
            clientPort = clientPort,
            resolverPort = resolverPort,
            dnsMessage = dns,
            host = question.first,
            questionEndOffset = question.second
        )
    }

    fun buildNxDomain(request: DnsTunnelRequest): ByteArray =
        buildError(request, DNS_RCODE_NAME_ERROR)

    fun buildServFail(request: DnsTunnelRequest): ByteArray =
        buildError(request, DNS_RCODE_SERVER_FAILURE)

    fun wrapResponse(request: DnsTunnelRequest, dnsResponse: ByteArray): ByteArray? {
        if (dnsResponse.size < DNS_HEADER_SIZE || dnsResponse.size > MAX_UDP_PAYLOAD) return null
        if (readU16(dnsResponse, 0) != readU16(request.dnsMessage, 0)) return null

        val udpLength = UDP_HEADER_SIZE + dnsResponse.size
        val packet = ByteArray(IPV4_HEADER_SIZE + udpLength)
        packet[0] = 0x45
        writeU16(packet, 2, packet.size)
        writeU16(packet, 6, IPV4_DONT_FRAGMENT)
        packet[8] = DEFAULT_TTL.toByte()
        packet[9] = IP_PROTOCOL_UDP.toByte()
        request.resolverAddress.copyInto(packet, 12)
        request.clientAddress.copyInto(packet, 16)
        writeU16(packet, 10, internetChecksum(packet, 0, IPV4_HEADER_SIZE))

        val udpOffset = IPV4_HEADER_SIZE
        writeU16(packet, udpOffset, request.resolverPort)
        writeU16(packet, udpOffset + 2, request.clientPort)
        writeU16(packet, udpOffset + 4, udpLength)
        writeU16(packet, udpOffset + 6, 0) // Valid for UDP over IPv4.
        dnsResponse.copyInto(packet, udpOffset + UDP_HEADER_SIZE)
        return packet
    }

    private fun buildError(request: DnsTunnelRequest, rcode: Int): ByteArray {
        val question = request.dnsMessage.copyOfRange(DNS_HEADER_SIZE, request.questionEndOffset)
        val response = ByteArray(DNS_HEADER_SIZE + question.size)
        request.dnsMessage.copyInto(response, 0, 0, DNS_HEADER_SIZE)
        question.copyInto(response, DNS_HEADER_SIZE)

        val queryFlags = readU16(request.dnsMessage, 2)
        writeU16(
            response,
            2,
            ((queryFlags or DNS_RESPONSE_FLAG or DNS_RECURSION_AVAILABLE) and 0xFFF0) or rcode
        )
        writeU16(response, 4, 1)
        writeU16(response, 6, 0)
        writeU16(response, 8, 0)
        writeU16(response, 10, 0)
        return response
    }

    private fun parseQuestion(dns: ByteArray): Pair<String, Int>? {
        var offset = DNS_HEADER_SIZE
        val labels = ArrayList<String>(6)
        var encodedLength = 0

        while (offset < dns.size) {
            val labelLength = dns[offset].toInt() and 0xFF
            offset++
            if (labelLength == 0) break
            if ((labelLength and 0xC0) != 0 || labelLength > 63 || offset + labelLength > dns.size) {
                return null
            }
            val label = String(dns, offset, labelLength, Charsets.US_ASCII)
            if (label.isBlank() || label.any { it <= ' ' || it == '.' }) return null
            labels += label
            encodedLength += labelLength + 1
            if (encodedLength > 255) return null
            offset += labelLength
        }

        if (labels.isEmpty() || offset + 4 > dns.size) return null
        return labels.joinToString(".").lowercase() to (offset + 4)
    }

    private fun internetChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var index = offset
        val end = offset + length
        while (index + 1 < end) {
            sum += ((data[index].toInt() and 0xFF) shl 8) or
                (data[index + 1].toInt() and 0xFF)
            index += 2
        }
        if (index < end) sum += (data[index].toInt() and 0xFF) shl 8
        while ((sum ushr 16) != 0L) sum = (sum and 0xFFFFL) + (sum ushr 16)
        return sum.inv().toInt() and 0xFFFF
    }

    private fun readU16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun writeU16(data: ByteArray, offset: Int, value: Int) {
        data[offset] = (value ushr 8).toByte()
        data[offset + 1] = value.toByte()
    }

    private const val IPV4_HEADER_SIZE = 20
    private const val UDP_HEADER_SIZE = 8
    private const val DNS_HEADER_SIZE = 12
    private const val IP_PROTOCOL_UDP = 17
    private const val DNS_PORT = 53
    private const val DNS_RESPONSE_FLAG = 0x8000
    private const val DNS_RECURSION_AVAILABLE = 0x0080
    private const val DNS_RCODE_NAME_ERROR = 3
    private const val DNS_RCODE_SERVER_FAILURE = 2
    private const val IPV4_FRAGMENT_FLAGS_AND_OFFSET_MASK = 0x3FFF
    private const val IPV4_DONT_FRAGMENT = 0x4000
    private const val DEFAULT_TTL = 64
    private const val MAX_UDP_PAYLOAD = 65_507
}
