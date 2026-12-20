package org.luckyobserver.getafterit.ui

import org.luckyobserver.getafterit.map.World
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
import kotlinx.io.files.Path
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalUriHandler
import kotlinx.coroutines.delay
import org.luckyobserver.getafterit.settings.TILES_OFFLINE
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import kotlin.math.log2
import kotlin.math.round
import kotlin.math.roundToInt
import org.luckyobserver.getafterit.course.CourseStore
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.map.Line
import org.luckyobserver.getafterit.map.PisteMap
import org.luckyobserver.getafterit.map.TileStore
import org.luckyobserver.getafterit.map.TileXY
import org.luckyobserver.getafterit.map.composeView
import org.luckyobserver.getafterit.map.viewTiles
import org.luckyobserver.getafterit.map.worldPixel
import org.luckyobserver.getafterit.settings.Kind
import org.luckyobserver.getafterit.settings.Settings

private const val COURSE_RGB = 0xFF00FF
private const val TRAIL_RGB = 0x0000FF
private const val MARKER_RGB = 0xE00000

/** A [PhoneMap] of [course] and [trail], in the given place. */
typealias MapSlot = @Composable (course: CourseStore.Saved?, trail: List<LatLon>, modifier: Modifier) -> Unit

/** Pixels as an image to draw: ARGB, [width] by [height]. */
expect fun imageOf(argb: IntArray, width: Int, height: Int): ImageBitmap

/** Pixels ([argb], [width] by [height]) as a PNG file's bytes. */
expect fun pngOf(argb: IntArray, width: Int, height: Int): ByteArray

/** The photo in [file], upright, at least [minPx] on its shorter side where it's that big; null when it isn't an image. */
expect fun decodeImage(file: Path, minPx: Int): ImageBitmap?

/**
 * North-up map of where the phone is ([fix], null before the first), with the course and [trail], drawn from
 * the same tile cache as the watch map.
 */
@Composable
fun PhoneMap(
    course: CourseStore.Saved?, trail: List<LatLon>, fix: LatLon?, settings: Settings, store: TileStore, pistes: PisteMap,
    modifier: Modifier = Modifier,
) {
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var allOffline by remember { mutableStateOf(false) }
    var labels by remember { mutableStateOf<List<MapLabel>>(emptyList()) }
    val decoded = remember { HashMap<TileXY, IntArray>() }
    var decodedKey by remember { mutableStateOf("") }
    var size by remember { mutableStateOf(IntSize.Zero) }
    // Drawn at the box's own pixels, at the zoom whose ground per dp is about zoom 16's on a 1x screen.
    val density = LocalDensity.current.density
    val zoom = 16 + round(log2(density)).toInt()
    // One render at a time: a superseded render keeps running and shares [decoded].
    @OptIn(ExperimentalCoroutinesApi::class)
    val renderer = remember { Dispatchers.IO.limitedParallelism(1) }

    // Before the first fix, show the start of the course if there is one.
    val center = fix ?: course?.course?.points?.first()
    val tileKey = store.key(settings)
    LaunchedEffect(center, course, trail, size, tileKey, settings.current.kind) {
        val c = center ?: return@LaunchedEffect
        if (size.width == 0 || size.height == 0) return@LaunchedEffect  // squeezed out, as in landscape
        val (drawn, offline) = withContext(renderer) {
            if (tileKey != decodedKey) {
                decoded.clear()
                decodedKey = tileKey
            }
            render(store, settings, decoded, c, fix != null, course, trail, size, zoom, density)
        }
        labels = if (settings.current.kind != Kind.SKI) emptyList() else withContext(renderer) {
            pisteLabels(pistes, worldPixel(c.lat, c.lon, zoom), zoom, size.width, size.height)
        }
        image = drawn
        allOffline = offline
    }

    Box(contentAlignment = Alignment.Center, modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh).onSizeChanged { size = it }) {
        val img = image
        if (img == null) {
            Text("Waiting for GPS…", style = MaterialTheme.typography.bodyLarge)
        } else {
            Image(img, contentDescription = "Map", modifier = Modifier.fillMaxSize())
            MapLabels(labels, Modifier.fillMaxSize())
        }
        MapCredit(mapSources(settings, settings.current.kind == Kind.SKI, pistes), allOffline, Modifier.align(Alignment.BottomEnd))
    }
}

/** A run's or lift's [text] to print on a map, centred on [x], [y] in its pixels, in its line's color [rgb]. */
class MapLabel(val text: String, val x: Float, val y: Float, val rgb: Int)

/**
 * The names of the runs and lifts in a [w] by [h] pixel view around [center] at [zoom], one per name, each at the
 * middle of its line's points in view; none when zoomed out past [LABEL_ZOOM], where they'd crowd the map.
 */
fun pisteLabels(pistes: PisteMap, center: World, zoom: Int, w: Int, h: Int): List<MapLabel> {
    if (zoom < LABEL_ZOOM || pistes.all().isEmpty()) return emptyList()
    val placed = HashSet<String>()
    return buildList {
        for (t in viewTiles(center, 0.0, w, h)) for (line in pistes.lines(zoom, t.x, t.y, 0.0)) {
            val name = line.name ?: continue
            if (name in placed) continue
            val inView = line.points.map { worldPixel(it.lat, it.lon, zoom) }
                .map { Offset((it.x - center.x + w / 2.0).toFloat(), (it.y - center.y + h / 2.0).toFloat()) }
                .filter { it.x in 0f..w.toFloat() && it.y in 0f..h.toFloat() }
            if (inView.isEmpty()) continue
            placed += name
            val at = inView[inView.size / 2]
            add(MapLabel(name, at.x, at.y, line.rgb))
        }
    }
}

private const val LABEL_ZOOM = 14

/** Prints [labels] over a map drawn at the box's own pixels, leaving out any that would overlap one already printed. */
@Composable
fun MapLabels(labels: List<MapLabel>, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier) {
        val taken = mutableListOf<Rect>()
        val view = Rect(Offset.Zero, size)
        for (l in labels) {
            val text = measurer.measure(l.text, TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))
            val box = Rect(Offset(l.x - text.size.width / 2f, l.y - text.size.height / 2f), text.size.toSize())
            if (!view.contains(box.topLeft) || !view.contains(box.bottomRight) || taken.any { it.overlaps(box) }) continue
            taken += box
            // A white halo keeps the name readable over the map and its own line.
            drawText(text, Color.White, box.topLeft, drawStyle = Stroke(3.dp.toPx()))
            drawText(text, Color(0xFF000000 or l.rgb.toLong()), box.topLeft, drawStyle = Fill)
        }
    }
}

/** Where a map's tiles or data come from: its [credit], and its [licence] or where to read it, at [url]. */
class MapSource(val credit: String, val licence: String, val url: String)

/** The sources of a map drawn with [settings]' tiles; [ski] adds its pistes. */
fun mapSources(settings: Settings, ski: Boolean, pistes: PisteMap) = buildList {
    if (settings.tileSource == TILES_OFFLINE) add(MapSource("© OpenAndroMaps", "CC BY-NC-ND 4.0", "https://creativecommons.org/licenses/by-nc-nd/4.0/"))
    add(MapSource("© OpenStreetMap", "openstreetmap.org/copyright", "https://www.openstreetmap.org/copyright"))
    if (!ski) return@buildList
    // Trail maps come from OpenSkiMap, downloaded or as files from it; its terms ask for this full credit.
    if (pistes.fromOpenSnowMap()) add(MapSource("OpenSnowMap", "opensnowmap.org", "https://www.opensnowmap.org"))
    else add(MapSource("OpenSkiMap.org", "Data from OpenSkiData, Skimap.org, Who's On First, © Mapterhorn", "https://openskimap.org"))
}

/**
 * The map's credit, small in a corner; tapped, it lists [sources] with their licences. OpenStreetMap's tile policy
 * keeps it shown on their tiles; its attribution guidelines let it shrink to an ⓘ after five seconds when every
 * tile is the offline map's ([allOffline]).
 */
@Composable
fun MapCredit(sources: List<MapSource>, allOffline: Boolean, modifier: Modifier = Modifier) {
    var collapsed by remember { mutableStateOf(false) }
    LaunchedEffect(allOffline) {
        collapsed = false
        if (!allOffline) return@LaunchedEffect
        delay(5000)
        collapsed = true
    }
    var open by remember { mutableStateOf(false) }
    // Tiles are light whatever the theme, so the credit is dark on a light scrim.
    Text(
        if (collapsed) "ⓘ" else sources.joinToString(" · ") { it.credit },
        style = if (collapsed) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.labelSmall,
        color = Color.Black,
        modifier = modifier.clickable(onClickLabel = "Map sources") { open = true }
            .background(Color.White.copy(alpha = 0.7f)).padding(horizontal = 6.dp, vertical = 2.dp),
    )
    if (open) {
        val uris = LocalUriHandler.current
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Map sources") },
            text = {
                Column {
                    for (s in sources) ListItem(
                        headlineContent = { Text(s.credit) },
                        supportingContent = { Text(s.licence, color = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.clickable { uris.openUri(s.url) },
                    )
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } },
        )
    }
}

private fun render(
    store: TileStore, settings: Settings, decoded: HashMap<TileXY, IntArray>, centerLatLon: LatLon, showMarker: Boolean,
    course: CourseStore.Saved?, trail: List<LatLon>, size: IntSize, zoom: Int, density: Float,
): Pair<ImageBitmap?, Boolean> {
    val w = size.width
    val h = size.height
    val center = worldPixel(centerLatLon.lat, centerLatLon.lon, zoom)
    val needed = viewTiles(center, 0.0, w, h)
    decoded.keys.retainAll(needed.toSet())
    for (t in needed) if (t !in decoded) store.tile(settings, zoom, t.x, t.y, settings.current.kind == Kind.SKI)?.let { decoded[t] = it }
    val allOffline = needed.all { store.offline(settings, zoom, it.x, it.y) }
    if (decoded.isEmpty()) return null to allOffline
    val lineWidth = (3 * density).roundToInt()
    val lines = buildList {
        course?.let { add(Line(it.course.points.map { p -> worldPixel(p.lat, p.lon, zoom) }, COURSE_RGB, lineWidth)) }
        add(Line(trail.map { p -> worldPixel(p.lat, p.lon, zoom) }, TRAIL_RGB, lineWidth))
    }
    val rgb = composeView(center, 0.0, w, h, decoded, lines)
    if (showMarker) {
        val r = (5 * density).roundToInt()
        for (dy in -r..r) for (dx in -r..r) {
            val x = w / 2 + dx
            val y = h / 2 + dy
            if (dx * dx + dy * dy <= r * r && x in 0 until w && y in 0 until h) rgb[y * w + x] = MARKER_RGB
        }
    }
    for (i in rgb.indices) rgb[i] = rgb[i] or (0xFF shl 24)
    return imageOf(rgb, w, h) to allOffline
}
