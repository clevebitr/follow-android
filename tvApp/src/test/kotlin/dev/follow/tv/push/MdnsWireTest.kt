package dev.follow.tv.push

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream

class MdnsWireTest {

    @Test
    fun encodeAndParseNameRoundTrip() {
        val encoded = MdnsWire.encodeName("_Follow._Tcp.Local")
        assertArrayEquals(MdnsWire.encodeName("_Follow._Tcp.Local."), encoded)
        val parsed = MdnsWire.parseName(encoded, 0)
        assertEquals("_Follow._Tcp.Local.", parsed.name)
        assertEquals(encoded.size, parsed.nextOffset)
        assertEquals("_follow._tcp.local.", MdnsWire.normalizeName(parsed.name))

        val chinese = MdnsWire.encodeName("客厅电视.local")
        val chineseParsed = MdnsWire.parseName(chinese, 0)
        assertEquals("客厅电视.local.", chineseParsed.name)
        assertEquals(chinese.size, chineseParsed.nextOffset)

        val root = MdnsWire.encodeName("")
        assertArrayEquals(byteArrayOf(0), root)
        val parsedRoot = MdnsWire.parseName(root, 0)
        assertEquals(".", parsedRoot.name)
        assertEquals(1, parsedRoot.nextOffset)
    }

    @Test
    fun parseNameResolvesCompressionPointer() {
        val suffix = MdnsWire.encodeName("_follow._tcp.local.")
        val pointerOnly = ByteArrayOutputStream().apply {
            write(suffix)
            write(0xC0)
            write(0x00)
        }.toByteArray()
        val parsed = MdnsWire.parseName(pointerOnly, suffix.size)
        assertEquals("_follow._tcp.local.", parsed.name)
        assertEquals(pointerOnly.size, parsed.nextOffset)

        val mixed = ByteArrayOutputStream().apply {
            write(suffix)
            write(5)
            write("inst1".toByteArray(Charsets.UTF_8))
            write(0xC0)
            write(0x00)
        }.toByteArray()
        val mixedParsed = MdnsWire.parseName(mixed, suffix.size)
        assertEquals("inst1._follow._tcp.local.", mixedParsed.name)
        assertEquals(mixed.size, mixedParsed.nextOffset)
    }

    @Test
    fun parseNameRejectsInvalidPointersAndLabels() {
        assertThrows(IllegalArgumentException::class.java) {
            MdnsWire.parseName(byteArrayOf(0xC0.toByte(), 0x05), 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            MdnsWire.parseName(byteArrayOf(0xC0.toByte(), 0x00), 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            MdnsWire.parseName(byteArrayOf(5, 97), 0)
        }
    }

    @Test
    fun parseQueryReturnsQuestionsForAllRecordTypes() {
        val questions = listOf(
            "_follow._tcp.local." to MdnsWire.TYPE_PTR,
            "follow-abc._follow._tcp.local." to MdnsWire.TYPE_SRV,
            "follow-abc._follow._tcp.local." to MdnsWire.TYPE_TXT,
            "follow-abc.local." to MdnsWire.TYPE_A,
            "_follow._tcp.local." to MdnsWire.TYPE_ANY,
        )
        val parsed = requireNotNull(MdnsWire.parseQuery(buildQuery(questions)))
        assertEquals(5, parsed.size)
        questions.forEachIndexed { index, (name, type) ->
            val question = parsed[index]
            assertEquals(name, question.name)
            assertEquals(type, question.type)
            assertEquals(MdnsWire.CLASS_IN, question.questionClass)
        }

        val upper = requireNotNull(
            MdnsWire.parseQuery(buildQuery(listOf("_FOLLOW._TCP.LOCAL." to MdnsWire.TYPE_PTR)))
        )
        assertEquals("_follow._tcp.local.", upper.single().name)
        assertEquals(MdnsWire.TYPE_PTR, upper.single().type)
    }

    @Test
    fun parseQueryIgnoresResponsePackets() {
        val responsePacket = MdnsWire.buildResponse(
            listOf(MdnsWire.ptrRecord("_follow._tcp.local.", "follow-abc._follow._tcp.local."))
        )
        assertNull(MdnsWire.parseQuery(responsePacket))

        val flaggedQuery = buildQuery(
            listOf("_follow._tcp.local." to MdnsWire.TYPE_PTR),
            flags = 0x8400,
        )
        assertNull(MdnsWire.parseQuery(flaggedQuery))

        assertNotNull(MdnsWire.parseQuery(buildQuery(emptyList())))
        assertEquals(emptyList<MdnsWire.Question>(), MdnsWire.parseQuery(buildQuery(emptyList())))
        assertNull(MdnsWire.parseQuery(ByteArray(11)))
        assertNull(MdnsWire.parseQuery(buildQuery(listOf("_follow._tcp.local." to MdnsWire.TYPE_PTR)).copyOf(15)))
    }

    @Test
    fun ptrRecordEncodesTargetNameAsRdata() {
        val record = MdnsWire.ptrRecord("_follow._tcp.local.", "follow-abc._follow._tcp.local.")
        assertEquals("_follow._tcp.local.", record.name)
        assertEquals(MdnsWire.TYPE_PTR, record.type)
        assertEquals(120, record.ttl)
        assertEquals(MdnsWire.CLASS_IN, record.recordClass)
        assertArrayEquals(MdnsWire.encodeName("follow-abc._follow._tcp.local."), record.rdata)
    }

    @Test
    fun srvRecordEncodesPriorityWeightPortAndTarget() {
        val record = MdnsWire.srvRecord(
            name = "follow-abc._follow._tcp.local.",
            port = 47831,
            target = "follow-abc.local.",
            priority = 1,
            weight = 2,
            ttl = 120,
        )
        assertEquals(MdnsWire.TYPE_SRV, record.type)
        assertEquals(120, record.ttl)
        assertEquals(MdnsWire.CLASS_IN, record.recordClass)
        val expected = ByteArrayOutputStream().apply {
            writeU16(this, 1)
            writeU16(this, 2)
            writeU16(this, 47831)
            write(MdnsWire.encodeName("follow-abc.local."))
        }.toByteArray()
        assertArrayEquals(expected, record.rdata)
    }

    @Test
    fun txtRecordEncodesUtf8EntriesAndMetadata() {
        val entries = listOf(
            "id" to "tv-test-01",
            "name" to "客厅电视",
            "platform" to "android_tv",
            "proto" to "1",
        )
        val record = MdnsWire.txtRecord("follow-abc._follow._tcp.local.", entries)
        assertEquals(MdnsWire.TYPE_TXT, record.type)
        assertEquals(120, record.ttl)
        assertEquals(MdnsWire.CLASS_IN, record.recordClass)

        val expected = ByteArrayOutputStream().apply {
            for ((key, value) in entries) {
                val raw = "$key=$value".toByteArray(Charsets.UTF_8)
                write(raw.size)
                write(raw)
            }
        }.toByteArray()
        assertArrayEquals(expected, record.rdata)

        val chunks = mutableListOf<String>()
        var cursor = 0
        while (cursor < record.rdata.size) {
            val length = record.rdata[cursor].toInt() and 0xFF
            chunks += String(record.rdata, cursor + 1, length, Charsets.UTF_8)
            cursor += 1 + length
        }
        assertEquals(
            listOf("id=tv-test-01", "name=客厅电视", "platform=android_tv", "proto=1"),
            chunks,
        )
    }

    @Test
    fun aRecordEncodesIpv4RdataAndRejectsOtherSizes() {
        val address = byteArrayOf(192.toByte(), 168.toByte(), 1, 10)
        val record = MdnsWire.aRecord("follow-abc.local.", address)
        assertEquals(MdnsWire.TYPE_A, record.type)
        assertEquals(120, record.ttl)
        assertEquals(MdnsWire.CLASS_IN, record.recordClass)
        assertArrayEquals(byteArrayOf(192.toByte(), 168.toByte(), 1, 10), record.rdata)
        address[0] = 0
        assertEquals(192, record.rdata[0].toInt() and 0xFF)
        assertThrows(IllegalArgumentException::class.java) {
            MdnsWire.aRecord("follow-abc.local.", byteArrayOf(1, 2, 3))
        }
    }

    @Test
    fun buildResponseWritesHeaderAndRecordSections() {
        val answers = listOf(
            MdnsWire.ptrRecord("_follow._tcp.local.", "follow-abc._follow._tcp.local."),
            MdnsWire.srvRecord("follow-abc._follow._tcp.local.", 47831, "follow-abc.local."),
            MdnsWire.txtRecord(
                "follow-abc._follow._tcp.local.",
                listOf(
                    "id" to "tv-test-01",
                    "name" to "客厅电视",
                    "platform" to "android_tv",
                    "proto" to "1",
                ),
            ),
        )
        val additionals = listOf(
            MdnsWire.aRecord("follow-abc.local.", byteArrayOf(192.toByte(), 168.toByte(), 1, 10)),
        )
        val packet = MdnsWire.buildResponse(answers, additionals)
        assertEquals(0, readU16(packet, 0))
        assertEquals(0x8400, readU16(packet, 2))
        assertEquals(0, readU16(packet, 4))
        assertEquals(answers.size, readU16(packet, 6))
        assertEquals(0, readU16(packet, 8))
        assertEquals(additionals.size, readU16(packet, 10))

        var cursor = 12
        for (record in answers + additionals) {
            val parsedName = MdnsWire.parseName(packet, cursor)
            cursor = parsedName.nextOffset
            assertEquals(record.name, parsedName.name)
            assertEquals(record.type, readU16(packet, cursor))
            assertEquals(MdnsWire.CLASS_IN, readU16(packet, cursor + 2))
            assertEquals(120L, readU32(packet, cursor + 4))
            val rdataLength = readU16(packet, cursor + 8)
            assertEquals(record.rdata.size, rdataLength)
            val rdataStart = cursor + 10
            assertArrayEquals(record.rdata, packet.copyOfRange(rdataStart, rdataStart + rdataLength))
            cursor = rdataStart + rdataLength
        }
        assertEquals(packet.size, cursor)
    }

    private fun buildQuery(questions: List<Pair<String, Int>>, flags: Int = 0): ByteArray {
        val out = ByteArrayOutputStream()
        writeU16(out, 0)
        writeU16(out, flags)
        writeU16(out, questions.size)
        writeU16(out, 0)
        writeU16(out, 0)
        writeU16(out, 0)
        for ((name, type) in questions) {
            out.write(MdnsWire.encodeName(name))
            writeU16(out, type)
            writeU16(out, MdnsWire.CLASS_IN)
        }
        return out.toByteArray()
    }

    private fun writeU16(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun readU16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun readU32(data: ByteArray, offset: Int): Long {
        var value = 0L
        for (index in 0 until 4) {
            value = (value shl 8) or (data[offset + index].toLong() and 0xFF)
        }
        return value
    }
}
