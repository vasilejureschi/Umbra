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
import android.preference.PreferenceManager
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
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class ExploredTileProvider(private val context: Context) : TileProvider {
    private data class TileCoordinates(val x: Int, val y: Int, val zoom: Int)

    private val tilesCache = ConcurrentHashMap<TileCoordinates, Bitmap>()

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
    private val pixelOrigin = WorldCoordinate(TILE_SIZE / 2.0, TILE_SIZE / 2.0)
    private val pixelsPerLonDegree = TILE_SIZE / 360.0
    private val pixelsPerLonRadian = TILE_SIZE / (2 * Math.PI)

    override fun getTile(x: Int, y: Int, zoom: Int): Tile {
        val alpha = 255 - PreferenceManager.getDefaultSharedPreferences(context)
            .getInt(Preferences.TRANSPARENCY, 120)
        rectPaint.alpha = alpha

        LOGGER.debug("Getting tile for coordinates {} {} and zoom {}", x, y, zoom)
        val image = draw(x, y, zoom)
        val stream = ByteArrayOutputStream()
        image.compress(Bitmap.CompressFormat.PNG, 100, stream)
        return Tile(TILE_SIZE, TILE_SIZE, stream.toByteArray())
    }

    /**
     * Get the dimensions of the Tile in LatLng coordinates.
     */
    fun getTileBounds(x: Int, y: Int, zoom: Int): LatLngBounds {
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
        LOGGER.debug("Drawing tile...")
        val bitmap = Bitmap.createBitmap(TILE_SIZE, TILE_SIZE, Bitmap.Config.ARGB_8888)

        val bounds = getTileBounds(x, y, zoom)
        val center = bounds.center
        val diagonal = computeDistanceBetween(bounds.northeast, bounds.southwest) * 2
        val enlargedBounds = LatLngBounds.Builder()
            .include(computeOffset(center, diagonal, 0.0))
            .include(computeOffset(center, diagonal, 90.0))
            .include(computeOffset(center, diagonal, 180.0))
            .include(computeOffset(center, diagonal, 270.0))
            .build()

        LOGGER.debug("Tile bounds are {}", bounds)
        LOGGER.debug("Enlarged tile bounds are {}", enlargedBounds)

        val passes = if (zoom < 14) 1 else zoom - 8
        LOGGER.debug("Shading passes {}  ", passes)

        val pixelsMeter = pixelsPerMeter(
            TILE_SIZE,
            LatLng(bounds.southwest.latitude, bounds.southwest.longitude),
            LatLng(bounds.northeast.latitude, bounds.southwest.longitude)
        )
        var radius = (LocationOrder.METERS_RADIUS * 2 * pixelsMeter).toInt()
        radius = if (radius <= RADIUS_SHADE_THRESHOLD) RADIUS_SHADE_THRESHOLD else radius

        LOGGER.debug(
            "View distance is {} meters, radius in pixels is {} pixel per meter is {}",
            LocationOrder.METERS_RADIUS,
            radius,
            pixelsMeter
        )

        val canvas = Canvas(bitmap)
        val screenCover = Rect(0, 0, TILE_SIZE, TILE_SIZE)
        canvas.drawRect(screenCover, rectPaint)
        LOGGER.debug("Processing locations {}", locations)
        for (location in locations) {
            val point = LatLng(location.latitude, location.longitude)
            if (enlargedBounds.contains(point)) {
                drawShadedDisc(radius, passes, latLngToTilePoint(point, x, y, zoom), canvas)
            }
        }

        canvas.drawBitmap(bitmap, 0f, 0f, rectPaint)
        tilesCache[TileCoordinates(x, y, zoom)] = bitmap
        return bitmap
    }

    fun setExplored(locations: List<ApproximateLocation>, zoom: Int) {
        this.locations = locations
        LOGGER.debug("Explored size is:{} ", this.locations.size)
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

        val bounds = getTileBounds(x, y, zoom)
        val bitmap = tilesCache[TileCoordinates(x, y, zoom)]
        if (bitmap == null) {
            LOGGER.debug("No bitmap tile cached, doing nothing")
            return
        }

        LOGGER.debug("Found bitmap for tile {} {} updating...", x, y)
        val canvas = Canvas(bitmap)

        val pixelsMeter = pixelsPerMeter(
            TILE_SIZE,
            LatLng(bounds.southwest.latitude, bounds.southwest.longitude),
            LatLng(bounds.northeast.latitude, bounds.southwest.longitude)
        )
        var radius = (LocationOrder.METERS_RADIUS * 2 * pixelsMeter).toInt()
        radius = if (radius <= 3) 3 else radius
        val passes = if (zoom < 14) 1 else zoom - 8
        drawShadedDisc(radius, passes, latLngToTilePoint(coordinates, x, y, zoom), canvas)
    }

    companion object {
        private const val SHADING_PASSES = 15
        const val RADIUS_SHADE_THRESHOLD = 3
        const val TRANSPARENCY = 170
        const val TILE_SIZE = 128
        private val LOGGER = LoggerFactory.getLogger(ExploredTileProvider::class.java)
    }
}
