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
import org.unchiujar.umbra2.utils.LocationUtilities
import java.io.Serializable
import java.util.Comparator

class LocationOrder : Comparator<Location>, Serializable {
    override fun compare(firstLocation: Location, secondLocation: Location): Int {
        if (LocationUtilities.haversineDistance(firstLocation, secondLocation) <= METERS_RADIUS) {
            return 0
        }

        if (firstLocation.longitude > secondLocation.longitude + DEGREES_RADIUS) {
            return 1
        }

        if (firstLocation.longitude < secondLocation.longitude - DEGREES_RADIUS) {
            return -1
        }

        return if (firstLocation.latitude > secondLocation.latitude + DEGREES_RADIUS) {
            1
        } else {
            -1
        }
    }

    companion object {
        private const val serialVersionUID = 400346177869141960L

        /**
         * The distance in meters to which we consider something explored.
         */
        const val DEGREES_RADIUS = 0.0002
        const val METERS_RADIUS = 22.2
    }
}
