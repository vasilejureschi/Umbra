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

package org.unchiujar.umbra2.location

import android.location.Location
import kotlin.math.cos
import kotlin.math.sin

class ApproximateLocation : Location {
    private var x = 0.0
    private var y = 0.0
    private var z = 0.0

    constructor(provider: String) : super(provider)

    constructor(location: Location) : super(location)

    private fun updateNVector() {
        x = cos(latitude) * cos(longitude)
        y = cos(latitude) * sin(longitude)
        z = sin(latitude)
    }

    override fun setLatitude(latitude: Double) {
        super.setLatitude(latitude)
        updateNVector()
    }

    override fun setLongitude(longitude: Double) {
        super.setLongitude(longitude)
        updateNVector()
    }

    override fun equals(other: Any?): Boolean {
        if (other !is ApproximateLocation) {
            return false
        }
        return distanceTo(other) <= LocationOrder.METERS_RADIUS
    }

    override fun hashCode(): Int {
        val randomPrime = 47
        var result = 42
        val hashLong = java.lang.Double.doubleToLongBits(longitude)
        val hashLat = java.lang.Double.doubleToLongBits(latitude)
        result = (randomPrime * result + hashLong).toInt()
        result = (randomPrime * result + hashLat).toInt()
        return result
    }
}
