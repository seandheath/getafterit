package org.luckyobserver.getafterit.pebble

/**
 * The phone/watch protocol, major << 8 | minor, sent both ways. The apps work together when the majors
 * match; a minor only adds keys, which the other side ignores.
 */
object Protocol {
    const val MAJOR = 2
    const val MINOR = 0
    const val VERSION = MAJOR shl 8 or MINOR

    /** Which app to update for a watch speaking [watch] (null: from before the protocol), or null when they work together. */
    fun update(watch: Int?): String? = when {
        watch == null || watch shr 8 < MAJOR -> "Update the watch app"
        watch shr 8 > MAJOR -> "Update Get After It on the phone"
        else -> null
    }
}
