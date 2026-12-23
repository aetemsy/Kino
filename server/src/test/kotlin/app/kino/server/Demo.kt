package app.kino.server

import java.io.File
import java.io.RandomAccessFile

/** Shares a directory; used by tests and for trying the server without a phone. */
class DirLibrary(private val roots: Map<String, File>, private val kinds: Map<String, String> = emptyMap()) : Library {
    private fun file(path: List<String>): File? {
        val root = roots[path.firstOrNull() ?: return null] ?: return null
        return path.drop(1).fold(root) { f, s -> File(f, s) }.takeIf { it.exists() }
    }

    private fun entry(f: File, name: String = f.name) =
        Entry(name, f.isDirectory, f.length(), f.lastModified() / 1000 * 1000)

    override fun list(path: List<String>): List<Entry>? {
        if (path.isEmpty()) return roots.map { (n, f) -> entry(f, n).copy(isDir = true, available = f.exists(), kind = kinds[n] ?: "folder") }
        return file(path)?.listFiles()?.map { entry(it) }
    }

    override fun open(path: List<String>): Content? {
        val raf = RandomAccessFile(file(path)?.takeIf { it.isFile } ?: return null, "r")
        return object : Content {
            override val size = raf.length()
            override fun read(buffer: ByteArray, position: Long): Int { raf.seek(position); return raf.read(buffer) }
            override fun close() = raf.close()
        }
    }

    override fun thumbnail(path: List<String>): ByteArray? {
        val f = file(path) ?: return null
        val p = ProcessBuilder("ffmpeg", "-v", "error", "-ss", "2", "-i", f.path, "-frames:v", "1", "-vf", "scale=480:-1", "-f", "mjpeg", "-")
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        return p.inputStream.readBytes().takeIf { it.isNotEmpty() }
    }
}

fun main(args: Array<String>) {
    val dir = File(args[0])
    val port = args.getOrNull(1)?.toInt() ?: 8080
    val password = args.getOrNull(2)
    val kinds = listOf("phone", "drive", "folder", "folder")
    val roots = dir.listFiles()!!.filter { it.isDirectory }.sorted()
    val library = DirLibrary(roots.associateBy { it.name } + ("Alte SSD" to File("/nonexistent")),
        roots.mapIndexed { i, f -> f.name to kinds[i % 4] }.toMap() + ("Alte SSD" to "drive"))
    val auth = Auth({ password }, { "demo-secret".toByteArray() })
    val server = KinoServer(library, auth, ProgressStore(null))
    server.start(port)
    val mdns = MdnsResponder("kino")
    runCatching { mdns.start(LocalNetwork.addresses()) }.onFailure { println("mDNS: $it") }
    println("http://localhost:${server.port}  pair: /?k=${auth.pairingToken()}  ${LocalNetwork.addresses().map { it.address.hostAddress }}")
    while (true) { Thread.sleep(2000); server.active().forEach { println(it) } }
}
