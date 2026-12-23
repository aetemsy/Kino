package app.kino.server

import java.io.IOException
import java.io.OutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore

/** What a device is currently watching. */
data class ActiveStream(
    val peer: String,
    val path: List<String>,
    val fraction: Double,
    val totalBytes: Long,
    val lastActive: Long,
)

class KinoServer(
    private val library: Library,
    private val auth: Auth,
    private val progress: ProgressStore,
    /** CSS custom properties, so the web page uses the phone's Material You colours. */
    private val themeCss: () -> String = { "" },
) {
    private class Stream(val peer: String, val path: List<String>) {
        @Volatile var fraction = 0.0
        @Volatile var bytes = 0L
        @Volatile var last = System.currentTimeMillis()
        @Volatile var exact = false
    }

    private val http = HttpServer(::isLocal, ::route)
    private val streams = ConcurrentHashMap<String, Stream>()
    private val thumbs = Semaphore(3)
    private val assets = ConcurrentHashMap<String, ByteArray>()
    private val dav = WebDav(library)

    @Volatile private var index: Pair<Long, List<Pair<List<String>, Entry>>>? = null
    private val indexLock = Any()

    val port: Int get() = http.port

    fun start(port: Int) = http.start(port)
    fun stop() {
        http.stop()
        streams.clear()
    }

    fun invalidate() { index = null }

    fun active(withinMs: Long = 20_000): List<ActiveStream> {
        val now = System.currentTimeMillis()
        streams.values.removeAll { now - it.last > 10 * 60_000 }
        return streams.values.filter { now - it.last < withinMs && (it.exact || it.bytes > 2_000_000) }
            .sortedByDescending { it.last }
            .map { ActiveStream(it.peer, it.path, it.fraction, it.bytes, it.last) }
    }

    // ---- routing ----

    private fun route(r: Request): Response {
        if (!auth.required && !isLocalHost(r.header("host"))) {
            // Stops web pages from reaching an open server through DNS rebinding.
            return Response.text(403, "forbidden host")
        }
        val first = r.path.firstOrNull()
        return when (r.method) {
            "OPTIONS" -> dav.options()
            "PROPFIND" -> if (basicOrSession(r)) dav.propfind(r) else unauthorized(r)
            "GET", "HEAD" -> when {
                r.path.isEmpty() -> home(r)
                first == "s" && r.path.size > 2 -> linked(r)
                first == "done" -> infuseDone(r)
                r.path.size == 1 && first in ASSETS -> asset(first!!)
                r.path.size == 1 && first == "theme.css" ->
                    Response.text(200, themeCss(), "text/css; charset=utf-8").with("Cache-Control", "no-cache")
                r.path == listOf("api", "info") -> Response.json(
                    json(mapOf("locked" to !isSession(r), "password" to auth.required)),
                )
                !basicOrSession(r) -> unauthorized(r)
                first == "api" -> api(r)
                first == "files" -> file(r, r.path.drop(1))
                first == "sub" -> subtitle(r.path.drop(1))
                first == "thumb" -> thumbnail(r, r.path.drop(1))
                first == "dav" -> if (r.path.size == 1) dav.hint() else file(r, r.path.drop(1))
                // Infuse may be pointed at the bare address, so files are reachable from the root as well.
                else -> file(r, r.path)
            }
            "POST" -> post(r)
            else -> Response.text(405, "read only").with("Allow", "GET, HEAD, POST, OPTIONS, PROPFIND")
        }
    }

    private fun home(r: Request): Response {
        val key = r.query["k"]
        if (key != null) {
            val res = Response(303).with("Location", "/").with("Cache-Control", "no-store")
            return if (auth.isPairing(key)) res.with("Set-Cookie", sessionCookie()) else res
        }
        return asset("index.html")
    }

    private fun post(r: Request): Response {
        // A custom header can't be sent cross-site without a CORS preflight, which is never granted.
        if (r.header("x-kino") == null) throw HttpError(403, "forbidden")
        if (r.path == listOf("api", "login")) {
            val peer = r.peer.hostAddress.orEmpty()
            return when (auth.check(r.form["password"].orEmpty(), peer)) {
                Auth.Result.OK -> Response.json("{\"ok\":true}").with("Set-Cookie", sessionCookie())
                Auth.Result.WRONG -> Response.json("{\"ok\":false,\"wait\":${auth.lockSeconds(peer)}}", 401)
                Auth.Result.LOCKED -> Response.json("{\"ok\":false,\"wait\":${auth.lockSeconds(peer)}}", 429)
            }
        }
        if (!isSession(r)) return unauthorized(r)
        return when (r.path) {
            listOf("api", "logout") -> Response.json("{\"ok\":true}")
                .with("Set-Cookie", "kino=; Path=/; HttpOnly; SameSite=Lax; Max-Age=0")
            listOf("api", "progress") -> {
                val path = split(r.form["path"])
                if (r.form["clear"] == "1") {
                    progress.remove(path.joinToString("/"))
                } else {
                    val pos = r.form["position"]?.toDoubleOrNull() ?: throw HttpError(400)
                    val dur = r.form["duration"]?.toDoubleOrNull() ?: throw HttpError(400)
                    if (library.find(path) == null) throw HttpError(404)
                    if (dur > 0) {
                        progress.put(path.joinToString("/"), pos, dur, pos / dur)
                        stream(r, path).apply {
                            exact = true
                            fraction = pos / dur
                            last = System.currentTimeMillis()
                        }
                    }
                }
                Response.json("{\"ok\":true}")
            }
            else -> throw HttpError(404, "not found")
        }
    }

    private fun api(r: Request): Response = when (r.path.getOrNull(1)) {
        "home" -> Response.json(json(mapOf(
            "sources" to library.list(emptyList()).orEmpty().map { mapOf("name" to it.name, "path" to it.name,
                "available" to it.available, "kind" to it.kind) },
            "continue" to progress.recent(12).mapNotNull { p ->
                val path = p.path.split('/')
                runCatching { library.find(path) }.getOrNull()?.takeIf { !it.isDir }?.let { item(path, it, null) }
            },
        )))
        "list" -> {
            val path = split(r.query["path"])
            val all = library.list(path) ?: throw HttpError(404, "not found")
            val items = all.filter { it.isDir || Types.isVideo(it.name) }
                .sortedWith(compareByDescending<Entry> { it.isDir }.then(compareBy(NaturalOrder) { it.name }))
            Response.json(json(mapOf("items" to items.map { item(path + it.name, it, all) })))
        }
        "item" -> {
            val path = split(r.query["path"])
            val e = library.find(path)?.takeIf { !it.isDir } ?: throw HttpError(404, "not found")
            Response.json(json(item(path, e, library.list(path.dropLast(1)))))
        }
        "search" -> {
            val words = r.query["q"].orEmpty().lowercase().split(' ').filter { it.isNotBlank() }
            val hits = if (words.isEmpty()) emptyList() else searchIndex().filter { (path, _) ->
                // Dots and underscores are common in file names: "Der.Film.2024.mkv".
                val text = path.joinToString(" ").lowercase().replace('.', ' ').replace('_', ' ')
                words.all { it in text }
            }.take(200)
            Response.json(json(mapOf("items" to hits.map { (path, e) -> item(path, e, null) })))
        }
        else -> throw HttpError(404, "not found")
    }

    /** [siblings] null means "don't look for subtitles", which keeps search results and the home page fast. */
    private fun item(path: List<String>, e: Entry, siblings: List<Entry>?): Map<String, Any?> {
        val key = path.joinToString("/")
        if (e.isDir) return mapOf("dir" to true, "name" to e.name, "path" to key)
        val parent = path.dropLast(1)
        val p = progress[key]
        return mapOf(
            "dir" to false, "name" to e.name, "path" to key, "size" to e.size, "modified" to e.modified,
            "duration" to e.durationMs / 1000.0, "ext" to Types.ext(e.name),
            "position" to (p?.position ?: 0.0), "fraction" to (p?.fraction ?: 0.0),
            "url" to "/files/" + encodePath(path),
            "link" to link(path),
            "thumb" to "/thumb/" + encodePath(path) + "?v=" + e.modified.toString(36),
            "subs" to siblings?.let { s ->
                Subtitles.matching(e.name, s).map {
                    mapOf("name" to it.name, "lang" to Subtitles.language(e.name, it.name),
                        "vtt" to "/sub/" + encodePath(parent + it.name), "link" to link(parent + it.name))
                }
            },
        )
    }

    private fun link(path: List<String>) = "/s/" + auth.linkToken(path) + "/" + encodePath(path)

    private fun searchIndex(): List<Pair<List<String>, Entry>> {
        index?.let { (at, list) -> if (System.currentTimeMillis() - at < 5 * 60_000) return list }
        synchronized(indexLock) {
            index?.let { (at, list) -> if (System.currentTimeMillis() - at < 5 * 60_000) return list }
            val out = ArrayList<Pair<List<String>, Entry>>()
            val queue = ArrayDeque<List<String>>().apply { add(emptyList()) }
            var folders = 0
            while (queue.isNotEmpty() && out.size < 20_000 && folders++ < 5_000) {
                val dir = queue.removeFirst()
                for (e in runCatching { library.list(dir) }.getOrNull().orEmpty()) {
                    if (e.isDir) { if (dir.size < 8 && e.available) queue.add(dir + e.name) }
                    else if (Types.isVideo(e.name)) out += (dir + e.name) to e
                }
            }
            out.sortWith(compareBy(NaturalOrder) { it.first.last() })
            index = System.currentTimeMillis() to out
            return out
        }
    }

    // ---- files ----

    private fun linked(r: Request): Response {
        val path = r.path.drop(2)
        if (!auth.isLink(r.path[1], path)) throw HttpError(403, "link expired")
        return file(r, path)
    }

    private fun file(r: Request, path: List<String>): Response {
        val entry = library.find(path) ?: throw HttpError(404, "not found")
        if (entry.isDir || !Types.isShared(entry.name)) throw HttpError(404, "not found")
        val content = library.open(path) ?: throw HttpError(503, "storage not available")
        try {
            val size = content.size
            val etag = "\"" + size.toString(36) + "-" + entry.modified.toString(36) + "\""
            val base = mutableListOf(
                "Content-Type" to Types.mime(entry.name), "Accept-Ranges" to "bytes", "ETag" to etag,
                "Last-Modified" to httpDate(entry.modified), "Cache-Control" to "private, no-cache",
            )
            if (r.header("if-none-match") == etag && r.header("range") == null) {
                content.close()
                return Response(304, base)
            }
            val ifRange = r.header("if-range")
            val range = r.header("range")
                ?.takeIf { ifRange == null || ifRange == etag || ifRange == httpDate(entry.modified) }
                ?.let { parseRange(it, size) }
            if (range != null && range.isEmpty()) {
                content.close()
                return Response(416, base).with("Content-Range", "bytes */$size")
            }
            val from = range?.first ?: 0
            val length = (range?.let { it.last + 1 } ?: size) - from
            if (range != null) base += "Content-Range" to "bytes ${range.first}-${range.last}/$size"
            val s = if (Types.isVideo(entry.name)) stream(r, path) else null
            return Response(if (range != null) 206 else 200, base, length, onClose = content::close) {
                copy(content, from, length, size, it, s)
            }
        } catch (e: Throwable) {
            content.close()
            throw e
        }
    }

    private fun copy(c: Content, from: Long, length: Long, size: Long, out: OutputStream, s: Stream?) {
        val buffer = ByteArray(256 * 1024)
        var pos = from
        val end = from + length
        while (pos < end) {
            val n = minOf(c.read(buffer, pos).toLong(), end - pos).toInt()
            if (n <= 0) throw IOException("storage removed")
            out.write(buffer, 0, n)
            pos += n
            if (s != null) {
                s.last = System.currentTimeMillis()
                s.bytes += n
                // Short reads are index lookups; only a long run tells where playback really is.
                if (!s.exact && pos - from > 8_000_000) s.fraction = pos.toDouble() / size
            }
        }
    }

    private fun stream(r: Request, path: List<String>): Stream {
        val peer = r.peer.hostAddress.orEmpty().substringBefore('%')
        return streams.getOrPut(peer + "|" + path.joinToString("/")) { Stream(peer, path) }
    }

    private fun subtitle(path: List<String>): Response {
        val name = path.lastOrNull() ?: throw HttpError(404)
        if (!Types.isSubtitle(name)) throw HttpError(404, "not found")
        val c = library.open(path) ?: throw HttpError(404, "not found")
        val data = c.use {
            if (it.size > 8_000_000) throw HttpError(413, "subtitle too large")
            readFully(it)
        }
        return Response.text(200, Subtitles.toVtt(name, data), "text/vtt; charset=utf-8")
    }

    private fun thumbnail(r: Request, path: List<String>): Response {
        if (path.isEmpty() || !Types.isVideo(path.last())) throw HttpError(404, "not found")
        if (r.header("if-none-match") == "\"t\"") return Response(304).with("ETag", "\"t\"")
        thumbs.acquire()
        val data = try { library.thumbnail(path) } finally { thumbs.release() }
        return if (data == null) Response(204).with("Cache-Control", "private, max-age=600")
        else Response.bytes(200, "image/jpeg", data).with("Cache-Control", "private, max-age=604800").with("ETag", "\"t\"")
    }

    /** Infuse returns here with the position it stopped at, so "continue watching" stays in sync. */
    private fun infuseDone(r: Request): Response {
        val back = Response(303).with("Location", "/").with("Cache-Control", "no-store")
        val url = r.query["lastPlayedUrl"] ?: return back
        val pos = r.query["position"]?.toDoubleOrNull() ?: return back
        val parts = url.substringAfter("://").substringAfter('/', "").split('/').map { decode(it) }
        if (parts.size < 3 || parts[0] != "s") return back
        val path = parts.drop(2)
        if (!auth.isLink(parts[1], path)) return back
        val e = library.find(path) ?: return back
        val dur = e.durationMs / 1000.0
        val old = progress[path.joinToString("/")]
        progress.put(path.joinToString("/"), pos, dur, if (dur > 0) pos / dur else old?.fraction ?: 0.01)
        return back
    }

    private fun asset(name: String): Response {
        val data = assets.getOrPut(name) {
            KinoServer::class.java.getResourceAsStream("/web/$name")?.use { it.readBytes() }
                ?: throw HttpError(404, "not found")
        }
        val type = when (name.substringAfterLast('.')) {
            "html" -> "text/html; charset=utf-8"
            "css" -> "text/css; charset=utf-8"
            "js" -> "text/javascript; charset=utf-8"
            "woff2" -> "font/woff2"
            "png" -> "image/png"
            "svg" -> "image/svg+xml"
            else -> "application/manifest+json"
        }
        val r = Response.bytes(200, type, data)
        r.with("Cache-Control", if (name.endsWith("woff2")) "max-age=31536000" else "no-cache")
        if (name.endsWith("html")) r.with(
            "Content-Security-Policy",
            "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; frame-ancestors 'none'",
        )
        return r
    }

    // ---- access ----

    private fun isSession(r: Request) = !auth.required || auth.isSession(r.cookie("kino"))

    private fun basicOrSession(r: Request): Boolean {
        if (isSession(r)) return true
        val h = r.header("authorization") ?: return false
        if (!h.startsWith("Basic ", true)) return false
        val text = runCatching { String(Base64.getDecoder().decode(h.substring(6).trim()), Charsets.UTF_8) }.getOrNull()
        // The user name is ignored: there is only one password, and one thing less to type.
        return text != null && auth.check(text.substringAfter(':'), r.peer.hostAddress.orEmpty()) == Auth.Result.OK
    }

    private fun unauthorized(r: Request): Response {
        val res = Response.text(401, "password required")
        // The web page shows its own login; only other clients need the Basic challenge.
        if (r.path.firstOrNull() !in setOf("api", "thumb", "sub")) res.with("WWW-Authenticate", "Basic realm=\"Kino\", charset=\"UTF-8\"")
        return res
    }

    private fun sessionCookie() = "kino=${auth.session()}; Path=/; HttpOnly; SameSite=Lax; Max-Age=31536000"

    private fun split(p: String?): List<String> {
        val parts = p.orEmpty().split('/').filter { it.isNotEmpty() }
        if (parts.any { it == "." || it == ".." }) throw HttpError(400, "bad path")
        return parts
    }

    companion object {
        private val ASSETS = setOf("app.js", "app.css", "font.woff2", "manifest.webmanifest", "icon.svg",
            "icon-180.png", "icon-512.png", "icons.svg")

        fun readFully(c: Content): ByteArray {
            val out = ByteArray(c.size.toInt())
            var off = 0
            while (off < out.size) {
                val chunk = ByteArray(minOf(64 * 1024, out.size - off))
                val n = c.read(chunk, off.toLong())
                if (n <= 0) break
                chunk.copyInto(out, off, 0, n)
                off += n
            }
            return if (off == out.size) out else out.copyOf(off)
        }

        /** Returns null for "send everything", an empty range for "not satisfiable". */
        fun parseRange(h: String, size: Long): LongRange? {
            if (!h.startsWith("bytes=") || ',' in h) return null
            val spec = h.substring(6).trim()
            val a = spec.substringBefore('-', "x").trim()
            val b = spec.substringAfter('-', "x").trim()
            if (a.isEmpty()) {
                val n = b.toLongOrNull() ?: return null
                return if (n <= 0 || size == 0L) LongRange.EMPTY else maxOf(0, size - n) until size
            }
            val from = a.toLongOrNull() ?: return null
            val to = if (b.isEmpty()) size - 1 else b.toLongOrNull() ?: return null
            if (b.isNotEmpty() && to < from) return null
            return if (from >= size) LongRange.EMPTY else from..minOf(to, size - 1)
        }

        /** Only the home network, the phone's hotspot and VPNs may connect, never the open internet. */
        fun isLocal(a: InetAddress): Boolean {
            if (a.isLoopbackAddress || a.isLinkLocalAddress || a.isSiteLocalAddress) return true
            val b = a.address
            return when (a) {
                is Inet4Address -> b[0].toInt() and 0xff == 100 && (b[1].toInt() and 0xc0) == 64
                is Inet6Address -> (b[0].toInt() and 0xfe) == 0xfc
                else -> false
            }
        }

        fun isLocalHost(host: String?): Boolean {
            val h = host?.lowercase() ?: return true
            if (h.startsWith("[")) return true
            val name = h.substringBefore(':').removeSuffix(".")
            return name == "localhost" || name.endsWith(".local") || Regex("""\d{1,3}(\.\d{1,3}){3}""").matches(name)
        }
    }
}
