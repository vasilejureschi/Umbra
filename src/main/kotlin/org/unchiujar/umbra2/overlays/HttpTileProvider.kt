package org.unchiujar.umbra2.overlays

import com.google.android.gms.maps.model.Tile
import com.google.android.gms.maps.model.TileProvider
import android.util.Log
import org.slf4j.LoggerFactory
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

class HttpTileProvider(
    private val width: Int,
    private val height: Int,
    private val baseUrl: String,
    private val userAgent: String,
    private val debugListener: ((String) -> Unit)? = null
) : TileProvider {
    override fun getTile(x: Int, y: Int, zoom: Int): Tile {
        val url = baseUrl
            .replace("{z}", zoom.toString())
            .replace("{x}", x.toString())
            .replace("{y}", y.toString())

        return try {
            Log.d(LOG_TAG, "getTile z=$zoom x=$x y=$y")
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 10000
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept-Encoding", "identity")
            }
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                debugListener?.invoke("OSM tile HTTP $code z=$zoom x=$x y=$y")
                Log.d(LOG_TAG, "tile HTTP $code z=$zoom x=$x y=$y")
                return TileProvider.NO_TILE
            }
            connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) {
                        break
                    }
                    output.write(buffer, 0, read)
                }
                debugListener?.invoke("OSM tile OK z=$zoom x=$x y=$y")
                Log.d(LOG_TAG, "tile OK z=$zoom x=$x y=$y")
                Tile(width, height, output.toByteArray())
            }
        } catch (e: Exception) {
            debugListener?.invoke("OSM tile error z=$zoom x=$x y=$y")
            Log.d(LOG_TAG, "tile error z=$zoom x=$x y=$y", e)
            LOGGER.debug("Failed to load tile {}", url, e)
            TileProvider.NO_TILE
        }
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(HttpTileProvider::class.java)
        private const val LOG_TAG = "UmbraTiles"
    }
}
