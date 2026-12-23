package app.kino

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.MediaStore.Video.Media
import android.system.ErrnoException
import android.system.Os
import android.util.Size
import app.kino.server.Content
import app.kino.server.Entry
import app.kino.server.Library
import app.kino.server.Types
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

enum class VideoAccess { NONE, PARTIAL, FULL }

/** Videos from Android's media index plus folders the user picked, including folders on a USB-C SSD. */
class MediaLibrary(private val context: Context, private val settings: Settings) : Library {
    private class Node(val entry: Entry, val uri: Uri)
    private class Cached(val at: Long, val nodes: List<Node>)

    private val resolver = context.contentResolver
    private val cache = ConcurrentHashMap<String, Cached>()
    private val thumbDir = File(context.cacheDir, "thumbs").apply { mkdirs() }
    private val durations = Durations(File(context.cacheDir, "durations"))

    private val phoneName: String get() = context.getString(R.string.phone_source)

    fun videoAccess(): VideoAccess {
        fun has(p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        return when {
            has(VIDEO_PERMISSION) -> VideoAccess.FULL
            Build.VERSION.SDK_INT >= 34 && has(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> VideoAccess.PARTIAL
            else -> VideoAccess.NONE
        }
    }

    fun invalidate() = cache.clear()

    override fun list(path: List<String>): List<Entry>? {
        if (path.isEmpty()) return sources()
        return nodes(path, LIST_TTL)?.map { it.entry }
    }

    override fun find(path: List<String>): Entry? = when (path.size) {
        0 -> Entry("", true)
        1 -> sources().firstOrNull { it.name == path[0] }
        else -> node(path)?.entry
    }

    private fun sources(): List<Entry> = buildList {
        if (settings.value.phoneVideos && videoAccess() != VideoAccess.NONE) add(Entry(phoneName, true, kind = "phone"))
        for (f in settings.value.folders) {
            add(Entry(f.name, true, available = isAvailable(f), kind = if (f.isDrive) "drive" else "folder"))
        }
    }

    private val availability = ConcurrentHashMap<Uri, Pair<Long, Boolean>>()

    /** An unplugged SSD has no root document any more; once plugged in again, the saved permission still works. */
    fun isAvailable(folder: SharedFolder): Boolean {
        val now = System.currentTimeMillis()
        availability[folder.uri]?.let { (at, ok) -> if (now - at < 2_000) return ok }
        val ok = runCatching {
            val doc = DocumentsContract.buildDocumentUriUsingTree(folder.uri, DocumentsContract.getTreeDocumentId(folder.uri))
            resolver.query(doc, arrayOf(Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { it.moveToFirst() } == true
        }.getOrDefault(false)
        if (availability.put(folder.uri, now to ok)?.second == !ok) invalidate()
        return ok
    }

    fun displayName(tree: Uri): String? = runCatching {
        val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        resolver.query(doc, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()

    fun countPhoneVideos(): Int = runCatching {
        resolver.query(Media.EXTERNAL_CONTENT_URI, arrayOf(Media._ID), null, null, null)?.use { it.count }
    }.getOrNull() ?: 0

    // ---- resolving paths ----

    private fun node(path: List<String>): Node? {
        val parent = path.dropLast(1)
        // While a film plays every request resolves its path, so an older listing is fine if it has the name.
        nodes(parent, RESOLVE_TTL)?.firstOrNull { it.entry.name == path.last() }?.let { return it }
        return nodes(parent, LIST_TTL)?.firstOrNull { it.entry.name == path.last() }
    }

    private fun nodes(path: List<String>, maxAge: Long): List<Node>? {
        val key = path.joinToString("/")
        cache[key]?.let { if (System.currentTimeMillis() - it.at < maxAge) return it.nodes }
        val result = load(path) ?: return null
        cache[key] = Cached(System.currentTimeMillis(), result)
        return result
    }

    private fun load(path: List<String>): List<Node>? {
        if (path[0] == phoneName && settings.value.phoneVideos) return when (path.size) {
            1 -> albums()
            2 -> node(path)?.let { album(it.uri.lastPathSegment!!) }
            else -> null
        }
        val folder = settings.value.folders.firstOrNull { it.name == path[0] } ?: return null
        val doc = if (path.size == 1) DocumentsContract.getTreeDocumentId(folder.uri)
        else node(path)?.takeIf { it.entry.isDir }?.let { DocumentsContract.getDocumentId(it.uri) } ?: return null
        return children(folder.uri, doc)
    }

    private fun children(tree: Uri, doc: String): List<Node>? = try {
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
        resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, doc), columns, null, null, null)?.use { c ->
            c.map {
                val name = getString(1) ?: return@map null
                val dir = getString(2) == Document.MIME_TYPE_DIR
                if (name.startsWith(".") || name in HIDDEN || (!dir && !Types.isShared(name))) return@map null
                val uri = DocumentsContract.buildDocumentUriUsingTree(tree, getString(0))
                val size = getLong(3)
                val modified = getLong(4)
                Node(Entry(name, dir, size, modified, if (dir) 0 else durations[key(uri, size, modified)] ?: 0), uri)
            }
        }
    } catch (e: RuntimeException) { // Drive unplugged or permission withdrawn.
        null
    }

    private fun albums(): List<Node> {
        val names = LinkedHashMap<String, String>()
        query(null) { c -> c.map { names.putIfAbsent(getString(5).orEmpty(), getString(6) ?: "Video"); null } }
        val used = HashSet<String>()
        return names.map { (id, name) ->
            val unique = generateSequence(1) { it + 1 }.map { if (it == 1) name else "$name ($it)" }.first(used::add)
            Node(Entry(unique, true), Uri.Builder().scheme("album").authority("x").appendPath(id).build())
        }
    }

    private fun album(bucket: String): List<Node> {
        val used = HashSet<String>()
        return query(bucket) { c ->
            c.map {
                val name = getString(1) ?: return@map null
                if (!Types.isVideo(name) || !used.add(name)) return@map null
                Node(Entry(name, false, getLong(2), getLong(3) * 1000, getLong(4)), ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI, getLong(0)))
            }
        }
    }

    private fun query(bucket: String?, read: (Cursor) -> List<Node>): List<Node> = runCatching {
        val columns = arrayOf(Media._ID, Media.DISPLAY_NAME, Media.SIZE, Media.DATE_MODIFIED, Media.DURATION, Media.BUCKET_ID, Media.BUCKET_DISPLAY_NAME)
        resolver.query(Media.EXTERNAL_CONTENT_URI, columns, bucket?.let { "${Media.BUCKET_ID} = ?" }, bucket?.let { arrayOf(it) }, Media.DISPLAY_NAME)
            ?.use(read)
    }.getOrNull().orEmpty()

    private fun <T : Any> Cursor.map(block: Cursor.() -> T?): List<T> = buildList { while (moveToNext()) block()?.let(::add) }

    // ---- content ----

    override fun open(path: List<String>): Content? {
        val node = node(path) ?: return null
        val pfd = try {
            resolver.openFileDescriptor(node.uri, "r")
        } catch (e: Exception) { // FileNotFoundException, SecurityException, IllegalArgumentException from the provider
            invalidate()
            null
        } ?: return null
        val length = pfd.statSize.takeIf { it >= 0 } ?: node.entry.size
        return object : Content {
            override val size = length
            override fun read(buffer: ByteArray, position: Long): Int = try {
                Os.pread(pfd.fileDescriptor, buffer, 0, buffer.size, position)
            } catch (e: ErrnoException) {
                throw IOException(e)
            }
            override fun close() = pfd.close()
        }
    }

    override fun thumbnail(path: List<String>): ByteArray? {
        val node = node(path) ?: return null
        val key = key(node.uri, node.entry.size, node.entry.modified)
        val file = File(thumbDir, "$key.jpg")
        if (file.exists()) return file.readBytes().takeIf { it.isNotEmpty() }
        val bitmap = frame(node.uri, key) ?: runCatching { resolver.loadThumbnail(node.uri, Size(640, 360), null) }.getOrNull()
        val bytes = bitmap?.let { b -> ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray() }
        // An empty file remembers "no picture", so a broken film isn't analysed again on every visit.
        if (bytes != null || isStillThere(node.uri)) runCatching { file.writeBytes(bytes ?: ByteArray(0)); trimThumbs() }
        return bytes
    }

    /** A frame from 12 % into the film; the very first frames are usually black. */
    private fun frame(uri: Uri, key: String): Bitmap? = runCatching {
        MediaMetadataRetriever().use { r ->
            resolver.openFileDescriptor(uri, "r")!!.use { r.setDataSource(it.fileDescriptor) }
            val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            if (ms > 0) durations[key] = ms
            r.getScaledFrameAtTime(ms * 1000 * 12 / 100, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 640, 640)
        }
    }.getOrNull()

    private fun isStillThere(uri: Uri) = runCatching { resolver.openFileDescriptor(uri, "r")?.close() != null }.getOrDefault(false)

    private fun trimThumbs() {
        val files = thumbDir.listFiles() ?: return
        if (files.size > 3000) files.sortedBy { it.lastModified() }.take(500).forEach { it.delete() }
    }

    private fun key(uri: Uri, size: Long, modified: Long): String =
        MessageDigest.getInstance("SHA-256").digest("$uri|$size|$modified".toByteArray()).take(12).joinToString("") { "%02x".format(it) }

    /** Film lengths found while creating thumbnails; the file system itself doesn't know them. */
    private class Durations(private val file: File) {
        private val map = ConcurrentHashMap<String, Long>()
        init {
            runCatching { if (file.exists()) file.forEachLine { l -> l.split(' ').let { map[it[0]] = it[1].toLong() } } }
        }
        operator fun get(key: String): Long? = map[key]
        @Synchronized operator fun set(key: String, ms: Long) {
            if (map.put(key, ms) != ms) runCatching { file.appendText("$key $ms\n") }
        }
    }

    companion object {
        val VIDEO_PERMISSION: String =
            if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE
        private const val LIST_TTL = 5_000L
        private const val RESOLVE_TTL = 5 * 60_000L
        private val HIDDEN = setOf("System Volume Information", "\$RECYCLE.BIN", "LOST.DIR", "Android")
    }
}
