package dev.watchvoice.assistant

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class Actions(
    val turn: (Boolean) -> Unit = {},
    val allow: () -> Unit = {},
    val save: (Secret, String) -> Boolean = { _, _ -> true },
    val languages: (List<String>) -> Unit = {},
    val longer: (Boolean) -> Unit = {},
    val clear: () -> Unit = {},
    val test: suspend (String?) -> Trouble? = { null },
    val paste: () -> String = { "" },
    val page: (String) -> Unit = {},
    val bluetooth: () -> Unit = {},
    val battery: () -> Unit = {},
    val web: (String) -> Unit = {},
    val report: () -> String = { "" },
    val share: (String) -> Unit = {},
)

enum class Page { HOME, SETTINGS, ABOUT, REPORT }

@Composable
fun Screens(state: State, phone: Phone, actions: Actions, first: Page = Page.HOME) {
    var page by rememberSaveable { mutableStateOf(first) }
    // Ready once: later only what is wrong is shown, not the whole way again.
    var setup by rememberSaveable { mutableStateOf(!(state.watchKey && state.geminiKey)) }
    BackHandler(page != Page.HOME) { page = if (page == Page.SETTINGS) Page.HOME else Page.SETTINGS }
    when {
        page == Page.SETTINGS -> SettingsScreen(state, phone, actions, { page = Page.ABOUT }, { page = Page.REPORT }) { page = Page.HOME }
        page == Page.ABOUT -> AboutScreen(actions) { page = Page.SETTINGS }
        page == Page.REPORT -> ReportScreen(actions) { page = Page.SETTINGS }
        setup && !state.on -> SetupScreen(state, phone, actions) { setup = false; actions.turn(true) }
        else -> HomeScreen(state, phone, actions) { page = Page.SETTINGS }
    }
}

/** What to do now, and why nothing works when it does not. */
class Advice(val title: String, val text: String, val button: String? = null, val click: () -> Unit = {})

fun advice(s: State, p: Phone, a: Actions): Advice = when (s.link) {
    Link.OFF -> Advice("The assistant is off", "Mi Fitness can use the watch now.")
    Link.CONNECTING -> Advice("Connecting", "Keep the watch near the phone.")
    Link.ON -> when (s.stage) {
        Stage.LISTENING -> Advice("Listening", "It stops by itself after your last word.")
        Stage.THINKING -> Advice("Getting the answer", "This takes a few seconds.")
        Stage.ANSWERED -> Advice("Answered", "The same text is on the watch.")
        Stage.IDLE -> Advice("Ready for a question", "Open Alexa on the watch and speak.")
    }
    Link.AWAY -> p.busy?.let { Advice("Mi Fitness has the watch", "Only one app can use it. Force stop Mi Fitness, then come back.", "Open Mi Fitness settings") { a.page(it.id) } }
        ?: Advice("The watch does not answer", (p.rivals.filter { it.id != Phone.MI && !it.stopped }.map { it.name }.takeIf { it.isNotEmpty() }?.let { "If it is near, disconnect it in ${it.joinToString(" and ")}. " } ?: "Bring it near the phone. ") + "The app keeps trying.")
    Link.NO_BLUETOOTH -> Advice("Bluetooth is off", "Turn it on to reach the watch.", "Open Bluetooth settings", a.bluetooth)
    Link.NOT_PAIRED -> Advice("No Redmi Watch 4 found", "Pair the watch with this phone in Mi Fitness first.", "Open Bluetooth settings", a.bluetooth)
    Link.WRONG_KEY -> Advice("The watch refused the key", "The key changes when the watch is paired again. Enter the new one in Settings.")
    Link.NOT_ALLOWED -> Advice("Bluetooth is not allowed", "Allow \"Nearby devices\" for this app, then turn it on again.", "Open app settings") { a.page("") }
}

/** The watch is big until there is something to read. Then it stands in one row with the state and the switch, and the answers get the room. */
@Composable
private fun HomeScreen(state: State, phone: Phone, actions: Actions, settings: () -> Unit) = Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    val now = advice(state, phone, actions)
    val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
    val reading = state.turns.isNotEmpty()
    if (reading) {
        Column(Modifier.fillMaxWidth().background(hues.field).statusBarsPadding().windowInsetsPadding(sides), horizontalAlignment = Alignment.CenterHorizontally) {
            Bar(settings)
            // With big letters the button does not fit beside the text.
            val beside = state.on && LocalDensity.current.fontScale < 1.3f
            Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(16.dp, 0.dp, 16.dp, 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                WatchPicture(state, small = true)
                Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) { Text(now.title, style = Type.strong.copy(fontSize = 18.sp)); Fine(now.text) }
                if (beside) QuietButton("Turn off") { actions.turn(false) }
            }
            Buttons(state, now, actions, !beside, Modifier.padding(16.dp, 0.dp, 16.dp, 14.dp))
        }
        val list = rememberLazyListState()
        LaunchedEffect(state.turns.size) { list.animateScrollToItem(0) }
        LazyColumn(Modifier.weight(1f).widthIn(max = 560.dp).fillMaxWidth().windowInsetsPadding(sides), list, contentPadding = PaddingValues(20.dp, 0.dp, 20.dp, 20.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())) {
            itemsIndexed(state.turns.asReversed()) { i, t ->
                if (i > 0) HorizontalDivider(color = hues.line)
                SelectionContainer {
                    Column(Modifier.fillMaxWidth().padding(vertical = 20.dp), Arrangement.spacedBy(6.dp)) {
                        Text(t.question, color = hues.muted, style = Type.strong)
                        Text(t.answer, style = if (i == 0) Type.latest else Type.answer)
                    }
                }
            }
            item {
                HorizontalDivider(color = hues.line)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Fine("Kept until the app closes", Modifier.weight(1f))
                    TextButton(actions.clear) { Text("Clear answers", color = hues.ink, style = Type.strong) }
                }
            }
        }
    } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.fillMaxWidth().background(hues.field).statusBarsPadding().windowInsetsPadding(sides).padding(bottom = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Bar(settings)
            WatchPicture(state)
            Column(Modifier.padding(20.dp, 14.dp, 20.dp, 0.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                Text(now.title, style = Type.title, textAlign = TextAlign.Center)
                Text(now.text, color = hues.muted, textAlign = TextAlign.Center)
            }
            Buttons(state, now, actions, true, Modifier.padding(20.dp, 16.dp, 20.dp, 0.dp))
            if (state.on) Fine("Mi Fitness cannot sync until you turn it off.", Modifier.padding(20.dp, 10.dp, 20.dp, 0.dp))
        }
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().windowInsetsPadding(sides).navigationBarsPadding()) {
            Examples(state.languages)
        }
    }
}

/** The one that solves the problem first, then on or off. */
@Composable
private fun Buttons(state: State, now: Advice, actions: Actions, power: Boolean, modifier: Modifier) {
    if (now.button == null && !power) return
    Column(modifier.widthIn(max = 560.dp).fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        now.button?.let { MainButton(it, Modifier.fillMaxWidth(), click = now.click) }
        if (power) {
            if (state.on || now.button != null) QuietButton(if (state.on) "Turn off" else "Turn on", Modifier.fillMaxWidth()) { actions.turn(!state.on) }
            else MainButton("Turn on", Modifier.fillMaxWidth()) { actions.turn(true) }
        }
    }
}

@Composable private fun Bar(settings: () -> Unit) = TopBar("Watch Assistant", null) { IconButton(settings) { Sign(R.drawable.gear, what = "Settings") } }

@Composable
fun VoiceSwitch(on: Boolean, enabled: Boolean = true) = Switch(on, null, enabled = enabled, colors = SwitchDefaults.colors(checkedTrackColor = hues.voice, checkedThumbColor = hues.onVoice, checkedBorderColor = hues.voice, uncheckedTrackColor = hues.ground, uncheckedThumbColor = hues.muted, uncheckedBorderColor = hues.muted, disabledCheckedTrackColor = hues.voice.copy(alpha = 0.55f), disabledCheckedThumbColor = hues.onVoice, disabledCheckedBorderColor = Color.Transparent))

@Composable
private fun Examples(languages: List<String>) = Column(Modifier.padding(20.dp, 18.dp, 20.dp, 24.dp), Arrangement.spacedBy(8.dp)) {
    Heading("Try asking")
    val all = mapOf(
        "uk" to listOf("Скільки варити яйце некруто?", "Коли заснували Львів?"),
        "ru" to listOf("Сколько грамм в стакане муки?", "Почему небо голубое?"),
        "en" to listOf("How do I say thank you in Japanese?", "What is 15 percent of 240?"),
    )
    for (l in languages) for (q in all.getValue(l).take(if (languages.size > 1) 1 else 2)) Text(q, style = Type.answer)
    Fine("You can ask on: it remembers the last four questions for ten minutes. It has no internet, so it knows no news or weather.", Modifier.padding(top = 4.dp))
}
