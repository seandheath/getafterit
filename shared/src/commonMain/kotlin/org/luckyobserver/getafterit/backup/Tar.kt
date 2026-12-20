package org.luckyobserver.getafterit.backup

import kotlinx.io.Sink
import kotlinx.io.Source
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import org.luckyobserver.getafterit.mkdirs

// A plain ustar archive: many small files go to a remote folder as one upload. Only regular files, named by their
// path under the folder bundled; times and owners are left zero so the same files always make the same bytes.

private const val BLOCK = 512

private fun padding(size: Long) = ((BLOCK - size % BLOCK) % BLOCK).toInt()

/** The bytes [writeTar] writes for files of [sizes]. */
internal fun tarSize(sizes: List<Long>) = sizes.sumOf { BLOCK + it + padding(it) } + 2 * BLOCK

/** Writes [files], each under [root], to [out] as a tar, in [files]' order. */
internal fun writeTar(root: Path, files: List<Path>, out: Sink) {
    for (file in files) {
        val size = SystemFileSystem.metadataOrNull(file)!!.size
        out.write(header(file.toString().removePrefix("$root/"), size))
        SystemFileSystem.source(file).use { out.transferFrom(it) }
        out.write(ByteArray(padding(size)))
    }
    out.write(ByteArray(2 * BLOCK))
}

/** Unpacks the tar [source] into [dest]. */
internal fun readTar(source: Source, dest: Path) {
    while (true) {
        val header = source.readByteArray(BLOCK)
        if (header.all { it == 0.toByte() }) return
        val name = header.decodeToString(0, 100).substringBefore('\u0000')
        require(header[156] == '0'.code.toByte()) { "$name isn't a plain file" }
        require(name.isNotEmpty() && !name.startsWith('/') && ".." !in name.split('/')) { "$name is outside the folder" }
        val size = header.decodeToString(124, 136).trim(' ', '\u0000').toLong(8)
        val file = Path(dest, name)
        file.parent!!.mkdirs()
        SystemFileSystem.sink(file).buffered().use { source.readTo(it, size) }
        source.skip(padding(size).toLong())
    }
}

private fun header(name: String, size: Long): ByteArray {
    val header = ByteArray(BLOCK)
    fun put(at: Int, text: String) = text.encodeToByteArray().copyInto(header, at)
    require(name.encodeToByteArray().size <= 100) { "$name is too long a path for the tar" }
    put(0, name)
    put(100, "0000644\u0000")
    put(108, "0000000\u0000")
    put(116, "0000000\u0000")
    put(124, size.toString(8).padStart(11, '0') + "\u0000")
    put(136, "00000000000\u0000")
    put(148, "        ")  // counted as spaces while the checksum is summed
    header[156] = '0'.code.toByte()
    put(257, "ustar\u0000")
    put(263, "00")
    put(148, header.sumOf { it.toInt() and 0xff }.toString(8).padStart(6, '0') + "\u0000 ")
    return header
}
