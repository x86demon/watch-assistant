package dev.watchvoice.assistant

import org.json.JSONArray
import java.io.File
import kotlin.math.abs

/** Understands speech: 16 kHz, one channel, -1 to 1. */
interface Ears {
    /** How many of the samples are speech. */
    fun speech(pcm: FloatArray): Int
    /** One of the languages, or null without speech. */
    fun language(pcm: FloatArray, among: List<String>): String?
    fun text(pcm: FloatArray, language: String): String
}

/** TinyASR. Takes about 120 MB of memory while it is loaded. */
class TinyEars(folder: File) : Ears, AutoCloseable {
    private var models = File(folder, "silero_vad.onnx").let { Native.load(File(folder, "en-ru-uk.tzf").path, it.path, File(folder, "tinylid.bin").readBytes(), it.readBytes(), 2) }

    override fun speech(pcm: FloatArray) = Native.speech(models, pcm)
    override fun language(pcm: FloatArray, among: List<String>) = among.singleOrNull() ?: Native.language(models, pcm, among.joinToString(","))
    override fun text(pcm: FloatArray, language: String): String {
        val all = StringBuilder()
        for (line in Native.words(models, pcm, language).decodeToString().lines().filter { it.isNotBlank() }) {
            val words = JSONArray(line)
            for (i in 0 until words.length()) {
                val w = words.getJSONObject(i)
                if (all.isNotEmpty() && !w.optBoolean("join")) all.append(' ')
                all.append(w.getString("text"))
            }
        }
        return all.toString().trim()
    }
    override fun close() { Native.free(models); models = 0 }
}

interface Decoder : AutoCloseable { fun decode(data: ByteArray): FloatArray }

/** The voice of the watch as it comes: Opus packets of 80 bytes, 20 ms each. */
class OpusDecoder : Decoder {
    private var opus = Native.decoder()
    private var rest = ByteArray(0)

    override fun decode(data: ByteArray): FloatArray {
        val all = rest + data
        val packets = all.size / PACKET
        rest = all.copyOfRange(packets * PACKET, all.size)
        return (0 until packets).map { Native.decode(opus, all.copyOfRange(it * PACKET, (it + 1) * PACKET)) }.fold(FloatArray(0)) { a, b -> a + b }
    }
    override fun close() { Native.freeDecoder(opus); opus = 0 }

    private companion object { const val PACKET = 80 }
}

/** Collects one question and tells when it is over. */
class Listener(private val ears: Ears) {
    enum class State { GOING, DONE, NOTHING }

    private var pcm = FloatArray(16 * 1000)
    private var size = 0
    private var checked = 0
    private var heard = false

    fun add(more: FloatArray): State {
        if (size + more.size > pcm.size) pcm = pcm.copyOf((size + more.size) * 2)
        more.copyInto(pcm, size)
        size += more.size
        if (size - checked < EVERY) return State.GOING
        checked = size
        val all = loud()
        if (!heard) heard = ears.speech(all) > 0
        return when {
            size >= LONGEST -> end()
            !heard -> if (size >= PATIENCE) State.NOTHING else State.GOING
            size > QUIET && ears.speech(all.copyOfRange(size - QUIET, size)) == 0 -> State.DONE
            else -> State.GOING
        }
    }

    /** The voice stopped coming. */
    fun end(): State = if (heard || size > 0 && ears.speech(loud()) > 0) State.DONE else State.NOTHING

    /** The watch records very quietly. Raised by up to 20 dB, so that the loudest thousandth is at half of what is possible. */
    fun loud(): FloatArray {
        if (size == 0) return FloatArray(0)
        val sorted = FloatArray(size) { abs(pcm[it]) }.apply { sort() }
        val gain = (0.5f / sorted[(size - 1) * 999 / 1000].coerceAtLeast(1e-4f)).coerceIn(1f, 10f)
        return FloatArray(size) { (pcm[it] * gain).coerceIn(-1f, 1f) }
    }

    private companion object {
        const val EVERY = 16 * 200
        const val QUIET = 16 * 1500
        const val PATIENCE = 16 * 6000
        const val LONGEST = 16 * 15000
    }
}
