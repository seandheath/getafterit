package org.luckyobserver.getafterit.map

import org.luckyobserver.getafterit.ui.StoredFile
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import org.mapsforge.core.model.Tile
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.mapsforge.map.layer.labels.MapDataStoreLabelStore
import org.mapsforge.map.layer.renderer.DirectRenderer
import org.mapsforge.map.layer.renderer.RendererJob
import org.mapsforge.map.model.DisplayModel
import org.mapsforge.map.reader.MapFile
import org.mapsforge.map.rendertheme.ExternalRenderTheme
import org.mapsforge.map.rendertheme.XmlRenderTheme
import org.mapsforge.map.rendertheme.internal.MapsforgeThemes
import org.mapsforge.map.rendertheme.rule.RenderThemeFuture
import java.io.File
import org.luckyobserver.getafterit.backup.OFFLINE_MAPS
import org.luckyobserver.getafterit.backup
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * A region map (Mapsforge .map, e.g. from OpenAndroMaps) and optional render
 * style the user downloaded and picked, kept in app storage and rendered into
 * 256 px tiles on the phone. OpenAndroMaps forbids apps from linking to or
 * bundling its files, so the user always fetches them in a browser.
 */
object OfflineMap {

    /** Bumped on every import so drawn maps know to redraw. */
    @Volatile var version = 0
        private set

    private var renderer: Renderer? = null
    private var rendererVersion = -1

    // Rendering is ~0.5 s a tile and every redraw needs the same few tiles again.
    // 32 tiles of 256 KB each is 8 MB.
    private val rendered = LruCache<String, IntArray>(32)

    private fun dir(context: Context) = File(context.filesDir, OFFLINE_MAPS)

    /** The files were put back from a backup, so drawn maps redraw. */
    @Synchronized
    fun restored() {
        version++
    }
    private fun mapFile(context: Context) = File(dir(context), "map.map")
    private fun themeDir(context: Context) = File(dir(context), "theme")

    /** A file the user imported: its name, size on the phone and when it was imported. */
    /** The imported map, or null when there is none. */
    fun storedMap(context: Context): StoredFile? {
        val name = File(dir(context), "map.name").takeIf { mapFile(context).exists() && it.exists() } ?: return null
        return StoredFile(name.readText(), mapFile(context).length(), mapFile(context).lastModified())
    }

    /** The imported style, or null for Mapsforge's built-in one. */
    fun storedTheme(context: Context): StoredFile? {
        val name = File(dir(context), "theme.name").takeIf { themeXml(context) != null && it.exists() } ?: return null
        val bytes = themeDir(context).walkTopDown().filter { it.isFile }.sumOf { it.length() }
        return StoredFile(name.readText(), bytes, name.lastModified())
    }

    // Held for a whole import, which can take minutes, so two never share a .part; the renderer's lock is
    // taken only to swap the result in, so maps keep drawing meanwhile.
    private val importing = Any()

    /** Copies a picked .map, or the .map inside a picked .zip, into app storage. */
    fun importMap(context: Context, uri: Uri) = synchronized(importing) {
        val name = displayName(context, uri)
        val target = mapFile(context)
        target.parentFile!!.mkdirs()
        val tmp = File(target.path + ".part")
        try {
            context.contentResolver.openInputStream(uri)!!.use { input ->
                if (name.endsWith(".zip", ignoreCase = true)) {
                    ZipInputStream(input).use { zip ->
                        while (true) {
                            val entry = zip.nextEntry ?: throw IllegalArgumentException("$name contains no .map file")
                            if (!entry.isDirectory && entry.name.endsWith(".map", ignoreCase = true)) break
                        }
                        tmp.outputStream().use { zip.copyTo(it) }
                    }
                } else {
                    require(name.endsWith(".map", ignoreCase = true)) { "Pick a .map file or the .zip it came in" }
                    tmp.outputStream().use { input.copyTo(it) }
                }
            }
            // Opening it checks it really is a Mapsforge map before replacing the old one.
            MapFile(tmp).close()
            synchronized(this) {
                if (!tmp.renameTo(target)) throw IOException("could not save $target")
                File(dir(context), "map.name").writeText(name.substringBeforeLast('.'))
                version++
            }
        } finally {
            tmp.delete()
        }
        context.backup.saveOfflineMap()
    }

    /** Extracts a picked style .zip (e.g. Elevate) into app storage. */
    fun importTheme(context: Context, uri: Uri) = synchronized(importing) {
        val name = displayName(context, uri)
        require(name.endsWith(".zip", ignoreCase = true)) { "Pick the style's .zip file" }
        val base = dir(context).apply { mkdirs() }
        val staging = File(base, "theme.part")
        val old = File(base, "theme.old")
        staging.deleteRecursively()
        try {
            staging.mkdirs()
            context.contentResolver.openInputStream(uri)!!.use { unzip(it, staging) }
            requireNotNull(themeXmlIn(staging)) { "$name contains no style .xml" }
            synchronized(this) {
                val target = themeDir(context)
                old.deleteRecursively()
                if (target.exists() && !target.renameTo(old)) throw IOException("could not replace $target")
                if (!staging.renameTo(target)) {
                    if (!target.exists() && old.exists()) old.renameTo(target)
                    throw IOException("could not save $target")
                }
                old.deleteRecursively()
                File(base, "theme.name").writeText(name.substringBeforeLast('.'))
                version++
            }
        } finally {
            staging.deleteRecursively()
        }
        context.backup.saveOfflineMap()
    }

    fun clearTheme(context: Context) {
        synchronized(this) {
            themeDir(context).deleteRecursively()
            File(dir(context), "theme.name").delete()
            version++
        }
        context.backup.saveOfflineMap()
    }

    /** The style's main .xml: the shallowest one in the extracted zip. */
    private fun themeXml(context: Context): File? = themeXmlIn(themeDir(context))

    private fun themeXmlIn(root: File): File? =
        root.walkTopDown()
            .filter { it.isFile && it.extension.equals("xml", ignoreCase = true) }
            .minByOrNull { it.path.count { c -> c == '/' } }

    private fun unzip(input: InputStream, target: File) {
        val root = target.canonicalPath + File.separator
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val out = File(target, entry.name)
                // A crafted entry name like "../x" must not escape the folder.
                require(out.canonicalPath.startsWith(root)) { "Bad path in zip: ${entry.name}" }
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile!!.mkdirs()
                    out.outputStream().use { zip.copyTo(it) }
                }
            }
        }
    }

    /**
     * Renders tile [z]/[x]/[y] as 256x256 ARGB pixels. One at a time: Mapsforge
     * warns that concurrent reads can corrupt its map file state.
     */
    @Synchronized
    fun render(context: Context, z: Int, x: Int, y: Int): IntArray {
        rendered.get("$version/$z/$x/$y")?.let { return it }
        return renderer(context).render(z, x, y).also { rendered.put("$version/$z/$x/$y", it) }
    }

    /** Whether the imported map has tile [z]/[x]/[y] in its area; false without one. */
    @Synchronized
    fun covers(context: Context, z: Int, x: Int, y: Int): Boolean =
        mapFile(context).exists() && renderer(context).covers(z, x, y)

    private fun renderer(context: Context): Renderer {
        if (renderer == null || rendererVersion != version) {
            rendered.evictAll()
            renderer?.close()
            AndroidGraphicFactory.createInstance(context.applicationContext)
            val theme: XmlRenderTheme = themeXml(context)?.let { ExternalRenderTheme(it) } ?: MapsforgeThemes.DEFAULT
            renderer = Renderer(mapFile(context), theme)
            rendererVersion = version
        }
        return renderer!!
    }

    private class Renderer(file: File, theme: XmlRenderTheme) {
        private val mapFile = MapFile(file, "en")
        private val displayModel = DisplayModel().apply { setFixedTileSize(TILE) }
        private val themeFuture = RenderThemeFuture(AndroidGraphicFactory.INSTANCE, theme, displayModel)
            .also { Thread(it).start() }
        private val renderer = DirectRenderer(
            mapFile, AndroidGraphicFactory.INSTANCE,
            MapDataStoreLabelStore(mapFile, themeFuture, 1f, displayModel, AndroidGraphicFactory.INSTANCE),
            true, false, null,
        )

        fun covers(z: Int, x: Int, y: Int) = mapFile.supportsTile(Tile(x, y, z.toByte(), TILE))

        fun render(z: Int, x: Int, y: Int): IntArray {
            val job = RendererJob(Tile(x, y, z.toByte(), TILE), mapFile, themeFuture, displayModel, 1f, false, false)
            val tile = renderer.executeJob(job) ?: throw IOException("Mapsforge could not render $z/$x/$y")
            val pixels = IntArray(TILE * TILE)
            AndroidGraphicFactory.getBitmap(tile).getPixels(pixels, 0, TILE, 0, 0, TILE, TILE)
            tile.decrementRefCount()
            return pixels
        }

        fun close() {
            themeFuture.decrementRefCount()
            mapFile.close()
        }
    }

    fun displayName(context: Context, uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?: uri.lastPathSegment
            ?: "map"
}
