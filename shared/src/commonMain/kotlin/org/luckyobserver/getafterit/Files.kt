package org.luckyobserver.getafterit

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readLine
import kotlinx.io.readString
import kotlinx.io.writeString

internal fun Path.exists() = SystemFileSystem.exists(this)

internal fun Path.delete() = SystemFileSystem.delete(this, mustExist = false)

internal fun Path.mkdirs() = SystemFileSystem.createDirectories(this)

internal fun Path.list(): Collection<Path> = SystemFileSystem.list(this)

internal fun Path.isDirectory() = SystemFileSystem.metadataOrNull(this)?.isDirectory == true

/** Every file under this folder, in its folders too. */
internal fun Path.walkFiles(): List<Path> = list().flatMap { if (it.isDirectory()) it.walkFiles() else listOf(it) }

/** Deletes this file or folder, with everything in it; nothing when it isn't there. */
internal fun Path.deleteRecursively() {
    if (isDirectory()) list().forEach { it.deleteRecursively() }
    delete()
}

internal fun Path.readText(): String = SystemFileSystem.source(this).buffered().use { it.readString() }

/** The lines, without the empty one after the last line break. */
internal fun Path.readLines(): List<String> =
    readText().replace("\r\n", "\n").removeSuffix("\n").let { if (it.isEmpty()) emptyList() else it.split("\n") }

/** The lines one at a time, for files too big to read whole. */
internal fun <T> Path.useLines(block: (Sequence<String>) -> T): T =
    SystemFileSystem.source(this).buffered().use { source -> block(generateSequence { source.readLine() }) }

internal fun Path.writeText(text: String) = SystemFileSystem.sink(this).buffered().use { it.writeString(text) }

internal fun Path.appendText(text: String) = SystemFileSystem.sink(this, append = true).buffered().use { it.writeString(text) }

/** Writes beside the file and moves it over, so a crash mid-write leaves the old file whole. */
internal fun Path.writeTextAtomically(text: String) {
    val temp = Path("$this.tmp")
    try {
        temp.writeText(text)
        SystemFileSystem.atomicMove(temp, this)
    } finally {
        temp.delete()
    }
}

/** When the file was last written, in ms since the epoch; kotlinx-io doesn't say. */
internal expect fun Path.lastModifiedMs(): Long

/** The file's SHA-256, in hex. */
internal expect fun Path.sha256(): String
