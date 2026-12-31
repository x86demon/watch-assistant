package dev.watchvoice.assistant

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private const val KEY_GUIDE = "https://github.com/x86demon/bandnav/blob/main/docs/guide.md#2-get-the-key-of-your-band"
private const val GEMINI = "https://aistudio.google.com/apikey"

/** The way from a new phone to the first question. Each step sees by itself when it is done. */
@Composable
fun SetupScreen(state: State, phone: Phone, actions: Actions, start: () -> Unit) = Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
    val done = listOf(phone.watch != null, state.watchKey, state.geminiKey, phone.busy == null && phone.unrestricted)
    val next = done.indexOf(false)
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
    LaunchedEffect(next) { chosen = null }
    val open = chosen ?: next
    Column(Modifier.weight(1f).widthIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 16.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
            Text("Ask your watch anything", style = Type.title)
            Text("Speak to the Alexa screen of your Redmi Watch 4 and read the answer there. Four steps, once.", color = hues.muted)
        }
        Step(1, "Find the watch", phone.watch ?: "", done[0], open == 0, { chosen = 0 }) {
            if (!phone.allowed) { Text("Allow Bluetooth, so that the app can reach the watch."); MainButton("Allow", Modifier.fillMaxWidth(), click = actions.allow) }
            else if (!phone.bluetooth) { Text("Bluetooth is off."); MainButton("Open Bluetooth settings", Modifier.fillMaxWidth(), click = actions.bluetooth) }
            else if (phone.watch == null) { Text("No Redmi Watch 4 is paired with this phone. Pair it in Mi Fitness, then come back."); QuietButton("Open Bluetooth settings", Modifier.fillMaxWidth(), click = actions.bluetooth) }
            else Text("${phone.watch} is paired with this phone.")
        }
        Step(2, "Enter the watch key", "Saved", done[1], open == 1, { chosen = 1 }) {
            Text("The watch talks only to an app that knows its key: 32 digits and letters that Mi Fitness made when it paired the watch.")
            WatchKeyEntry(actions)
        }
        Step(3, "Enter your Gemini key", "Saved", done[2], open == 2, { chosen = 2 }) {
            Text("Google gives it to you for free, without a payment card. Create it with your Google account and copy it.")
            GeminiKeyEntry(actions)
        }
        Step(4, "Make room for the assistant", "Done", done[3], open == 3, { chosen = 3 }) { Room(phone, actions) }
    }
    val ready = done.take(3).all { it }
    Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(16.dp, 8.dp, 16.dp, 16.dp)) { MainButton(if (ready) "Turn on the assistant" else "Turn on after step 3", Modifier.fillMaxWidth(), ready, start) }
}

@Composable
private fun Step(number: Int, title: String, result: String, done: Boolean, open: Boolean, choose: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(22.dp), if (open) hues.card else hues.ground, hues.ink) {
        Column(Modifier.animateContentSize()) {
            Row(Modifier.fillMaxWidth().clickable(!open, onClick = choose).semantics(mergeDescendants = true) { stateDescription = if (done) "Done" else "To do" }.padding(16.dp, if (open) 16.dp else 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).then(if (done) Modifier.background(hues.ink, CircleShape) else Modifier.border(1.5.dp, if (open) hues.ink else hues.muted, CircleShape)), Alignment.Center) {
                    if (done) Sign(R.drawable.check, hues.ground, Modifier.padding(3.dp)) else Text("$number", color = if (open) hues.ink else hues.muted, style = Type.smallStrong)
                }
                Column(Modifier.weight(1f)) { Text(title, color = if (open || done) hues.ink else hues.muted, style = Type.strong); if (done && !open && result.isNotEmpty()) Fine(result) }
            }
            if (open) Column(Modifier.padding(16.dp, 0.dp, 16.dp, 18.dp), Arrangement.spacedBy(12.dp), content = content)
        }
    }

/** What else wants the watch, and what might stop the app. */
@Composable
fun Room(phone: Phone, actions: Actions) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val mi = phone.busy
    if (mi != null) {
        Text("Mi Fitness holds the watch, and only one app can. Press \"Force stop\" on the next page. Open Mi Fitness again whenever you want to sync, with the assistant off.")
        MainButton("Open Mi Fitness settings", Modifier.fillMaxWidth()) { actions.page(mi.id) }
    } else Tick("Mi Fitness is not running")
    val others = phone.rivals.filter { it.id != Phone.MI && !it.stopped }
    if (others.isNotEmpty()) Fine("Also disconnect the watch in ${others.joinToString(" and ") { it.name }}, if it is connected there.")
    if (!phone.unrestricted) {
        Text("Android may stop the app while the phone is locked.")
        QuietButton("Let it run in the background", Modifier.fillMaxWidth(), click = actions.battery)
    } else Tick("May run in the background")
    if (phone.xiaomi) {
        Fine("Xiaomi phones have one more switch: in the app settings open Battery saver and choose \"No restrictions\".")
        QuietButton("Open app settings", Modifier.fillMaxWidth()) { actions.page("") }
    }
}

@Composable private fun Tick(text: String) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { Sign(R.drawable.check); Text(text) }

@Composable
fun WatchKeyEntry(actions: Actions, saved: () -> Unit = {}) {
    KeyEntry("Watch key", { if (WatchLink.key(it) == null) "This is not a watch key. It has 32 characters: 0-9 and a-f." else null }, actions.paste) { key ->
        if (actions.save(Secret.WATCH, key)) { saved(); null } else "The phone cannot keep the key safe."
    }
    QuietButton("How to get the key", Modifier.fillMaxWidth()) { actions.web(KEY_GUIDE) }
    Fine("Do not reset the watch or pair it again: that makes a new key.")
}

@Composable
fun GeminiKeyEntry(actions: Actions, saved: () -> Unit = {}) {
    QuietButton("Get a free key at Google", Modifier.fillMaxWidth()) { actions.web(GEMINI) }
    KeyEntry("Gemini key", { if (it.length !in 20..200) "This is not a whole Gemini key." else null }, actions.paste) { key ->
        // Without internet or with a used up limit the key may still be right.
        when (val t = actions.test(key)) {
            Trouble.KEY, Trouble.REGION -> Words.trouble(t, "en").replace(" Check it on the phone.", " Copy it once more.")
            Trouble.OFFLINE -> "No internet connection, so the key was not checked. Try again."
            else -> if (actions.save(Secret.GEMINI, key)) { saved(); null } else "The phone cannot keep the key safe."
        }
    }
    Fine("Only the text of your questions goes to Google, never your voice. With a free key Google may use it to improve its products, so ask nothing private.")
}

/** save returns what is wrong, or null. */
@Composable
private fun KeyEntry(name: String, check: (String) -> String?, paste: () -> String, save: suspend (String) -> String?) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    // Not kept with the state of the screen: the key has one place only.
    var text by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun put(new: String) { text = new.filterNot { it.isWhitespace() }.take(200); problem = null }
    OutlinedTextField(
        text, ::put, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true, isError = problem != null, textStyle = Type.body, shape = RoundedCornerShape(16.dp),
        label = { Text(name) }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        trailingIcon = { TextButton({ put(paste()) }, enabled = !busy) { Text("Paste", color = hues.ink, style = Type.strong) } },
    )
    problem?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = hues.alert, style = Type.small) }
    MainButton(if (busy) "Checking" else "Save", Modifier.fillMaxWidth(), text.isNotEmpty() && !busy) {
        problem = check(text)
        if (problem == null) scope.launch { busy = true; problem = save(text); busy = false; if (problem == null) text = "" }
    }
}
