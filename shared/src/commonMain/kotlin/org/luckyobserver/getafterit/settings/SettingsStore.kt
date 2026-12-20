package org.luckyobserver.getafterit.settings

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.io.files.Path
import kotlinx.serialization.json.Json
import org.luckyobserver.getafterit.Alerts
import org.luckyobserver.getafterit.exists
import org.luckyobserver.getafterit.readText
import org.luckyobserver.getafterit.synchronized
import org.luckyobserver.getafterit.writeTextAtomically

// Settings this version doesn't know, or values it has no use for, are left at their defaults.
private val JSON = Json { prettyPrint = true; encodeDefaults = true; ignoreUnknownKeys = true; coerceInputValues = true }

/** The settings, kept as JSON in [file]; one per process. [onSave] runs after each [save], to back them up. */
class SettingsStore(private val file: Path, private val onSave: () -> Unit) {
    private val _flow = MutableStateFlow(read())
    val flow: StateFlow<Settings> = _flow.asStateFlow()

    fun get(): Settings = _flow.value

    /** The settings in [file]; when it can't be read at all, the defaults, with the file kept aside and the user told. */
    private fun read(): Settings {
        if (!file.exists()) return Settings()
        val text = file.readText()
        return try {
            JSON.decodeFromString<Settings>(text)
        } catch (e: IllegalArgumentException) {
            val aside = Path("$file.unreadable")
            aside.writeTextAtomically(text)
            Alerts.report("Your settings couldn't be read, so the defaults are in use; the old ones are kept in ${aside.name}. (${e.message})")
            Settings()
        }
    }

    fun save(s: Settings) {
        write(s)
        onSave()
    }

    /** The settings as their file holds them. */
    fun json(): String = JSON.encodeToString(get())

    /** Replaces the settings with [json], as [json] gives them; not backed up, as they came from the backup. */
    fun restore(json: String) = write(JSON.decodeFromString<Settings>(json))

    private fun write(s: Settings) = synchronized(this) {
        file.writeTextAtomically(JSON.encodeToString(s))
        _flow.value = s
    }
}
