package dev.watchvoice.assistant

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** With pretended ears: a packet holds one byte, 1 for 100 ms of speech and 0 for 100 ms of quiet. */
class AssistantTest {
    private val main = Executors.newSingleThreadExecutor()
    private val scope = CoroutineScope(SupervisorJob() + main.asCoroutineDispatcher())
    private val sent = CopyOnWriteArrayList<String>()
    private val asked = CopyOnWriteArrayList<Pair<Int, String>>()
    private val turns = CopyOnWriteArrayList<String>()
    @Volatile private var reply: (String) -> String = { "**Yes**, $it" }
    @Volatile private var said = "q"
    @Volatile private var time = 1_000_000L
    private val ears = object : Ears {
        override fun speech(pcm: FloatArray) = pcm.count { it > 0 }
        override fun language(pcm: FloatArray, among: List<String>) = "uk"
        override fun text(pcm: FloatArray, language: String) = said
    }
    private val decoder = object : Decoder { override fun decode(data: ByteArray) = FloatArray(1600) { data[0].toFloat() }; override fun close() {} }
    private val a = Assistant(scope, Dispatchers.IO, { ears }, { decoder }, { LANGUAGES }, { before, q -> asked += before.size to q; reply(q) }, { type, text -> sent += "$type" + (text?.let { " $it" } ?: "") }, {}, { q, r -> turns += "$q=$r" }, { time })

    @After fun end() { scope.cancel(); main.shutdown() }
    private fun take(type: Int, vararg data: Int) { main.submit { a.take(VoiceMessage(type, ByteArray(data.size) { data[it].toByte() })) }.get() }
    private fun speak() { take(1); repeat(10) { take(2, 1) }; repeat(16) { take(2, 0) } }
    private fun wait(what: () -> Boolean) { val until = System.nanoTime() + 5_000_000_000; while (!what()) { assertTrue("late: $sent", System.nanoTime() < until); Thread.sleep(5) } }

    @Test fun order() {
        speak()
        wait { turns.size == 1 }
        assertEquals(listOf("0", "1", "262 Yes, q"), sent)
        said = "and then?"; speak()
        wait { turns.size == 2 }
        assertEquals(listOf(0 to "q", 1 to "and then?"), asked)
        time += 11 * 60_000; speak()
        wait { turns.size == 3 }
        assertEquals(0, asked.last().first) // too long ago
    }

    @Test fun forgets() {
        speak()
        wait { turns.size == 1 }
        main.submit { a.forget() }.get()
        val asking = CountDownLatch(1); val go = CountDownLatch(1)
        reply = { asking.countDown(); go.await(); "late" }
        speak()
        assertTrue(asking.await(5, TimeUnit.SECONDS))
        main.submit { a.forget() }.get(); go.countDown()
        wait { sent.last() == "262 late" }
        Thread.sleep(300)
        assertEquals(1, turns.size) // cleared while it was asked
        reply = { "new" }; speak()
        wait { turns.size == 2 }
        assertEquals(listOf(0, 0, 0), asked.map { it.first })
    }

    @Test fun silence() {
        take(1); repeat(61) { take(2, 0) }
        wait { sent.size == 3 }
        assertEquals("262 " + Words.nothing("en"), sent.last())
        assertTrue(asked.isEmpty())
    }

    @Test fun endFromTheWatch() {
        take(1); repeat(5) { take(2, 1) }; take(3)
        wait { sent.size == 3 }
        assertEquals("262 Yes, q", sent.last())
    }

    @Test fun trouble() {
        reply = { throw AskFailed(Trouble.OFFLINE) }
        speak()
        wait { turns.size == 1 }
        assertEquals("262 " + Words.trouble(Trouble.OFFLINE, "uk"), sent.last())
        reply = { throw IllegalStateException() }
        speak()
        wait { sent.size == 6 }
        assertEquals("262 " + Words.trouble(Trouble.OTHER, "uk"), sent.last())
    }

    @Test fun leaves() {
        val asking = CountDownLatch(1); val go = CountDownLatch(1)
        reply = { asking.countDown(); go.await(); "late" }
        speak()
        assertTrue(asking.await(5, TimeUnit.SECONDS))
        take(4); go.countDown(); Thread.sleep(300)
        assertEquals(listOf("0", "1"), sent)
        assertTrue(turns.isEmpty())
    }

    @Test fun second() {
        val asking = CountDownLatch(1); val go = CountDownLatch(1)
        reply = { if (it == "q") { asking.countDown(); go.await(); "old" } else "new" }
        speak()
        assertTrue(asking.await(5, TimeUnit.SECONDS))
        said = "other"; speak()
        wait { turns.size == 1 }
        go.countDown(); Thread.sleep(300)
        assertEquals(listOf("0", "1", "0", "1", "262 new"), sent)
    }
}
