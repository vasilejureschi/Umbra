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
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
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
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.os.SystemClock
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
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.slf4j.LoggerFactory
import com.google.maps.android.PolyUtil
import org.unchiujar.umbra2.R
import org.unchiujar.umbra2.backend.ExploredProvider
import org.unchiujar.umbra2.backend.NominatimClient
import org.unchiujar.umbra2.databinding.MainBinding
import org.unchiujar.umbra2.io.GpxImporter
import org.unchiujar.umbra2.location.ApproximateLocation
import org.unchiujar.umbra2.location.LocationOrder
import org.unchiujar.umbra2.overlays.CustomUrlProvider
import org.unchiujar.umbra2.overlays.ExploredTileProvider
import org.unchiujar.umbra2.overlays.HttpTileProvider
import org.unchiujar.umbra2.overlays.OsmExploredTileProvider
import org.unchiujar.umbra2.services.LocationService
import org.unchiujar.umbra2.testing.UmbraIdling
import org.unchiujar.umbra2.testing.UmbraTestHooks
import org.xml.sax.SAXException
import java.io.IOException
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import javax.xml.parsers.ParserConfigurationException
import kotlin.math.abs
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.TilesOverlay
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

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
    private val useGoogleMaps = false
    private var map: GoogleMap? = null
    private var mapView: MapView? = null
    private var overlaySwitch = false
    private var mapOverlay: TileOverlayOptions? = null
    private var provider: ExploredTileProvider? = null
    private var topOverlay: TileOverlay? = null
    private var bottomOverlay: TileOverlay? = null
    private var osmOverlayFront: TilesOverlay? = null
    private var osmOverlayBack: TilesOverlay? = null
    private var osmTileProviderFront: OsmExploredTileProvider? = null
    private var osmTileProviderBack: OsmExploredTileProvider? = null
    private var osmProviderFront: ExploredTileProvider? = null
    private var osmProviderBack: ExploredTileProvider? = null
    private var locationOverlay: MyLocationNewOverlay? = null
    private var showFogOverlay = true
    private var lastOsmUpdateMs = 0L
    private var lastHudAreaUpdateMs = 0L
    private var lastGeocodeLat = Double.NaN
    private var lastGeocodeLong = Double.NaN
    private var lastGeocodeMs = 0L
    private var geocodeInFlight = false
    private var currentPlaceName: String? = null

    // Written on the main thread, read from IO coroutines in updateUncoveredArea.
    @Volatile
    private var currentPlace: NominatimClient.PlaceInfo? = null
    private var exploredPercent = Double.NaN

    private val geocodeUserAgent by lazy {
        val versionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName
        } catch (e: Exception) {
            null
        }
        "Umbra2/${versionName ?: "unknown"} ($packageName)"
    }
    private var lastOsmZoom: Int? = null
    private var osmUpdateScheduled = false
    private var osmSwapPending = false
    private var osmIsMoving = false
    private val osmUpdateRunnable = Runnable { performOsmUpdate(false) }
    private val osmMovingResetRunnable = Runnable { setOsmMoving(false) }
    private val osmSwapRunnable = Runnable { completeOsmSwap() }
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
    private val mainHandler = Handler(Looper.getMainLooper())
    private val osmDebugLines = ArrayDeque<String>()

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        LOGGER.debug("Settings changed {} key {}", settings, key)
        drive = settings.getBoolean(Preferences.DRIVE_MODE, false)
        notificationEnabled = settings.getBoolean(Preferences.NOTIFICATION, true)
        if (key == Preferences.TRANSPARENCY) {
            handleTransparencyChange()
        }
    }

    private val osmMapListener = object : MapListener {
        override fun onScroll(event: ScrollEvent): Boolean {
            setOsmMoving(true)
            scheduleOsmUpdate(false)
            return false
        }

        override fun onZoom(event: ZoomEvent): Boolean {
            setOsmMoving(true)
            scheduleOsmUpdate(false)
            return false
        }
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



    // Permissions are requested as a sequential chain so only one system
    // dialog is ever in flight: location -> notifications -> background location.
    private var permissionRequestInFlight = false

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        permissionRequestInFlight = false
        if (result[ACCESS_FINE_LOCATION] == true ||
            result[ACCESS_COARSE_LOCATION] == true
        ) {
            enableMyLocationIfPermitted()
            configureInitialCamera()
            startLocationUpdates()
            startLocationServiceIfPermitted()
            doBindService()
        }
        requestNotificationPermissionIfNeeded()
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        permissionRequestInFlight = false
        LOGGER.debug("Notification permission result received")
        requestBackgroundLocationPermissionIfNeeded()
    }

    private val backgroundLocationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        permissionRequestInFlight = false
        LOGGER.debug("Background location permission result received")
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(wrapWithPackageNameTripwire(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = PreferenceManager.getDefaultSharedPreferences(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        loadProgress = ProgressDialog.show(this, "", "Loading. Please wait...", true)
        settings.registerOnSharedPreferenceChangeListener(prefListener)

        binding = MainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyEdgeToEdgeInsets(binding.root)
        setSupportActionBar(binding.toolbar)
        binding.toolbar.setLogo(R.drawable.icon)
        binding.checkFullscreen.setOnClickListener { disableFullscreen(it) }
        binding.fabLayers.setOnClickListener { toggleFogOverlay() }
        binding.fabRecenter.setOnClickListener { recenterOnLocation() }

        recorder = (application as UmbraApplication).cache

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        if (!UmbraTestHooks.skipMapInit) {
            if (useGoogleMaps) {
                val mapFragment = supportFragmentManager.findFragmentById(R.id.map) as? SupportMapFragment
                mapFragment?.getMapAsync(this)
            } else {
                setupOsmMap()
            }
        }

        locationServiceIntent = Intent(this, LocationService::class.java).apply {
            action = SERVICE_INTENT_NAME
        }

        requestStartupPermissions()

        checkConnectivity()
        if (!UmbraTestHooks.skipRateDialog) {
            askForStars()
        }
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, ACCESS_FINE_LOCATION) ==
                PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(this, ACCESS_COARSE_LOCATION) ==
                PERMISSION_GRANTED

    private fun hasFineLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, ACCESS_FINE_LOCATION) ==
                PERMISSION_GRANTED

    private fun startLocationServiceIfPermitted() {
        if (UmbraTestHooks.skipLocationService) return
        if (!hasLocationPermission()) return
        ContextCompat.startForegroundService(this, locationServiceIntent)
    }

    private fun setupOsmMap() {
        Configuration.getInstance().load(applicationContext, settings)
        Configuration.getInstance().userAgentValue = applicationContext.packageName
        val mapView = binding.map as? MapView ?: return
        this.mapView = mapView
        mapView.setTileSource(TileSourceFactory.MAPNIK)
        mapView.setMultiTouchControls(true)
        mapView.setBuiltInZoomControls(false)
        mapView.addMapListener(osmMapListener)
        binding.osmDebug.setOnClickListener {
            toggleFogOverlay()
        }
        configureInitialCamera()
        refreshTileOverlays()
    }

    override fun onMapReady(googleMap: GoogleMap) {
        if (!useGoogleMaps) {
            return
        }
        map = googleMap
        map?.apply {
            mapType = GoogleMap.MAP_TYPE_NONE
            uiSettings.isZoomControlsEnabled = false
            uiSettings.isCompassEnabled = false
            setOnCameraIdleListener(cameraListener)
        }
        refreshTileOverlays()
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
        if (useGoogleMaps) {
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
        } else {
            val currentMapView = mapView ?: return
            if (restoredLat != null && restoredLong != null && restoredZoom != null) {
                currentMapView.controller.setZoom(restoredZoom!!.toDouble())
                currentMapView.controller.setCenter(GeoPoint(restoredLat!!, restoredLong!!))
                return
            }
            if (!hasLocationPermission()) {
                currentMapView.controller.setZoom(DEFAULT_NO_LOCATION_ZOOM.toDouble())
                currentMapView.controller.setCenter(GeoPoint(0.0, 0.0))
                return
            }
            fusedLocationClient.lastLocation.addOnSuccessListener(this) { location ->
                if (location != null) {
                    currentMapView.controller.setZoom(INITIAL_ZOOM.toDouble())
                    currentMapView.controller.setCenter(GeoPoint(location.latitude, location.longitude))
                } else {
                    currentMapView.controller.setZoom(DEFAULT_NO_LOCATION_ZOOM.toDouble())
                    currentMapView.controller.setCenter(GeoPoint(0.0, 0.0))
                }
            }
        }
    }

    private fun enableMyLocationIfPermitted() {
        if (hasLocationPermission()) {
            if (useGoogleMaps) {
                val currentMap = map ?: return
                currentMap.isMyLocationEnabled = true
            } else {
                val currentMapView = mapView ?: return
                if (locationOverlay == null) {
                    locationOverlay = MyLocationNewOverlay(GpsMyLocationProvider(this), currentMapView)
                    val marker = createNightfallMarker()
                    locationOverlay?.setDirectionArrow(marker, marker)
                    locationOverlay?.setPersonHotspot(marker.width / 2f, marker.height / 2f)
                    locationOverlay?.enableMyLocation()
                    currentMapView.overlays.add(locationOverlay)
                } else {
                    locationOverlay?.enableMyLocation()
                }
            }
            if (UmbraTestHooks.skipLocationUpdates) {
                return
            }
            startLocationServiceIfPermitted()
            startLocationUpdates()
        }
        // No permission: do nothing here. Requests are driven solely by the
        // startup chain (requestStartupPermissions) to avoid re-prompting on
        // every onResume and overlapping permission dialogs.
    }

    private fun requestStartupPermissions() {
        if (!hasLocationPermission()) {
            if (permissionRequestInFlight) {
                return
            }
            permissionRequestInFlight = true
            locationPermissionLauncher.launch(
                arrayOf(
                    ACCESS_FINE_LOCATION,
                    ACCESS_COARSE_LOCATION
                )
            )
            return
        }
        requestNotificationPermissionIfNeeded()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val permission = Manifest.permission.POST_NOTIFICATIONS
            if (ContextCompat.checkSelfPermission(this, permission) !=
                PERMISSION_GRANTED
            ) {
                if (permissionRequestInFlight) {
                    return
                }
                permissionRequestInFlight = true
                notificationPermissionLauncher.launch(permission)
                return
            }
        }
        requestBackgroundLocationPermissionIfNeeded()
    }

    private fun requestBackgroundLocationPermissionIfNeeded() {
        if (android.os.Build.VERSION.SDK_INT < 29) {
            return
        }
        if (!hasLocationPermission()) {
            return
        }
        val permission = Manifest.permission.ACCESS_BACKGROUND_LOCATION
        if (ContextCompat.checkSelfPermission(this, permission) ==
            PERMISSION_GRANTED
        ) {
            return
        }
        if (permissionRequestInFlight) {
            return
        }
        permissionRequestInFlight = true
        backgroundLocationPermissionLauncher.launch(permission)
    }

    private fun askForStars() {
        val prefs = settings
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
        if (useGoogleMaps) {
            outState.putDouble(BUNDLE_LATITUDE, currentLat)
            outState.putDouble(BUNDLE_LONGITUDE, currentLong)
            map?.let {
                outState.putFloat(BUNDLE_ZOOM, it.cameraPosition.zoom)
            }
        } else {
            val currentMapView = mapView
            val center = currentMapView?.mapCenter
            if (center != null) {
                outState.putDouble(BUNDLE_LATITUDE, center.latitude)
                outState.putDouble(BUNDLE_LONGITUDE, center.longitude)
                outState.putFloat(BUNDLE_ZOOM, currentMapView.zoomLevelDouble.toFloat())
            } else {
                outState.putDouble(BUNDLE_LATITUDE, currentLat)
                outState.putDouble(BUNDLE_LONGITUDE, currentLong)
            }
        }
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        LOGGER.debug("onStart completed: Activity started")
    }

    override fun onResume() {
        super.onResume()
        mapView?.onResume()
        configureToolbar()
        loadFileFromIntent()
        if (useGoogleMaps) {
            map?.setOnCameraIdleListener(cameraListener)
        }
        loadProgress?.cancel()
        LOGGER.debug("onResume completed.")
        doBindService()
        if (!UmbraTestHooks.skipLocationUpdates) {
            enableMyLocationIfPermitted()
        }
        refreshTileOverlays()
        updateUncoveredArea()

        if (isBound) {
            sendMessage(if (drive) LocationService.MSG_DRIVE else LocationService.MSG_WALK)
            sendMessage(
                if (notificationEnabled) LocationService.MSG_SHOW_NOTIFICATION
                else LocationService.MSG_HIDE_NOTIFICATION
            )
        }
    }

    private fun configureToolbar() {
        val fullScreen = settings.getBoolean(Preferences.FULLSCREEN, false)
        binding.toolbar.visibility = if (fullScreen) View.GONE else View.VISIBLE
        binding.checkFullscreen.visibility = if (fullScreen) View.VISIBLE else View.GONE
    }

    private fun configureToolbarOnFullscreenChange(action: Int) {
        // NO-OP: toolbar visibility handles fullscreen layout
    }

    private fun refreshTileOverlays() {
        val tilesUrl = settings.getString(TILE_SOURCE, "https://tile.openstreetmap.org/{z}/{x}/{y}.png")
        updateAttribution(tilesUrl)
        if (useGoogleMaps) {
            val currentMap = map ?: return
            currentMap.clear()

            val urlProvider = createTileProvider(tilesUrl)
            mapOverlay = TileOverlayOptions().tileProvider(urlProvider).zIndex(MIDDLE.toFloat())
            currentMap.addTileOverlay(mapOverlay!!)
            if (tilesUrl?.contains("openstreetmap.org", ignoreCase = true) == true) {
                appendOsmDebug("OSM overlay added")
            }

            val exploredProvider = ExploredTileProvider(this)
            provider = exploredProvider

            val opts = TileOverlayOptions()
            opts.fadeIn(false).tileProvider(exploredProvider).zIndex(FRONT.toFloat())
            topOverlay = currentMap.addTileOverlay(opts)

            val backOpts = TileOverlayOptions()
            backOpts.fadeIn(false).tileProvider(exploredProvider).zIndex(BACK.toFloat())
            bottomOverlay = currentMap.addTileOverlay(backOpts)

            redrawOverlay()
        } else {
            val currentMapView = mapView ?: return
            currentMapView.setTileSource(TileSourceFactory.MAPNIK)
            currentMapView.overlays.clear()

            val frontProvider = osmProviderFront ?: ExploredTileProvider(this).also { osmProviderFront = it }
            val backProvider = osmProviderBack ?: ExploredTileProvider(this).also { osmProviderBack = it }
            osmProviderFront = frontProvider
            osmProviderBack = backProvider
            configureOsmProviderListeners()

            val frontTileProvider = osmTileProviderFront ?: OsmExploredTileProvider(this, frontProvider)
            val backTileProvider = osmTileProviderBack ?: OsmExploredTileProvider(this, backProvider)
            osmTileProviderFront = frontTileProvider
            osmTileProviderBack = backTileProvider

            val frontOverlay = osmOverlayFront ?: TilesOverlay(frontTileProvider, this)
            val backOverlay = osmOverlayBack ?: TilesOverlay(backTileProvider, this)
            osmOverlayFront = frontOverlay
            osmOverlayBack = backOverlay

            applyOsmOverlayVisibility()
            appendOsmDebug("OSM overlay ${if (showFogOverlay) "on" else "off"}")
            scheduleOsmUpdate(true)
            currentMapView.invalidate()
        }
    }

    private fun updateAttribution(tilesUrl: String?) {
        val isOsm = tilesUrl?.contains("openstreetmap.org", ignoreCase = true) == true
        binding.osmAttribution.visibility = if (isOsm) View.VISIBLE else View.GONE
        binding.osmDebug.visibility = if (isOsm) View.VISIBLE else View.GONE
        if (!isOsm) {
            osmDebugLines.clear()
            binding.osmDebug.text = ""
        } else if (binding.osmDebug.text.isNullOrBlank()) {
            binding.osmDebug.text = "OSM debug: waiting for tiles...\nTap to toggle fog overlay"
        }
    }

    private fun createTileProvider(tilesUrl: String?): com.google.android.gms.maps.model.TileProvider {
        val url = tilesUrl ?: "https://tile.openstreetmap.org/{z}/{x}/{y}.png"
        val isOsm = url.contains("openstreetmap.org", ignoreCase = true)
        return if (isOsm) {
            appendOsmDebug("OSM source: $url")
            HttpTileProvider(
                BASE_TILE_SIZE,
                BASE_TILE_SIZE,
                url,
                "Umbra/0.1.10 (https://github.com/unchiujar/Umbra)"
            ) { status ->
                mainHandler.post {
                    appendOsmDebug(status)
                }
            }
        } else {
            CustomUrlProvider(BASE_TILE_SIZE, BASE_TILE_SIZE, url)
        }
    }

    private fun appendOsmDebug(message: String) {
        if (osmDebugLines.size >= 4) {
            osmDebugLines.removeFirst()
        }
        osmDebugLines.addLast(message)
        binding.osmDebug.text = osmDebugLines.joinToString("\n")
    }

    private fun recenterOnLocation() {
        if (!hasLocationPermission()) {
            return
        }
        if (useGoogleMaps) {
            if (currentLat != 0.0 || currentLong != 0.0) {
                map?.animateCamera(
                    CameraUpdateFactory.newLatLngZoom(
                        LatLng(currentLat, currentLong),
                        INITIAL_ZOOM.toFloat()
                    )
                )
            }
            return
        }
        val currentMapView = mapView ?: return
        if (currentLat != 0.0 || currentLong != 0.0) {
            currentMapView.controller.setZoom(INITIAL_ZOOM.toDouble())
            currentMapView.controller.animateTo(GeoPoint(currentLat, currentLong))
            return
        }
        fusedLocationClient.lastLocation.addOnSuccessListener(this) { location ->
            if (location != null) {
                currentMapView.controller.setZoom(INITIAL_ZOOM.toDouble())
                currentMapView.controller.animateTo(GeoPoint(location.latitude, location.longitude))
            }
        }
    }

    // Glowing amber location marker from the Nightfall design.
    private fun createNightfallMarker(): Bitmap {
        val density = resources.displayMetrics.density
        val size = (48 * density).toInt()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val center = size / 2f

        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                center, center, center,
                0x55F2B21A, 0x00F2B21A, Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(center, center, center, glow)

        val core = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFF2B21A.toInt()
            style = Paint.Style.FILL
        }
        canvas.drawCircle(center, center, 4.5f * density, core)

        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFF7E3.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2f * density
        }
        canvas.drawCircle(center, center, 4.5f * density, ring)
        return bitmap
    }

    private fun formatCoordinates(latitude: Double, longitude: Double): String {
        val ns = if (latitude >= 0) "N" else "S"
        val ew = if (longitude >= 0) "E" else "W"
        return String.format(Locale.US, "%.4f° %s · %.4f° %s", abs(latitude), ns, abs(longitude), ew)
    }

    private fun updatePlaceName(latitude: Double, longitude: Double) {
        if (geocodeInFlight) {
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (lastGeocodeMs != 0L && now - lastGeocodeMs < PLACE_UPDATE_INTERVAL_MS) {
            return
        }
        if (!lastGeocodeLat.isNaN()) {
            val distance = FloatArray(1)
            Location.distanceBetween(lastGeocodeLat, lastGeocodeLong, latitude, longitude, distance)
            if (distance[0] < PLACE_UPDATE_MIN_DISTANCE_M) {
                return
            }
        }
        geocodeInFlight = true
        lastGeocodeMs = now
        LOGGER.info("Reverse geocoding {}, {}", latitude, longitude)
        lifecycleScope.launch {
            // Nominatim first: it also returns the admin boundary polygon used
            // for the explored percentage. Platform Geocoder is name-only fallback.
            val lookup = async(Dispatchers.IO) {
                NominatimClient.reverseGeocode(
                    latitude, longitude, geocodeUserAgent, Locale.getDefault()
                )?.let { it.name to it }
                    ?: platformReverseGeocode(latitude, longitude)?.let { it to null }
            }
            // Lookups can block indefinitely; await with a timeout so a hung
            // lookup never wedges geocodeInFlight.
            val result = withTimeoutOrNull(GEOCODE_TIMEOUT_MS) { lookup.await() }
            if (result == null && lookup.isActive) {
                LOGGER.warn("Reverse geocoding timed out after {} ms", GEOCODE_TIMEOUT_MS)
                lookup.cancel()
            }
            LOGGER.info("Reverse geocoding result: {}", result?.first)
            geocodeInFlight = false
            if (result != null) {
                lastGeocodeLat = latitude
                lastGeocodeLong = longitude
                currentPlaceName = result.first
                currentPlace = result.second
                if (result.second == null) {
                    // Polygon unavailable; a stale one from the previous city
                    // would yield a wrong percentage.
                    exploredPercent = Double.NaN
                }
                updatePlaceChipText()
                binding.hudPlace.visibility = View.VISIBLE
            } else {
                // Failed lookups keep any previous name on screen but retry
                // sooner than the regular refresh interval.
                lastGeocodeMs = now - PLACE_UPDATE_INTERVAL_MS + PLACE_RETRY_INTERVAL_MS
            }
        }
    }

    private fun platformReverseGeocode(latitude: Double, longitude: Double): String? {
        if (!Geocoder.isPresent()) {
            LOGGER.warn("Geocoder backend not present on this device, place name unavailable")
            return null
        }
        return try {
            @Suppress("DEPRECATION")
            val address = Geocoder(this, Locale.getDefault())
                .getFromLocation(latitude, longitude, 1)
                ?.firstOrNull()
            if (address == null) {
                LOGGER.warn("Geocoder returned no address for {}, {}", latitude, longitude)
                null
            } else {
                val primary = address.subLocality
                    ?: address.locality
                    ?: address.subAdminArea
                    ?: address.adminArea
                    ?: address.countryName
                val secondary = listOfNotNull(
                    address.locality,
                    address.adminArea,
                    address.countryName
                ).firstOrNull { it != primary }
                when {
                    primary == null -> {
                        LOGGER.warn("Address has no usable name fields: {}", address)
                        null
                    }
                    secondary == null -> primary
                    else -> "$primary, $secondary"
                }
            }
        } catch (e: Exception) {
            LOGGER.warn("Platform reverse geocoding failed", e)
            null
        }
    }

    private fun updatePlaceChipText() {
        val name = currentPlaceName ?: return
        binding.hudPlace.text = when {
            exploredPercent.isNaN() -> name
            exploredPercent < 0.1 -> getString(R.string.hud_place_percent_tiny, name)
            else -> getString(
                R.string.hud_place_percent,
                name,
                String.format(Locale.US, "%.1f", exploredPercent)
            )
        }
    }

    private class RingBounds(
        val ring: List<LatLng>,
        val minLat: Double,
        val maxLat: Double,
        val minLng: Double,
        val maxLng: Double
    )

    // Same overlapping-disc estimate as EXPLORED_POINT_AREA_KM2: each explored
    // point inside the boundary contributes one full disc.
    private fun computeExploredPercent(
        place: NominatimClient.PlaceInfo,
        points: List<ApproximateLocation>
    ): Double {
        val rings = place.outerRings.map { ring ->
            var minLat = Double.POSITIVE_INFINITY
            var maxLat = Double.NEGATIVE_INFINITY
            var minLng = Double.POSITIVE_INFINITY
            var maxLng = Double.NEGATIVE_INFINITY
            for (point in ring) {
                minLat = min(minLat, point.latitude)
                maxLat = max(maxLat, point.latitude)
                minLng = min(minLng, point.longitude)
                maxLng = max(maxLng, point.longitude)
            }
            RingBounds(ring, minLat, maxLat, minLng, maxLng)
        }
        var inside = 0
        for (point in points) {
            val lat = point.latitude
            val lng = point.longitude
            val contained = rings.any { bounds ->
                lat in bounds.minLat..bounds.maxLat &&
                    lng in bounds.minLng..bounds.maxLng &&
                    PolyUtil.containsLocation(lat, lng, bounds.ring, true)
            }
            if (contained) {
                inside++
            }
        }
        val pointAreaM2 = Math.PI * LocationOrder.METERS_RADIUS * LocationOrder.METERS_RADIUS
        return min(100.0, inside * pointAreaM2 / place.areaM2 * 100)
    }

    private fun updateUncoveredArea() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastHudAreaUpdateMs < HUD_AREA_UPDATE_INTERVAL_MS) {
            return
        }
        lastHudAreaUpdateMs = now
        lifecycleScope.launch(Dispatchers.IO) {
            val points = recorder.selectAll()
            val area = points.size * EXPLORED_POINT_AREA_KM2
            val place = currentPlace
            val percent = if (place != null && place.areaM2 > 0) {
                computeExploredPercent(place, points)
            } else {
                Double.NaN
            }
            withContext(Dispatchers.Main) {
                binding.hudUncoveredValue.text = if (area >= 10) {
                    String.format(Locale.US, "%.0f", area)
                } else {
                    String.format(Locale.US, "%.2f", area)
                }
                exploredPercent = percent
                updatePlaceChipText()
            }
        }
    }

    private fun toggleFogOverlay() {
        if (useGoogleMaps) {
            return
        }
        showFogOverlay = !showFogOverlay
        applyOsmOverlayVisibility()
        appendOsmDebug("OSM overlay ${if (showFogOverlay) "on" else "off"}")
    }

    private fun applyOsmOverlayVisibility() {
        val currentMapView = mapView ?: return
        val frontOverlay = osmOverlayFront
        val backOverlay = osmOverlayBack
        if (frontOverlay != null) {
            currentMapView.overlays.remove(frontOverlay)
        }
        if (backOverlay != null) {
            currentMapView.overlays.remove(backOverlay)
        }
        if (locationOverlay != null && !currentMapView.overlays.contains(locationOverlay)) {
            currentMapView.overlays.add(locationOverlay)
        }
        if (showFogOverlay) {
            if (backOverlay != null) {
                currentMapView.overlays.add(backOverlay)
            }
            if (frontOverlay != null) {
                currentMapView.overlays.add(frontOverlay)
            }
        }
    }

    private fun scheduleOsmUpdate(force: Boolean) {
        if (useGoogleMaps) {
            return
        }
        val now = SystemClock.elapsedRealtime()
        val elapsed = now - lastOsmUpdateMs
        if (force || elapsed >= OSM_UPDATE_INTERVAL_MS) {
            performOsmUpdate(force)
            return
        }
        if (!osmUpdateScheduled) {
            osmUpdateScheduled = true
            val delay = (OSM_UPDATE_INTERVAL_MS - elapsed).coerceAtLeast(0L)
            mainHandler.postDelayed(osmUpdateRunnable, delay)
        }
    }

    private fun performOsmUpdate(force: Boolean) {
        osmUpdateScheduled = false
        val currentMapView = mapView ?: return
        val zoom = currentMapView.zoomLevelDouble.toInt()
        val zoomChanged = lastOsmZoom == null || lastOsmZoom != zoom
        if (!force && !zoomChanged) {
            val elapsed = SystemClock.elapsedRealtime() - lastOsmUpdateMs
            if (elapsed < OSM_UPDATE_INTERVAL_MS) {
                return
            }
        }
        lastOsmZoom = zoom
        lastOsmUpdateMs = SystemClock.elapsedRealtime()
        val frontProvider = osmProviderFront
        val backProvider = osmProviderBack
        if (osmIsMoving || frontProvider == null || backProvider == null) {
            if (frontProvider != null) {
                updateExploredForZoom(zoom, frontProvider)
            }
            currentMapView.invalidate()
            return
        }
        updateExploredForZoom(zoom, backProvider)
        osmSwapPending = true
        requestOsmSwap()
        currentMapView.invalidate()
    }

    private fun setOsmMoving(moving: Boolean) {
        osmIsMoving = moving
        val frontProvider = osmProviderFront
        val backProvider = osmProviderBack
        if (frontProvider != null) {
            frontProvider.setMoving(moving)
        }
        if (backProvider != null) {
            backProvider.setMoving(false)
        }
        if (moving) {
            mainHandler.removeCallbacks(osmMovingResetRunnable)
            mainHandler.postDelayed(osmMovingResetRunnable, OSM_MOVING_IDLE_MS)
        } else {
            scheduleOsmUpdate(true)
        }
    }

    private fun requestOsmSwap() {
        if (!osmSwapPending) {
            return
        }
        mainHandler.removeCallbacks(osmSwapRunnable)
        mainHandler.postDelayed(osmSwapRunnable, OSM_SWAP_DELAY_MS)
    }

    private fun completeOsmSwap() {
        if (!osmSwapPending) {
            return
        }
        osmSwapPending = false
        val frontProvider = osmProviderFront
        val backProvider = osmProviderBack
        val frontOverlay = osmOverlayFront
        val backOverlay = osmOverlayBack
        if (frontProvider == null || backProvider == null || frontOverlay == null || backOverlay == null) {
            return
        }
        osmProviderFront = backProvider
        osmProviderBack = frontProvider
        osmOverlayFront = backOverlay
        osmOverlayBack = frontOverlay
        configureOsmProviderListeners()
        applyOsmOverlayVisibility()
        mapView?.invalidate()
    }

    private fun configureOsmProviderListeners() {
        osmProviderFront?.setTileUpdateListener {
            mainHandler.post { mapView?.invalidate() }
        }
        osmProviderBack?.setTileUpdateListener {
            requestOsmSwap()
        }
    }

    private fun handleTransparencyChange() {
        if (useGoogleMaps) {
            provider?.onTransparencyChanged()
            topOverlay?.clearTileCache()
            bottomOverlay?.clearTileCache()
            redrawOverlay()
        } else {
            osmProviderFront?.onTransparencyChanged()
            osmProviderBack?.onTransparencyChanged()
            scheduleOsmUpdate(true)
            mapView?.invalidate()
        }
    }

    fun disableFullscreen(view: View) {
        view.visibility = View.GONE
        settings.edit {
            putBoolean(Preferences.FULLSCREEN, false)
        }
        binding.toolbar.visibility = View.VISIBLE
    }

    override fun onPause() {
        mapView?.onPause()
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
        if (useGoogleMaps) {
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
        } else {
            scheduleOsmUpdate(true)
        }
    }

    private fun wiggleLayers() {
        if (useGoogleMaps) {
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
    }

    private fun updateExplored() {
        if (!useGoogleMaps) {
            scheduleOsmUpdate(true)
            return
        }
        val currentProvider = provider ?: return
        val currentMap = map ?: return
        updateExploredForZoom(currentMap.cameraPosition.zoom.toInt())
    }

    private fun updateExploredForZoom(zoom: Int) {
        val currentProvider = provider ?: return
        currentProvider.setExplored(recorder.selectAll(), zoom)
    }

    private fun updateExploredForZoom(zoom: Int, targetProvider: ExploredTileProvider) {
        targetProvider.setExplored(recorder.selectAll(), zoom)
    }

    private fun startLocationUpdates() {
        if (!hasLocationPermission()) {
            return
        }
        if (locationCallback == null) {
            locationCallback = object : LocationCallback() {
                override fun onLocationResult(locationResult: LocationResult) {
                    val location = locationResult.lastLocation ?: return
                    val updateCamera = settings.getBoolean(Preferences.ANIMATE, false)
                    if (updateCamera) {
                        if (useGoogleMaps) {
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
                        } else {
                            val currentMapView = mapView ?: return
                            currentMapView.controller.animateTo(GeoPoint(location.latitude, location.longitude))
                        }
                    }
                    if (!useGoogleMaps) {
                        scheduleOsmUpdate(false)
                    }
                }
            }
        }
        // Rebuilt on every call: HIGH_ACCURACY is only allowed with fine
        // location. A coarse-only grant (user picked "Approximate") would make
        // the fused client throw SecurityException for a high accuracy request.
        val priority = if (hasFineLocationPermission()) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }
        locationRequest = LocationRequest.Builder(priority, 2000L)
            .setMinUpdateIntervalMillis(1000L)
            .build()
        val callback = locationCallback ?: return
        val request = locationRequest ?: return
        try {
            fusedLocationClient.requestLocationUpdates(request, callback, mainLooper)
        } catch (e: SecurityException) {
            LOGGER.warn("Missing location permission for location updates", e)
        }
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
        if (UmbraTestHooks.skipLocationService) return
        if (!hasLocationPermission()) return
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
                        binding.hudCoords.text = formatCoordinates(currentLat, currentLong)
                        updatePlaceName(currentLat, currentLong)
                        updateUncoveredArea()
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
        private const val BASE_TILE_SIZE = 256
        private const val DEFAULT_NO_LOCATION_ZOOM = 12
        private const val OSM_UPDATE_INTERVAL_MS = 350L
        private const val OSM_MOVING_IDLE_MS = 300L
        private const val OSM_SWAP_DELAY_MS = 120L
        private const val BUNDLE_ACCURACY = "org.unchiujar.umbra.accuracy"
        private const val BUNDLE_LATITUDE = "org.unchiujar.umbra.latitude"
        private const val BUNDLE_LONGITUDE = "org.unchiujar.umbra.longitude"
        private const val BUNDLE_ZOOM = "org.unchiujar.umbra.zoom"
        private const val RATE_ME_MINIMUM_LAUNCHES = 4
        private const val HUD_AREA_UPDATE_INTERVAL_MS = 5000L
        private const val PLACE_UPDATE_INTERVAL_MS = 30_000L
        private const val PLACE_RETRY_INTERVAL_MS = 5_000L
        private const val GEOCODE_TIMEOUT_MS = 10_000L
        private const val PLACE_UPDATE_MIN_DISTANCE_M = 250f

        // Each recorded point clears a disc of METERS_RADIUS around it;
        // overlapping discs are counted once each, so this is an estimate.
        private val EXPLORED_POINT_AREA_KM2 =
            Math.PI * LocationOrder.METERS_RADIUS * LocationOrder.METERS_RADIUS / 1_000_000.0

        private val LOGGER = LoggerFactory.getLogger(FogOfExplore::class.java)
    }
}
