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
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LocationUtilsTest {
    @Test
    fun haversineDistance() {
        val location1 = Location("test").apply {
            latitude = -73.995008
            longitude = 40.752842
        }

        val location2 = Location("test").apply {
            latitude = -73.994905
            longitude = 40.752798
        }

        val actual = LocationUtilities.haversineDistance(location1, location2)
        val expected = location1.distanceTo(location2)
        assertEquals(expected.toDouble(), actual, 0.2)
    }

    @Test
    fun haversineDistanceNegative() {
        val location1 = Location("test").apply {
            latitude = -73.995008
            longitude = -40.752842
        }

        val location2 = Location("test").apply {
            latitude = -73.994905
            longitude = -40.752798
        }

        val actual = LocationUtilities.haversineDistance(location1, location2)
        val expected = location1.distanceTo(location2)
        assertEquals(expected.toDouble(), actual, 0.2)
    }

    @Test
    fun haversineDistanceZero() {
        val location1 = Location("test").apply {
            latitude = 0.0
            longitude = 0.0
        }

        val location2 = Location("test").apply {
            latitude = 0.0
            longitude = 0.0
        }

        val actual = LocationUtilities.haversineDistance(location1, location2)
        val expected = location1.distanceTo(location2)
        assertEquals(expected.toDouble(), actual, 0.0)
    }
}
