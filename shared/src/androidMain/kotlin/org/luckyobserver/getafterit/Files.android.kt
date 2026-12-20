package org.luckyobserver.getafterit

import kotlinx.io.files.Path
import java.io.File
import java.security.DigestInputStream
import java.security.MessageDigest

internal actual fun Path.lastModifiedMs(): Long = File(toString()).lastModified()

internal actual fun Path.sha256(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    DigestInputStream(File(toString()).inputStream(), digest).use { it.copyTo(java.io.OutputStream.nullOutputStream()) }
    return digest.digest().toHexString()
}
