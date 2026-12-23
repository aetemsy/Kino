package app.kino

import android.os.PowerManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import app.kino.ServerState.Phase
import app.kino.server.ActiveStream
import app.kino.ui.CinemaScreen
import app.kino.ui.HomeScreen
import app.kino.ui.KinoTheme
import app.kino.ui.QrContent
import app.kino.ui.SettingsScreen
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "de-rDE-w411dp-h914dp-420dpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication() as KinoApp
    private val on = ServerState(Phase.ON, 8080, "kino.local", listOf("192.168.178.42"))
    private val playing = on.copy(streams = listOf(ActiveStream("192.168.178.23", listOf("SanDisk SSD", "Der lange Film (2024).mkv"), .42, 9_000_000, 0)))

    @Before fun setUp() {
        FakeStorage.install()
        FakeStorage.volumes["primary"] = File(System.getProperty("java.io.tmpdir")!!)
        shadowOf(app).grantPermissions(MediaLibrary.VIDEO_PERMISSION)
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, true)
        compose.mainClock.autoAdvance = false
    }

    private fun share() {
        FakeStorage.volumes["1A2B-3C4D"] = File(System.getProperty("java.io.tmpdir")!!)
        app.settings.setPhoneVideos(true)
        app.settings.addFolder(FakeStorage.tree("1A2B-3C4D", ""), "SanDisk SSD")
        app.settings.addFolder(FakeStorage.tree("9999-0000", ""), "Serien-Stick")
    }

    private fun shot(name: String, state: ServerState = ServerState(), act: () -> Unit = {}, content: @Composable () -> Unit) {
        app.state.value = state
        compose.setContent { KinoTheme { Surface(color = MaterialTheme.colorScheme.surface) { Box(Modifier0) { content() } } } }
        settle()
        act()
        compose.onRoot().captureRoboImage("build/shots/$name.png")
    }

    private val Modifier0 = androidx.compose.ui.Modifier.fillMaxSize()

    private fun settle() = repeat(4) { compose.mainClock.advanceTimeBy(700); Thread.sleep(80); shadowOf(android.os.Looper.getMainLooper()).idle() }

    @Composable private fun Home() = HomeScreen({}, {}, {})

    @Test fun homeOff() = shot("home_off") { Home() }
    @Test @Config(sdk = [31]) fun settingsAndroid12() = shot("settings_android12", on) { SettingsScreen {} }
    @Test fun homeOn() { share(); shot("home_on", on) { Home() } }
    @Test @Config(qualifiers = "+night") fun homePlayingDark() { share(); shot("home_playing_dark", playing) { Home() } }
    @Test @Config(qualifiers = "en-rUS-w411dp-h914dp-420dpi") fun homeHintsEnglish() {
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, false)
        shot("home_hints_en", on.copy(addresses = emptyList())) { Home() }
    }
    @Test fun settings() { app.settings.setPassword("mango-fuchs-kiwi-42"); shot("settings", on) { SettingsScreen {} } }
    @Test fun qr() {
        shot("qr", on) { QrContent(on) }
        val image = android.graphics.BitmapFactory.decodeFile("build/shots/qr.png")
        val pixels = IntArray(image.width * image.height).also { image.getPixels(it, 0, image.width, 0, 0, image.width, image.height) }
        val source = com.google.zxing.RGBLuminanceSource(image.width, image.height, pixels)
        val text = com.google.zxing.qrcode.QRCodeReader().decode(com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(source))).text
        assertTrue(text, text.startsWith("http://kino.local:8080/?k="))
        assertTrue(app.auth.isPairing(text.substringAfter("k=")))
    }
    @Test fun cinema() = shot("cinema", playing) { CinemaScreen {} }
    @Test @Config(qualifiers = "de-rDE-w411dp-h914dp-420dpi", fontScale = 1.6f) fun largeText() { share(); shot("large_text", on) { Home() } }

    @Test fun passwordSwitchWorks() {
        shot("settings_open", on, act = {
            compose.onNodeWithText("Passwort verlangen").performClick()
            settle()
        }) { SettingsScreen {} }
        assertFalse(app.auth.required)
    }
}
