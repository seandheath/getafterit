package org.luckyobserver.getafterit.pebble

import kotlin.test.assertEquals
import kotlin.test.Test

class ProtocolTest {
    @Test fun watchFromBeforeTheProtocolNeedsUpdating() = assertEquals("Update the watch app", Protocol.update(null))

    @Test fun olderMajorNeedsTheWatchUpdated() = assertEquals("Update the watch app", Protocol.update(0 shl 8 or 9))

    @Test fun newerMajorNeedsThePhoneUpdated() =
        assertEquals("Update Get After It on the phone", Protocol.update(Protocol.MAJOR + 1 shl 8))

    @Test fun sameMajorWorksWhateverTheMinor() {
        assertEquals(null, Protocol.update(Protocol.VERSION))
        assertEquals(null, Protocol.update(Protocol.MAJOR shl 8 or Protocol.MINOR + 3))
    }
}
