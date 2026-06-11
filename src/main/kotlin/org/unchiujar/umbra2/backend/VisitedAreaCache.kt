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

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.location.Location
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import org.slf4j.LoggerFactory
import org.unchiujar.umbra2.activities.FogOfExplore
import org.unchiujar.umbra2.location.ApproximateLocation
import org.unchiujar.umbra2.location.LocationOrder
import org.unchiujar.umbra2.services.LocationService
import org.unchiujar.umbra2.testing.UmbraTestHooks
import java.util.Collections
import java.util.SortedSet
import java.util.Timer
import java.util.TimerTask
import java.util.TreeSet

class VisitedAreaCache(private val context: Context) : ExploredProvider {
    private var previousSize = 0
    private val updateTimer: Timer
    private var dirty = false

    private val locations = TreeSet<ApproximateLocation>(LocationOrder())
    private val newLocations: SortedSet<ApproximateLocation> =
        Collections.synchronizedSortedSet(TreeSet<ApproximateLocation>(LocationOrder()))

    private var cached = false
    private val locationServiceIntent = Intent(context, LocationService::class.java).apply {
        action = FogOfExplore.SERVICE_INTENT_NAME
    }
    private val recorder = LocationRecorder(context)

    private var service: Messenger? = null
    private var isBound = false
    private val messenger = Messenger(IncomingHandler(Handler(Looper.getMainLooper())))
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(className: ComponentName, service: IBinder) {
            this@VisitedAreaCache.service = Messenger(service)
            LOGGER.debug("Client Attached.")
            sendMessage(LocationService.MSG_REGISTER_CLIENT)
        }

        override fun onServiceDisconnected(className: ComponentName) {
            service = null
            LOGGER.debug("Disconnected from location service")
        }
    }

    init {
        val updateDb = object : TimerTask() {
            override fun run() {
                if (dirty) {
                    LOGGER.debug("Updating database with  {} new locations ", newLocations.size)
                    for (location in newLocations) {
                        recorder.insert(location)
                    }
                    LOGGER.debug("Database update completed.")
                    dirty = false
                    newLocations.clear()
                } else {
                    LOGGER.debug("No new location added, no update needed.")
                }
            }
        }
        updateTimer = Timer().apply {
            schedule(updateDb, UPDATE_INTERVAL, UPDATE_INTERVAL)
        }
        doBindService()
    }

    override fun destroy() {
        updateTimer.cancel()
        doUnbindService()
    }

    override fun deleteAll() {
        locations.clear()
    }

    @Synchronized
    override fun insert(location: ApproximateLocation): Long {
        locations.add(location)
        if (locations.size != previousSize) {
            newLocations.add(location)
            LOGGER.debug("Unsaved locations: {}", newLocations.size)
            dirty = true
            previousSize = locations.size
        }
        return previousSize.toLong()
    }

    @Synchronized
    override fun insert(locations: List<ApproximateLocation>) {
        for (location in locations) {
            insert(location)
        }
    }

    override fun selectAll(): List<ApproximateLocation> {
        cacheDatabaseInMemory()
        return ArrayList(locations)
    }

    private fun cacheDatabaseInMemory() {
        if (!cached) {
            LOGGER.debug("Loading all visited points form database...")
            locations.addAll(recorder.selectAll())
            cached = true
            LOGGER.debug("Loaded {} points", locations.size)
        }
    }

    override fun selectVisited(
        upperLeft: ApproximateLocation,
        bottomRight: ApproximateLocation
    ): List<ApproximateLocation> {
        cacheDatabaseInMemory()
        val visited = ArrayList(locations.subSet(upperLeft, bottomRight))
        LOGGER.debug("Returning {}  cached results", visited.size)
        return visited
    }

    private inner class IncomingHandler(handler: Handler) : Handler(handler.looper) {
        override fun handleMessage(msg: Message) {
            when (msg.what) {
                9000 -> {
                    val location = msg.obj as? Location
                    if (location != null) {
                        LOGGER.debug("Location received", location)
                        if (location.accuracy < LocationOrder.METERS_RADIUS / 2) {
                            val size = insert(ApproximateLocation(location))
                            LOGGER.debug("New tree size is {}", size)
                        }
                    } else {
                        LOGGER.debug("@@@@ Null object received")
                    }
                }
                else -> super.handleMessage(msg)
            }
        }
    }

    private fun doBindService() {
        if (UmbraTestHooks.skipLocationService) {
            LOGGER.debug("Skipping location service bind for tests")
            return
        }
        context.bindService(locationServiceIntent, connection, Context.BIND_AUTO_CREATE)
        isBound = true
        LOGGER.debug("Binding to location service")
    }

    private fun doUnbindService() {
        if (isBound) {
            service?.let {
                sendMessage(LocationService.MSG_UNREGISTER_CLIENT)
            }
            context.unbindService(connection)
            isBound = false
            LOGGER.debug("Unbinding cache from location service.")
        }
    }

    private fun sendMessage(message: Int) {
        try {
            val msg = Message.obtain(null, message).apply {
                replyTo = messenger
            }
            service?.send(msg)
        } catch (e: RemoteException) {
            // NO-OP
        }
    }

    companion object {
        private const val UPDATE_INTERVAL = 10 * 1000L
        private val LOGGER = LoggerFactory.getLogger(VisitedAreaCache::class.java)
    }
}
