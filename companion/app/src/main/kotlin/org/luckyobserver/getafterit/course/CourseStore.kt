package org.luckyobserver.getafterit.course

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/**
 * The loaded GPX course, kept in app storage as "name" then "lat,lon" lines,
 * plus a library of every course opened, in the same format, to pick from again.
 */
object CourseStore {
    private const val FILE = "course.txt"
    private const val LIBRARY = "courses"

    class Saved(val name: String, val course: Course)

    @Volatile private var cached: Saved? = null
    @Volatile private var loaded = false

    fun get(context: Context): Saved? {
        if (loaded) return cached
        val file = File(context.filesDir, FILE)
        cached = if (file.exists()) read(file) else null
        loaded = true
        return cached
    }

    private fun read(file: File): Saved {
        val lines = file.readLines()
        return Saved(lines.first(), Course(lines.drop(1).map {
            val (lat, lon) = it.split(',')
            LatLon(lat.toDouble(), lon.toDouble())
        }))
    }

    // Courses are found again by name, so one opened twice replaces its old copy.
    private fun libraryFile(context: Context, name: String) =
        File(File(context.filesDir, LIBRARY).apply { mkdirs() }, name.replace(Regex("[^A-Za-z0-9 ._-]"), "_") + ".txt")

    /** Every course opened, newest first. */
    fun library(context: Context): List<Saved> {
        // A course loaded before the library existed joins it.
        get(context)?.let { current ->
            val copy = libraryFile(context, current.name)
            if (!copy.exists()) File(context.filesDir, FILE).copyTo(copy)
        }
        val dir = File(context.filesDir, LIBRARY)
        if (!dir.exists()) return emptyList()  // no route loaded yet
        return dir.listFiles()!!
            .sortedByDescending { it.lastModified() }
            .map { read(it) }
    }

    /** Makes the library course [name] the course. */
    fun pick(context: Context, name: String) {
        val copy = libraryFile(context, name)
        copy.copyTo(File(context.filesDir, FILE), overwrite = true)
        cached = read(copy)
        loaded = true
    }

    /** Parses the GPX at [uri] and makes it the course. Throws if it isn't a usable GPX. */
    fun load(context: Context, uri: Uri) {
        val name = displayName(context, uri).removeSuffix(".gpx")
        save(context, name, context.contentResolver.openInputStream(uri)!!.use { parseGpx(it) })
        pick(context, name)
    }

    /** Adds [points] to the library as [name], replacing a course of that name. */
    fun save(context: Context, name: String, points: List<LatLon>) {
        libraryFile(context, name).writeText((listOf(name) + points.map { "${it.lat},${it.lon}" }).joinToString("\n"))
    }

    fun rename(context: Context, from: String, to: String) {
        val old = libraryFile(context, from)
        val new = libraryFile(context, to)
        new.writeText((listOf(to) + old.readLines().drop(1)).joinToString("\n"))
        if (new != old) old.delete()  // names differing only in characters a file name can't hold share a file
        if (get(context)?.name == from) pick(context, to)
    }

    /** Removes [name] from the library, and unloads it if it's the course. */
    fun delete(context: Context, name: String) {
        libraryFile(context, name).delete()
        if (get(context)?.name == name) clear(context)
    }

    fun clear(context: Context) {
        File(context.filesDir, FILE).delete()
        cached = null
        loaded = true
    }

    fun displayName(context: Context, uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?: uri.lastPathSegment
            ?: "Route"
}
