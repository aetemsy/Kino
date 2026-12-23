package app.kino

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import app.kino.server.ActiveStream
import app.kino.server.Auth
import app.kino.server.KinoServer
import app.kino.server.ProgressStore
import app.kino.ui.webTheme
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

data class ServerState(
    val phase: Phase = Phase.OFF,
    val port: Int = 8080,
    /** Null when the fixed name can't be offered, e.g. because port 5353 is blocked. */
    val host: String? = null,
    val addresses: List<String> = emptyList(),
    val streams: List<ActiveStream> = emptyList(),
    val error: String? = null,
) {
    enum class Phase { OFF, STARTING, ON }

    val address: String? get() = if (addresses.isEmpty()) null else "${host ?: addresses.first()}:$port"
}

class KinoApp : Application() {
    lateinit var settings: Settings
        private set
    lateinit var library: MediaLibrary
        private set
    lateinit var auth: Auth
        private set
    lateinit var server: KinoServer
        private set
    val state = MutableStateFlow(ServerState())

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        library = MediaLibrary(this, settings)
        auth = Auth({ settings.value.let { if (it.passwordRequired) it.password else null } }, { settings.value.secret })
        server = KinoServer(library, auth, ProgressStore(File(filesDir, "progress"))) { webTheme(this) }
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        )
    }

    companion object {
        const val CHANNEL = "sharing"
    }
}

val Context.kino: KinoApp get() = applicationContext as KinoApp
