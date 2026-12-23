package app.kino

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager
import android.service.quicksettings.TileService
import android.content.ComponentName
import app.kino.ServerState.Phase
import app.kino.server.LocalNetwork
import app.kino.server.MdnsResponder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Keeps the server alive while films are shared. Everything that would let the phone fall asleep in the middle of
 * a film is held for as long as the service runs, without a timeout.
 */
class ServerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var mdns: MdnsResponder? = null
    private val releases = mutableListOf<() -> Unit>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startForeground(NOTIFICATION, notification(getString(R.string.status_starting)), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (e: ForegroundServiceStartNotAllowedException) {
            // Android restarted the killed service in the background but doesn't let it run there.
            stopSelf()
            return START_NOT_STICKY
        }
        // A null intent means Android restarted the service after it was killed.
        if (intent?.action == ACTION_STOP || (intent == null && !kino.settings.value.running)) {
            shutdown()
            return START_NOT_STICKY
        }
        if (job == null) {
            kino.settings.setRunning(true)
            holdLocks()
            job = scope.launch { run() }
        }
        return START_STICKY
    }

    @Suppress("DEPRECATION")
    private fun holdLocks() {
        val power = getSystemService(PowerManager::class.java)
        val wifi = applicationContext.getSystemService(WifiManager::class.java)
        power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kino:server").apply {
            setReferenceCounted(false)
            @android.annotation.SuppressLint("WakelockTimeout") // A film may be longer than any timeout; auto-off ends it.
            acquire()
            releases += { if (isHeld) release() }
        }
        // Newer Android versions may treat HIGH_PERF like LOW_LATENCY, which only works while the app is visible and the
        // screen is on. Holding both gives the best result on every version; "cinema mode" covers the rest.
        for (mode in listOf(WifiManager.WIFI_MODE_FULL_HIGH_PERF, WifiManager.WIFI_MODE_FULL_LOW_LATENCY)) {
            wifi.createWifiLock(mode, "kino:$mode").apply {
                setReferenceCounted(false)
                acquire()
                releases += { if (isHeld) release() }
            }
        }
        wifi.createMulticastLock("kino:mdns").apply {
            setReferenceCounted(false)
            acquire()
            releases += { if (isHeld) release() }
        }
    }

    private suspend fun run() {
        val app = kino
        app.state.value = ServerState(Phase.STARTING)
        try {
            app.server.start(app.settings.value.port)
        } catch (e: IOException) {
            app.state.value = ServerState(error = e.message ?: e.javaClass.simpleName)
            shutdown()
            return
        }
        startMdns()
        refresh(Phase.ON)
        TileService.requestListeningState(this, ComponentName(this, KinoTile::class.java))
        scope.launch {
            app.settings.flow.distinctUntilChangedBy { it.networkName }.drop(1).collect { startMdns() }
        }
        scope.launch {
            app.settings.flow.distinctUntilChangedBy { it.port }.drop(1).collect {
                app.server.stop()
                runCatching { app.server.start(it.port) }
            }
        }
        scope.launch {
            app.settings.flow.distinctUntilChangedBy { it.folders to it.phoneVideos }.drop(1).collect {
                app.library.invalidate()
                app.server.invalidate()
            }
        }
        var lastPlayed = System.currentTimeMillis()
        while (scope.isActive) {
            delay(1_500)
            refresh(Phase.ON)
            val now = System.currentTimeMillis()
            if (app.state.value.streams.isNotEmpty()) lastPlayed = now
            val limit = app.settings.value.autoOffMinutes
            if (limit > 0 && now - lastPlayed > limit * 60_000L) {
                shutdown()
                return
            }
        }
    }

    private fun startMdns() {
        mdns?.stop()
        val m = MdnsResponder(kino.settings.value.networkName)
        mdns = try {
            m.start(LocalNetwork.addresses())
            m
        } catch (e: IOException) {
            null
        }
    }

    private var shown = ""

    private fun refresh(phase: Phase) {
        val app = kino
        val local = LocalNetwork.addresses()
        mdns?.update(local)
        app.state.update {
            ServerState(phase, app.server.port, mdns?.host, local.map { a -> a.address.hostAddress.orEmpty() }, app.server.active())
        }
        val s = app.state.value
        val text = s.streams.firstOrNull()?.let { getString(R.string.notification_playing, it.path.last()) }
            ?: s.address?.let { getString(R.string.notification_idle, it) } ?: getString(R.string.no_network_title)
        if (text != shown) {
            shown = text
            getSystemService(android.app.NotificationManager::class.java).notify(NOTIFICATION, notification(text))
        }
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getForegroundService(this, 1, Intent(this, ServerService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, KinoApp.CHANNEL)
            .setSmallIcon(R.drawable.ic_kino)
            .setContentTitle(getString(R.string.notification_on))
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(Notification.Action.Builder(null, getString(R.string.turn_off), stop).build())
            .build()
    }

    private fun shutdown() {
        kino.settings.setRunning(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        val app = kino
        val responder = mdns
        // Closing sockets is network work and must not happen on the main thread.
        Thread {
            responder?.stop()
            app.server.stop()
            app.state.update { ServerState(error = it.error.takeIf { _ -> it.phase == Phase.OFF }) }
            TileService.requestListeningState(app, ComponentName(app, KinoTile::class.java))
        }.apply { start(); join(1_000) }
        releases.forEach { it() }
        releases.clear()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION = 1
        private const val ACTION_STOP = "app.kino.STOP"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, ServerService::class.java))
        }

        fun stop(context: Context) {
            context.kino.settings.setRunning(false)
            context.stopService(Intent(context, ServerService::class.java))
        }
    }
}
