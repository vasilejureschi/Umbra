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

package org.unchiujar.umbra2.backend

import org.unchiujar.umbra2.location.ApproximateLocation

class LocationVolatileRecorder private constructor() : ExploredProvider {
    private val locations = ArrayList<ApproximateLocation>()

    override fun deleteAll() {
        locations.clear()
    }

    @Synchronized
    override fun insert(location: ApproximateLocation): Long {
        locations.add(location)
        return locations.size.toLong()
    }

    override fun insert(locations: List<ApproximateLocation>) {
        throw UnsupportedOperationException("Insert multiple not supported.")
    }

    override fun selectAll(): List<ApproximateLocation> {
        return locations
    }

    override fun selectVisited(
        upperLeft: ApproximateLocation,
        bottomRight: ApproximateLocation
    ): List<ApproximateLocation> {
        val visited = ArrayList<ApproximateLocation>()
        for (location in locations) {
            if (location.latitude >= upperLeft.latitude &&
                location.latitude <= bottomRight.latitude &&
                location.longitude >= upperLeft.longitude &&
                location.longitude <= bottomRight.longitude
            ) {
                visited.add(location)
            }
        }
        return visited
    }

    override fun destroy() {
        // NO-OP
    }

    companion object {
        @Volatile
        private var instance: LocationVolatileRecorder? = null

        fun getInstance(): LocationVolatileRecorder {
            return instance ?: synchronized(this) {
                instance ?: LocationVolatileRecorder().also { instance = it }
            }
        }
    }
}
