package org.luckyobserver.getafterit.settings

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.io.files.Path
import kotlinx.serialization.json.Json
import org.luckyobserver.getafterit.exists
import org.luckyobserver.getafterit.readText
import org.luckyobserver.getafterit.synchronized
import org.luckyobserver.getafterit.writeTextAtomically

private val JSON = Json { prettyPrint = true; encodeDefaults = true }

/** The settings, kept as JSON in [file]; one per process. [onSave] runs after each [save], to back them up. */
class SettingsStore(private val file: Path, private val onSave: () -> Unit) {
    private val _flow = MutableStateFlow(
        if (file.exists()) JSON.decodeFromString<Settings>(file.readText())
        else Settings()
    )
    val flow: StateFlow<Settings> = _flow.asStateFlow()

    fun get(): Settings = _flow.value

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
