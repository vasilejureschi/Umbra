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

package org.unchiujar.umbra2.services

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.PowerManager
import android.os.RemoteException
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.PermissionChecker
import org.slf4j.LoggerFactory
import org.unchiujar.umbra2.R
import org.unchiujar.umbra2.activities.FogOfExplore
import org.unchiujar.umbra2.location.LocationOrder
import java.util.ArrayList

class LocationService : Service() {
    private val messenger = Messenger(IncomingHandler())
    private var powerConnected = false
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action
            if (action == Intent.ACTION_POWER_CONNECTED) {
                LOGGER.debug("Power connected, increasing location frequency update.")
                setOnScreenState()
                powerConnected = true
            } else if (action == Intent.ACTION_POWER_DISCONNECTED) {
                LOGGER.debug("Power disconnected, restoring location frequency update.")
                powerConnected = false
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                @Suppress("DEPRECATION")
                val isScreenOn = pm?.isScreenOn == true
                if (pm != null && !isScreenOn) {
                    setOffScreenState()
                }
            }
        }
    }

    private var notificationManager: NotificationManager? = null
    private var receiverRegistered = false
    private var walking = true
    private val clients = ArrayList<Messenger>()
    private lateinit var locationManager: LocationManager
    private var onScreen = false

    private val fineListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            LOGGER.debug("Sending fine fast location : {}", location)
            sendLocation(location)
            if (!onScreen) {
                restartBackoff()
            }
        }

        override fun onProviderDisabled(provider: String) {
            // NO-OP
        }

        override fun onProviderEnabled(provider: String) {
            // NO-OP
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String, status: Int, extras: android.os.Bundle?) {
            // NO-OP
        }
    }

    private val backoffHandler = Handler(Looper.getMainLooper())
    private var backoffTime = INITIAL_BACKOFF_INTERVAL
    private var backoffStarted = false

    private val startLocationRequests: Runnable = Runnable {
        LOGGER.debug("Location requests started and will be stopped in {} milliseconds", LOCATION_SEARCH_DURATION)
        safeRequestLocationUpdates(if (walking) WALK_UPDATE_INTERVAL else DRIVE_UPDATE_INTERVAL, 0)
        backoffHandler.postDelayed(stopLocationRequest, LOCATION_SEARCH_DURATION)
    }

    private val stopLocationRequest: Runnable = Runnable {
        locationManager.removeUpdates(fineListener)
        if (backoffStarted) {
            backoffHandler.postDelayed(startLocationRequests, backoffTime)
        }
        LOGGER.debug("Location requests stopped and will be started in  {} milliseconds", backoffTime)
        if (backoffTime < MAX_BACKOFF_INTERVAL) {
            backoffTime *= 2
        }
    }

    private fun sendLocation(location: Location) {
        LOGGER.debug("Location changed: {}", location)
        for (i in clients.size - 1 downTo 0) {
            try {
                clients[i].send(Message.obtain(null, MSG_LOCATION_CHANGED, location))
            } catch (e: RemoteException) {
                clients.removeAt(i)
            }
        }

        val message = Message.obtain().apply { obj = location }
        try {
            messenger.send(message)
        } catch (e: RemoteException) {
            LOGGER.error("Error sending location", e)
        }
    }

    override fun onCreate() {
        super.onCreate()
        LOGGER.debug("On create")
        createNotificationChannel()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        LOGGER.debug("Location manager set up.")
        if (!promoteToForeground()) {
            stopSelf()
            return
        }
        setOffScreenState()
        registerPowerReceiver()
        receiverRegistered = true
    }

    private fun promoteToForeground(): Boolean {
        // On API 34+ promoting a service declared with
        // foregroundServiceType="location" throws SecurityException when no
        // location permission is granted yet (e.g. first startup, permission
        // dialog still showing). Never crash the app for it.
        if (!hasLocationPermission()) {
            LOGGER.warn("No location permission, not promoting to foreground service")
            return false
        }
        return try {
            ServiceCompat.startForeground(
                this,
                APPLICATION_ID,
                createNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
            true
        } catch (e: Exception) {
            LOGGER.error("Unable to promote to foreground service", e)
            false
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onDestroy() {
        LOGGER.debug("On destroy")
        super.onDestroy()
        if (receiverRegistered) {
            unregisterReceiver(receiver)
            receiverRegistered = false
        }
        if (::locationManager.isInitialized) {
            locationManager.removeUpdates(fineListener)
        }
        notificationManager?.cancel(APPLICATION_ID)
        LOGGER.debug("Service on destroy called.")
    }

    override fun onUnbind(intent: Intent): Boolean {
        LOGGER.debug("Unbind called.")
        return super.onUnbind(intent)
    }

    private fun displayRunningNotification() {
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()
        notificationManager?.notify(APPLICATION_ID, createNotification())
    }

    private fun createNotification(): Notification {
        val contentTitle = getString(R.string.app_name)
        val running = getString(R.string.running)
        val tickerText = "$contentTitle $running"
        val contentText = "$contentTitle $running"
        val notificationIntent = Intent(this, FogOfExplore::class.java)
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            notificationIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setTicker(tickerText)
            .setWhen(System.currentTimeMillis())
            .setSmallIcon(R.drawable.icon)
            .setContentTitle(contentTitle)
            .setContentText(contentText)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .build()
    }

    private fun setOffScreenState() {
        onScreen = false
        safeRequestLocationUpdates(if (walking) WALK_UPDATE_INTERVAL else DRIVE_UPDATE_INTERVAL, 0)
        restartBackoff()
    }

    private fun setOnScreenState() {
        onScreen = true
        stopBackoff()
        if (hasLocationPermission()) {
            try {
                val network = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                val gps = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                val toSend = gps ?: network
                if (toSend != null) {
                    sendLocation(toSend)
                }
            } catch (e: SecurityException) {
                LOGGER.warn("Missing location permissions for last known location", e)
            }
        } else {
            LOGGER.warn("Missing location permissions for last known location")
        }
        safeRequestLocationUpdates(SCREEN_ON_UPDATE_INTERVAL, SCREEN_ON_UPDATE_DISTANCE)
    }

    private fun restartBackoff() {
        LOGGER.debug("Restarting backoff handler, last backoff time was {}", backoffTime)
        stopBackoff()
        backoffStarted = true
        val actualBackoff = backoffTime * 2
        LOGGER.debug("Initial backoff stop listener request. The updates will be stopped in  {} milliseconds", actualBackoff)
        backoffHandler.postDelayed(stopLocationRequest, actualBackoff)
    }

    private fun stopBackoff() {
        LOGGER.debug("Stopping backoff last backoff time was {}", backoffTime)
        backoffTime = if (walking) WALK_UPDATE_INTERVAL * 2 else DRIVE_UPDATE_INTERVAL * 2
        backoffStarted = false
        LOGGER.debug("Backoff time reset to  {}", backoffTime)
        backoffHandler.removeCallbacks(startLocationRequests)
        backoffHandler.removeCallbacks(stopLocationRequest)
    }

    override fun onBind(intent: Intent): IBinder {
        return messenger.binder
    }

    private fun registerPowerReceiver() {
        val filter = IntentFilter().apply {
            addAction("android.intent.action.ACTION_POWER_CONNECTED")
            addAction("android.intent.action.ACTION_POWER_DISCONNECTED")
        }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private inner class IncomingHandler : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            LOGGER.debug("Message received: {}", msg.what)
            when (msg.what) {
                MSG_WALK -> {
                    LOGGER.debug("Walk message received.")
                    walking = true
                }
                MSG_DRIVE -> {
                    LOGGER.debug("Drive message received.")
                    walking = false
                }
                MSG_UNREGISTER_CLIENT -> {
                    clients.remove(msg.replyTo)
                }
                MSG_UNREGISTER_INTERFACE -> {
                    clients.remove(msg.replyTo)
                    LOGGER.debug("Setting the service to off screen state.")
                    if (!powerConnected) {
                        setOffScreenState()
                    }
                }
                MSG_REGISTER_INTERFACE -> {
                    LOGGER.debug("Setting the service to on screen state.")
                    if (!powerConnected) {
                        setOnScreenState()
                    }
                }
                MSG_REGISTER_CLIENT -> {
                    LOGGER.debug("Registering new client.")
                    clients.add(msg.replyTo)
                }
                MSG_SHOW_NOTIFICATION -> {
                    LOGGER.debug("Showing notification")
                    displayRunningNotification()
                }
                MSG_HIDE_NOTIFICATION -> {
                    LOGGER.debug("Hiding notification")
                    if (Build.VERSION.SDK_INT >= 26) {
                        promoteToForeground()
                    } else {
                        notificationManager?.cancelAll()
                    }
                }
                else -> super.handleMessage(msg)
            }
        }
    }

    private fun createNotificationChannel() {
        if (notificationManager == null) {
            notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        }
        val manager = notificationManager ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                getString(R.string.app_name),
                IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.running)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun safeRequestLocationUpdates(intervalMillis: Long, distanceMeters: Long) {
        if (!hasLocationPermission()) {
            LOGGER.warn("Missing location permissions")
            return
        }
        try {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                intervalMillis,
                distanceMeters.toFloat(),
                fineListener
            )
        } catch (e: SecurityException) {
            LOGGER.warn("Missing location permissions", e)
        } catch (e: IllegalArgumentException) {
            LOGGER.warn("GPS provider unavailable", e)
        }
    }

    private fun hasLocationPermission(): Boolean {
        return PermissionChecker.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PermissionChecker.PERMISSION_GRANTED ||
            PermissionChecker.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PermissionChecker.PERMISSION_GRANTED
    }

    companion object {
        const val MOVEMENT_UPDATE = "org.unchiujar.umbra.MOVEMENT_UPDATE"
        const val LATITUDE = "org.unchiujar.umbra.LocationService.LATITUDE"
        const val LONGITUDE = "org.unchiujar.umbra.LocationService.LONGITUDE"
        const val ACCURACY = "org.unchiujar.umbra.LocationService.ACCURACY"
        const val MSG_REGISTER_CLIENT = 1
        const val MSG_UNREGISTER_CLIENT = 2
        const val MSG_UNREGISTER_INTERFACE = 4
        const val MSG_REGISTER_INTERFACE = 5
        const val MSG_WALK = 6
        const val MSG_DRIVE = 7
        const val MSG_SHOW_NOTIFICATION = 8
        const val MSG_HIDE_NOTIFICATION = 9
        const val MSG_LOCATION_CHANGED = 9000
        const val POWER_EVENT = "org.unchiujar.services.LocationService.POWER_EVENT"

        private const val MAX_BACKOFF_INTERVAL = 10 * 60 * 1000L
        private const val APPLICATION_ID = 1241241
        private const val NOTIFICATION_CHANNEL_ID = "location_service"
        private const val FLAG_IMMUTABLE = 0x04000000
        private const val IMPORTANCE_LOW = 2

        private val LOGGER = LoggerFactory.getLogger(LocationService::class.java)

        private const val SCREEN_ON_UPDATE_INTERVAL = 1000L
        private const val SCREEN_ON_UPDATE_DISTANCE = 1L
        private const val LOCATION_SEARCH_DURATION = 30 * 1000L

        private val WALK_UPDATE_INTERVAL = (LocationOrder.METERS_RADIUS * 4 / 1.3 * 1000).toLong() / 2
        private val DRIVE_UPDATE_INTERVAL = (LocationOrder.METERS_RADIUS * 4 / 13 * 1000).toLong() / 2
        private val INITIAL_BACKOFF_INTERVAL = WALK_UPDATE_INTERVAL * 2
    }
}
