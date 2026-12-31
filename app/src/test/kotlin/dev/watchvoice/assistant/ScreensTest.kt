package dev.watchvoice.assistant

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws the screens into build/shots, to look at. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h873dp-xhdpi")
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun shot(name: String, state: State, phone: Phone = GOOD, page: Page = Page.HOME, dark: Boolean = false) {
        rule.setContent { Look(dark) { Screens(state, phone, Actions(report = { Journal.add("ON"); Journal.report(state, phone, VERSION) }), page) } }
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(picture)) }
        val f = File(System.getProperty("voice.shots")!!, "$name.png").apply { parentFile!!.mkdirs() }
        f.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun setup1() = shot("setup1", State(), Phone())
    @Test fun setup3() = shot("setup3", State(watchKey = true), GOOD)
    @Test fun setup4() = shot("setup4", State(watchKey = true, geminiKey = false), GOOD.copy(rivals = listOf(MI)), dark = true)
    @Test fun ready() = shot("ready", READY)
    @Test fun off() = shot("off", READY.copy(link = Link.OFF))
    @Test fun listening() = shot("listening", READY.copy(stage = Stage.LISTENING, turns = TALK), dark = true)
    @Test fun answered() = shot("answered", READY.copy(stage = Stage.ANSWERED, turns = TALK))
    @Test fun busy() = shot("busy", READY.copy(link = Link.AWAY), GOOD.copy(rivals = listOf(MI)))
    @Test fun busyTalk() = shot("busyTalk", READY.copy(link = Link.AWAY, turns = TALK), GOOD.copy(rivals = listOf(MI)))
    @Test fun offTalk() = shot("offTalk", READY.copy(link = Link.OFF, turns = TALK))
    @Test fun report() = shot("report", READY, page = Page.REPORT)
    @Test fun settings() = shot("settings", READY, page = Page.SETTINGS)
    @Test fun about() = shot("about", READY, page = Page.ABOUT)
    @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.5f) @Test fun small() = shot("small", READY.copy(turns = TALK))
    @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.5f) @Test fun smallSetup() = shot("smallSetup", State(), Phone())

    private companion object {
        val MI = Rival("Mi Fitness", Phone.MI, false)
        val GOOD = Phone(allowed = true, watch = "Redmi Watch 4 1A2B", rivals = listOf(MI.copy(stopped = true)), unrestricted = true, xiaomi = true)
        val READY = State(Link.ON, watchKey = true, geminiKey = true)
        val TALK = listOf(Turn("How long do I boil an egg for a soft yolk?", "About six minutes in boiling water, then straight into cold water. Take seven if the egg is from the fridge."), Turn("And for a hard one?", "Ten to eleven minutes. Cool it in cold water so that it peels easily."), Turn("What is 15 percent of 240?", "15 percent of 240 is 36."))
    }
}
