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

package org.unchiujar.umbra2.utils

import android.location.Location
import com.google.android.gms.maps.model.LatLng
import org.unchiujar.umbra2.location.ApproximateLocation
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Utility class used for transforming between various representations for locations.
 */
object LocationUtilities {
    private const val METER_IN_FEET = 3.2808399
    private const val FEET_UNIT = " ft"
    private const val METERS_UNIT = " m"
    private const val EARTH_RADIUS = 6317.0

    fun locationToLatLng(location: Location): LatLng {
        return coordinatesToGeoPoint(location.latitude, location.longitude)
    }

    fun latLngToLocation(geoPoint: LatLng): ApproximateLocation {
        return coordinatesToLocation(geoPoint.latitude, geoPoint.longitude)
    }

    /**
     * @param latitude in decimal degrees
     * @param longitude in decimal degrees
     */
    fun coordinatesToGeoPoint(latitude: Double, longitude: Double): LatLng {
        return LatLng(latitude, longitude)
    }

    /**
     * @param latitude in decimal degrees
     * @param longitude in decimal degrees
     */
    fun coordinatesToLocation(latitude: Double, longitude: Double): ApproximateLocation {
        return ApproximateLocation("Translator").apply {
            setLatitude(latitude)
            setLongitude(longitude)
        }
    }

    /**
     * @param latitudeE6 in microdegrees
     * @param longitudeE6 in microdegrees
     */
    @Deprecated("Use decimal degrees overload")
    fun coordinatesToLocation(latitudeE6: Int, longitudeE6: Int): ApproximateLocation {
        return ApproximateLocation("Translator").apply {
            setLatitude(latitudeE6 / 1e6)
            setLongitude(longitudeE6 / 1e6)
        }
    }

    /**
     * @param latLng in decimal degrees
     */
    fun coordinatesToLocation(latLng: LatLng): ApproximateLocation {
        return ApproximateLocation("Translator").apply {
            setLatitude(latLng.latitude)
            setLongitude(latLng.longitude)
        }
    }

    /**
     * Gets the distance in the unit for the current settings. The measure value is false for metric
     * and true for imperial.
     */
    fun getFormattedDistance(meters: Double, imperial: Boolean): String {
        return if (imperial) {
            "${(meters * METER_IN_FEET).roundToLong()}$FEET_UNIT"
        } else {
            "${meters.roundToLong()}$METERS_UNIT"
        }
    }

    @JvmStatic
    fun haversineDistance(first: Location, second: Location): Double {
        val lat1 = first.latitude
        val lat2 = second.latitude
        val lon1 = first.longitude
        val lon2 = second.longitude
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * asin(sqrt(a))
        return EARTH_RADIUS * c * 1000
    }
}
