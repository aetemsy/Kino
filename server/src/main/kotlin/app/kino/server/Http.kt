package app.kino.server

import java.io.BufferedInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class HttpError(val status: Int, message: String = "") : IOException(message)

class Request(
    val method: String,
    /** Decoded path segments. */
    val path: List<String>,
    val rawPath: String,
    val query: Map<String, String>,
    val headers: Map<String, String>,
    val body: ByteArray,
    val peer: InetAddress,
) {
    fun header(name: String) = headers[name.lowercase()]
    val form: Map<String, String> by lazy { parseQuery(String(body, Charsets.UTF_8)) }
    fun cookie(name: String): String? = header("cookie")?.split(';')
        ?.map { it.trim() }?.firstOrNull { it.startsWith("$name=") }?.substringAfter('=')
}

/** [body] writes exactly [length] bytes; it is skipped for HEAD requests. */
class Response(
    val status: Int,
    val headers: MutableList<Pair<String, String>> = mutableListOf(),
    val length: Long = 0,
    val onClose: () -> Unit = {},
    val body: (OutputStream) -> Unit = {},
) {
    fun with(name: String, value: String) = apply { headers += name to value }

    companion object {
        fun bytes(status: Int, type: String, data: ByteArray) =
            Response(status, mutableListOf("Content-Type" to type), data.size.toLong()) { it.write(data) }
        fun text(status: Int, text: String, type: String = "text/plain; charset=utf-8") =
            bytes(status, type, text.toByteArray())
        fun json(text: String, status: Int = 200) =
            text(status, text, "application/json; charset=utf-8").with("Cache-Control", "no-store")
    }
}

fun decode(s: String): String = try {
    // URLDecoder turns '+' into a space, which is wrong for paths.
    URLDecoder.decode(s.replace("+", "%2B"), "UTF-8")
} catch (e: IllegalArgumentException) {
    throw HttpError(400, "bad escape")
}

fun parseQuery(q: String): Map<String, String> = q.split('&').filter { it.isNotEmpty() }.associate {
    decode(it.substringBefore('=').replace('+', ' ')) to decode(it.substringAfter('=', "").replace('+', ' '))
}

fun encodeSegment(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
fun encodePath(path: List<String>): String = path.joinToString("/") { encodeSegment(it) }

fun httpDate(ms: Long): String =
    SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("GMT") }.format(Date(ms))

/**
 * Small blocking HTTP/1.1 server. A paused player leaves its connection open with a full send buffer;
 * that connection must simply wait, so there is no write timeout. Timeouts apply only between requests.
 */
class HttpServer(
    private val accept: (InetAddress) -> Boolean,
    private val handler: (Request) -> Response,
) {
    private var serverSocket: ServerSocket? = null
    private val sockets = ConcurrentHashMap.newKeySet<Socket>()
    private val threadNo = AtomicInteger()
    private var pool: ThreadPoolExecutor? = null

    val port: Int get() = serverSocket?.localPort ?: -1

    @Synchronized
    fun start(preferredPort: Int, attempts: Int = 10) {
        check(serverSocket == null) { "already running" }
        var last: IOException? = null
        for (p in preferredPort until preferredPort + attempts) {
            val s = ServerSocket()
            try {
                s.reuseAddress = true
                s.bind(InetSocketAddress(p), 64)
            } catch (e: IOException) {
                s.close()
                last = e
                continue
            }
            serverSocket = s
            val workers = ThreadPoolExecutor(2, MAX_CONNECTIONS, 30, TimeUnit.SECONDS, SynchronousQueue()) { r ->
                Thread(r, "kino-http-${threadNo.incrementAndGet()}").apply { isDaemon = true }
            }
            pool = workers
            Thread({ acceptLoop(s, workers) }, "kino-accept").apply { isDaemon = true }.start()
            return
        }
        throw last ?: IOException("no free port")
    }

    @Synchronized
    fun stop() {
        serverSocket?.close()
        serverSocket = null
        sockets.forEach { runCatching { it.close() } }
        sockets.clear()
        pool?.shutdownNow()
        pool = null
    }

    private fun acceptLoop(server: ServerSocket, workers: ThreadPoolExecutor) {
        while (!server.isClosed) {
            val socket = try {
                server.accept()
            } catch (e: IOException) {
                if (server.isClosed) return
                // Out of file descriptors or a network change: recover instead of dying silently.
                Thread.sleep(100)
                continue
            }
            if (!accept(socket.inetAddress)) {
                runCatching { socket.close() }
                continue
            }
            sockets += socket
            try {
                workers.execute { serve(socket) }
            } catch (e: java.util.concurrent.RejectedExecutionException) {
                sockets -= socket
                runCatching { socket.close() }
            }
        }
    }

    private fun serve(socket: Socket) {
        try {
            socket.tcpNoDelay = true
            socket.keepAlive = true
            socket.soTimeout = IDLE_TIMEOUT_MS
            val input = BufferedInputStream(socket.getInputStream(), 16 * 1024)
            val output = socket.getOutputStream()
            while (true) {
                val request = try {
                    readRequest(input, socket.inetAddress) ?: break
                } catch (e: HttpError) {
                    write(output, null, Response.text(e.status, e.message.orEmpty()), false)
                    break
                }
                val keepAlive = !request.header("connection").equals("close", true) &&
                    request.headers[HTTP10] == null
                val response = try {
                    handler(request)
                } catch (e: HttpError) {
                    Response.text(e.status, e.message.orEmpty())
                } catch (e: Exception) {
                    Response.text(500, "internal error")
                }
                write(output, request, response, keepAlive)
                if (!keepAlive) break
            }
        } catch (_: SocketTimeoutException) {
        } catch (_: SocketException) { // Players drop connections on every seek; that is normal.
        } catch (_: IOException) {
        } finally {
            sockets -= socket
            runCatching { socket.close() }
        }
    }

    private fun write(out: OutputStream, request: Request?, r: Response, keepAlive: Boolean) {
        try {
            val head = StringBuilder("HTTP/1.1 ${r.status} ${reason(r.status)}\r\n")
            r.headers.forEach { (k, v) ->
                head.append(k).append(": ").append(v.replace("\r", "").replace("\n", "")).append("\r\n")
            }
            head.append("Date: ").append(httpDate(System.currentTimeMillis())).append("\r\n")
            if (r.status != 304 && r.status != 204) head.append("Content-Length: ").append(r.length).append("\r\n")
            head.append("X-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\n")
            head.append(if (keepAlive) "Connection: keep-alive\r\n\r\n" else "Connection: close\r\n\r\n")
            out.write(head.toString().toByteArray(Charsets.ISO_8859_1))
            if (request?.method != "HEAD" && r.length > 0) r.body(out)
            out.flush()
        } finally {
            r.onClose()
        }
    }

    private fun readRequest(input: InputStream, peer: InetAddress): Request? {
        var budget = MAX_HEADER
        fun line(): String? {
            val sb = StringBuilder()
            while (true) {
                val c = input.read()
                if (c < 0) return if (sb.isEmpty()) null else throw EOFException()
                // A browser trying HTTPS first; hang up at once so it falls back to HTTP without a long wait.
                if (c == TLS_HANDSHAKE && budget == MAX_HEADER) return null
                if (--budget < 0) throw HttpError(431, "headers too large")
                if (c == '\n'.code) return sb.removeSuffix("\r").toString()
                sb.append(c.toChar())
            }
        }
        var first = line() ?: return null
        while (first.isEmpty()) first = line() ?: return null
        val parts = first.split(' ')
        if (parts.size != 3 || !parts[2].startsWith("HTTP/1.")) throw HttpError(400, "bad request")
        val headers = HashMap<String, String>()
        while (true) {
            val l = line() ?: throw EOFException()
            if (l.isEmpty()) break
            val i = l.indexOf(':')
            if (i <= 0) throw HttpError(400, "bad header")
            headers[l.substring(0, i).trim().lowercase()] = l.substring(i + 1).trim()
        }
        if (parts[2] == "HTTP/1.0") headers[HTTP10] = "1"
        if (headers["transfer-encoding"] != null) throw HttpError(411, "length required")
        val length = headers["content-length"]?.let { it.toLongOrNull() ?: throw HttpError(400, "bad length") } ?: 0
        if (length < 0 || length > MAX_BODY) throw HttpError(413, "body too large")
        val body = ByteArray(length.toInt())
        var off = 0
        while (off < body.size) {
            val n = input.read(body, off, body.size - off)
            if (n < 0) throw EOFException()
            off += n
        }
        val target = if (parts[1].startsWith("http://")) "/" + parts[1].substring(7).substringAfter('/', "") else parts[1]
        val rawPath = target.substringBefore('?')
        val path = rawPath.split('/').filter { it.isNotEmpty() }.map { decode(it) }
        if (path.any { it == "." || it == ".." || '/' in it || '\u0000' in it }) throw HttpError(400, "bad path")
        return Request(parts[0], path, rawPath, parseQuery(target.substringAfter('?', "")), headers, body, peer)
    }

    private fun reason(s: Int) = when (s) {
        200 -> "OK"; 204 -> "No Content"; 206 -> "Partial Content"; 207 -> "Multi-Status"; 303 -> "See Other"
        304 -> "Not Modified"; 400 -> "Bad Request"; 401 -> "Unauthorized"; 403 -> "Forbidden"; 404 -> "Not Found"
        405 -> "Method Not Allowed"; 416 -> "Range Not Satisfiable"; 429 -> "Too Many Requests"
        503 -> "Service Unavailable"; else -> "Status"
    }

    private companion object {
        const val MAX_CONNECTIONS = 96
        const val IDLE_TIMEOUT_MS = 75_000
        const val MAX_HEADER = 32 * 1024
        const val MAX_BODY = 64 * 1024
        const val TLS_HANDSHAKE = 0x16
        const val HTTP10 = ":http10"
    }
}
