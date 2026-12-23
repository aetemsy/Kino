package app.kino

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.kino.ui.CinemaScreen
import app.kino.ui.HomeScreen
import app.kino.ui.KinoTheme
import app.kino.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    private enum class Screen { HOME, SETTINGS, CINEMA }

    // Sharing starts whatever the answer is; without the permission only the notification is missing.
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ServerService.start(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent {
            KinoTheme {
                var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
                BackHandler(screen != Screen.HOME) { screen = Screen.HOME }
                LaunchedEffect(screen) { cinema(screen == Screen.CINEMA) }
                val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>()
                val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
                AnimatedContent(
                    screen,
                    transitionSpec = {
                        if (Screen.CINEMA in listOf(initialState, targetState)) fadeIn(effects) togetherWith fadeOut(effects)
                        else {
                            val dir = if (targetState == Screen.SETTINGS) 1 else -1
                            (slideInHorizontally(spatial) { it / 4 * dir } + fadeIn(effects)) togetherWith
                                (slideOutHorizontally(spatial) { -it / 4 * dir } + fadeOut(effects))
                        }
                    },
                    label = "screen",
                ) {
                    when (it) {
                        Screen.HOME -> HomeScreen(::toggle, { screen = Screen.SETTINGS }, { screen = Screen.CINEMA })
                        Screen.SETTINGS -> SettingsScreen { screen = Screen.HOME }
                        Screen.CINEMA -> CinemaScreen { screen = Screen.HOME }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_START, false) && kino.state.value.phase == ServerState.Phase.OFF) toggle()
    }

    private fun toggle() {
        if (kino.state.value.phase != ServerState.Phase.OFF) ServerService.stop(this)
        else if (android.os.Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) ServerService.start(this)
        else askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** Black, dimmed and awake: Android only keeps Wi-Fi at full power while the screen is on and the app visible. */
    private fun cinema(on: Boolean) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (on) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            bars.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            bars.show(WindowInsetsCompat.Type.systemBars())
        }
        window.attributes = window.attributes.apply {
            screenBrightness = if (on) 0.01f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
    }

    companion object {
        const val EXTRA_START = "start"
    }
}
