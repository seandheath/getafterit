package org.luckyobserver.getafterit

import org.luckyobserver.getafterit.ui.PickedFile
import kotlinx.io.asSource
import android.widget.Toast
import android.webkit.MimeTypeMap
import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path
import java.io.IOException
import org.luckyobserver.getafterit.cdm.CdmManager
import org.luckyobserver.getafterit.Alerts
import org.luckyobserver.getafterit.hr.StrapStore
import org.json.JSONObject
import org.luckyobserver.getafterit.map.OfflineMap
import org.luckyobserver.getafterit.map.httpGet
import org.luckyobserver.getafterit.map.importTrailMap
import org.luckyobserver.getafterit.metrics.trackText
import org.luckyobserver.getafterit.ui.App
import org.luckyobserver.getafterit.ui.AppState
import org.luckyobserver.getafterit.ui.Pick
import org.luckyobserver.getafterit.ui.Platform
import org.luckyobserver.getafterit.ui.SetupItem
import org.luckyobserver.getafterit.ui.TrackFile
import java.io.File

/** Single activity showing the shared [App]; it supplies what only Android can do. */
class MainActivity : ComponentActivity(), Platform {

    private val state by lazy {
        val app = application as App
        AppState(this, lifecycleScope + Alerts.handler, app.settings, app.runs, app.courses, app.pistes, app.tiles, app.backup, app.tracker, app.peripherals, app.jobs)
    }
    /** Runtime permission requests: location and notifications (API 33+). */
    private val runtimePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        for ((perm, granted) in grants) {
            Log.d(TAG, "$perm granted=$granted")
        }
        state.permissionsChanged()
    }

    // Android only grants background location in a request of its own, made
    // after foreground location; on 11+ it opens the "Allow all the time" page.
    private val backgroundLocationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        Log.d(TAG, "ACCESS_BACKGROUND_LOCATION granted=$granted")
        state.permissionsChanged()
    }

    private val importRunsLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> if (uris.isNotEmpty()) state.jobs.importRuns { trackFiles(uris) } }

    private val attachLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) state.attach(uris.map { uri ->
            val name = displayName(uri)
            PickedFile(name) { contentResolver.openInputStream(uri)?.asSource() ?: throw IOException("Couldn't open $name") }
        })
    }

    private val photoLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { state.photoTaken(it) }

    private val importFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { tree -> if (tree != null) state.jobs.importRuns { trackFiles(trackFilesIn(tree)) } }

    /** The GPX, KML and KMZ files directly inside the picked folder. */
    private fun trackFilesIn(tree: Uri): List<Uri> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val cursor = contentResolver.query(children, columns, null, null, null) ?: throw IOException("Couldn't list $tree")
        return cursor.use { c ->
            buildList {
                while (c.moveToNext()) {
                    if (c.getString(1).substringAfterLast('.').lowercase() in setOf("gpx", "kml", "kmz")) {
                        add(DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)))
                    }
                }
            }
        }
    }

    private fun trackFiles(uris: List<Uri>) = uris.map { uri ->
        val name = displayName(uri)
        TrackFile(name) {
            val input = contentResolver.openInputStream(uri) ?: throw IOException("Couldn't open $name")
            input.use { trackText(name, it) }
        }
    }

    private val openCourseLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) loadCourse(uri, follow = true) }

    private val openMapLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) state.jobs.importOffline("map") { OfflineMap.importMap(applicationContext, uri) } }

    private val openThemeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) state.jobs.importOffline("style") { OfflineMap.importTheme(applicationContext, uri) } }

    private val openPistesLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) state.jobs.importOffline("trail map") { importTrailMap(applicationContext, uri) } }

    private val backupFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { tree -> if (tree != null) state.pickedBackupFolder(tree.toString(), restore = false) }

    private val restoreFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { tree -> if (tree != null) state.pickedBackupFolder(tree.toString(), restore = true) }

    private val strapPairingLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        // Android 13+ delivers the strap through the association callback instead.
        CdmManager.strapFromResult(result.data)?.let { (address, name) -> strapChosen(address, name) }
    }

    // The strap's heart rate is read over Bluetooth, so pairing one asks for it first.
    private val strapBluetoothLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) pairStrap() }

    private fun strapChosen(address: String, name: String?) {
        StrapStore.save(this, address, name)
        runOnUiThread { state.refreshStrap() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // targetSdk=35 forces edge-to-edge on Android 15+ (no opt-out via
        // setDecorFitsSystemWindows — that's a no-op when enforced). Insets
        // are consumed at the screen level.
        enableEdgeToEdge()
        if (savedInstanceState == null) handleCourseIntent(intent)
        setContent { App(state) }
    }

    override fun onResume() {
        super.onResume()
        state.permissionsChanged()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleCourseIntent(intent)
    }

    /** A GPX opened or shared from another app. */
    private fun handleCourseIntent(intent: Intent?) {
        val uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        } ?: return
        loadCourse(uri, follow = false)
    }

    private fun loadCourse(uri: Uri, follow: Boolean) =
        state.loadCourse(displayName(uri).removeSuffix(".gpx"), follow) {
            val input = contentResolver.openInputStream(uri) ?: throw IOException("Couldn't open route")
            input.use { it.readBytes().decodeToString() }
        }

    private fun displayName(uri: Uri): String =
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?: uri.lastPathSegment
            ?: "Route"

    private fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    /**
     * What still needs doing, each asked for only when the user taps it
     * (Android's guidance: request in context, say why). Empty when ready.
     */
    override fun missingSetup(): List<SetupItem> {
        val location = isGranted(Manifest.permission.ACCESS_FINE_LOCATION)
        return buildList {
            if (!location) add(SetupItem(
                "Allow location", "Records your activities and shows where you are on the map.", "Allow",
            ) {
                runtimePermissionLauncher.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                )
            })
            if (!isGranted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) add(SetupItem(
                "Allow location all the time",
                "Keeps recording while your phone is locked. Choose \"Allow all the time\".",
                "Open setting", enabled = location,
            ) { backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) })
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !isGranted(Manifest.permission.POST_NOTIFICATIONS)) add(SetupItem(
                "Allow notifications", "Shows the activity you're recording in the notification shade, a tap away.", "Allow",
            ) { runtimePermissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) })
            // GrapheneOS lets the user switch network access off per app.
            if (!isGranted(Manifest.permission.INTERNET)) add(SetupItem(
                "Allow network", "Map tiles are downloaded from the internet. Turn on Network in the app's permissions.",
                "Open app settings",
            ) {
                startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            })
        }
    }

    override fun pick(what: Pick) = when (what) {
        Pick.ROUTE -> openCourseLauncher.launch(arrayOf("*/*"))
        Pick.RUN_FILES -> importRunsLauncher.launch(arrayOf("*/*"))
        Pick.ATTACHMENTS -> attachLauncher.launch(arrayOf("*/*"))
        Pick.RUN_FOLDER -> importFolderLauncher.launch(null)
        Pick.OFFLINE_MAP -> openMapLauncher.launch(arrayOf("*/*"))
        Pick.OFFLINE_THEME -> openThemeLauncher.launch(arrayOf("*/*"))
        Pick.TRAIL_MAP -> openPistesLauncher.launch(arrayOf("*/*"))
        Pick.BACKUP_FOLDER -> backupFolderLauncher.launch(null)
        Pick.RESTORE_FOLDER -> restoreFolderLauncher.launch(null)
    }

    override fun share(title: String, files: List<Path>) =
        offer(title, files.map { File(it.toString()) }, "application/gpx+xml")

    override fun shareImages(title: String, images: List<Pair<String, ImageBitmap>>) {
        lifecycleScope.launch(Alerts.handler) {
            val files = withContext(Dispatchers.IO) {
                images.map { (name, image) ->
                    // Named for the activity, as the receiving app may show it; characters some apps refuse are dropped.
                    val safe = "$title $name".replace(Regex("[^\\p{L}\\p{N} _-]"), "").ifBlank { "activity" }
                    val out = File(cacheDir, "share/$safe.png")
                    out.parentFile!!.mkdirs()
                    out.outputStream().use { image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
                    out
                }
            }
            offer(title, files, "image/png")
        }
    }

    override fun openFile(file: Path) {
        val f = File(file.toString())
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(FileProvider.getUriForFile(this, "$packageName.files", f), type)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(view)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No app here opens ${f.name}", Toast.LENGTH_LONG).show()
        }
    }

    override fun takePhoto(file: Path) {
        try {
            photoLauncher.launch(FileProvider.getUriForFile(this, "$packageName.files", File(file.toString())))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No camera app on this phone", Toast.LENGTH_LONG).show()
            state.photoTaken(false)
        }
    }

    private fun offer(title: String, files: List<File>, type: String) {
        val uris = files.map { FileProvider.getUriForFile(this, "$packageName.files", it) }
        val send = (if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.single())
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris)))
            .setType(type)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, title))
    }

    @Composable
    override fun KeepScreenOn() {
        val view = LocalView.current
        DisposableEffect(view) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
    }

    override fun offlineMap() = OfflineMap.storedMap(this)

    override fun offlineTheme() = OfflineMap.storedTheme(this)

    override fun clearOfflineTheme() = OfflineMap.clearTheme(this)

    override fun strapName() = StrapStore.name(this)

    override fun pairStrap() {
        if (Build.VERSION.SDK_INT >= 31 && !isGranted(Manifest.permission.BLUETOOTH_CONNECT)) {
            strapBluetoothLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            return
        }
        CdmManager.requestStrapPairing(this, strapPairingLauncher, ::strapChosen)
    }

    override fun forgetStrap() = StrapStore.clear(this)

    override val releaseTag = BuildConfig.VERSION_NAME.takeUnless { BuildConfig.DEBUG }

    override fun latestReleaseTag(): String =
        JSONObject(httpGet("https://api.github.com/repos/seandheath/getafterit/releases/latest").decodeToString())
            .getString("tag_name")

    companion object {
        private const val TAG = "MainActivity"
    }
}
