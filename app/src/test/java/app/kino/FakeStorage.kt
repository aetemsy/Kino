package app.kino

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import org.robolectric.Robolectric
import java.io.File
import java.io.FileNotFoundException

/** Stands in for Android's own storage provider. Document ids look like the real ones: "1A2B-3C4D:Filme/x.mkv". */
class FakeStorage : ContentProvider() {
    override fun onCreate() = true

    private fun file(uri: Uri): File {
        val id = DocumentsContract.getDocumentId(uri)
        val root = volumes[id.substringBefore(':')] ?: throw FileNotFoundException("unplugged")
        return File(root, id.substringAfter(':')).takeIf { it.exists() } ?: throw FileNotFoundException(id)
    }

    override fun query(uri: Uri, projection: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? {
        val children = uri.lastPathSegment == "children"
        val f = try { file(uri) } catch (e: FileNotFoundException) { return null }
        val id = DocumentsContract.getDocumentId(uri).let { if (it.endsWith(":")) it else "$it/" }
        val columns = projection!!
        return MatrixCursor(columns).apply {
            for (x in if (children) f.listFiles()!!.toList() else listOf(f)) addRow(columns.map { c ->
                when (c) {
                    Document.COLUMN_DOCUMENT_ID -> if (children) id + x.name else DocumentsContract.getDocumentId(uri)
                    Document.COLUMN_DISPLAY_NAME -> x.name
                    Document.COLUMN_MIME_TYPE -> if (x.isDirectory) Document.MIME_TYPE_DIR else "video/mp4"
                    Document.COLUMN_SIZE -> x.length()
                    Document.COLUMN_LAST_MODIFIED -> x.lastModified()
                    else -> null
                }
            })
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = error("Kino must never delete")
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = error("Kino must never write")

    companion object {
        const val AUTHORITY = "com.android.externalstorage.documents"
        val volumes = HashMap<String, File>()
        fun install() { volumes.clear(); Robolectric.buildContentProvider(FakeStorage::class.java).create(AUTHORITY) }
        fun tree(volume: String, path: String): Uri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, "$volume:$path")
    }
}
