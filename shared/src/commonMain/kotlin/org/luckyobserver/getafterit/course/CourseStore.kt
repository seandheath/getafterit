package org.luckyobserver.getafterit.course

import kotlinx.io.files.Path
import org.luckyobserver.getafterit.delete
import org.luckyobserver.getafterit.exists
import org.luckyobserver.getafterit.lastModifiedMs
import org.luckyobserver.getafterit.list
import org.luckyobserver.getafterit.mkdirs
import org.luckyobserver.getafterit.readLines
import org.luckyobserver.getafterit.readText
import org.luckyobserver.getafterit.synchronized
import org.luckyobserver.getafterit.writeTextAtomically
import kotlin.concurrent.Volatile

private const val FILE = "course.txt"
private const val LIBRARY = "courses"

/**
 * The loaded GPX course, kept in [dir] as "name" then "lat,lon" lines,
 * plus a library of every course opened, in the same format, to pick from again.
 * [onSaved] and [onDeleted] get each course added to or removed from the library, to back it up.
 */
class CourseStore(
    dir: Path,
    private val onSaved: (name: String, course: Course) -> Unit,
    private val onDeleted: (name: String) -> Unit,
) {
    class Saved(val name: String, val course: Course)

    private val file = Path(dir, FILE)
    private val libraryDir = Path(dir, LIBRARY)

    @Volatile private var cached: Saved? = null
    @Volatile private var loaded = false

    fun get(): Saved? = synchronized(this) {
        if (loaded) return@synchronized cached
        cached = if (file.exists()) read(file) else null
        loaded = true
        cached
    }

    private fun cleanName(name: String) = name.replace(Regex("[\r\n]+"), " ").trim().ifEmpty { "Route" }

    private fun read(file: Path): Saved {
        val lines = file.readLines()
        val rows = lines.drop(1).map { it.split(',') }
        return Saved(lines.first(), Course(rows.map { LatLon(it[0].toDouble(), it[1].toDouble()) }, rows.map { it.getOrNull(2)?.toDouble() }.takeIf { null !in it }?.map { it!! }))
    }

    // Courses are found again by name, so one opened twice replaces its old copy.
    private fun libraryFile(name: String): Path {
        libraryDir.mkdirs()
        return Path(libraryDir, name.replace(Regex("[^A-Za-z0-9 ._-]"), "_") + ".txt")
    }

    /** Every course opened, newest first. */
    fun library(): List<Saved> = synchronized(this) {
        // A course loaded before the library existed joins it.
        get()?.let { current ->
            val copy = libraryFile(current.name)
            if (!copy.exists()) copy.writeTextAtomically(file.readText())
        }
        if (!libraryDir.exists()) return@synchronized emptyList()  // no route loaded yet
        libraryDir.list()
            .filter { it.name.endsWith(".txt") }
            .sortedByDescending { it.lastModifiedMs() }
            .map { read(it) }
    }

    /** Makes the library course [name] the course. */
    fun pick(name: String) = synchronized(this) {
        val copy = libraryFile(cleanName(name))
        file.writeTextAtomically(copy.readText())
        cached = read(copy)
        loaded = true
    }

    /** Parses the GPX [xml] as the course [name] and makes it the course. Throws if it isn't a usable GPX. */
    fun load(name: String, xml: String) {
        val clean = cleanName(name)
        save(clean, parseGpx(xml))
        pick(clean)
    }

    /** Adds [course] to the library as [name], replacing a course of that name. */
    fun save(name: String, course: Course) {
        val clean = writeCourse(name, course)
        onSaved(clean, course)
    }

    /** Adds [course] to the library as [name] from a backup, without backing it up again. */
    fun restore(name: String, course: Course) {
        writeCourse(name, course)
    }

    private fun writeCourse(name: String, course: Course): String = synchronized(this) {
        val clean = cleanName(name)
        val rows = course.points.mapIndexed { i, p -> "${p.lat},${p.lon}" + (course.eleM?.let { ",${it[i]}" } ?: "") }
        libraryFile(clean).writeTextAtomically((listOf(clean) + rows).joinToString("\n"))
        clean
    }

    fun rename(from: String, to: String) {
        val clean = cleanName(to)
        if (clean == from) return
        val course = synchronized(this) {
            val old = libraryFile(from)
            val new = libraryFile(clean)
            new.writeTextAtomically((listOf(clean) + old.readLines().drop(1)).joinToString("\n"))
            if (new != old) old.delete()  // names differing only in characters a file name can't hold share a file
            if (get()?.name == from) pick(clean)
            read(new).course
        }
        onDeleted(from)
        onSaved(clean, course)
    }

    /** Removes [name] from the library, and unloads it if it's the course. */
    fun delete(name: String) {
        synchronized(this) {
            libraryFile(name).delete()
            if (get()?.name == name) clear()
        }
        onDeleted(name)
    }

    fun clear() = synchronized(this) {
        file.delete()
        cached = null
        loaded = true
    }
}
