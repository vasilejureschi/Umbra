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

import android.content.Context
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.database.sqlite.SQLiteStatement
import android.util.Log
import org.unchiujar.umbra2.location.ApproximateLocation
import org.unchiujar.umbra2.utils.LogUtilities.numberLogList

class LocationRecorder(context: Context) : ExploredProvider {
    private val database: SQLiteDatabase
    private val insertStmt: SQLiteStatement

    init {
        val openHelper = OpenHelper(context)
        database = openHelper.writableDatabase
        insertStmt = database.compileStatement(INSERT)
    }

    override fun insert(location: ApproximateLocation): Long {
        insertStmt.bindDouble(1, location.latitude)
        insertStmt.bindDouble(2, location.longitude)
        val index = insertStmt.executeInsert()
        Log.d(
            TAG,
            "${DATABASE_NAME}Inserted latitude and longitude: ${numberLogList(location.latitude, location.longitude)}"
        )
        return index
    }

    override fun insert(locations: List<ApproximateLocation>) {
        val batchInserter = DatabaseUtils.InsertHelper(database, TABLE_NAME)
        val latitudeIndex = batchInserter.getColumnIndex(LATITUDE)
        val longitudeIndex = batchInserter.getColumnIndex(LONGITUDE)

        for (approximateLocation in locations) {
            batchInserter.prepareForInsert()
            batchInserter.bind(latitudeIndex, approximateLocation.latitude)
            batchInserter.bind(longitudeIndex, approximateLocation.longitude)
            batchInserter.execute()
            Log.d(
                TAG,
                "Batch inserted latitude and longitude: ${numberLogList(approximateLocation.latitude, approximateLocation.longitude)}"
            )
        }
        batchInserter.close()
    }

    override fun deleteAll() {
        database.delete(TABLE_NAME, null, null)
    }

    override fun selectAll(): List<ApproximateLocation> {
        val list = ArrayList<ApproximateLocation>()
        val cursor = database.query(
            TABLE_NAME,
            arrayOf(LATITUDE, LONGITUDE),
            null,
            null,
            null,
            null,
            "$LONGITUDE desc"
        )
        Log.d(TAG, "Results obtained: ${cursor.count}")
        if (cursor.moveToFirst()) {
            do {
                val location = ApproximateLocation(DATABASE_PROVIDER)
                location.latitude = cursor.getDouble(0)
                location.longitude = cursor.getDouble(1)
                list.add(location)
            } while (cursor.moveToNext())
        }
        cursor.close()
        return list
    }

    override fun selectVisited(
        upperLeft: ApproximateLocation,
        lowerRight: ApproximateLocation
    ): List<ApproximateLocation> {
        val list = ArrayList<ApproximateLocation>()
        val longitudeMin = upperLeft.longitude
        val latitudeMax = upperLeft.latitude
        val longitudeMax = lowerRight.longitude
        val latitudeMin = lowerRight.latitude

        val condition = "$LONGITUDE >= $longitudeMin AND $LONGITUDE <= $longitudeMax AND $LATITUDE >= $latitudeMin AND $LATITUDE <= $latitudeMax"

        Log.v(TAG, "Select condition is $condition")
        val cursor = database.query(
            TABLE_NAME,
            arrayOf(LATITUDE, LONGITUDE),
            condition,
            null,
            null,
            null,
            "$LATITUDE desc"
        )
        Log.d(TAG, "Results obtained: ${cursor.count}")
        if (cursor.moveToFirst()) {
            do {
                val location = ApproximateLocation(DATABASE_PROVIDER)
                location.latitude = cursor.getDouble(0)
                location.longitude = cursor.getDouble(1)
                Log.v(TAG, "Added to list of results obtained: $location")
                list.add(location)
            } while (cursor.moveToNext())
        }
        cursor.close()
        return list
    }

    private class OpenHelper(context: Context) : SQLiteOpenHelper(
        context,
        DATABASE_NAME,
        null,
        DATABASE_VERSION
    ) {
        override fun onCreate(db: SQLiteDatabase) {
            Log.d(TAG, "Creating database: $TABLE_NAME")
            db.execSQL(
                "CREATE TABLE $TABLE_NAME(id INTEGER PRIMARY KEY, $LATITUDE REAL, $LONGITUDE REAL)"
            )
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (newVersion > oldVersion) {
                db.beginTransaction()
                var success = true
                for (i in oldVersion until newVersion) {
                    val nextVersion = i + 1
                    when (nextVersion) {
                        2 -> {
                            // success = upgradeToVersion2(mDatabase);
                        }
                        3 -> {
                            // success = upgradeToVersion3(mDatabase);
                        }
                    }
                    if (!success) {
                        break
                    }
                }
                if (success) {
                    db.setTransactionSuccessful()
                }
                db.endTransaction()
            } else {
                db.execSQL("DROP TABLE IF EXISTS $TABLE_NAME")
                onCreate(db)
            }
        }
    }

    override fun destroy() {
        // NO-OP
    }

    companion object {
        private val TAG = LocationRecorder::class.java.name
        private const val DATABASE_NAME = "visited.db"
        private const val DATABASE_VERSION = 1
        private const val TABLE_NAME = "coordinates"
        private const val LONGITUDE = "longitude"
        private const val LATITUDE = "latitude"
        private const val DATABASE_PROVIDER = "Visited"
        private const val INSERT = "insert into $TABLE_NAME($LATITUDE,$LONGITUDE) values (?,?)"
    }
}
