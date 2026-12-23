package app.kino.server

import java.io.File
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** Remembers how far each film was watched. [position] and [duration] are seconds; duration 0 = unknown. */
data class Progress(val path: String, val position: Double, val duration: Double, val fraction: Double, val at: Long) {
    val finished: Boolean get() = fraction >= 0.95
}

class ProgressStore(private val file: File?) {
    private val lock = ReentrantLock()
    private val items = LinkedHashMap<String, Progress>()

    init {
        runCatching {
            file?.takeIf { it.exists() }?.forEachLine { line ->
                val f = line.split('\t')
                if (f.size == 5) {
                    val p = Progress(decode(f[0]), f[1].toDouble(), f[2].toDouble(), f[3].toDouble(), f[4].toLong())
                    items[p.path] = p
                }
            }
        }
    }

    operator fun get(path: String): Progress? = lock.withLock { items[path] }

    fun put(path: String, position: Double, duration: Double, fraction: Double) {
        if (!position.isFinite() || !duration.isFinite() || !fraction.isFinite()) return
        lock.withLock {
            items.remove(path)
            items[path] = Progress(path, position, duration, fraction.coerceIn(0.0, 1.0), System.currentTimeMillis())
            while (items.size > 500) items.remove(items.keys.first())
            save()
        }
    }

    fun remove(path: String) = lock.withLock { if (items.remove(path) != null) save() }

    fun recent(limit: Int): List<Progress> = lock.withLock {
        items.values.filter { !it.finished && it.fraction > 0.005 }.sortedByDescending { it.at }.take(limit)
    }

    private fun save() {
        val f = file ?: return
        runCatching {
            val tmp = File(f.path + ".tmp")
            tmp.writeText(items.values.joinToString("\n") {
                listOf(encodeSegment(it.path), it.position, it.duration, it.fraction, it.at).joinToString("\t")
            })
            tmp.renameTo(f)
        }
    }
}
