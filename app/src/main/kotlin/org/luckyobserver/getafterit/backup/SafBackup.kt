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

    override fun open(folder: String): BackupFolder = SafFolder(context, folder)

    override fun label(folder: String) = folder.toUri().lastPathSegment ?: folder
}

private class SafFolder(context: Context, override val id: String) : BackupFolder {
    private val tree = id.toUri()
    private val resolver = context.contentResolver
    private val root = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    // Cache resolved directory URIs for the lifetime of this short-lived SafFolder so remote providers
    // (e.g. Nextcloud) aren't re-queried from root on every nested file or subfolder lookup.
    private val dirCache = hashMapOf("" to root)
    // Each folder's listing, kept up to date as files are made, so writing many files into one folder lists it once.
    private val listings = hashMapOf<Uri, MutableMap<String, Child>>()

    private class Child(val doc: Uri, val size: Long?)

    override var skipped = 0
        private set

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

    private fun children(dir: Uri): MutableMap<String, Child> = listings.getOrPut(dir) {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(dir))
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE)
        query(uri, columns).use { c ->
            hashMapOf<String, Child>().apply {
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val name = c.getString(1)
                    // Every document has both; one without can't be reached, so it's left out and counted.
                    if (id == null || name == null) {
                        skipped++
                        continue
                    }
                    val size = if (c.getString(2) == Document.MIME_TYPE_DIR) null else c.getLong(3)
                    put(name, Child(DocumentsContract.buildDocumentUriUsingTree(tree, id), size))
                }
            }
        }
    }

    private fun segments(path: String) = path.split('/').filter { it.isNotEmpty() }

    private fun find(path: String): Uri? {
        val parts = segments(path)
        if (parts.isEmpty()) return root
        val parent = folderAt(parts.dropLast(1).joinToString("/"), make = false) ?: return null
        val child = children(parent)[parts.last()] ?: return null
        if (child.size == null) dirCache[parts.joinToString("/")] = child.doc
        return child.doc
    }

    private fun existing(path: String) = find(path) ?: throw IOException("$path isn't in the backup folder")

    /** The folder at [path], made if it isn't there when [make]; otherwise null when it isn't, or is a file. */
    private fun folderAt(path: String, make: Boolean): Uri? {
        var current = root
        var at = ""
        for (name in segments(path)) {
            at = if (at.isEmpty()) name else "$at/$name"
            val parent = current
            current = dirCache.getOrPut(at) {
                val child = children(parent)[name]
                when {
                    child?.size != null -> if (make) throw IOException("$name is a file, not a folder") else return null
                    child != null -> child.doc
                    !make -> return null
                    else -> (reach { DocumentsContract.createDocument(resolver, parent, Document.MIME_TYPE_DIR, name) }
                        ?: throw IOException("couldn't make the $name folder")).also { children(parent)[name] = Child(it, null) }
                }
            }
        }
        return current
    }

    override fun list(dir: String): Map<String, Long?> = folderAt(dir, make = false)?.let { dirUri ->
        val prefix = segments(dir).joinToString("/")
        children(dirUri).mapValues { (name, c) ->
            if (c.size == null) dirCache[if (prefix.isEmpty()) name else "$prefix/$name"] = c.doc
            c.size
        }
    } ?: emptyMap()

    override fun source(path: String): RawSource = reach {
        (resolver.openInputStream(existing(path)) ?: throw IOException("couldn't open $path")).asSource()
    }

    override fun write(path: String, body: (Sink) -> Unit): String {
        val parent = folderAt(path.substringBeforeLast('/', ""), make = true)!!
        val name = path.substringAfterLast('/')
        val doc = children(parent)[name]?.doc
            // octet-stream, so the folder's provider keeps the name as given rather than adding an extension.
            ?: (reach { DocumentsContract.createDocument(resolver, parent, "application/octet-stream", name) }
                ?: throw IOException("couldn't make $name")).also { children(parent)[name] = Child(it, 0) }
        val digest = MessageDigest.getInstance("SHA-256")
        reach {
            val stream = resolver.openOutputStream(doc, "wt") ?: throw IOException("couldn't open $path for writing")
            DigestOutputStream(stream, digest).asSink().buffered().use(body)
        }
        return digest.digest().toHexString()
    }

    override fun sha256(path: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        reach {
            val stream = resolver.openInputStream(existing(path)) ?: throw IOException("couldn't open $path")
            DigestInputStream(stream, digest).use { while (it.read(buffer) >= 0) Unit }
        }
        return digest.digest().toHexString()
    }

    override fun delete(path: String) {
        val deleted = reach { DocumentsContract.deleteDocument(resolver, existing(path)) }
        if (!deleted) throw IOException("couldn't delete $path")
        dirCache.clear()
        dirCache[""] = root
        listings.clear()
    }
}
