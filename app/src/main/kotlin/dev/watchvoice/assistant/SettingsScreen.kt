package dev.watchvoice.assistant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

const val VERSION = "0.2.1 alpha"

@Composable
private fun Sheet(title: String, back: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
    TopBar(title, back)
    Column(Modifier.weight(1f).widthIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(16.dp, 4.dp, 16.dp, 24.dp), Arrangement.spacedBy(12.dp), content = content)
}

@Composable
fun SettingsScreen(state: State, phone: Phone, actions: Actions, about: () -> Unit, report: () -> Unit, back: () -> Unit) = Sheet("Settings", back) {
    Panel {
        Heading("Languages you speak")
        Fine("The app hears which one it is. With fewer languages it is mistaken less often.")
        for ((code, name) in listOf("en" to "English", "uk" to "Ukrainian", "ru" to "Russian")) {
            val on = code in state.languages
            Line(name, null, on, !on || state.languages.size > 1) { yes -> actions.languages(LANGUAGES.filter { if (it == code) yes else it in state.languages }) }
        }
    }
    Panel { Line("Longer answers", if (state.longer) "Up to eight sentences" else "Now up to three sentences", state.longer, true, actions.longer) }
    Panel {
        var open by remember { mutableStateOf<Secret?>(null) }
        Heading("Keys")
        Fine("Stored encrypted, only on this phone.")
        KeyLine("Watch key", state.watchKey, open == Secret.WATCH) { open = if (open == Secret.WATCH) null else Secret.WATCH }
        if (open == Secret.WATCH) WatchKeyEntry(actions) { open = null }
        KeyLine("Gemini key", state.geminiKey, open == Secret.GEMINI) { open = if (open == Secret.GEMINI) null else Secret.GEMINI }
        if (open == Secret.GEMINI) GeminiKeyEntry(actions) { open = null } else if (state.geminiKey) TestKey(actions)
    }
    Panel { Heading("Connection"); Room(phone, actions) }
    Panel {
        Heading("Help the test")
        Fine("The report has the times and states of the connection and the names of the phone and other watch apps. It has no keys, questions or answers. You see it before you send it.")
        QuietButton("Report a problem", Modifier.fillMaxWidth(), click = report)
        QuietButton("About Watch Assistant", Modifier.fillMaxWidth(), click = about)
    }
}

@Composable
fun ReportScreen(actions: Actions, back: () -> Unit) = Sheet("Report a problem", back) {
    val text = remember { actions.report() }
    Fine("This is all that is sent. It has no keys, questions or answers. Add what went wrong before you send it.", Modifier.padding(horizontal = 4.dp))
    MainButton("Share the report", Modifier.fillMaxWidth()) { actions.share(text) }
    Panel { SelectionContainer { Text(text, style = Type.small) } }
}

@Composable
private fun TestKey(actions: Actions) {
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    QuietButton(if (busy) "Testing" else "Test the Gemini key", Modifier.fillMaxWidth(), !busy) { scope.launch { busy = true; result = null; result = actions.test(null)?.let { Words.trouble(it, "en") } ?: "The key works."; busy = false } }
    result?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Type.small) }
}

@Composable
private fun KeyLine(name: String, saved: Boolean, open: Boolean, click: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = click).heightIn(min = 48.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Column { Text(name, style = Type.strong); Fine(if (saved) "Saved" else "Not entered") }
    Text(if (open) "Close" else if (saved) "Replace" else "Enter", style = Type.strong)
}

@Composable
private fun Line(name: String, hint: String?, on: Boolean, enabled: Boolean, change: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().toggleable(on, enabled, Role.Switch, onValueChange = change).heightIn(min = 48.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(name, style = Type.strong); hint?.let { Fine(it) } }
        VoiceSwitch(on, enabled)
    }

@Composable
fun AboutScreen(actions: Actions, back: () -> Unit) = Sheet("About", back) {
    Panel { Text("Watch Assistant", style = Type.title); Text("Version $VERSION"); Fine("A test version. It works with the Redmi Watch 4 only.") }
    Panel {
        Heading("Privacy")
        Text("No account, no ads, no tracking.")
        Fine("Your voice is turned into text on this phone and is not stored. The text of a question, and of the last four, goes to Google Gemini with your own key. Answers stay in memory until the app closes.")
    }
    Panel {
        Heading("Made with")
        Fine("Connection to the watch written after Gadgetbridge, GNU AGPL 3.0. This app is under the same licence: whoever gave it to you also gives you its source code.")
        Fine("Speech recognition by TinyASR, Apache License 2.0. Its models were trained on YODAS v3 by ESPnet, CC BY 3.0.")
        Fine("Silero VAD, MIT License. Opus by Xiph.Org and others, BSD License.")
        Fine("Onest by the Onest Project Authors, SIL Open Font License 1.1.")
        QuietButton("Licence: GNU AGPL 3.0", Modifier.fillMaxWidth()) { actions.web("https://www.gnu.org/licenses/agpl-3.0.html") }
    }
    Fine("Not made, supported or approved by Xiaomi, Amazon or Google.", Modifier.padding(horizontal = 4.dp))
}
