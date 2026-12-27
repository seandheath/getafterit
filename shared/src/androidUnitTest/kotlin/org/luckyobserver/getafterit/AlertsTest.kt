package org.luckyobserver.getafterit

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AlertsTest {
    @AfterTest fun dismiss() = Alerts.dismiss()

    @Test fun failedCoroutineIsShownAndTheScopeGoesOn() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + Alerts.handler)
        scope.launch { error("activity was deleted") }.join()
        assertEquals("IllegalStateException: activity was deleted", Alerts.message.value)
        assertTrue(scope.launch {}.also { it.join() }.isCompleted)
        Alerts.dismiss()
        assertNull(Alerts.message.value)
    }

    @Test fun wrappedExceptionIncludesItsCause() {
        val wrapped = RuntimeException("Unable to start service", SecurityException("missing location"))
        assertEquals(
            "RuntimeException: Unable to start service\nCaused by: SecurityException: missing location",
            Alerts.describe(wrapped),
        )
    }
}
