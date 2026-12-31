package dev.watchvoice.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/** An app that also talks to the watch. The watch takes one at a time. */
data class Rival(val name: String, val id: String, val stopped: Boolean)

/** What matters outside the app; looked at again whenever the app comes to the front. */
data class Phone(
    val allowed: Boolean = false,
    val bluetooth: Boolean = true,
    val watch: String? = null,
    val rivals: List<Rival> = emptyList(),
    val unrestricted: Boolean = false,
    /** Has its own way to stop apps, beside the one of Android. */
    val xiaomi: Boolean = false,
) {
    /** Mi Fitness connects by itself. In the others the user decides. */
    val busy get() = rivals.firstOrNull { it.id == MI && !it.stopped }

    companion object {
        const val MI = "com.xiaomi.wearable"
        const val WATCH = "Redmi Watch 4"
        // Also in the manifest.
        private val APPS = listOf("Mi Fitness" to MI, "Gadgetbridge" to "nodomain.freeyourgadget.gadgetbridge", "BandNav" to "dev.bandnav.phone")

        @SuppressLint("MissingPermission")
        fun look(c: Context): Phone {
            val allowed = c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
            val radio = c.getSystemService(BluetoothManager::class.java)?.adapter
            return Phone(
                allowed, radio?.isEnabled == true,
                if (allowed) radio?.bondedDevices.orEmpty().mapNotNull { it.name }.firstOrNull { it.startsWith(WATCH) } else null,
                APPS.mapNotNull { (name, id) -> runCatching { c.packageManager.getApplicationInfo(id, 0) }.getOrNull()?.let { Rival(name, id, it.flags and ApplicationInfo.FLAG_STOPPED != 0) } },
                c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName),
                Build.MANUFACTURER.equals("xiaomi", true),
            )
        }

        fun page(c: Context, app: String) = open(c, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app, null)))
        fun bluetooth(c: Context) = open(c, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        fun web(c: Context, page: String) = open(c, Intent(Intent.ACTION_VIEW, Uri.parse(page)))
        @SuppressLint("BatteryLife") // the app is useless when Android stops it
        fun battery(c: Context) = open(c, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.fromParts("package", c.packageName, null)))
        fun send(c: Context, text: String) = open(c, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "Watch Assistant: a problem").putExtra(Intent.EXTRA_TEXT, text), null))

        private fun open(c: Context, i: Intent) { try { c.startActivity(i) } catch (e: ActivityNotFoundException) { /* nothing on this phone can do it */ } }
    }
}

/** What happened, for a report of a problem: states and times, never keys, questions or answers. */
object Journal {
    private val lines = ArrayDeque<String>()
    @Synchronized fun add(line: String) { lines += java.time.LocalDateTime.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS).toString().replace('T', ' ') + " " + line; if (lines.size > 300) lines.removeFirst() }
    @Synchronized fun report(s: State, p: Phone, version: String) = buildString {
        appendLine("What went wrong: ")
        appendLine()
        appendLine("Watch Assistant $version, Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Link ${s.link}, languages ${s.languages.joinToString()}, longer ${s.longer}, watch paired ${p.watch != null}, runs in the background ${p.unrestricted}")
        appendLine("Other apps: ${p.rivals.joinToString { it.name + if (it.stopped) " stopped" else "" }.ifEmpty { "none" }}")
        appendLine()
        lines.forEach(::appendLine)
    }
}
