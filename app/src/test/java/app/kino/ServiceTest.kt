package app.kino

import android.content.Intent
import android.net.wifi.WifiManager
import android.os.PowerManager
import app.kino.ServerState.Phase
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPowerManager
import java.io.File
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.util.Base64
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 36])
class ServiceTest {
    @get:Rule val tmp = TemporaryFolder()
    private val app get() = RuntimeEnvironment.getApplication() as KinoApp
    private val film = Random(3).nextBytes(1_500_000)
    private lateinit var service: ServiceController<ServerService>

    @Before fun start() {
        FakeStorage.install()
        val ssd = tmp.newFolder("ssd")
        File(ssd, "Filme/Serie").mkdirs()
        File(ssd, "Filme/Größe #1.mp4").writeBytes(film)
        File(ssd, "Filme/Serie/Folge 1.mkv").writeBytes(film)
        File(ssd, "Filme/geheim.pdf").writeText("x")
        FakeStorage.volumes["1A2B-3C4D"] = ssd
        app.settings.setPort(18100)
        app.settings.addFolder(FakeStorage.tree("1A2B-3C4D", "Filme"), "Filme")
        service = Robolectric.buildService(ServerService::class.java, Intent()).create().startCommand(0, 1)
        waitFor { app.state.value.phase == Phase.ON }
    }

    @After fun stop() { if (app.state.value.phase != Phase.OFF) service.destroy() }

    private fun waitFor(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!condition()) { check(System.currentTimeMillis() < end) { "timeout: ${app.state.value}" }; Thread.sleep(20) }
    }

    private fun get(path: String, range: String? = null, password: String? = app.settings.value.password): Pair<Int, ByteArray> {
        val c = URL("http://127.0.0.1:${app.state.value.port}$path").openConnection(Proxy.NO_PROXY) as HttpURLConnection
        c.connectTimeout = 5_000
        c.readTimeout = 5_000
        range?.let { c.setRequestProperty("Range", "bytes=$it") }
        password?.let { c.setRequestProperty("Authorization", "Basic " + Base64.getEncoder().encodeToString("x:$it".toByteArray())) }
        return c.responseCode to ((if (c.responseCode < 400) c.inputStream else c.errorStream)?.readBytes() ?: ByteArray(0))
    }

    @Test fun streamsFromAnSsdAndSurvivesUnplugging() {
        val url = "/files/Filme/Gr%C3%B6%C3%9Fe%20%231.mp4"
        assertEquals(401, get(url, password = null).first)
        assertArrayEquals(film, get(url).second)
        assertArrayEquals(film.copyOfRange(1_000_000, 1_000_100), get(url, "1000000-1000099").second)
        assertEquals(200, get("/files/Filme/Serie/Folge%201.mkv").first)
        assertEquals(404, get("/files/Filme/geheim.pdf").first)
        val folder = app.settings.value.folders.single()
        assertTrue(folder.isDrive)
        assertTrue(app.library.isAvailable(folder))

        val ssd = FakeStorage.volumes.remove("1A2B-3C4D")!!
        assertTrue("clean error instead of a crash", get(url).first in setOf(404, 503))
        Thread.sleep(2_100)
        assertFalse(app.library.isAvailable(folder))
        assertTrue(String(get("/api/home").second).contains("\"available\":false"))

        FakeStorage.volumes["1A2B-3C4D"] = ssd
        Thread.sleep(2_100)
        assertArrayEquals("works again without setting anything up", film, get(url).second)
    }

    @Test fun phoneStaysAwakeUntilStopped() {
        val wake = ShadowPowerManager.getLatestWakeLock()
        assertTrue(wake.isHeld)
        assertEquals(3, shadowOf(app.getSystemService(WifiManager::class.java)).activeLockCount)
        assertNotNull(shadowOf(service.get()).lastForegroundNotification)

        val port = app.state.value.port
        service.destroy()
        waitFor { app.state.value.phase == Phase.OFF }
        assertFalse(wake.isHeld)
        assertEquals(0, shadowOf(app.getSystemService(WifiManager::class.java)).activeLockCount)
        assertTrue("port is closed", runCatching { java.net.Socket("127.0.0.1", port).close() }.isFailure)
    }

    @Test fun changedPortTakesEffectWhileRunning() {
        app.settings.setPort(18130)
        waitFor { app.state.value.port == 18130 }
        assertEquals(200, get("/").first)
    }

    @Test fun webPageUsesThePhonesColours() {
        val css = String(get("/theme.css").second)
        assertTrue(css, Regex("--primary:#[0-9a-f]{6};").findAll(css).count() == 2)
    }

    @Test fun suggestedPasswordsAreUsable() {
        val all = List(200) { Settings.suggestPassword() }
        assertTrue(all.all { Regex("[a-z]+-[a-z]+-[a-z]+-\\d\\d").matches(it) })
        assertTrue(all.toSet().size > 195)
    }

    @Test fun foldersWithTheSameNameStayApart() {
        app.settings.addFolder(FakeStorage.tree("primary", "Movies/Filme"), "Filme")
        assertEquals(listOf("Filme", "Filme (2)"), app.settings.value.folders.map { it.name })
        assertFalse(app.settings.value.folders[1].isDrive)
    }
}
