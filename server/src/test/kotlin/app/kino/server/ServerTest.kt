package app.kino.server

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetAddress
import java.net.Socket
import java.util.Base64
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.random.Random

class ServerTest {
    @get:Rule val tmp = TemporaryFolder()
    private val data = Random(1).nextBytes(3_000_000)
    private var password: String? = "mango-42"
    private var secret = "one".toByteArray()
    private var clock = 1_000_000_000L
    private lateinit var auth: Auth
    private lateinit var server: KinoServer

    @Before fun start() {
        val dir = tmp.newFolder("SSD")
        File(dir, "Film & Co #1.mp4").writeBytes(data)
        File(dir, "Film & Co #1.de.srt").writeBytes("1\n00:00:01,000 --> 00:00:02,000\nGrüße".toByteArray(charset("windows-1252")))
        File(dir, "notes.txt").writeText("secret")
        File(dir, "Folge 10.mkv").writeBytes(ByteArray(10))
        File(dir, "Folge 2.mkv").writeBytes(ByteArray(10))
        File(tmp.root, "outside.mp4").writeText("outside")
        auth = Auth({ password }, { secret }, { clock })
        server = KinoServer(DirLibrary(mapOf("SSD" to dir)), auth, ProgressStore(File(tmp.root, "progress")))
        server.start(18080)
    }

    @After fun stop() = server.stop()

    private class Reply(val status: Int, val headers: Map<String, String>, val body: ByteArray) {
        val text get() = String(body)
    }

    private fun send(method: String, path: String, vararg headers: String, body: String = ""): Reply =
        Socket("127.0.0.1", server.port).use { s ->
            s.soTimeout = 10_000
            val h = headers.joinToString("") { "$it\r\n" }
            s.getOutputStream().write("$method $path HTTP/1.1\r\nHost: kino.local\r\nConnection: close\r\nContent-Length: ${body.length}\r\n$h\r\n$body".toByteArray())
            val all = s.getInputStream().readBytes()
            val split = String(all, Charsets.ISO_8859_1).indexOf("\r\n\r\n")
            val lines = String(all, 0, split).split("\r\n")
            Reply(lines[0].split(' ')[1].toInt(),
                lines.drop(1).associate { it.substringBefore(": ").lowercase() to it.substringAfter(": ") },
                all.copyOfRange(split + 4, all.size))
        }

    private val cookie get() = "Cookie: kino=${auth.session()}"
    private val film = "/files/SSD/Film%20%26%20Co%20%231.mp4"
    private fun basic(pw: String) = "Authorization: Basic " + Base64.getEncoder().encodeToString("x:$pw".toByteArray())

    @Test fun rangesAreExact() {
        assertArrayEquals(data, send("GET", film, cookie).body)
        fun part(h: String) = send("GET", film, cookie, "Range: bytes=$h")
        part("0-1").let {
            assertEquals(206, it.status)
            assertEquals("bytes 0-1/3000000", it.headers["content-range"])
            assertArrayEquals(data.copyOf(2), it.body)
        }
        assertArrayEquals(data.copyOfRange(2_500_000, 3_000_000), part("2500000-").body)
        assertArrayEquals(data.copyOfRange(2_999_900, 3_000_000), part("-100").body)
        assertArrayEquals(data.copyOfRange(100, 700_001), part("100-700000").body)
        assertArrayEquals(data.copyOfRange(2_999_999, 3_000_000), part("2999999-9999999").body)
        assertEquals(416, part("3000000-").status)
        assertEquals("bytes */3000000", part("3000000-").headers["content-range"])
        assertEquals(200, part("abc").status)
    }

    @Test fun headHasLengthButNoBody() {
        val r = send("HEAD", film, cookie)
        assertEquals("3000000", r.headers["content-length"])
        assertEquals("video/mp4", r.headers["content-type"])
        assertEquals("bytes", r.headers["accept-ranges"])
        assertEquals(0, r.body.size)
    }

    @Test fun changedFileIsNotStitchedTogether() {
        val etag = send("HEAD", film, cookie).headers["etag"]
        assertEquals(206, send("GET", film, cookie, "Range: bytes=5-9", "If-Range: $etag").status)
        assertEquals(200, send("GET", film, cookie, "Range: bytes=5-9", "If-Range: \"old\"").status)
    }

    @Test fun keepAliveServesSeveralRequests() {
        Socket("127.0.0.1", server.port).use { s ->
            s.soTimeout = 5000
            val input = s.getInputStream()
            repeat(3) { i ->
                s.getOutputStream().write("GET $film HTTP/1.1\r\nHost: kino.local\r\n$cookie\r\nRange: bytes=$i-${i + 3}\r\n\r\n".toByteArray())
                val sb = StringBuilder()
                while (!sb.endsWith("\r\n\r\n")) sb.append(input.read().toChar())
                assertArrayEquals(data.copyOfRange(i, i + 4), ByteArray(4) { input.read().toByte() })
            }
        }
    }

    @Test fun pausedPlayerDoesNotBlockOthersAndContinues() {
        Socket("127.0.0.1", server.port).use { paused ->
            paused.receiveBufferSize = 65536
            paused.getOutputStream().write("GET $film HTTP/1.1\r\nHost: kino.local\r\n$cookie\r\nConnection: close\r\n\r\n".toByteArray())
            Thread.sleep(500)
            val pool = Executors.newFixedThreadPool(20)
            val others = (1..20).map { pool.submit(Callable { send("GET", film, cookie).body.contentEquals(data) }) }
            assertTrue(others.all { it.get() })
            pool.shutdown()
            val all = paused.getInputStream().readBytes()
            assertArrayEquals(data, all.copyOfRange(all.size - data.size, all.size))
        }
    }

    @Test fun everythingPrivateNeedsThePassword() {
        for (p in listOf(film, "/api/home", "/api/list?path=SSD", "/thumb/SSD/a.mp4", "/sub/SSD/x.srt", "/dav/SSD", "/SSD/Folge%202.mkv", "/s/AAAA/SSD/Folge%202.mkv"))
            assertTrue(p, send("GET", p).status in setOf(401, 403))
        assertEquals(401, send("PROPFIND", "/").status)
        assertEquals(401, send("POST", "/api/progress", "X-Kino: 1", body = "path=SSD").status)
        assertEquals(200, send("GET", "/").status)
        assertEquals("{\"locked\":true,\"password\":true}", send("GET", "/api/info").text)
    }

    @Test fun basicAuthAcceptsAnyUserName() {
        assertEquals(200, send("GET", film, basic("mango-42")).status)
        assertEquals(401, send("GET", film, basic("nope")).status)
    }

    @Test fun repeatedWrongPasswordsAreLocked() {
        fun login(pw: String) = send("POST", "/api/login", "X-Kino: 1", body = "password=$pw")
        assertEquals(403, send("POST", "/api/login", body = "password=mango-42").status)
        repeat(5) { assertEquals(401, login("bad").status) }
        assertEquals("even the right one", 429, login("mango-42").status)
        clock += 31_000
        val ok = login("mango-42")
        assertEquals(200, ok.status)
        assertTrue(ok.headers["set-cookie"]!!.contains("HttpOnly"))
    }

    @Test fun qrCodeLogsInOnlyWhileFresh() {
        val token = auth.pairingToken()
        val r = send("GET", "/?k=$token")
        assertEquals(303, r.status)
        assertEquals("/", r.headers["location"])
        assertTrue(r.headers["set-cookie"]!!.startsWith("kino=${auth.session()}"))
        clock += 11 * 60_000
        assertNull(send("GET", "/?k=$token").headers["set-cookie"])
        assertNull(send("GET", "/?k=zzzzzz.forged").headers["set-cookie"])
    }

    @Test fun playerLinksOpenExactlyOneFile() {
        val token = auth.linkToken(listOf("SSD", "Film & Co #1.mp4"))
        assertEquals(200, send("HEAD", "/s/$token/SSD/Film%20%26%20Co%20%231.mp4").status)
        assertEquals(403, send("HEAD", "/s/$token/SSD/Folge%202.mkv").status)
        secret = "two".toByteArray()
        assertEquals("changing the password signs everyone out", 403, send("HEAD", "/s/$token/SSD/Film%20%26%20Co%20%231.mp4").status)
    }

    @Test fun nothingOutsideTheSharedFoldersIsReachable() {
        for (p in listOf("/files/SSD/../outside.mp4", "/files/SSD/%2e%2e/outside.mp4", "/files/SSD/..%2foutside.mp4", "/files/SSD/%00"))
            assertEquals(p, 400, send("GET", p, cookie).status)
        assertEquals("only films and subtitles", 404, send("GET", "/files/SSD/notes.txt", cookie).status)
        assertEquals(400, send("GET", "/api/list?path=SSD/..", cookie).status)
        assertEquals(405, send("DELETE", film, cookie).status)
        assertEquals(405, send("PUT", film, cookie, body = "x").status)
    }

    @Test fun openServerRejectsForeignHostNames() {
        password = null
        val req = { host: String -> Socket("127.0.0.1", server.port).use {
            it.getOutputStream().write("GET /api/home HTTP/1.1\r\nHost: $host\r\nConnection: close\r\n\r\n".toByteArray())
            String(it.getInputStream().readBytes()).substring(9, 12)
        } }
        assertEquals("200", req("kino.local:8080"))
        assertEquals("200", req("192.168.1.5:8080"))
        assertEquals("403", req("evil.example"))
    }

    @Test fun listIsNaturallySortedWithSubtitles() {
        val t = send("GET", "/api/list?path=SSD", cookie).text
        assertTrue(t.indexOf("Folge 2") < t.indexOf("Folge 10"))
        assertFalse(t.contains("notes.txt"))
        assertTrue(t.contains("\"lang\":\"de\""))
        assertTrue(send("GET", "/sub/SSD/Film%20%26%20Co%20%231.de.srt", cookie).text.contains("00:00:01.000 --> 00:00:02.000\nGrüße"))
        assertTrue(send("GET", "/api/search?q=film+co", cookie).text.contains("Film & Co #1.mp4"))
    }

    @Test fun webDavListsFolder() {
        val r = send("PROPFIND", "/dav/SSD/", basic("mango-42"), "Depth: 1")
        assertEquals(207, r.status)
        assertTrue(r.text.contains("<D:href>/dav/SSD/Film%20%26%20Co%20%231.mp4</D:href>"))
        assertTrue(r.text.contains("<D:getcontentlength>3000000</D:getcontentlength>"))
        assertFalse(r.text.contains("notes.txt"))
        val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(r.body.inputStream())
        assertEquals(5, doc.getElementsByTagName("D:response").length)
        assertEquals(200, send("GET", "/dav/SSD/Film%20%26%20Co%20%231.mp4", basic("mango-42")).status)
    }

    @Test fun progressSurvivesRestartAndInfuseReturn() {
        val post = { b: String -> send("POST", "/api/progress", cookie, "X-Kino: 1", body = b).status }
        assertEquals(200, post("path=SSD/Folge+2.mkv&position=60&duration=600"))
        assertEquals(404, post("path=SSD/none.mkv&position=60&duration=600"))
        assertTrue(send("GET", "/api/home", cookie).text.contains("\"position\":60.0"))
        assertEquals(60.0, ProgressStore(File(tmp.root, "progress"))["SSD/Folge 2.mkv"]!!.position, 0.0)
        val link = "http%3A%2F%2Fkino.local%2Fs%2F${auth.linkToken(listOf("SSD", "Folge 2.mkv"))}%2FSSD%2FFolge%25202.mkv"
        assertEquals(303, send("GET", "/done?lastPlayedUrl=$link&position=90").status)
        assertTrue(send("GET", "/api/home", cookie).text.contains("\"position\":90.0"))
    }

    @Test fun httpsAttemptIsRejectedImmediately() {
        Socket("127.0.0.1", server.port).use { s ->
            s.soTimeout = 2_000
            s.getOutputStream().write(byteArrayOf(0x16, 3, 1, 2, 0, 1, 0, 1))
            assertEquals(-1, runCatching { s.getInputStream().read() }.recover { if (it is java.net.SocketTimeoutException) throw it else -1 }.getOrThrow())
        }
    }

    @Test fun onlyLocalPeers() {
        fun ok(a: String) = KinoServer.isLocal(InetAddress.getByName(a))
        assertTrue(listOf("192.168.1.2", "10.0.0.1", "172.20.1.1", "169.254.3.3", "100.100.1.1", "fe80::1", "fd00::1", "127.0.0.1").all(::ok))
        assertFalse(listOf("8.8.8.8", "100.200.1.1", "2a02:8108::1", "172.32.0.1").any(::ok))
    }

    @Test fun mdnsQuestionIsRecognised() {
        fun packet(name: String, type: Int, flags: Int = 0) = byteArrayOf(0, 7, flags.toByte(), 0, 0, 1, 0, 0, 0, 0, 0, 0) +
            name.split('.').flatMap { listOf(it.length.toByte()) + it.toByteArray().toList() }.toByteArray() + byteArrayOf(0, 0, type.toByte(), 0x80.toByte(), 1)
        fun q(p: ByteArray) = MdnsResponder.parseQuestion(p, p.size, "kino.local")
        assertTrue(q(packet("Kino.local", 1))!!.unicast)
        assertEquals(7, q(packet("kino.local", 28))!!.id)
        assertNull(q(packet("other.local", 1)))
        assertNull("replies are ignored", q(packet("kino.local", 1, 0x84)))
    }

    @Test fun assSubtitlesAreConverted() {
        val ass = "[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\nDialogue: 0,0:01:02.50,0:01:04.00,Default,,0,0,0,,{\\i1}Hallo, du{\\i0}\\NZeile 2"
        assertTrue(Subtitles.toVtt("a.ass", ass.toByteArray()).contains("00:01:02.500 --> 00:01:04.000\nHallo, du\nZeile 2"))
    }
}
