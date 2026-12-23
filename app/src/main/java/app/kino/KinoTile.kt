package app.kino

import android.app.PendingIntent
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/** Quick Settings tile: turn sharing on without opening the app. */
class KinoTile : TileService() {
    private var scope: CoroutineScope = MainScope()
    private var job: Job? = null

    override fun onStartListening() {
        job?.cancel()
        job = scope.launch(Dispatchers.Main.immediate) {
            kino.state.collect { s ->
                val tile = qsTile ?: return@collect
                tile.state = if (s.phase == ServerState.Phase.OFF) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
                tile.subtitle = s.address ?: getString(if (s.phase == ServerState.Phase.OFF) R.string.status_off else R.string.no_network_title)
                tile.updateTile()
            }
        }
    }

    override fun onStopListening() {
        job?.cancel()
    }

    override fun onClick() {
        if (kino.state.value.phase != ServerState.Phase.OFF) {
            ServerService.stop(this)
            return
        }
        try {
            ServerService.start(this)
        } catch (e: IllegalStateException) {
            // Android may refuse a start from the background; opening the app always works.
            val intent = Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_START, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 2, intent, PendingIntent.FLAG_IMMUTABLE))
            } else {
                @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
                startActivityAndCollapse(intent)
            }
        }
    }
}
