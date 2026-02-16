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
import android.location.LocationManager
import com.google.android.gms.maps.model.LatLng
import org.slf4j.LoggerFactory
import org.unchiujar.umbra2.location.ApproximateLocation
import org.xml.sax.Attributes
import org.xml.sax.Locator
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import java.io.IOException
import java.io.InputStream
import java.util.LinkedList
import java.util.Locale
import javax.xml.parsers.ParserConfigurationException
import javax.xml.parsers.SAXParserFactory

/**
 * Imports GPX file.
 */
class GpxImporter : DefaultHandler() {
    private var locator: Locator? = null
    private var content: String? = null
    private var isInTrackElement = false
    private var trackChildDepth = 0
    private var location: Location? = null
    private var lastLocationInSegment: Location? = null

    @Throws(SAXException::class)
    override fun characters(ch: CharArray, start: Int, length: Int) {
        val newContent = String(ch, start, length)
        content = if (content == null) {
            newContent
        } else {
            content + newContent
        }
    }

    @Throws(SAXException::class)
    override fun startElement(uri: String, localName: String, name: String, attributes: Attributes) {
        if (isInTrackElement) {
            trackChildDepth++
            when (localName) {
                TAG_TRACK -> throw SAXException(createErrorMessage("Invalid GPX. Already inside a track."))
                TAG_TRACK_SEGMENT -> onTrackSegmentElementStart()
                TAG_TRACK_POINT -> onTrackPointElementStart(attributes)
            }
        } else if (localName == TAG_TRACK) {
            isInTrackElement = true
            trackChildDepth = 0
            onTrackElementStart()
        } else if (localName == TAG_WAYPOINT) {
            LOGGER.debug("Waypoint element found with attributes {}", attributes)
            onWaypointStart(attributes)
        }
    }

    @Throws(SAXException::class)
    private fun onWaypointStart(attributes: Attributes) {
        val latitude = attributes.getValue(ATT_LAT)
        val longitude = attributes.getValue(ATT_LON)

        if (latitude == null || longitude == null) {
            throw SAXException(createErrorMessage("Point with no longitude or latitude."))
        }
        val latitudeValue: Double
        val longitudeValue: Double
        try {
            latitudeValue = latitude.toDouble()
            longitudeValue = longitude.toDouble()
        } catch (e: NumberFormatException) {
            throw SAXException(
                createErrorMessage("Unable to parse latitude/longitude: $latitude/$longitude"),
                e
            )
        }

        location = createNewLocation(latitudeValue, longitudeValue, -1L)
    }

    @Throws(SAXException::class)
    override fun endElement(uri: String, localName: String, name: String) {
        LOGGER.debug("End element is {}, uri {}", localName, uri)
        if (localName == TAG_WAYPOINT) {
            onWaypointEnd()
            return
        }

        if (!isInTrackElement) {
            content = null
            return
        }

        when (localName) {
            TAG_TRACK -> {
                onTrackElementEnd()
                isInTrackElement = false
                trackChildDepth = 0
            }
            TAG_NAME -> if (trackChildDepth == 1) onNameElementEnd()
            TAG_DESCRIPTION -> if (trackChildDepth == 1) onDescriptionElementEnd()
            TAG_TRACK_SEGMENT -> onTrackSegmentElementEnd()
            TAG_TRACK_POINT -> onTrackPointElementEnd()
            TAG_ALTITUDE -> onAltitudeElementEnd()
            TAG_TIME -> onTimeElementEnd()
        }
        trackChildDepth--
        content = null
    }

    @Throws(SAXException::class)
    private fun onWaypointEnd() {
        LOGGER.debug("Waypoint done.")
        persistLocation()
    }

    @Throws(SAXException::class)
    private fun persistLocation() {
        LOGGER.debug("Saving location {}", location)
        val currentLocation = location
        if (!isValidLocation(currentLocation)) {
            throw SAXException(createErrorMessage("Invalid location detected: $location"))
        }
        LOCATIONS.add(ApproximateLocation(currentLocation!!))
        lastLocationInSegment = currentLocation
        location = null
    }

    override fun setDocumentLocator(locator: Locator) {
        this.locator = locator
    }

    private fun onTrackElementStart() {
        // NO-OP
    }

    private fun onTrackElementEnd() {
        // NO-OP
    }

    private fun onNameElementEnd() {
        // NO-OP
    }

    private fun onDescriptionElementEnd() {
        // NO-OP
    }

    private fun onTrackSegmentElementStart() {
        location = null
        lastLocationInSegment = null
    }

    private fun onTrackSegmentElementEnd() {
        // Nothing needs to be done
    }

    @Throws(SAXException::class)
    private fun onTrackPointElementStart(attributes: Attributes) {
        if (location != null) {
            throw SAXException(createErrorMessage("Found a track point inside another one."))
        }
        val latitude = attributes.getValue(ATT_LAT)
        val longitude = attributes.getValue(ATT_LON)

        if (latitude == null || longitude == null) {
            throw SAXException(createErrorMessage("Point with no longitude or latitude."))
        }
        val latitudeValue: Double
        val longitudeValue: Double
        try {
            latitudeValue = latitude.toDouble()
            longitudeValue = longitude.toDouble()
        } catch (e: NumberFormatException) {
            throw SAXException(
                createErrorMessage("Unable to parse latitude/longitude: $latitude/$longitude"),
                e
            )
        }
        location = createNewLocation(latitudeValue, longitudeValue, -1L)
    }

    @Throws(SAXException::class)
    private fun onTrackPointElementEnd() {
        persistLocation()
    }

    @Throws(SAXException::class)
    private fun onAltitudeElementEnd() {
        val currentLocation = location
        val currentContent = content
        if (currentLocation == null || currentContent == null) {
            return
        }
        try {
            currentLocation.altitude = currentContent.toDouble()
        } catch (e: NumberFormatException) {
            throw SAXException(createErrorMessage("Unable to parse altitude: $currentContent"), e)
        }
    }

    @Throws(SAXException::class)
    private fun onTimeElementEnd() {
        val currentLocation = location
        val currentContent = content
        if (currentLocation == null || currentContent == null) {
            return
        }

        val time = try {
            StringUtils.getTime(currentContent.trim())
        } catch (e: IllegalArgumentException) {
            throw SAXException(createErrorMessage("Unable to parse time: $currentContent"), e)
        }
        currentLocation.time = time

        val lastLocation = lastLocationInSegment
        if (lastLocation != null && lastLocation.time != 0L) {
            val timeDifference = time - lastLocation.time
            if (timeDifference <= 0) {
                LOGGER.warn("Time difference not positive.")
            } else {
                val speed = lastLocation.distanceTo(currentLocation) * 1000.0f / timeDifference
                currentLocation.speed = speed
            }
            currentLocation.bearing = lastLocation.bearingTo(currentLocation)
        }
    }

    private fun createNewLocation(latitude: Double, longitude: Double, time: Long): Location {
        return Location(LocationManager.GPS_PROVIDER).apply {
            this.latitude = latitude
            this.longitude = longitude
            altitude = 0.0
            this.time = time
            removeAccuracy()
            removeBearing()
            removeSpeed()
        }
    }

    private fun createErrorMessage(message: String): String {
        val currentLocator = locator
        return if (currentLocator == null) {
            message
        } else {
            String.format(
                Locale.US,
                "Parsing error at line: %d column: %d. %s",
                currentLocator.lineNumber,
                currentLocator.columnNumber,
                message
            )
        }
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(GpxImporter::class.java)
        private const val TAG_ALTITUDE = "ele"
        private const val TAG_DESCRIPTION = "desc"
        private const val TAG_NAME = "name"
        private const val TAG_TIME = "time"
        private const val TAG_TRACK = "trk"
        private const val TAG_TRACK_POINT = "trkpt"
        private const val TAG_WAYPOINT = "wpt"
        private const val TAG_TRACK_SEGMENT = "trkseg"
        private const val ATT_LAT = "lat"
        private const val ATT_LON = "lon"

        private val LOCATIONS: MutableList<ApproximateLocation> = LinkedList()

        /**
         * Reads GPS tracks from a GPX file and writes tracks and their coordinates to the database.
         */
        @Throws(ParserConfigurationException::class, SAXException::class, IOException::class)
        fun importGPXFile(inputStream: InputStream): List<ApproximateLocation> {
            val saxParser = SAXParserFactory.newInstance().newSAXParser()
            val gpxImporter = GpxImporter()
            val start = System.currentTimeMillis()
            saxParser.parse(inputStream, gpxImporter)
            val end = System.currentTimeMillis()
            LOGGER.debug("Total import time: {}ms", end - start)
            return LOCATIONS
        }

        fun isValidGeoPoint(latLng: LatLng): Boolean {
            return kotlin.math.abs(latLng.latitude) < 90 && kotlin.math.abs(latLng.longitude) <= 180
        }

        fun isValidLocation(location: Location?): Boolean {
            return location != null && kotlin.math.abs(location.latitude) <= 90 &&
                kotlin.math.abs(location.longitude) <= 180
        }
    }
}
