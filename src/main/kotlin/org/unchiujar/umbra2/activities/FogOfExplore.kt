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

package org.unchiujar.umbra2.activities

import android.Manifest
import android.app.AlertDialog
import android.app.Dialog
import android.app.ProgressDialog
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.preference.PreferenceManager
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.TileOverlay
import com.google.android.gms.maps.model.TileOverlayOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import org.unchiujar.umbra2.R
import org.unchiujar.umbra2.backend.ExploredProvider
import org.unchiujar.umbra2.databinding.MainBinding
import org.unchiujar.umbra2.io.GpxImporter
import org.unchiujar.umbra2.overlays.CustomUrlProvider
import org.unchiujar.umbra2.overlays.ExploredTileProvider
import org.unchiujar.umbra2.services.LocationService
import org.unchiujar.umbra2.testing.UmbraIdling
import org.unchiujar.umbra2.testing.UmbraTestHooks
import org.xml.sax.SAXException
import java.io.IOException
import javax.xml.parsers.ParserConfigurationException

class FogOfExplore : AppCompatActivity(), OnMapReadyCallback {
    private lateinit var binding: MainBinding
    private lateinit var settings: SharedPreferences
    private var loadProgress: ProgressDialog? = null
    private lateinit var locationServiceIntent: Intent
    private lateinit var recorder: ExploredProvider
    private var drive = false
    private var notificationEnabled = false
    private var service: Messenger? = null
    private var isBound = false
    private val messenger = Messenger(IncomingHandler())
    private var map: GoogleMap? = null
    private var overlaySwitch = false
    private var mapOverlay: TileOverlayOptions? = null
    private var provider: ExploredTileProvider? = null
    private var topOverlay: TileOverlay? = null
    private var bottomOverlay: TileOverlay? = null
    private var menu: Menu? = null
    private var restoredLat: Double? = null
    private var restoredLong: Double? = null
    private var restoredZoom: Float? = null
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var locationCallback: LocationCallback? = null
    private var locationRequest: LocationRequest? = null
    private var currentLat = 0.0
    private var currentLong = 0.0
    private var currentAccuracy = 0.0

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        LOGGER.debug("Settings changed {} key {}", settings, key)
        drive = settings.getBoolean(Preferences.DRIVE_MODE, false)
        notificationEnabled = settings.getBoolean(Preferences.NOTIFICATION, true)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(className: ComponentName, binder: IBinder) {
            service = Messenger(binder)
            LOGGER.debug("Location service attached.")
            sendMessage(LocationService.MSG_REGISTER_CLIENT)
            sendMessage(LocationService.MSG_REGISTER_INTERFACE)
            sendMessage(if (drive) LocationService.MSG_DRIVE else LocationService.MSG_WALK)
            sendMessage(
                if (notificationEnabled) LocationService.MSG_SHOW_NOTIFICATION
                else LocationService.MSG_HIDE_NOTIFICATION
            )
            isBound = true
        }

        override fun onServiceDisconnected(className: ComponentName) {
            service = null
            isBound = false
            LOGGER.debug("Disconnected from location service")
        }
    }

    private val cameraListener = GoogleMap.OnCameraIdleListener {
        updateExplored()
        wiggleLayers()
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        ) {
            enableMyLocationIfPermitted()
            configureInitialCamera()
            startLocationUpdates()
        }
    }

    private val backgroundLocationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        LOGGER.debug("Background location permission result received")
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        LOGGER.debug("Notification permission result received")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = PreferenceManager.getDefaultSharedPreferences(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        loadProgress = ProgressDialog.show(this, "", "Loading. Please wait...", true)
        settings.registerOnSharedPreferenceChangeListener(prefListener)

        binding = MainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        binding.toolbar.setLogo(R.drawable.icon)
        binding.checkFullscreen.setOnClickListener { disableFullscreen(it) }

        val mapFragment = supportFragmentManager.findFragmentById(R.id.map) as? SupportMapFragment
        if (!UmbraTestHooks.skipMapInit) {
            mapFragment?.getMapAsync(this)
        }

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        locationServiceIntent = Intent(this, LocationService::class.java).apply {
            action = SERVICE_INTENT_NAME
        }
        if (!UmbraTestHooks.skipLocationService) {
            ContextCompat.startForegroundService(this, locationServiceIntent)
        }

        ensureNotificationPermission()

        recorder = (application as UmbraApplication).cache
        checkConnectivity()
        if (!UmbraTestHooks.skipRateDialog) {
            askForStars()
        }
    }

    override fun onMapReady(googleMap: GoogleMap) {
        map = googleMap
        map?.apply {
            mapType = GoogleMap.MAP_TYPE_NONE
            uiSettings.isZoomControlsEnabled = false
            uiSettings.isCompassEnabled = false
            setOnCameraIdleListener(cameraListener)
        }
        enableMyLocationIfPermitted()
        configureInitialCamera()
        if (!UmbraTestHooks.skipLocationUpdates) {
            startLocationUpdates()
        }
    }

    private fun configureInitialCamera() {
        if (UmbraTestHooks.skipLocationUpdates) {
            return
        }
        val currentMap = map ?: return
        if (restoredLat != null && restoredLong != null && restoredZoom != null) {
            val cameraPosition = CameraPosition.Builder()
                .zoom(restoredZoom!!)
                .target(LatLng(restoredLat!!, restoredLong!!))
                .build()
            currentMap.animateCamera(CameraUpdateFactory.newCameraPosition(cameraPosition))
            return
        }
        if (!hasLocationPermission()) {
            return
        }
        fusedLocationClient.lastLocation.addOnSuccessListener(this) { location ->
            if (location != null) {
                currentMap.animateCamera(
                    CameraUpdateFactory.newLatLngZoom(
                        LatLng(location.latitude, location.longitude),
                        INITIAL_ZOOM.toFloat()
                    )
                )
            }
        }
    }

    private fun enableMyLocationIfPermitted() {
        val currentMap = map ?: return
        if (hasLocationPermission()) {
            currentMap.isMyLocationEnabled = true
            if (UmbraTestHooks.skipLocationUpdates) {
                return
            }
            requestBackgroundLocationPermissionIfNeeded()
            startLocationUpdates()
        } else {
            requestLocationPermissions()
        }
    }

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun requestLocationPermissions() {
        locationPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    private fun requestBackgroundLocationPermissionIfNeeded() {
        if (android.os.Build.VERSION.SDK_INT < 29) {
            return
        }
        val permission = "android.permission.ACCESS_BACKGROUND_LOCATION"
        if (ContextCompat.checkSelfPermission(this, permission) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        backgroundLocationPermissionLauncher.launch(permission)
    }

    private fun ensureNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT < 33) {
            return
        }
        val permission = "android.permission.POST_NOTIFICATIONS"
        if (ContextCompat.checkSelfPermission(this, permission) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        notificationPermissionLauncher.launch(permission)
    }

    private fun askForStars() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val bugMeNot = prefs.getBoolean(getString(R.string.prefs_bug_me_not), false)
        if (bugMeNot) {
            return
        }
        val launches = prefs.getInt(getString(R.string.prefs_number_of_launches), 0)
        if (launches < RATE_ME_MINIMUM_LAUNCHES) {
            prefs.edit {
                putInt(getString(R.string.prefs_number_of_launches), launches + 1)
            }
            return
        }

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.rate_umbra))
            .setMessage(getString(R.string.rate_umbra_message))
            .setNegativeButton(getString(R.string.bug_me_not)) { _, _ ->
                prefs.edit {
                    putBoolean(getString(R.string.prefs_bug_me_not), true)
                }
            }
            .setNeutralButton(getString(R.string.remind_later)) { _, _ ->
                prefs.edit {
                    putInt(getString(R.string.prefs_number_of_launches), 0)
                }
            }
            .setPositiveButton(getString(R.string.rate)) { _, _ ->
                prefs.edit {
                    putBoolean(getString(R.string.prefs_bug_me_not), true)
                }
                val uri = Uri.parse("market://details?id=$packageName")
                val goToMarket = Intent(Intent.ACTION_VIEW, uri)
                LOGGER.debug("Created rate intent {}", goToMarket)
                try {
                    startActivity(goToMarket)
                } catch (e: Exception) {
                    startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("http://play.google.com/store/apps/details?id=$packageName")
                        )
                    )
                }
            }
            .create()
            .show()
    }

    private fun loadFileFromIntent() {
        val data = intent?.data ?: return
        LOGGER.debug("File URI is {}", data)

        UmbraIdling.increment()

        val progress = ProgressDialog(this).apply {
            setCancelable(false)
            setProgressStyle(ProgressDialog.STYLE_SPINNER)
            setMessage(getString(R.string.importing_locations))
            show()
        }

        lifecycleScope.launch(Dispatchers.IO) {
            val cache = (application as UmbraApplication).cache
            try {
                val inputStream = if (data.scheme.equals(ContentResolver.SCHEME_CONTENT, true)) {
                    contentResolver.openInputStream(data)
                } else {
                    contentResolver.openInputStream(data)
                }
                inputStream?.use {
                    cache.insert(GpxImporter.importGPXFile(it))
                }
            } catch (e: ParserConfigurationException) {
                LOGGER.error("Error parsing file", e)
            } catch (e: SAXException) {
                LOGGER.error("Error parsing file", e)
            } catch (e: IOException) {
                LOGGER.error("Error reading file", e)
            } finally {
                withContext(Dispatchers.Main) {
                    progress.dismiss()
                }
                UmbraIdling.decrement()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        restoredLat = savedInstanceState.getDouble(BUNDLE_LATITUDE)
        restoredLong = savedInstanceState.getDouble(BUNDLE_LONGITUDE)
        restoredZoom = savedInstanceState.getFloat(BUNDLE_ZOOM)
        currentAccuracy = savedInstanceState.getDouble(BUNDLE_ACCURACY)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putDouble(BUNDLE_ACCURACY, currentAccuracy)
        outState.putDouble(BUNDLE_LATITUDE, currentLat)
        outState.putDouble(BUNDLE_LONGITUDE, currentLong)
        map?.let {
            outState.putFloat(BUNDLE_ZOOM, it.cameraPosition.zoom)
        }
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        LOGGER.debug("onStart completed: Activity started")
    }

    override fun onResume() {
        super.onResume()
        configureToolbar()
        loadFileFromIntent()
        map?.setOnCameraIdleListener(cameraListener)
        loadProgress?.cancel()
        LOGGER.debug("onResume completed.")
        doBindService()
        if (!UmbraTestHooks.skipLocationUpdates) {
            startLocationUpdates()
        }

        val currentMap = map ?: return
        currentMap.clear()

        val tilesUrl = PreferenceManager.getDefaultSharedPreferences(this)
            .getString(TILE_SOURCE, "http://otile2.mqcdn.com/tiles/1.0.0/map/{z}/{x}/{y}.png")
        val urlProvider = CustomUrlProvider(ExploredTileProvider.TILE_SIZE, ExploredTileProvider.TILE_SIZE, tilesUrl!!)
        mapOverlay = TileOverlayOptions().tileProvider(urlProvider).zIndex(MIDDLE.toFloat())
        currentMap.addTileOverlay(mapOverlay!!)

        val opts = TileOverlayOptions()
        val exploredProvider = ExploredTileProvider(this)
        provider = exploredProvider
        opts.fadeIn(false).tileProvider(exploredProvider).zIndex(FRONT.toFloat())
        topOverlay = currentMap.addTileOverlay(opts)

        val backOpts = TileOverlayOptions()
        backOpts.fadeIn(false).tileProvider(exploredProvider).zIndex(BACK.toFloat())
        bottomOverlay = currentMap.addTileOverlay(backOpts)

        redrawOverlay()

        if (isBound) {
            sendMessage(if (drive) LocationService.MSG_DRIVE else LocationService.MSG_WALK)
            sendMessage(
                if (notificationEnabled) LocationService.MSG_SHOW_NOTIFICATION
                else LocationService.MSG_HIDE_NOTIFICATION
            )
        }
    }

    private fun configureToolbar() {
        val fullScreen = PreferenceManager.getDefaultSharedPreferences(this)
            .getBoolean(Preferences.FULLSCREEN, false)
        binding.toolbar.visibility = if (fullScreen) View.GONE else View.VISIBLE
        binding.checkFullscreen.visibility = if (fullScreen) View.VISIBLE else View.GONE
    }

    private fun configureToolbarOnFullscreenChange(action: Int) {
        // NO-OP: toolbar visibility handles fullscreen layout
    }

    fun disableFullscreen(view: View) {
        view.visibility = View.GONE
        PreferenceManager.getDefaultSharedPreferences(this).edit {
            putBoolean(Preferences.FULLSCREEN, false)
        }
        binding.toolbar.visibility = View.VISIBLE
    }

    override fun onPause() {
        super.onPause()
        stopLocationUpdates()
        doUnbindService()
        LOGGER.debug("onPause completed.")
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        val result = super.onCreateOptionsMenu(menu)
        val inflater: MenuInflater = menuInflater
        inflater.inflate(R.menu.main, menu)
        this.menu = menu
        configureToolbar()
        return result
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.help -> {
                LOGGER.debug("Showing help...")
                startActivity(Intent(this, Help::class.java))
                true
            }
            R.id.exit -> {
                LOGGER.debug("Exit requested...")
                doUnbindService()
                stopService(locationServiceIntent)
                recorder.destroy()
                finish()
                true
            }
            R.id.settings -> {
                startActivity(Intent(this, Preferences::class.java))
                true
            }
            R.id.share_app -> {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    putExtra(Intent.EXTRA_TEXT, getString(R.string.share_app_text))
                    type = "text/plain"
                }
                startActivity(sendIntent)
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun redrawOverlay() {
        updateExplored()
        if (!overlaySwitch) {
            bottomOverlay?.zIndex = FRONT.toFloat()
            topOverlay?.zIndex = BACK.toFloat()
            topOverlay?.clearTileCache()
        } else {
            topOverlay?.zIndex = FRONT.toFloat()
            bottomOverlay?.zIndex = BACK.toFloat()
            bottomOverlay?.clearTileCache()
        }
        overlaySwitch = !overlaySwitch
    }

    private fun wiggleLayers() {
        if (overlaySwitch) {
            bottomOverlay?.zIndex = FRONT.toFloat()
            mapOverlay?.zIndex(MIDDLE.toFloat())
            topOverlay?.zIndex = BACK.toFloat()
        } else {
            topOverlay?.zIndex = FRONT.toFloat()
            mapOverlay?.zIndex(MIDDLE.toFloat())
            bottomOverlay?.zIndex = BACK.toFloat()
        }
    }

    private fun updateExplored() {
        val currentMap = map ?: return
        val currentProvider = provider ?: return
        currentProvider.setExplored(recorder.selectAll(), currentMap.cameraPosition.zoom.toInt())
    }

    private fun startLocationUpdates() {
        if (!hasLocationPermission()) {
            return
        }
        if (locationCallback == null) {
            locationCallback = object : LocationCallback() {
                override fun onLocationResult(locationResult: LocationResult) {
                    val location = locationResult.lastLocation ?: return
                    val updateCamera = PreferenceManager.getDefaultSharedPreferences(this@FogOfExplore)
                        .getBoolean(Preferences.ANIMATE, false)
                    if (updateCamera) {
                        val cameraPosition = map?.cameraPosition ?: return
                        val cameraUpdate = CameraUpdateFactory.newCameraPosition(
                            CameraPosition(
                                LatLng(location.latitude, location.longitude),
                                cameraPosition.zoom,
                                cameraPosition.tilt,
                                cameraPosition.bearing
                            )
                        )
                        map?.animateCamera(cameraUpdate)
                    }
                }
            }
        }
        if (locationRequest == null) {
            locationRequest = LocationRequest.Builder(
                Priority.PRIORITY_HIGH_ACCURACY,
                2000L
            )
                .setMinUpdateIntervalMillis(1000L)
                .build()
        }
        val callback = locationCallback ?: return
        val request = locationRequest ?: return
        fusedLocationClient.requestLocationUpdates(request, callback, mainLooper)
    }

    private fun stopLocationUpdates() {
        locationCallback?.let { callback ->
            fusedLocationClient.removeLocationUpdates(callback)
        }
    }

    private fun checkConnectivity() {
        val isGPS = (getSystemService(LOCATION_SERVICE) as LocationManager)
            .isProviderEnabled(LocationManager.GPS_PROVIDER)
        if (!isGPS) {
            createGPSDialog().show()
        }
        displayConnectivityWarning()
    }

    private fun displayConnectivityWarning() {
        @Suppress("DEPRECATION")
        val networkInfo = (getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).activeNetworkInfo
        val connected = networkInfo != null && networkInfo.isConnected
        if (!connected) {
            Toast.makeText(applicationContext, R.string.connectivity_warning, Toast.LENGTH_LONG).show()
        }
    }

    private fun createGPSDialog(): Dialog {
        val builder = AlertDialog.Builder(this)
        builder.setMessage(R.string.gps_dialog).setCancelable(false)

        val alert = builder.create()
        alert.setButton(
            Dialog.BUTTON_POSITIVE,
            getString(R.string.start_gps_btn)
        ) { _, _ ->
            alert.dismiss()
            startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        }

        alert.setButton(
            Dialog.BUTTON_NEGATIVE,
            getString(R.string.continue_no_gps)
        ) { _, _ ->
            alert.dismiss()
        }
        return alert
    }

    private fun doBindService() {
        if (UmbraTestHooks.skipLocationService) {
            return
        }
        bindService(locationServiceIntent, connection, Context.BIND_AUTO_CREATE)
        LOGGER.debug("Binding to location service")
    }

    private fun doUnbindService() {
        if (!isBound) {
            return
        }
        service?.let {
            sendMessage(LocationService.MSG_UNREGISTER_INTERFACE)
        }
        unbindService(connection)
        LOGGER.debug("Unbinding map from location service.")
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

    private inner class IncomingHandler : android.os.Handler() {
        override fun handleMessage(msg: Message) {
            when (msg.what) {
                LocationService.MSG_LOCATION_CHANGED -> {
                    val location = msg.obj as? Location
                    if (location == null) {
                        LOGGER.debug("Null object received")
                    } else {
                        LOGGER.debug(location.toString())
                        currentLat = location.latitude
                        currentLong = location.longitude
                        currentAccuracy = location.accuracy.toDouble()
                        redrawOverlay()
                    }
                }
                else -> super.handleMessage(msg)
            }
        }
    }

    companion object {
        const val FRONT = Int.MAX_VALUE
        const val BACK = 0
        const val MIDDLE = Int.MAX_VALUE / 2
        const val TILE_SOURCE = "org.unchiujar.umbra.settings.tile_source"
        const val SERVICE_INTENT_NAME = "org.unchiujar.umbra2.LocationService"

        private const val INITIAL_ZOOM = 17
        private const val BUNDLE_ACCURACY = "org.unchiujar.umbra.accuracy"
        private const val BUNDLE_LATITUDE = "org.unchiujar.umbra.latitude"
        private const val BUNDLE_LONGITUDE = "org.unchiujar.umbra.longitude"
        private const val BUNDLE_ZOOM = "org.unchiujar.umbra.zoom"
        private const val RATE_ME_MINIMUM_LAUNCHES = 4

        private val LOGGER = LoggerFactory.getLogger(FogOfExplore::class.java)
    }
}
