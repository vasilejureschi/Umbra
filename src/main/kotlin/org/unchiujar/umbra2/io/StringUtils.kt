package org.unchiujar.umbra2.io

import android.content.Context
import android.text.Spanned
import android.text.TextUtils
import android.text.format.DateUtils
import androidx.core.text.HtmlCompat
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.TimeZone
import java.util.regex.Pattern

/*
 * Copyright 2008 Google Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the
 * License for the specific language governing permissions and limitations under
 * the License.
 */

/**
 * Various string manipulation methods.
 */
object StringUtils {
    private val iso8601DateTimeFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
    private val iso8601Base = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss")
    private val iso8601Extras = Pattern.compile("^(\\.\\d+)?(?:Z|([+-])(\\d{2}):(\\d{2}))?$")

    init {
        iso8601DateTimeFormat.timeZone = TimeZone.getTimeZone("UTC")
        iso8601Base.timeZone = TimeZone.getTimeZone("UTC")
    }

    /**
     * Formats the date and time based on user's phone date/time preferences.
     */
    fun formatDateTime(context: Context, time: Long): String {
        return android.text.format.DateFormat.getDateFormat(context).format(time) + " " +
            DateUtils.formatDateTime(context, time, DateUtils.FORMAT_SHOW_TIME)
    }

    /**
     * Formats the relative date and time based on user's phone date/time preferences.
     */
    fun formatRelativeDateTime(context: Context, time: Long): String {
        val now = Calendar.getInstance().timeInMillis
        return if (now - time > DateUtils.WEEK_IN_MILLIS) {
            formatDateTime(context, time)
        } else {
            DateUtils.getRelativeTimeSpanString(
                time,
                now,
                DateUtils.MINUTE_IN_MILLIS,
                DateUtils.FORMAT_ABBREV_RELATIVE
            ).toString()
        }
    }

    /**
     * Formats the time using the ISO 8601 date time format with fractional seconds in UTC time zone.
     */
    fun formatDateTimeIso8601(time: Long): String {
        return iso8601DateTimeFormat.format(time)
    }

    /**
     * Formats the elapsed timed in the form "MM:SS" or "H:MM:SS".
     */
    fun formatElapsedTime(time: Long): String {
        return DateUtils.formatElapsedTime(time / 1000)
    }

    /**
     * Formats the elapsed time in the form "H:MM:SS".
     */
    fun formatElapsedTimeWithHour(time: Long): String {
        val value = formatElapsedTime(time)
        return if (TextUtils.split(value, ":").size == 2) {
            "0:$value"
        } else {
            value
        }
    }

    /**
     * Formats the given text as a XML CDATA element.
     */
    fun formatCData(text: String): String {
        val escaped = text.replace("]]>", "]]]]><![CDATA[>")
        return "<![CDATA[$escaped]]>"
    }

    /**
     * Gets the time, in milliseconds, from an XML date time string.
     */
    fun getTime(xmlDateTime: String): Long {
        val position = ParsePosition(0)
        val date: Date = iso8601Base.parse(xmlDateTime, position)
            ?: throw IllegalArgumentException(
                "Invalid XML dateTime value: $xmlDateTime (at position ${position.errorIndex})"
            )

        val matcher = iso8601Extras.matcher(xmlDateTime.substring(position.index))
        if (!matcher.matches()) {
            throw IllegalArgumentException("Invalid XML dateTime value: $xmlDateTime")
        }

        var time = date.time
        val fractional = matcher.group(1)
        if (fractional != null) {
            val fractionalSeconds = fractional.toFloat()
            val fractionalMillis = (fractionalSeconds * 1000.0f).toLong()
            time += fractionalMillis
        }

        val sign = matcher.group(2)
        val offsetHoursStr = matcher.group(3)
        val offsetMinsStr = matcher.group(4)
        if (sign != null && offsetHoursStr != null && offsetMinsStr != null) {
            val plusSign = sign == "+"
            val offsetHours = offsetHoursStr.toInt()
            val offsetMins = offsetMinsStr.toInt()

            if (offsetHours > 14 || offsetMins > 59) {
                throw IllegalArgumentException("Bad timezone: $xmlDateTime")
            }

            val totalOffsetMillis = (offsetMins + offsetHours * 60L) * 60000L
            time = if (plusSign) {
                time - totalOffsetMillis
            } else {
                time + totalOffsetMillis
            }
        }
        return time
    }

    /**
     * Gets the time as an array of three integers.
     */
    fun getTimeParts(time: Long): IntArray {
        if (time < 0) {
            val parts = getTimeParts(time * -1)
            parts[0] *= -1
            parts[1] *= -1
            parts[2] *= -1
            return parts
        }
        val parts = IntArray(3)
        val seconds = time / 1000
        parts[0] = (seconds % 60).toInt()
        val minutes = (seconds / 60).toInt()
        parts[1] = minutes % 60
        parts[2] = minutes / 60
        return parts
    }

    /**
     * Gets the html.
     */
    fun getHtml(context: Context, resId: Int, vararg formatArgs: Any): Spanned {
        val args = Array(formatArgs.size) { index ->
            val url = context.getString(formatArgs[index] as Int)
            " <a href='$url'>$url</a> "
        }
        return HtmlCompat.fromHtml(
            context.getString(resId, *args),
            HtmlCompat.FROM_HTML_MODE_LEGACY
        )
    }
}
