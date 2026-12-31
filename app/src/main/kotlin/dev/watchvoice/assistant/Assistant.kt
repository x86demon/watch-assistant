package dev.watchvoice.assistant

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class Stage { IDLE, LISTENING, THINKING, /** Until the Alexa screen is left. */ ANSWERED }

/**
 * One question after the other: listens, understands, asks and answers. A new question, or leaving the Alexa screen, drops the one before.
 * All its functions are called on the thread of [scope]; [work] is for what takes time.
 */
class Assistant(
    private val scope: CoroutineScope,
    private val work: CoroutineDispatcher,
    private val ears: () -> Ears,
    private val decoder: () -> Decoder,
    private val languages: () -> List<String>,
    private val ask: (before: List<Turn>, question: String) -> String,
    private val send: (type: Int, text: String?) -> Unit,
    private val stage: (Stage) -> Unit,
    private val done: (question: String, answer: String) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var job: Job? = null
    private var voice = Channel<ByteArray>(Channel.UNLIMITED)
    private val memory = ArrayDeque<Turn>()
    private var cleared = 0
    private var last = 0L
    private var spoken = "en"

    fun take(m: VoiceMessage) {
        when (m.type) {
            1 -> start()
            2 -> voice.trySend(m.data)
            3 -> voice.close()
            4 -> stop()
        }
    }

    fun stop() { job?.cancel(); job = null; stage(Stage.IDLE) }

    /** Also the question that is being answered now stays out of the memory. */
    fun forget() { memory.clear(); cleared++ }

    private fun start() {
        job?.cancel()
        val mine = Channel<ByteArray>(Channel.UNLIMITED)
        voice = mine
        stage(Stage.LISTENING)
        job = scope.launch {
            try { question(mine) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { withContext(work) { runCatching { send(TEXT, Words.trouble(Trouble.OTHER, spoken)) } } }
            stage(Stage.ANSWERED)
        }
    }

    private suspend fun question(voice: Channel<ByteArray>) {
        withContext(work) { send(LISTENING, null) }
        val listener = withContext(work) { Listener(ears()) }
        val state = listen(voice, listener)
        stage(Stage.THINKING)
        withContext(work) { send(LISTENED, null) }
        val said = if (state == Listener.State.DONE) withContext(work) {
            val pcm = listener.loud()
            ears().language(pcm, languages())?.let { spoken = it; ears().text(pcm, it) }
        }.orEmpty() else ""
        delay(200) // the watch gets the end of listening first
        if (said.isBlank()) return withContext(work) { send(TEXT, Words.nothing(spoken)) }
        if (clock() - last > FORGET) memory.clear()
        val before = cleared
        val answer = try { withContext(work) { Words.forWatch(ask(memory.toList(), said)) } } catch (e: AskFailed) {
            val why = Words.trouble(e.trouble, spoken)
            withContext(work) { send(TEXT, why) }
            if (before == cleared) done(said, why)
            return
        }
        withContext(work) { send(TEXT, answer) }
        if (before != cleared) return
        memory += Turn(said, answer)
        if (memory.size > KEEP) memory.removeFirst()
        last = clock()
        done(said, answer)
    }

    private suspend fun listen(voice: Channel<ByteArray>, listener: Listener): Listener.State = decoder().use { decoder ->
        while (true) {
            // Nothing for 3 s: the watch stopped sending without saying so.
            val data = withTimeoutOrNull(3000) { voice.receiveCatching().getOrNull() } ?: return@use withContext(work) { listener.end() }
            val state = withContext(work) { listener.add(decoder.decode(data)) }
            if (state != Listener.State.GOING) return@use state
        }
        @Suppress("UNREACHABLE_CODE") Listener.State.NOTHING
    }

    private companion object {
        // Instructions for the Alexa screen, see findings.md.
        const val LISTENING = 0
        const val LISTENED = 1
        const val TEXT = 262
        const val KEEP = 4
        const val FORGET = 10 * 60_000L
    }
}
