package org.luckyobserver.getafterit

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Errors nothing handled, shown to the user as an alert. The app's coroutine scopes carry [handler], so a failed
 * coroutine is shown and the app goes on; the platform [report]s an error that closed the app, on the next launch.
 */
object Alerts {
    private val _message = MutableStateFlow<String?>(null)
    /** The error to show, until dismissed. */
    val message: StateFlow<String?> = _message.asStateFlow()

    val handler = CoroutineExceptionHandler { _, e ->
        e.printStackTrace()
        report(describe(e))
    }

    fun describe(e: Throwable): String {
        val seen = mutableSetOf(e)
        return generateSequence(e) { it.cause?.takeIf(seen::add) }
            .joinToString("\nCaused by: ") { "${it::class.simpleName}: ${it.message}" }
    }

    fun report(message: String) {
        _message.value = message
    }

    fun dismiss() {
        _message.value = null
    }
}
