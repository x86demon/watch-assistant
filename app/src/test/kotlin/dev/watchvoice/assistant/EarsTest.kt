package dev.watchvoice.assistant

import org.junit.AfterClass
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.random.Random

/** With the real models and a real recording of the watch, which is not in the repository. */
@RunWith(RobolectricTestRunner::class)
class EarsTest {
    private val recording = File(System.getProperty("voice.recording")!!)
    private fun pcm(): FloatArray { assumeTrue(recording.exists()); return OpusDecoder().use { d -> recording.readBytes().toList().chunked(400).map { d.decode(it.toByteArray()) }.reduce { a, b -> a + b } } }
    private fun noise(ms: Int) = Random(1).let { r -> FloatArray(16 * ms) { (r.nextFloat() - .5f) * .004f } }

    /** Feeds 100 ms at a time; gives the state that ended it and after how many ms. */
    private fun run(l: Listener, sound: FloatArray): Pair<Listener.State, Int> {
        for (at in 0 until sound.size - 1599 step 1600) { val s = l.add(sound.copyOfRange(at, at + 1600)); if (s != Listener.State.GOING) return s to (at + 1600) / 16 }
        return Listener.State.GOING to sound.size / 16
    }

    @Test fun recording() {
        val p = pcm()
        assertEquals(4700 * 16, p.size)
        val l = Listener(ears)
        val (state, ms) = run(l, p + noise(4000))
        println("ended after $ms ms as $state")
        assertEquals(Listener.State.DONE, state)
        assertTrue("$ms", ms in 4600..5800) // the last word ends at 3.5 s
        val language = ears.language(l.loud(), LANGUAGES)!!
        println(language + ": " + LANGUAGES.map { ears.text(l.loud(), it) })
        assertEquals("ru", language)
        assertEquals("Сколько дней в году?", ears.text(l.loud(), "ru"))
    }

    @Test fun silence() = assertEquals(Listener.State.NOTHING to 6000, run(Listener(ears), noise(9000)))

    @Test fun endless() {
        val word = pcm().copyOfRange(16 * 2300, 16 * 3500)
        val (state, ms) = run(Listener(ears), (1..20).map { word }.reduce { a, b -> a + b })
        assertEquals(Listener.State.DONE to 15000, state to ms)
    }

    @Test fun damaged() = OpusDecoder().use { d ->
        assertEquals(0, d.decode(ByteArray(79)).size)
        assertTrue(d.decode(ByteArray(1)).isNotEmpty()) // with the 79 before
        assertEquals(320, d.decode(ByteArray(80) { -1 }).size)
    }

    companion object {
        private lateinit var ears: TinyEars
        @JvmStatic @BeforeClass fun open() { ears = TinyEars(File(System.getProperty("voice.models")!!)) }
        @JvmStatic @AfterClass fun close() = ears.close()
    }
}
