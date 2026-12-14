package org.luckyobserver.getafterit

import kotlinx.cinterop.ExperimentalForeignApi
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
