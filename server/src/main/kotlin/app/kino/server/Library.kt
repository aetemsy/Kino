package app.kino.server

import java.io.Closeable

/** One file or folder. [name] is unique within its parent folder. */
data class Entry(
    val name: String,
    val isDir: Boolean,
    val size: Long = 0,
    val modified: Long = 0,
    val durationMs: Long = 0,
    /** Only for top-level sources: false when e.g. the SSD is unplugged. */
    val available: Boolean = true,
    /** Only for top-level sources: "phone", "folder" or "drive". */
    val kind: String = "",
)

/** Random access to file content. Implementations must allow reads at any position. */
interface Content : Closeable {
    val size: Long
    fun read(buffer: ByteArray, position: Long): Int
}

/**
 * Read-only view of everything that is shared. Paths are lists of names, the first being the source.
 * There is deliberately no way to write or delete.
 */
interface Library {
    fun list(path: List<String>): List<Entry>?
    fun find(path: List<String>): Entry? {
        if (path.isEmpty()) return Entry("", true)
        return list(path.dropLast(1))?.firstOrNull { it.name == path.last() }
    }
    fun open(path: List<String>): Content?
    fun thumbnail(path: List<String>): ByteArray?
}

object Types {
    private val video = mapOf(
        "mp4" to "video/mp4", "m4v" to "video/x-m4v", "mov" to "video/quicktime",
        "mkv" to "video/x-matroska", "webm" to "video/webm", "avi" to "video/x-msvideo",
        "ts" to "video/mp2t", "m2ts" to "video/mp2t", "mts" to "video/mp2t",
        "wmv" to "video/x-ms-wmv", "flv" to "video/x-flv", "mpg" to "video/mpeg",
        "mpeg" to "video/mpeg", "vob" to "video/mpeg", "3gp" to "video/3gpp", "ogv" to "video/ogg",
        "divx" to "video/x-msvideo",
    )
    private val subtitle = mapOf(
        "srt" to "application/x-subrip", "vtt" to "text/vtt", "ass" to "text/x-ssa", "ssa" to "text/x-ssa",
    )
    private val extra = mapOf(
        "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png", "webp" to "image/webp",
        "nfo" to "text/xml",
    )

    fun ext(name: String) = name.substringAfterLast('.', "").lowercase()
    fun isVideo(name: String) = !name.startsWith(".") && ext(name) in video
    fun isSubtitle(name: String) = !name.startsWith(".") && ext(name) in subtitle
    fun isShared(name: String) = isVideo(name) || isSubtitle(name) || (!name.startsWith(".") && ext(name) in extra)
    fun mime(name: String): String =
        ext(name).let { video[it] ?: subtitle[it] ?: extra[it] ?: "application/octet-stream" }
}

/** "film 2.mkv" sorts before "film 10.mkv", so episodes appear in the right order. */
object NaturalOrder : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            if (a[i].isAsciiDigit() && b[j].isAsciiDigit()) {
                var i2 = i
                while (i2 < a.length && a[i2].isAsciiDigit()) i2++
                var j2 = j
                while (j2 < b.length && b[j2].isAsciiDigit()) j2++
                val x = a.substring(i, i2).trimStart('0')
                val y = b.substring(j, j2).trimStart('0')
                val c = if (x.length != y.length) x.length - y.length else x.compareTo(y)
                if (c != 0) return c
                i = i2
                j = j2
            } else {
                val c = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
                if (c != 0) return c
                i++
                j++
            }
        }
        val c = (a.length - i) - (b.length - j)
        return if (c != 0) c else a.compareTo(b)
    }

    private fun Char.isAsciiDigit() = this in '0'..'9'
}
