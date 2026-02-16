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

import com.google.android.gms.maps.model.UrlTileProvider
import org.slf4j.LoggerFactory
import java.net.MalformedURLException
import java.net.URL

class CustomUrlTileProvider(
    width: Int,
    height: Int,
    private val baseUrl: String
) : UrlTileProvider(width, height) {
    override fun getTileUrl(x: Int, y: Int, zoom: Int): URL? {
        return try {
            URL(
                baseUrl
                    .replace("{z}", zoom.toString())
                    .replace("{x}", x.toString())
                    .replace("{y}", y.toString())
            )
        } catch (e: MalformedURLException) {
            LOGGER.error("Tile server URL malformed", e)
            null
        }
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(CustomUrlTileProvider::class.java)
    }
}
