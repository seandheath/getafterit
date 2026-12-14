package org.luckyobserver.getafterit.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.core.net.toUri
import kotlinx.io.RawSource
import kotlinx.io.Sink
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.buffered
import java.io.IOException
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest

private const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

/** Backup folders through the Storage Access Framework, named by the tree URIs the folder picker gives. */
class SafBackup(private val context: Context) : BackupPlatform {
    override fun keep(folder: String) = context.contentResolver.takePersistableUriPermission(folder.toUri(), ACCESS)

    override fun release(folder: String) {
        val uri = folder.toUri()
        if (context.contentResolver.persistedUriPermissions.any { it.uri == uri }) context.contentResolver.releasePersistableUriPermission(uri, ACCESS)
    }

    override fun open(folder: String): BackupFolder = SafFolder(context, folder.toUri())

    override fun label(folder: String) = folder.toUri().lastPathSegment ?: folder
}

private class SafFolder(context: Context, private val tree: Uri) : BackupFolder {
    private val resolver = context.contentResolver
    private val root = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    private class Child(val doc: Uri, val size: Long?)

    /** Runs [block], reporting lost access to the folder as such. */
    private fun <T> reach(block: () -> T): T = try {
        block()
    } catch (e: SecurityException) {
        throw FolderLostException(e.message)
    }

    /** [uri]'s [columns]; the provider gives no cursor once the folder was moved or deleted. */
    private fun query(uri: Uri, columns: Array<String>) = reach {
        resolver.query(uri, columns, null, null, null) ?: throw FolderLostException("it was moved or deleted")
    }

    override val name: String
        get() = query(root, arrayOf(Document.COLUMN_DISPLAY_NAME)).use { if (it.moveToFirst()) it.getString(0) else tree.toString() }

    private fun children(dir: Uri): Map<String, Child> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(dir))
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE)
        return query(uri, columns).use { c ->
            buildMap {
                while (c.moveToNext()) {
                    val size = if (c.getString(2) == Document.MIME_TYPE_DIR) null else c.getLong(3)
                    put(c.getString(1), Child(DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)), size))
                }
            }
        }
    }

    private fun segments(path: String) = path.split('/').filter { it.isNotEmpty() }

    private fun find(path: String): Uri? = segments(path).fold<String, Uri?>(root) { dir, name -> dir?.let { children(it)[name]?.doc } }

    private fun existing(path: String) = find(path) ?: throw IOException("$path isn't in the backup folder")

    /** The folder at [path], made if it isn't there. */
    private fun dir(path: String): Uri = segments(path).fold(root) { parent, name ->
        children(parent)[name]?.doc
            ?: reach { DocumentsContract.createDocument(resolver, parent, Document.MIME_TYPE_DIR, name) }
            ?: throw IOException("couldn't make the $name folder")
    }

    override fun list(dir: String): Map<String, Long?> = find(dir)?.let { children(it).mapValues { (_, c) -> c.size } } ?: emptyMap()

    override fun source(path: String): RawSource = reach { resolver.openInputStream(existing(path))!!.asSource() }

    override fun write(path: String, body: (Sink) -> Unit): String {
        val parent = dir(path.substringBeforeLast('/', ""))
        val name = path.substringAfterLast('/')
        val doc = children(parent)[name]?.doc
            // octet-stream, so the folder's provider keeps the name as given rather than adding an extension.
            ?: reach { DocumentsContract.createDocument(resolver, parent, "application/octet-stream", name) }
            ?: throw IOException("couldn't make $name")
        val digest = MessageDigest.getInstance("SHA-256")
        reach { DigestOutputStream(resolver.openOutputStream(doc, "wt")!!, digest) }.asSink().buffered().use(body)
        return digest.digest().toHexString()
    }

    override fun sha256(path: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        reach { DigestInputStream(resolver.openInputStream(existing(path))!!, digest) }.use { while (it.read(buffer) >= 0) Unit }
        return digest.digest().toHexString()
    }

    override fun delete(path: String) {
        reach { DocumentsContract.deleteDocument(resolver, existing(path)) }
    }
}
