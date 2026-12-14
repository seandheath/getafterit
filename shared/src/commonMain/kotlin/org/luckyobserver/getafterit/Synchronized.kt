package org.luckyobserver.getafterit

/** Runs [block] holding [lock]'s monitor, as Kotlin/JVM's synchronized; common code has no lock of its own. */
expect inline fun <T> synchronized(lock: Any, block: () -> T): T
