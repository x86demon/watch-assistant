package dev.watchvoice.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher

/** Holds the watch while the switch is on, and answers its Alexa screen. */
@SuppressLint("MissingPermission")
class AssistantService : Service() {
    private val app get() = application as App
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val pool = Executors.newFixedThreadPool(2)
    private val work = pool.asCoroutineDispatcher()
    /** Bluetooth was switched on, or the watch came near. */
    private val nudge = Channel<Unit>(Channel.CONFLATED)
    private val lock by lazy { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WatchAssistant:question").apply { setReferenceCounted(false) } }
    private var running = false
    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var link: WatchLink? = null
    private var ears: TinyEars? = null
    private lateinit var assistant: Assistant

    private val radio = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == BluetoothAdapter.ACTION_STATE_CHANGED && intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, 0) != BluetoothAdapter.STATE_ON) return
            nudge.trySend(Unit)
        }
    }

    private fun note(line: String) { Log.i(TAG, line); Journal.add(line) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) app.wanted = false
        try {
            startForeground(1, note(app.state.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (e: RuntimeException) { // no permission, or Android does not allow it now
            note("cannot start: ${e.javaClass.simpleName}")
            return quit(if (allowed()) Link.OFF else Link.NOT_ALLOWED)
        }
        if (!app.wanted) return quit(Link.OFF)
        if (!running) begin()
        return START_STICKY
    }

    private fun quit(why: Link): Int {
        show(why)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        return START_NOT_STICKY
    }

    private fun allowed() = checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun begin() {
        running = true
        assistant = Assistant(
            scope, work, ::ears, ::OpusDecoder, { app.state.value.languages },
            { before, question -> app.gemini.ask(app.secrets[Secret.GEMINI] ?: throw AskFailed(Trouble.KEY), before, question, app.state.value.longer) },
            { type, text -> (link ?: throw IOException("no link")).instruct(type, text); note("sent $type") },
            { s ->
                note("$s")
                if (s == Stage.IDLE || s == Stage.ANSWERED) { if (lock.isHeld) lock.release() } else lock.acquire(60_000)
                app.state.update { it.copy(stage = s) }
            },
            { question, answer -> app.heard(question, answer) },
        )
        app.forget = assistant::forget
        ContextCompat.registerReceiver(this, radio, IntentFilter(BluetoothDevice.ACTION_ACL_CONNECTED).apply { addAction(BluetoothAdapter.ACTION_STATE_CHANGED) }, ContextCompat.RECEIVER_EXPORTED)
        scope.launch { withContext(work) { runCatching { ears() }.onFailure { note("speech models: $it") } } }
        scope.launch { keep() }
    }

    /** Loaded once; the first time they are copied out of the app, because TinyASR reads files. */
    @Synchronized private fun ears(): Ears = ears ?: run {
        val folder = File(noBackupFilesDir, "models")
        val mark = File(folder, "from ${packageManager.getPackageInfo(packageName, 0).lastUpdateTime}")
        if (!mark.exists()) {
            folder.deleteRecursively(); folder.mkdirs()
            for (name in listOf("en-ru-uk.tzf", "silero_vad.onnx", "tinylid.bin")) assets.open(name).use { from -> File(folder, name).outputStream().use { from.copyTo(it) } }
            mark.createNewFile()
        }
        TinyEars(folder).also { ears = it }
    }

    private suspend fun keep() {
        var failed = 0
        while (true) {
            if (!allowed()) return finish(Link.NOT_ALLOWED)
            val adapter = getSystemService(BluetoothManager::class.java)?.adapter
            if (adapter?.isEnabled != true) { show(Link.NO_BLUETOOTH); nap(60_000); continue }
            val watch = adapter.bondedDevices.orEmpty().firstOrNull { it.name.orEmpty().startsWith("Redmi Watch 4") } ?: return finish(Link.NOT_PAIRED)
            val key = app.secrets[Secret.WATCH]?.let(WatchLink::key) ?: return finish(Link.WRONG_KEY)
            if (failed == 0) show(Link.CONNECTING)
            val since = System.currentTimeMillis()
            try { hold(watch, key) } catch (e: BandRefused) { return finish(Link.WRONG_KEY) } catch (e: IOException) { note("no link: ${e.message}") }
            assistant.stop()
            show(Link.AWAY)
            failed = if (System.currentTimeMillis() - since > 60_000) 1 else failed + 1
            nap(listOf(3_000L, 10_000L, 30_000L, 60_000L)[minOf(failed, 4) - 1])
        }
    }

    private suspend fun nap(ms: Long) { withTimeoutOrNull(ms) { nudge.receive(); delay(1500) } }

    /** Returns or throws when the link has ended. */
    private suspend fun hold(watch: BluetoothDevice, key: ByteArray) {
        val s = watch.createRfcommSocketToServiceRecord(SERIAL)
        socket = s
        val ended = CompletableDeferred<Unit>()
        // Closing the socket is the only way to end a connect or a login that hangs.
        val late = scope.launch { delay(30_000); withContext(Dispatchers.IO) { runCatching { s.close() } } }
        try {
            withContext(Dispatchers.IO) {
                s.connect()
                val l = WatchLink(s.inputStream, s.outputStream, key, { ended.complete(Unit) }) { content -> scope.launch { voiceMessages(content)?.forEach(assistant::take) } }
                l.login()
                link = l
            }
            late.cancel()
            show(Link.ON)
            ended.await()
        } finally {
            late.cancel()
            link = null
            socket = null
            runCatching { s.close() }
        }
    }

    private fun finish(why: Link) { app.wanted = false; quit(why) }

    private fun show(l: Link) {
        note("$l")
        app.state.update { it.copy(link = l, stage = if (l == Link.ON) it.stage else Stage.IDLE) }
        if (app.state.value.on) getSystemService(NotificationManager::class.java).notify(1, note(app.state.value))
    }

    override fun onDestroy() {
        if (running) { unregisterReceiver(radio); assistant.stop(); app.forget = {} }
        scope.cancel()
        runCatching { socket?.close() }
        // After whatever still uses the models.
        pool.shutdown()
        val old = this
        Thread { if (pool.awaitTermination(1, java.util.concurrent.TimeUnit.MINUTES)) synchronized(old) { ears?.close(); ears = null } }.start()
        if (app.state.value.on) app.state.update { it.copy(link = Link.OFF, stage = Stage.IDLE) }
        super.onDestroy()
    }

    private fun note(s: State): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("link", "Watch connection", NotificationManager.IMPORTANCE_LOW))
        return NotificationCompat.Builder(this, "link")
            .setSmallIcon(R.drawable.mic)
            .setContentTitle(if (s.link == Link.ON) "Open Alexa on the watch to ask" else "Watch not connected")
            .setContentText(if (s.link == Link.ON) "The watch is connected." else "Trying to reach it.")
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, "Turn off", PendingIntent.getService(this, 1, Intent(this, AssistantService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(true).setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val TAG = "WatchAssistant" // states only: never keys, questions or answers
        private const val STOP = "stop"
        private val SERIAL = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")

        fun turn(context: Context, on: Boolean) {
            (context.applicationContext as App).wanted = on
            val intent = Intent(context, AssistantService::class.java)
            if (on) context.startForegroundService(intent) else context.stopService(intent)
        }
    }
}
