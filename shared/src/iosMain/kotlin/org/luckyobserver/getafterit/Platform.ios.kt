package org.luckyobserver.getafterit

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.io.buffered
import kotlinx.io.files.SystemFileSystem
import platform.CoreCrypto.CC_SHA256_CTX
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.CoreCrypto.CC_SHA256_Final
import platform.CoreCrypto.CC_SHA256_Init
import platform.CoreCrypto.CC_SHA256_Update
import kotlinx.io.files.Path
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSRecursiveLock
import platform.Foundation.timeIntervalSince1970

// Kotlin/Native has no monitor per object, so every synchronized block shares this one lock.
@PublishedApi internal val lock = NSRecursiveLock()

actual inline fun <T> synchronized(lock: Any, block: () -> T): T {
    org.luckyobserver.getafterit.lock.lock()
    try {
        return block()
    } finally {
        org.luckyobserver.getafterit.lock.unlock()
    }
}

@OptIn(ExperimentalForeignApi::class)  // the error out-parameter, left null
internal actual fun Path.lastModifiedMs(): Long {
    val attributes = NSFileManager.defaultManager.attributesOfItemAtPath(toString(), null) ?: error("$this isn't there")
    return ((attributes[NSFileModificationDate] as NSDate).timeIntervalSince1970 * 1000).toLong()
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun Path.sha256(): String = memScoped {
    val context = alloc<CC_SHA256_CTX>()
    CC_SHA256_Init(context.ptr)
    val chunk = ByteArray(1 shl 20)
    SystemFileSystem.source(this@sha256).buffered().use { source ->
        while (true) {
            val n = source.readAtMostTo(chunk)
            if (n == -1) break
            chunk.usePinned { CC_SHA256_Update(context.ptr, it.addressOf(0), n.convert()) }
        }
    }
    val digest = ByteArray(CC_SHA256_DIGEST_LENGTH)
    digest.usePinned { CC_SHA256_Final(it.addressOf(0).reinterpret(), context.ptr) }
    digest.toHexString()
}
