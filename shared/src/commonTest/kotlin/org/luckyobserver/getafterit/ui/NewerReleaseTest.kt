package org.luckyobserver.getafterit.ui

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NewerReleaseTest {
    @Test fun versionsCompareByNumberNotText() {
        assertTrue(newerRelease("release-0.3.10", "release-0.3.9"))
        assertTrue(newerRelease("release-1.0.0", "release-0.9.9"))
        assertFalse(newerRelease("release-0.3.8", "release-0.3.8"))
        assertFalse(newerRelease("release-0.3.7", "release-0.3.8"))
    }
}
