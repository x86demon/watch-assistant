package dev.watchvoice.assistant

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

enum class Link { OFF, CONNECTING, ON, AWAY, NO_BLUETOOTH, NOT_PAIRED, WRONG_KEY, NOT_ALLOWED }

data class State(
    val link: Link = Link.OFF,
    val stage: Stage = Stage.IDLE,
    /** Kept only while the app runs. */
    val turns: List<Turn> = emptyList(),
    val watchKey: Boolean = false,
    val geminiKey: Boolean = false,
    val languages: List<String> = listOf("en"),
    val longer: Boolean = false,
) {
    val on get() = link in setOf(Link.CONNECTING, Link.ON, Link.AWAY, Link.NO_BLUETOOTH)
}

val LANGUAGES = listOf("en", "uk", "ru")

class App : Application() {
    lateinit var secrets: Secrets private set
    val state = MutableStateFlow(State())
    val gemini = Gemini()
    private val settings by lazy { getSharedPreferences("settings", Context.MODE_PRIVATE) }

    /** The switch, also after Android stopped the app. */
    var wanted: Boolean
        get() = settings.getBoolean("on", false)
        set(on) = settings.edit { putBoolean("on", on) }

    override fun onCreate() {
        super.onCreate()
        secrets = Secrets(this)
        // English for new users; version 0.1 had all three on without asking.
        if (!settings.contains("languages")) settings.edit { putString("languages", if (secrets.has(Secret.WATCH)) LANGUAGES.joinToString(",") else "en") }
        val languages = settings.getString("languages", null)?.split(",")?.filter { it in LANGUAGES }.orEmpty().ifEmpty { listOf("en") }
        state.value = State(watchKey = secrets.has(Secret.WATCH), geminiKey = secrets.has(Secret.GEMINI), languages = languages, longer = settings.getBoolean("longer", false))
    }

    fun save(s: Secret, text: String) = secrets.save(s, text).also { ok -> if (ok) state.update { if (s == Secret.WATCH) it.copy(watchKey = true) else it.copy(geminiKey = true) } }
    fun languages(all: List<String>) { settings.edit { putString("languages", all.joinToString(",")) }; state.update { it.copy(languages = all) } }
    fun longer(yes: Boolean) { settings.edit { putBoolean("longer", yes) }; state.update { it.copy(longer = yes) } }
    /** What the running assistant remembers goes too, so that it is not sent with the next question. */
    var forget: () -> Unit = {}
    fun clear() { forget(); state.update { it.copy(turns = emptyList(), stage = if (it.stage == Stage.ANSWERED) Stage.IDLE else it.stage) } }
    fun refused() = state.update { it.copy(link = Link.NOT_ALLOWED) }
    fun heard(question: String, answer: String) = state.update { it.copy(turns = (it.turns + Turn(question, answer)).takeLast(50)) }
}
