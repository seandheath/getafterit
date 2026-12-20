package org.luckyobserver.getafterit.settings

import kotlinx.datetime.LocalDate
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.writeString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.luckyobserver.getafterit.Alerts
import org.luckyobserver.getafterit.readText
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SettingsStoreTest {
    private val file = Path(SystemTemporaryDirectory, "settings-${Random.nextLong()}.json")

    @AfterTest fun deleteFile() {
        SystemFileSystem.delete(file, mustExist = false)
        SystemFileSystem.delete(Path("$file.unreadable"), mustExist = false)
    }

    @Test fun withoutAFileTheSettingsAreTheDefaults() {
        assertEquals(Settings(), SettingsStore(file) {}.get())
    }

    @Test fun savedSettingsAreReadBackByTheNextStore() {
        val s = Settings(
            miles = false, zoneMethod = ZoneMethod.AGE, birthDate = LocalDate(1990, 6, 15), routeLaps = null,
            activities = listOf(Activity("Run", "Trail run", 7, Kind.SKI, autoPauseMps = 0.5, topSpeedMps = 9.0)), activity = "Run",
        )
        var saves = 0
        val store = SettingsStore(file) { saves++ }
        store.save(s)
        assertEquals(1, saves)
        assertEquals(s, store.flow.value)
        assertEquals(s, SettingsStore(file) {}.get())
    }

    @Test fun restoreTakesTheBackupsJsonWithoutBackingItUp() {
        val s = Settings(maxHr = 175, peripherals = mapOf("watch" to buildJsonObject { put("on", true) }))
        val json = SettingsStore(file) {}.apply { save(s) }.json()
        SystemFileSystem.delete(file)
        val store = SettingsStore(file) { error("a restore isn't backed up") }
        store.restore(json)
        assertEquals(s, store.get())
        assertEquals(s, SettingsStore(file) {}.get())
    }

    @Test fun anUnreadableFileGivesTheDefaultsKeepsTheFileAndAlerts() {
        SystemFileSystem.sink(file).buffered().use { it.writeString("""{"miles": "yes"}""") }
        assertEquals(Settings(), SettingsStore(file) {}.get())
        assertEquals("""{"miles": "yes"}""", Path("$file.unreadable").readText())
        assertTrue(Alerts.message.value!!.startsWith("Your settings couldn't be read"))
        Alerts.dismiss()
    }

    @Test fun settingsItDoesntUnderstandAreIgnored() {
        SystemFileSystem.sink(file).buffered().use { it.writeString("""{"miles": false, "futureField": 123, "zoneMethod": "FUTURE"}""") }
        val s = SettingsStore(file) {}.get()
        assertEquals(false, s.miles)
        assertEquals(Settings().zoneMethod, s.zoneMethod)
    }
}
