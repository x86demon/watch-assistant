package dev.watchvoice.assistant

import org.junit.Assert.*
import org.junit.Test

class VoiceTest {
    private fun hex(s: String) = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test fun messages() {
        val m = voiceMessages(hex("00 01 0000 02 0003 aabbcc 03 0000"))!!
        assertEquals(listOf(1, 2, 3), m.map { it.type })
        assertArrayEquals(hex("aabbcc"), m[1].data)
        assertEquals(1, voiceMessages(hex("00 01"))!!.single().type)
        assertNull(voiceMessages(hex("05 01")))
        assertNull(voiceMessages(hex("00 02 0009 aa")))
    }

    // 08 13 = type 19, 10 00 = subtype 0, aa 01 = field 21
    @Test fun instructions() {
        assertArrayEquals(hex("0813 1000 aa0106 0a04 0a02 0800"), WatchLink.instruction(0, null))
        assertArrayEquals(hex("0813 1000 aa010d 0a0b 0a09 088602 3204 0a02 4869"), WatchLink.instruction(262, "Hi"))
    }
}
