/*
 * This file is part of Umbra.
 *
 *     Umbra is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     Umbra is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with Umbra.  If not, see <http://www.gnu.org/licenses/>.
 *
 *     Copyright (c) 2011 Vasile Jureschi <vasile.jureschi@gmail.com>.
 *     All rights reserved. This program and the accompanying materials
 *     are made available under the terms of the GNU Public License v3.0
 *     which accompanies this distribution, and is available at
 *
 *    http://www.gnu.org/licenses/gpl-3.0.html
 *
 *     Contributors:
 *        Vasile Jureschi <vasile.jureschi@gmail.com> - initial API and implementation
 *        Yen-Liang, Shen - Simplified Chinese and Traditional Chinese translations
 */

package org.unchiujar.umbra2.overlays

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.location.Location
import android.os.SystemClock
import android.preference.PreferenceManager
import android.util.LruCache
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.Tile
import com.google.android.gms.maps.model.TileProvider
import com.google.maps.android.SphericalUtil.computeDistanceBetween
import com.google.maps.android.SphericalUtil.computeOffset
import org.slf4j.LoggerFactory
import org.unchiujar.umbra2.activities.Preferences
import org.unchiujar.umbra2.location.ApproximateLocation
import org.unchiujar.umbra2.location.LocationOrder
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class ExploredTileProvider(private val context: Context) : TileProvider {
    private data class TileCacheKey(
        val x: Int,
        val y: Int,
        val zoom: Int,
        val quality: Int,
        val version: Int
    )

    private data class TileMetricsKey(
        val x: Int,
        val y: Int,
        val zoom: Int,
        val quality: Int
    )

    private data class TileMetrics(
        val bounds: LatLngBounds,
        val enlargedBounds: LatLngBounds,
        val pixelsMeter: Double,
        val radius: Int,
        val passes: Int
    )

    private enum class TileQuality(val id: Int) {
        FULL(0),
        LOW(1)
    }

    private val bitmapCache = object : LruCache<TileCacheKey, Bitmap>(BITMAP_CACHE_KB) {
        override fun sizeOf(key: TileCacheKey, value: Bitmap): Int {
            return (value.rowBytes * value.height) / 1024
        }
    }

    private val bytesCache = object : LruCache<TileCacheKey, ByteArray>(BYTES_CACHE_KB) {
        override fun sizeOf(key: TileCacheKey, value: ByteArray): Int {
            return value.size / 1024
        }
    }

    private val metricsCache = object : LruCache<TileMetricsKey, TileMetrics>(METRICS_CACHE_SIZE) {}
    private val pendingRenders = ConcurrentHashMap<TileCacheKey, Boolean>()
    private val renderExecutor = Executors.newSingleThreadExecutor()
    private val tileStats = TileStats()
    private var tileUpdateListener: ((Int) -> Unit)? = null
    private var isMoving = false
    private var transparencyVersion = 0
    private var lastTransparencyPref = Int.MIN_VALUE

    private val rectPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        style = Paint.Style.FILL_AND_STROKE
    }

    private val clearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
        alpha = 255
        color = android.graphics.Color.BLACK
        style = Paint.Style.FILL_AND_STROKE
    }

    private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        color = android.graphics.Color.BLACK
        style = Paint.Style.FILL
        alpha = TRANSPARENCY
    }

    private var locations: List<ApproximateLocation> = emptyList()
    private val lastProcessedCountByZoom = ConcurrentHashMap<Int, Int>()
    private val exploredVersionByZoom = ConcurrentHashMap<Int, Int>()
    private val pixelOrigin = WorldCoordinate(TILE_SIZE / 2.0, TILE_SIZE / 2.0)
    private val pixelsPerLonDegree = TILE_SIZE / 360.0
    private val pixelsPerLonRadian = TILE_SIZE / (2 * Math.PI)

    override fun getTile(x: Int, y: Int, zoom: Int): Tile {
        updateOverlayAlpha()

        LOGGER.debug("Getting tile for coordinates {} {} and zoom {}", x, y, zoom)
        val quality = if (isMoving) TileQuality.LOW else TileQuality.FULL
        val bitmap = getOrRenderBitmap(x, y, zoom, quality, allowAsync = false)
        val key = cacheKey(x, y, zoom, quality)
        val bytes = getOrCompressBytes(key, bitmap)
        maybeLogStats()
        return Tile(TILE_SIZE, TILE_SIZE, bytes)
    }

    /**
     * Get the dimensions of the Tile in LatLng coordinates.
     */
    fun getTileBounds(x: Int, y: Int, zoom: Int): LatLngBounds {
        val metrics = getTileMetrics(x, y, zoom, TileQuality.FULL)
        return metrics.bounds
    }

    private fun toLatitude(mercator: Double): Double {
        val radians = atan(exp(Math.toRadians(mercator)))
        return Math.toDegrees(2 * radians) - 90
    }

    private fun bound(value: Double, minValue: Double, maxValue: Double): Double {
        return min(max(value, minValue), maxValue)
    }

    /**
     * Get the coordinates in a system describing the whole globe in a
     * coordinate range from 0 to TILE_SIZE (type double).
     */
    private fun latLngToWorldCoordinates(latLng: LatLng): WorldCoordinate {
        val x = pixelOrigin.x + latLng.longitude * pixelsPerLonDegree
        val siny = bound(sin(Math.toRadians(latLng.latitude)), -0.9999, 0.9999)
        val y = pixelOrigin.y + 0.5 * Math.log((1 + siny) / (1 - siny)) * -pixelsPerLonRadian
        return WorldCoordinate(x, y)
    }

    /**
     * Calculate the pixel coordinates inside a tile, relative to the left upper corner.
     */
    fun latLngToTilePoint(latLng: LatLng, x: Int, y: Int, zoom: Int): Point {
        val worldCoordinates = latLngToWorldCoordinates(latLng)
        val pixelCoordinates = worldToPixelCoordinates(worldCoordinates, zoom)
        pixelCoordinates.x -= x * TILE_SIZE
        pixelCoordinates.y -= y * TILE_SIZE
        return pixelCoordinates
    }

    private fun worldToPixelCoordinates(worldCoord: WorldCoordinate, zoom: Int): Point {
        val numTiles = 1 shl zoom
        return Point((worldCoord.x * numTiles).toInt(), (worldCoord.y * numTiles).toInt())
    }

    data class WorldCoordinate(val x: Double, val y: Double)

    fun draw(x: Int, y: Int, zoom: Int): Bitmap {
        return draw(x, y, zoom, TileQuality.FULL)
    }

    private fun draw(x: Int, y: Int, zoom: Int, quality: TileQuality): Bitmap {
        LOGGER.debug("Drawing tile...")
        updateOverlayAlpha()
        val bitmap = Bitmap.createBitmap(TILE_SIZE, TILE_SIZE, Bitmap.Config.ARGB_8888)
        val metrics = getTileMetrics(x, y, zoom, quality)

        LOGGER.debug("Tile bounds are {}", metrics.bounds)
        if (quality == TileQuality.FULL) {
            LOGGER.debug("Enlarged tile bounds are {}", metrics.enlargedBounds)
        }
        LOGGER.debug("Shading passes {}", metrics.passes)

        LOGGER.debug(
            "View distance is {} meters, radius in pixels is {} pixel per meter is {}",
            LocationOrder.METERS_RADIUS,
            metrics.radius,
            metrics.pixelsMeter
        )

        val canvas = Canvas(bitmap)
        val screenCover = Rect(0, 0, TILE_SIZE, TILE_SIZE)
        canvas.drawRect(screenCover, rectPaint)
        LOGGER.debug("Processing locations {}", locations)
        for (location in locations) {
            val point = LatLng(location.latitude, location.longitude)
            if (metrics.enlargedBounds.contains(point)) {
                drawShadedDisc(metrics.radius, metrics.passes, latLngToTilePoint(point, x, y, zoom), canvas)
            }
        }

        canvas.drawBitmap(bitmap, 0f, 0f, rectPaint)
        return bitmap
    }

    fun setExplored(locations: List<ApproximateLocation>, zoom: Int) {
        this.locations = locations
        val previousCount = lastProcessedCountByZoom[zoom] ?: 0
        val newCount = locations.size
        LOGGER.debug("Explored size is:{} ", newCount)
        if (newCount < previousCount) {
            clearTilesForZoom(zoom)
            incrementExploredVersion(zoom)
            lastProcessedCountByZoom[zoom] = newCount
            return
        }
        if (newCount == previousCount) {
            return
        }
        incrementExploredVersion(zoom)
        for (i in previousCount until newCount) {
            val location = locations[i]
            updateTile(LatLng(location.latitude, location.longitude), zoom)
        }
        lastProcessedCountByZoom[zoom] = newCount
    }

    private fun clearTilesForZoom(zoom: Int) {
        val bitmapSnapshot = bitmapCache.snapshot().keys
        for (key in bitmapSnapshot) {
            if (key.zoom == zoom) {
                bitmapCache.remove(key)
            }
        }
        val bytesSnapshot = bytesCache.snapshot().keys
        for (key in bytesSnapshot) {
            if (key.zoom == zoom) {
                bytesCache.remove(key)
            }
        }
        val metricsSnapshot = metricsCache.snapshot().keys
        for (key in metricsSnapshot) {
            if (key.zoom == zoom) {
                metricsCache.remove(key)
            }
        }
    }

    fun pixelsPerMeter(width: Int, start: LatLng, stop: LatLng): Double {
        val results = FloatArray(3)
        Location.distanceBetween(start.latitude, start.longitude, stop.latitude, stop.longitude, results)
        return width.toDouble() / results[0].toDouble()
    }

    private fun drawShadedDisc(radius: Int, passes: Int, currentPoint: Point, canvas: Canvas) {
        LOGGER.trace("Drawing radius {} with passes {} for point {}", radius, passes, currentPoint)
        val x = currentPoint.x
        val y = currentPoint.y
        for (i in 0 until passes) {
            canvas.drawCircle(
                x.toFloat(),
                y.toFloat(),
                (SHADING_PASSES - i) * radius / SHADING_PASSES * 0.8f + radius * 0.2f,
                shadePaint
            )
        }
    }

    fun updateTile(coordinates: LatLng, zoom: Int) {
        val pixelCoordinates = worldToPixelCoordinates(latLngToWorldCoordinates(coordinates), zoom)
        val x = pixelCoordinates.x / TILE_SIZE
        val y = pixelCoordinates.y / TILE_SIZE

        val fullKey = cacheKey(x, y, zoom, TileQuality.FULL)
        val lowKey = cacheKey(x, y, zoom, TileQuality.LOW)
        val fullBitmap = bitmapCache.get(fullKey)
        val lowBitmap = bitmapCache.get(lowKey)
        if (fullBitmap == null && lowBitmap == null) {
            LOGGER.debug("No bitmap tile cached, doing nothing")
            return
        }

        LOGGER.debug("Found bitmap for tile {} {} updating...", x, y)
        if (fullBitmap != null) {
            val metrics = getTileMetrics(x, y, zoom, TileQuality.FULL)
            val canvas = Canvas(fullBitmap)
            drawShadedDisc(metrics.radius, metrics.passes, latLngToTilePoint(coordinates, x, y, zoom), canvas)
            bytesCache.remove(fullKey)
        }
        if (lowBitmap != null) {
            val metrics = getTileMetrics(x, y, zoom, TileQuality.LOW)
            val canvas = Canvas(lowBitmap)
            drawShadedDisc(metrics.radius, metrics.passes, latLngToTilePoint(coordinates, x, y, zoom), canvas)
            bytesCache.remove(lowKey)
        }
    }

    fun setMoving(moving: Boolean) {
        isMoving = moving
    }

    fun setTileUpdateListener(listener: ((Int) -> Unit)?) {
        tileUpdateListener = listener
    }

    fun getBitmapTile(x: Int, y: Int, zoom: Int, allowAsync: Boolean): Bitmap {
        val quality = if (isMoving) TileQuality.LOW else TileQuality.FULL
        if (quality == TileQuality.FULL && allowAsync) {
            val fullKey = cacheKey(x, y, zoom, TileQuality.FULL)
            val cachedFull = bitmapCache.get(fullKey)
            if (cachedFull != null) {
                tileStats.onBitmapHit()
                return cachedFull
            }
            val lowKey = cacheKey(x, y, zoom, TileQuality.LOW)
            val cachedLow = bitmapCache.get(lowKey)
            if (cachedLow != null) {
                scheduleRender(x, y, zoom, TileQuality.FULL)
                tileStats.onBitmapHit()
                return cachedLow
            }
        }
        return getOrRenderBitmap(x, y, zoom, quality, allowAsync = false)
    }

    private fun getOrRenderBitmap(
        x: Int,
        y: Int,
        zoom: Int,
        quality: TileQuality,
        allowAsync: Boolean
    ): Bitmap {
        val key = cacheKey(x, y, zoom, quality)
        val cached = bitmapCache.get(key)
        if (cached != null) {
            tileStats.onBitmapHit()
            return cached
        }
        tileStats.onBitmapMiss()
        if (allowAsync) {
            scheduleRender(x, y, zoom, quality)
        }
        return renderAndCache(x, y, zoom, quality)
    }

    private fun renderAndCache(x: Int, y: Int, zoom: Int, quality: TileQuality): Bitmap {
        val startNs = SystemClock.elapsedRealtime() * 1_000_000
        val bitmap = draw(x, y, zoom, quality)
        val key = cacheKey(x, y, zoom, quality)
        bitmapCache.put(key, bitmap)
        bytesCache.remove(key)
        tileStats.onRender(SystemClock.elapsedRealtime() * 1_000_000 - startNs)
        return bitmap
    }

    private fun getOrCompressBytes(key: TileCacheKey, bitmap: Bitmap): ByteArray {
        val cached = bytesCache.get(key)
        if (cached != null) {
            tileStats.onBytesHit()
            return cached
        }
        tileStats.onBytesMiss()
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        val bytes = stream.toByteArray()
        bytesCache.put(key, bytes)
        return bytes
    }

    private fun scheduleRender(x: Int, y: Int, zoom: Int, quality: TileQuality) {
        val key = cacheKey(x, y, zoom, quality)
        if (pendingRenders.putIfAbsent(key, true) != null) {
            return
        }
        renderExecutor.execute {
            try {
                val bitmap = renderAndCache(x, y, zoom, quality)
                tileUpdateListener?.invoke(zoom)
                tileStats.onBackgroundRender(bitmap)
            } finally {
                pendingRenders.remove(key)
            }
        }
    }

    private fun getTileMetrics(x: Int, y: Int, zoom: Int, quality: TileQuality): TileMetrics {
        val key = TileMetricsKey(x, y, zoom, quality.id)
        val cached = metricsCache.get(key)
        if (cached != null) {
            tileStats.onMetricsHit()
            return cached
        }
        tileStats.onMetricsMiss()
        val bounds = computeTileBounds(x, y, zoom)
        val passes = if (quality == TileQuality.LOW) 1 else if (zoom < 14) 1 else zoom - 8
        val pixelsMeter = pixelsPerMeter(
            TILE_SIZE,
            LatLng(bounds.southwest.latitude, bounds.southwest.longitude),
            LatLng(bounds.northeast.latitude, bounds.southwest.longitude)
        )
        var radius = (LocationOrder.METERS_RADIUS * 2 * pixelsMeter).toInt()
        radius = if (radius <= RADIUS_SHADE_THRESHOLD) RADIUS_SHADE_THRESHOLD else radius
        if (quality == TileQuality.LOW) {
            radius = max(RADIUS_SHADE_THRESHOLD, (radius * LOW_QUALITY_RADIUS_SCALE).toInt())
        }
        val enlargedBounds = if (quality == TileQuality.LOW) {
            bounds
        } else {
            val center = bounds.center
            val diagonal = computeDistanceBetween(bounds.northeast, bounds.southwest) * 2
            LatLngBounds.Builder()
                .include(computeOffset(center, diagonal, 0.0))
                .include(computeOffset(center, diagonal, 90.0))
                .include(computeOffset(center, diagonal, 180.0))
                .include(computeOffset(center, diagonal, 270.0))
                .build()
        }
        val metrics = TileMetrics(bounds, enlargedBounds, pixelsMeter, radius, passes)
        metricsCache.put(key, metrics)
        return metrics
    }

    private fun computeTileBounds(x: Int, y: Int, zoom: Int): LatLngBounds {
        val noTiles = 1 shl zoom
        val longitudeSpan = 360.0 / noTiles
        val longitudeMin = -180.0 + x * longitudeSpan

        val mercatorMax = 180 - (y.toDouble() / noTiles) * 360
        val mercatorMin = 180 - ((y + 1).toDouble() / noTiles) * 360
        val latitudeMax = toLatitude(mercatorMax)
        val latitudeMin = toLatitude(mercatorMin)

        return LatLngBounds(
            LatLng(latitudeMin, longitudeMin),
            LatLng(latitudeMax, longitudeMin + longitudeSpan)
        )
    }

    private fun cacheKey(x: Int, y: Int, zoom: Int, quality: TileQuality): TileCacheKey {
        val version = exploredVersionByZoom[zoom] ?: 0
        return TileCacheKey(x, y, zoom, quality.id, version + transparencyVersion)
    }

    private fun incrementExploredVersion(zoom: Int) {
        val next = (exploredVersionByZoom[zoom] ?: 0) + 1
        exploredVersionByZoom[zoom] = next
    }

    private fun maybeLogStats() {
        if (tileStats.calls.incrementAndGet() % STATS_LOG_EVERY == 0) {
            LOGGER.info(tileStats.summary(bitmapCache.size(), bytesCache.size(), metricsCache.size()))
        }
    }

    private fun updateOverlayAlpha() {
        val prefValue = PreferenceManager.getDefaultSharedPreferences(context)
            .getInt(Preferences.TRANSPARENCY, 120)
        if (prefValue != lastTransparencyPref) {
            lastTransparencyPref = prefValue
            transparencyVersion += 1
            clearBitmapCaches()
        }
        rectPaint.alpha = 255 - prefValue
    }

    fun onTransparencyChanged() {
        lastTransparencyPref = Int.MIN_VALUE
        updateOverlayAlpha()
    }

    private fun clearBitmapCaches() {
        bitmapCache.evictAll()
        bytesCache.evictAll()
    }

    private class TileStats {
        val calls = AtomicInteger(0)
        private val bitmapHits = AtomicLong(0)
        private val bitmapMisses = AtomicLong(0)
        private val bytesHits = AtomicLong(0)
        private val bytesMisses = AtomicLong(0)
        private val metricsHits = AtomicLong(0)
        private val metricsMisses = AtomicLong(0)
        private val renderCount = AtomicLong(0)
        private val renderNanos = AtomicLong(0)
        private val backgroundRenders = AtomicLong(0)

        fun onBitmapHit() = bitmapHits.incrementAndGet()
        fun onBitmapMiss() = bitmapMisses.incrementAndGet()
        fun onBytesHit() = bytesHits.incrementAndGet()
        fun onBytesMiss() = bytesMisses.incrementAndGet()
        fun onMetricsHit() = metricsHits.incrementAndGet()
        fun onMetricsMiss() = metricsMisses.incrementAndGet()
        fun onRender(nanos: Long) {
            renderCount.incrementAndGet()
            renderNanos.addAndGet(nanos)
        }
        fun onBackgroundRender(bitmap: Bitmap) {
            backgroundRenders.incrementAndGet()
        }
        fun summary(bitmapSize: Int, bytesSize: Int, metricsSize: Int): String {
            val renders = renderCount.get().coerceAtLeast(1)
            val avgMs = renderNanos.get().toDouble() / renders / 1_000_000.0
            return "TileStats calls=${calls.get()} bitmapHit=${bitmapHits.get()} bitmapMiss=${bitmapMisses.get()} " +
                "bytesHit=${bytesHits.get()} bytesMiss=${bytesMisses.get()} metricsHit=${metricsHits.get()} " +
                "metricsMiss=${metricsMisses.get()} renderAvgMs=${String.format("%.2f", avgMs)} " +
                "renderCount=${renderCount.get()} bgRender=${backgroundRenders.get()} " +
                "cacheSizes bitmap=$bitmapSize bytes=$bytesSize metrics=$metricsSize"
        }
    }

    companion object {
        private const val SHADING_PASSES = 15
        const val RADIUS_SHADE_THRESHOLD = 3
        const val TRANSPARENCY = 170
        const val TILE_SIZE = 256
        private const val BITMAP_CACHE_KB = 8192
        private const val BYTES_CACHE_KB = 4096
        private const val METRICS_CACHE_SIZE = 512
        private const val STATS_LOG_EVERY = 300
        private const val LOW_QUALITY_RADIUS_SCALE = 0.7
        private val LOGGER = LoggerFactory.getLogger(ExploredTileProvider::class.java)
    }
}
