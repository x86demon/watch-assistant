package dev.watchvoice.assistant

import android.Manifest
import android.content.ClipboardManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val app get() = application as App
    private var phone by mutableStateOf(Phone())
    private var starting = false
    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        phone = Phone.look(this)
        if (starting) { starting = false; if (phone.allowed) AssistantService.turn(this, true) else app.refused() }
        else if (!phone.allowed && !shouldShowRequestPermissionRationale(Manifest.permission.BLUETOOTH_CONNECT)) Phone.page(this, packageName) // Android does not ask any more
    }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        enableEdgeToEdge()
        val actions = Actions(
            ::turn, ::allow, app::save, app::languages, app::longer, app::clear, ::test, ::paste,
            { Phone.page(this, it.ifEmpty { packageName }) }, { Phone.bluetooth(this) }, { Phone.battery(this) }, { Phone.web(this, it) },
            { Journal.report(app.state.value, phone, VERSION) }, { Phone.send(this, it) },
        )
        setContent {
            val state by app.state.collectAsState()
            Look { Screens(state, phone, actions) }
        }
        // Another app may have taken the watch meanwhile.
        lifecycleScope.launch { app.state.map { it.link }.distinctUntilChanged().collect { phone = Phone.look(this@MainActivity) } }
    }

    override fun onResume() {
        super.onResume()
        phone = Phone.look(this)
        // A stopped app is marked as stopped a moment later.
        lifecycleScope.launch { delay(1000); phone = Phone.look(this@MainActivity) }
        if (app.wanted && !app.state.value.on && phone.allowed) AssistantService.turn(this, true)
    }

    private fun allow() = ask.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT) + if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.POST_NOTIFICATIONS) else emptyArray())

    private fun turn(on: Boolean) {
        if (!on || Phone.look(this).allowed) return AssistantService.turn(this, on)
        starting = true
        allow()
    }

    private fun paste() = getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()

    /** Null: the key works. Without one, the saved key is tried. */
    private suspend fun test(new: String?): Trouble? = withContext(Dispatchers.IO) {
        val key = new ?: app.secrets[Secret.GEMINI] ?: return@withContext Trouble.KEY
        try { app.gemini.ask(key, emptyList(), "Say hello in one word."); null } catch (e: AskFailed) { e.trouble }
    }
}
