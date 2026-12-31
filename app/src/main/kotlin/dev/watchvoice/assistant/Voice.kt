package dev.watchvoice.assistant

/** One message on the voice channel. */
class VoiceMessage(val type: Int, val data: ByteArray)

/** Version byte 0, then [type][length, 2 bytes, big endian][data]. Null when it does not look like that. */
fun voiceMessages(d: ByteArray): List<VoiceMessage>? {
    if (d.isEmpty() || d[0].toInt() != 0) return null
    val all = ArrayList<VoiceMessage>()
    var at = 1
    while (at < d.size) {
        val type = d[at++].toInt() and 0xff
        if (at + 2 > d.size) { all += VoiceMessage(type, ByteArray(0)); break }
        val n = (d[at].toInt() and 0xff shl 8) or (d[at + 1].toInt() and 0xff)
        at += 2
        if (at + n > d.size) return null
        all += VoiceMessage(type, d.copyOfRange(at, at + n))
        at += n
    }
    return all
}
