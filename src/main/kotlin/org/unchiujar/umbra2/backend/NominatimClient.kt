package org.unchiujar.umbra2.backend

import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.SphericalUtil
import org.json.JSONArray
import org.json.JSONObject
import org.slf4j.LoggerFactory
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Reverse geocoding against the public OSM Nominatim API. Unlike the platform
 * [android.location.Geocoder] it also returns the administrative boundary
 * polygon, which lets the app compute how much of the current city has been
 * explored.
 */
object NominatimClient {

    data class PlaceInfo(
        val osmId: Long,
        val name: String,
        val outerRings: List<List<LatLng>>,
        val areaM2: Double
    )

    /**
     * Blocking lookup, call on an IO dispatcher. Returns null on any failure.
     * zoom=10 selects the city/town admin level per the Nominatim docs.
     */
    fun reverseGeocode(
        latitude: Double,
        longitude: Double,
        userAgent: String,
        locale: Locale
    ): PlaceInfo? {
        return try {
            val url = URL(
                String.format(
                    Locale.US,
                    "https://nominatim.openstreetmap.org/reverse" +
                        "?format=jsonv2&lat=%.6f&lon=%.6f&zoom=10" +
                        "&polygon_geojson=1&polygon_threshold=0.0005" +
                        "&accept-language=%s",
                    latitude, longitude, locale.language
                )
            )
            val connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            // Required by the Nominatim usage policy.
            connection.setRequestProperty("User-Agent", userAgent)
            try {
                val body = connection.inputStream.bufferedReader().readText()
                parse(JSONObject(body))
            } finally {
                connection.disconnect()
            }
        } catch (e: Exception) {
            LOGGER.warn("Nominatim reverse geocoding failed", e)
            null
        }
    }

    private fun parse(json: JSONObject): PlaceInfo? {
        if (json.has("error")) {
            LOGGER.warn("Nominatim returned error: {}", json.optString("error"))
            return null
        }
        val address = json.optJSONObject("address")
        val primary = json.optString("name").ifEmpty { null }
            ?: address?.let { addr ->
                listOf("city", "town", "village", "municipality", "county")
                    .firstNotNullOfOrNull { addr.optString(it).ifEmpty { null } }
            }
            ?: json.optString("display_name").substringBefore(',').ifEmpty { null }
        if (primary == null) {
            LOGGER.warn("Nominatim response has no usable name: {}", json)
            return null
        }
        val secondary = address?.let { addr ->
            listOf("state", "country")
                .firstNotNullOfOrNull { addr.optString(it).ifEmpty { null } }
                ?.takeIf { it != primary }
        }
        val name = if (secondary == null) primary else "$primary, $secondary"

        val outerRings = json.optJSONObject("geojson")?.let(::parseOuterRings) ?: emptyList()
        val areaM2 = outerRings.sumOf { SphericalUtil.computeArea(it) }
        return PlaceInfo(
            osmId = json.optLong("osm_id"),
            name = name,
            outerRings = outerRings,
            areaM2 = areaM2
        )
    }

    // GeoJSON: Polygon = [ring, hole...], MultiPolygon = [[ring, hole...]...].
    // Holes are ignored; city boundaries rarely have meaningful ones.
    private fun parseOuterRings(geojson: JSONObject): List<List<LatLng>> {
        val coordinates = geojson.optJSONArray("coordinates") ?: return emptyList()
        return when (geojson.optString("type")) {
            "Polygon" -> listOfNotNull(parseRing(coordinates.optJSONArray(0)))
            "MultiPolygon" -> (0 until coordinates.length()).mapNotNull { i ->
                parseRing(coordinates.optJSONArray(i)?.optJSONArray(0))
            }
            else -> emptyList()
        }
    }

    private fun parseRing(ring: JSONArray?): List<LatLng>? {
        if (ring == null || ring.length() < 3) {
            return null
        }
        return (0 until ring.length()).mapNotNull { i ->
            val point = ring.optJSONArray(i) ?: return@mapNotNull null
            // GeoJSON order is [longitude, latitude].
            LatLng(point.optDouble(1), point.optDouble(0))
        }
    }

    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 8_000

    private val LOGGER = LoggerFactory.getLogger(NominatimClient::class.java)
}
