package org.luckyobserver.getafterit

import org.luckyobserver.getafterit.ui.Jobs
import org.luckyobserver.getafterit.ui.JobPlatform
import kotlinx.coroutines.MainScope
import android.content.Intent
import android.app.Application
import android.content.Context
import kotlinx.io.files.Path
import org.luckyobserver.getafterit.backup.Backup
import org.luckyobserver.getafterit.backup.SafBackup
import org.luckyobserver.getafterit.backup.TRAIL_MAP
import org.luckyobserver.getafterit.map.OfflineMap
import org.luckyobserver.getafterit.course.CourseStore
import org.luckyobserver.getafterit.map.AndroidTiles
import org.luckyobserver.getafterit.map.PisteMap
import org.luckyobserver.getafterit.map.TileStore
import org.luckyobserver.getafterit.metrics.RunLibrary
import org.luckyobserver.getafterit.pebble.Pebble
import org.luckyobserver.getafterit.peripheral.Peripheral
import org.luckyobserver.getafterit.peripheral.PeripheralHostOwner
import org.luckyobserver.getafterit.recording.Device
import org.luckyobserver.getafterit.recording.Tracker
import org.luckyobserver.getafterit.settings.SettingsStore
import java.io.File
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock

class App : Application(), PeripheralHostOwner, JobPlatform {
    lateinit var settings: SettingsStore
        private set
    lateinit var runs: RunLibrary
        private set
    lateinit var courses: CourseStore
        private set
    lateinit var pistes: PisteMap
        private set
    lateinit var tiles: TileStore
        private set
    lateinit var backup: Backup
        private set
    lateinit var device: Device
        private set

    /** Created with the process, so a run Android interrupted resumes as soon as the process is back. */
    lateinit var tracker: Tracker
        private set
    override val host get() = tracker
    lateinit var peripherals: List<Peripheral>
        private set
    lateinit var jobs: Jobs
        private set

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(Path(File(filesDir, "settings.json").path)) { backup.saveSettings() }
        runs = RunLibrary(
            Path(File(filesDir, "runs").path), { settings.get().zoneStarts(Clock.System.todayIn(TimeZone.currentSystemDefault())) },
            { settings.get().stoppedMpsOf(it) },
            { backup.saveActivity(it) }, { backup.deleteActivity(it) },
        )
        courses = CourseStore(Path(filesDir.path), { name, points -> backup.saveRoute(name, points) }, { backup.deleteRoute(it) })
        pistes = PisteMap(Path(File(filesDir, TRAIL_MAP).path), { backup.saveTrailMap(it) }, { backup.deleteTrailMap(it) })
        backup = Backup(
            SafBackup(this), Path(File(filesDir, "backup.json").path), Path(filesDir.path),
            settings, runs, courses, pistes, OfflineMap::restored,
        )
        tiles = TileStore(Path(cacheDir.path), AndroidTiles(this), pistes)
        device = appDevice(this)
        tracker = Tracker(device, settings, runs, courses, tiles, Path(filesDir.path))
        peripherals = listOf(Pebble(this, tracker))
        jobs = Jobs(MainScope(), this, pistes, runs, backup, Path(File(filesDir, "job").path)) {
            peripherals.forEach { it.settingsSaved(settings.get()) }
            tracker.updateSensors()
        }
    }

    override fun openSkiMapBuiltMs() = org.luckyobserver.getafterit.map.openSkiMapBuiltMs()

    override fun openSkiMapSavedMs(file: String) = org.luckyobserver.getafterit.map.openSkiMapSavedMs(this, file)

    override fun openSkiMapKeptBytes() = org.luckyobserver.getafterit.map.openSkiMapKeptBytes(this)

    override fun downloadOpenSkiMap(file: String, onBytes: (Long) -> Unit, active: () -> Boolean) =
        org.luckyobserver.getafterit.map.downloadOpenSkiMap(this, file, onBytes, active)

    override fun importOpenSkiMap(file: String, name: String) = org.luckyobserver.getafterit.map.importOpenSkiMap(this, file, name)

    override fun skiAreas() = org.luckyobserver.getafterit.map.openSkiMapAreas(this)

    override fun keepRunning(busy: Boolean) {
        val service = Intent(this, JobService::class.java)
        if (busy) startForegroundService(service) else stopService(service)
    }
}

/** The process's imported ski trail maps. */
val Context.pisteMap: PisteMap get() = (applicationContext as App).pistes

/** The process's backup to a folder the user picked. */
val Context.backup: Backup get() = (applicationContext as App).backup
