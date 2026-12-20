package org.luckyobserver.getafterit.map

import android.content.Context
import android.graphics.BitmapFactory
import org.luckyobserver.getafterit.BuildConfig
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

// tile.openstreetmap.org rejects requests without an app-identifying User-Agent.
internal const val USER_AGENT = "GetAfterIt/${BuildConfig.VERSION_NAME} (activity tracker)"
private const val CONNECT_TIMEOUT_MS = 10_000
private const val READ_TIMEOUT_MS = 15_000

internal fun httpGet(url: String): ByteArray {
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.connectTimeout = CONNECT_TIMEOUT_MS
    conn.readTimeout = READ_TIMEOUT_MS
    conn.setRequestProperty("User-Agent", USER_AGENT)
    try {
        if (conn.responseCode != 200) throw IOException("$url HTTP ${conn.responseCode}")
        return conn.inputStream.use { it.readBytes() }
    } finally {
        conn.disconnect()
    }
}

/** Downloads and decodes tiles with Android's HTTP and bitmap code, and renders the offline map with Mapsforge. */
class AndroidTiles(private val context: Context) : TilePlatform {

    override fun download(url: String) = httpGet(url)

    override fun decode(png: ByteArray): IntArray {
        val bitmap = BitmapFactory.decodeByteArray(png, 0, png.size) ?: throw IOException("a tile is not a decodable image")
        try {
            if (bitmap.width < TILE || bitmap.height < TILE) {
                throw IOException("a tile is smaller than ${TILE}x$TILE (${bitmap.width}x${bitmap.height})")
            }
            val pixels = IntArray(TILE * TILE)
            bitmap.getPixels(pixels, 0, TILE, 0, 0, TILE, TILE)
            return pixels
        } finally {
            bitmap.recycle()
        }
    }

    override fun renderOffline(z: Int, x: Int, y: Int) = OfflineMap.render(context, z, x, y)

    override fun offlineCovers(z: Int, x: Int, y: Int) = OfflineMap.covers(context, z, x, y)

    override val offlineVersion get() = OfflineMap.version
}
