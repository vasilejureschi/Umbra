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

package org.unchiujar.umbra2.io

import android.location.Location
import java.io.OutputStream
import java.io.PrintWriter
import java.text.NumberFormat
import java.util.Locale

/**
 * Write track as GPX to a file.
 */
class GpxExporter {
    private var printWriter: PrintWriter? = null

    fun getExtension(): String = "GPX"

    fun prepare(outputStream: OutputStream) {
        printWriter = PrintWriter(outputStream)
    }

    fun close() {
        printWriter?.flush()
        printWriter = null
    }

    fun writeHeader() {
        printWriter?.let {
            it.println("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
            it.println("<gpx")
            it.println("version=\"1.1\"")
            it.println("creator=\"Umbra\"")
            it.println("xmlns=\"http://www.topografix.com/GPX/1/1\"")
            it.println("xmlns:topografix=\"http://www.topografix.com/GPX/Private/TopoGrafix/0/1\"")
            it.println("xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"")
            it.println(
                "xsi:schemaLocation=\"http://www.topografix.com/GPX/1/1" +
                    " http://www.topografix.com/GPX/1/1/gpx.xsd" +
                    " http://www.topografix.com/GPX/Private/TopoGrafix/0/1" +
                    " http://www.topografix.com/GPX/Private/TopoGrafix/0/1/topografix.xsd\">"
            )
            it.println("<metadata>")
            it.println("<name>${StringUtils.formatCData("Umbra")}</name>")
            it.println("<desc>${StringUtils.formatCData("Umbra exported data")}</desc>")
            it.println("</metadata>")
        }
    }

    fun writeFooter() {
        printWriter?.println("</gpx>")
    }

    fun writeBeginWaypoints() {
        // Do nothing
    }

    fun writeEndWaypoints() {
        // Do nothing
    }

    fun writeWaypoint(location: Location?) {
        printWriter?.let {
            if (location != null) {
                it.println("<wpt ${formatLocation(location)}>")
                if (location.hasAltitude()) {
                    it.println("<ele>${ELEVATION_FORMAT.format(location.altitude)}</ele>")
                }
                it.println("<time>${StringUtils.formatDateTimeIso8601(location.time)}</time>")
                it.println("</wpt>")
            }
        }
    }

    private fun formatLocation(location: Location): String {
        return "lat=\"${COORDINATE_FORMAT.format(location.latitude)}\" lon=\"${COORDINATE_FORMAT.format(location.longitude)}\""
    }

    fun writeBeginTrack(startLocation: Location?) {
        printWriter?.let {
            it.println("<trk>")
            it.println("<name>Umbra track</name>")
            it.println("<extensions><topografix:color>c0c0c0</topografix:color></extensions>")
        }
    }

    fun writeEndTrack(endLocation: Location?) {
        printWriter?.println("</trk>")
    }

    fun writeOpenSegment() {
        printWriter?.println("<trkseg>")
    }

    fun writeCloseSegment() {
        printWriter?.println("</trkseg>")
    }

    fun writeLocation(location: Location) {
        printWriter?.let {
            it.println("<trkpt ${formatLocation(location)}>")
            if (location.hasAltitude()) {
                it.println("<ele>${ELEVATION_FORMAT.format(location.altitude)}</ele>")
            }
            it.println("<time>${StringUtils.formatDateTimeIso8601(location.time)}</time>")
            it.println("</trkpt>")
        }
    }

    companion object {
        private val ELEVATION_FORMAT = NumberFormat.getInstance(Locale.US).apply {
            maximumFractionDigits = 1
            isGroupingUsed = false
        }
        private val COORDINATE_FORMAT = NumberFormat.getInstance(Locale.US).apply {
            maximumFractionDigits = 6
            maximumIntegerDigits = 3
            isGroupingUsed = false
        }
    }
}
