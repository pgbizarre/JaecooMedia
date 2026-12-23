package com.jaecoo.gmaps.nav

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.LocationComponentOptions
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.RasterSource
import org.maplibre.android.style.sources.TileSet
import org.maplibre.geojson.Feature
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class MapLibreNavController(
    private val appContext: Context,
    private val apiClient: MapsApiClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val tts = ThaiTtsHelper(appContext)
    private val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private val _ui = MutableStateFlow(MapLibreUiState())
    val ui: StateFlow<MapLibreUiState> = _ui.asStateFlow()

    private var mapLibreMap: MapLibreMap? = null
    private var currentConfig = MapsRemoteConfig()
    private var activeRoute: RouteData? = null
    private var currentStepIndex = 0
    private var lastSpokenStep = -1
    private var lastRerouteMs = 0L
    private var searchJob: Job? = null
    private var routeJob: Job? = null
    private var listeningGps = false

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            onGpsLocation(location)
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    init {
        scope.launch {
            currentConfig = apiClient.fetchConfig()
            _ui.update { it.copy(trafficAvailable = currentConfig.trafficEnabled) }
            applyTrafficLayer(mapLibreMap?.style)
        }
    }

    fun attachMap(map: MapLibreMap) {
        mapLibreMap = map
        map.uiSettings.apply {
            isCompassEnabled = true
            isLogoEnabled = false
            isAttributionEnabled = false
            isTiltGesturesEnabled = true
            isRotateGesturesEnabled = true
        }
        map.addOnMoveListener(object : MapLibreMap.OnMoveListener {
            override fun onMoveBegin(detector: org.maplibre.android.gestures.MoveGestureDetector) {
                if (_ui.value.followCar) {
                    _ui.update { it.copy(followCar = false) }
                }
            }

            override fun onMove(detector: org.maplibre.android.gestures.MoveGestureDetector) {}
            override fun onMoveEnd(detector: org.maplibre.android.gestures.MoveGestureDetector) {}
        })
        loadCurrentStyle()
        startLocationUpdates()
    }

    fun onPermissionGranted() {
        startLocationUpdates()
        mapLibreMap?.style?.let { enableLocationComponent(it) }
    }

    private fun loadCurrentStyle() {
        val map = mapLibreMap ?: return
        val styleUrl = if (_ui.value.isDarkStyle) {
            currentConfig.basemapDarkStyle
        } else {
            currentConfig.basemapLightStyle
        }
        map.setStyle(Style.Builder().fromUri(styleUrl)) { style ->
            applyTrafficLayer(style)
            applyRouteAndDestLayers(style)
            enableLocationComponent(style)
            val st = _ui.value
            val zoom = if (st.isNavigating) 16.5 else 14.5
            map.moveCamera(
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder()
                        .target(LatLng(st.currentLat, st.currentLon))
                        .zoom(zoom)
                        .tilt(if (st.isNavigating) 45.0 else 0.0)
                        .build()
                )
            )
        }
    }

    private fun applyTrafficLayer(style: Style?) {
        if (style == null || !style.isFullyLoaded) return
        val visible = _ui.value.trafficEnabled && _ui.value.trafficAvailable
        val existingLayer = style.getLayer(LAYER_TRAFFIC)
        if (existingLayer != null) {
            existingLayer.setProperties(
                PropertyFactory.visibility(if (visible) Property.VISIBLE else Property.NONE)
            )
            return
        }
        if (!_ui.value.trafficAvailable) return

        val tileUrl = apiClient.trafficTileUrlTemplate()
        val tileSet = TileSet("2.1.0", tileUrl).apply {
            minZoom = 5f
            maxZoom = 18f
        }
        runCatching {
            style.addSource(RasterSource(SOURCE_TRAFFIC, tileSet, 256))
            style.addLayer(
                RasterLayer(LAYER_TRAFFIC, SOURCE_TRAFFIC).withProperties(
                    PropertyFactory.rasterOpacity(0.88f),
                    PropertyFactory.visibility(if (visible) Property.VISIBLE else Property.NONE)
                )
            )
        }
    }

    private fun applyRouteAndDestLayers(style: Style?) {
        if (style == null || !style.isFullyLoaded) return
        if (style.getSource(SOURCE_ROUTE) == null) {
            style.addSource(GeoJsonSource(SOURCE_ROUTE))
            style.addLayer(
                LineLayer(LAYER_ROUTE_CASING, SOURCE_ROUTE).withProperties(
                    PropertyFactory.lineColor(Color.parseColor("#0F172A")),
                    PropertyFactory.lineWidth(10f),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
                )
            )
            style.addLayer(
                LineLayer(LAYER_ROUTE, SOURCE_ROUTE).withProperties(
                    PropertyFactory.lineColor(Color.parseColor("#22D3EE")),
                    PropertyFactory.lineWidth(6f),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
                )
            )
        }
        if (style.getSource(SOURCE_DEST) == null) {
            style.addSource(GeoJsonSource(SOURCE_DEST))
            style.addLayer(
                CircleLayer(LAYER_DEST_RING, SOURCE_DEST).withProperties(
                    PropertyFactory.circleRadius(14f),
                    PropertyFactory.circleColor(Color.parseColor("#EF4444")),
                    PropertyFactory.circleOpacity(0.35f)
                )
            )
            style.addLayer(
                CircleLayer(LAYER_DEST, SOURCE_DEST).withProperties(
                    PropertyFactory.circleRadius(8f),
                    PropertyFactory.circleColor(Color.parseColor("#EF4444")),
                    PropertyFactory.circleStrokeWidth(2.5f),
                    PropertyFactory.circleStrokeColor(Color.WHITE)
                )
            )
        }
        redrawRouteAndDest(style)
    }

    private fun redrawRouteAndDest(style: Style?) {
        if (style == null || !style.isFullyLoaded) return
        val routeSource = style.getSourceAs<GeoJsonSource>(SOURCE_ROUTE)
        val route = activeRoute
        if (routeSource != null) {
            if (route != null && route.coordinates.size >= 2) {
                val points = route.coordinates.map { (lon, lat) -> Point.fromLngLat(lon, lat) }
                routeSource.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(points)))
            } else {
                routeSource.setGeoJson("{\"type\":\"FeatureCollection\",\"features\":[]}")
            }
        }

        val destSource = style.getSourceAs<GeoJsonSource>(SOURCE_DEST)
        val place = _ui.value.selectedPlace
        if (destSource != null) {
            if (place != null) {
                destSource.setGeoJson(Feature.fromGeometry(Point.fromLngLat(place.lon, place.lat)))
            } else {
                destSource.setGeoJson("{\"type\":\"FeatureCollection\",\"features\":[]}")
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun enableLocationComponent(style: Style) {
        if (!hasLocationPermission()) return
        val map = mapLibreMap ?: return
        runCatching {
            val options = LocationComponentOptions.builder(appContext)
                .pulseEnabled(true)
                .pulseColor(Color.parseColor("#22D3EE"))
                .foregroundTintColor(Color.parseColor("#22D3EE"))
                .bearingTintColor(Color.parseColor("#10B981"))
                .build()
            val activation = LocationComponentActivationOptions.builder(appContext, style)
                .locationComponentOptions(options)
                .useDefaultLocationEngine(false)
                .build()
            map.locationComponent.apply {
                activateLocationComponent(activation)
                isLocationComponentEnabled = true
                renderMode = RenderMode.COMPASS
                cameraMode = CameraMode.NONE
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startLocationUpdates() {
        if (listeningGps || !hasLocationPermission()) return
        listeningGps = true
        runCatching {
            val last = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (last != null) {
                onGpsLocation(last)
            }
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1200L, 2f, locationListener)
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 10f, locationListener)
            }
        }
    }

    private fun onGpsLocation(location: Location) {
        val speedKmh = if (location.hasSpeed()) (location.speed * 3.6f).toInt().coerceAtLeast(0) else 0
        val wasFirstFix = !_ui.value.hasGpsFix
        _ui.update {
            it.copy(
                currentLat = location.latitude,
                currentLon = location.longitude,
                hasGpsFix = true,
                speedKmh = speedKmh
            )
        }
        runCatching {
            val lc = mapLibreMap?.locationComponent
            if (lc != null && lc.isLocationComponentActivated) {
                lc.forceLocationUpdate(location)
            }
        }

        if (wasFirstFix || _ui.value.followCar) {
            val map = mapLibreMap
            if (map != null) {
                val nav = _ui.value.isNavigating
                val cam = CameraPosition.Builder()
                    .target(LatLng(location.latitude, location.longitude))
                    .zoom(if (nav) 16.5 else 15.0)
                    .tilt(if (nav) 45.0 else 0.0)
                    .bearing(if (nav && location.hasBearing()) location.bearing.toDouble() else 0.0)
                    .build()
                map.animateCamera(CameraUpdateFactory.newCameraPosition(cam), 700)
            }
        }

        if (_ui.value.isNavigating) {
            updateTurnByTurnProgress(location.latitude, location.longitude)
        }
    }

    private fun updateTurnByTurnProgress(lat: Double, lon: Double) {
        val route = activeRoute ?: return
        val place = _ui.value.selectedPlace ?: return

        val distToDest = haversineMeters(lat, lon, place.lat, place.lon).toInt()
        if (distToDest <= 35) {
            _ui.update {
                it.copy(
                    activeInstruction = "ถึง ${place.name} แล้ว",
                    distanceToNextStepMeters = 0,
                    remainingDistanceMeters = 0,
                    remainingDurationSeconds = 0
                )
            }
            if (lastSpokenStep != Int.MAX_VALUE) {
                lastSpokenStep = Int.MAX_VALUE
                if (_ui.value.ttsEnabled) tts.speak("ถึงจุดหมายปลายทางแล้ว")
            }
            return
        }

        val steps = route.steps
        if (steps.isNotEmpty()) {
            // Advance step if close to next maneuver
            while (currentStepIndex + 1 < steps.size) {
                val next = steps[currentStepIndex + 1]
                if (haversineMeters(lat, lon, next.lat, next.lon) < 40.0) {
                    currentStepIndex++
                } else {
                    break
                }
            }
            val activeStep = steps[currentStepIndex]
            val targetStep = steps.getOrNull(currentStepIndex + 1) ?: activeStep
            val distNext = haversineMeters(lat, lon, targetStep.lat, targetStep.lon).toInt()
            val remSec = ((distToDest.toDouble() / route.distanceMeters.coerceAtLeast(1)) * route.durationSeconds).toInt()

            _ui.update {
                it.copy(
                    activeInstruction = targetStep.instruction,
                    distanceToNextStepMeters = distNext,
                    remainingDistanceMeters = distToDest,
                    remainingDurationSeconds = remSec
                )
            }

            if (currentStepIndex != lastSpokenStep && distNext <= 250) {
                lastSpokenStep = currentStepIndex
                if (_ui.value.ttsEnabled) {
                    val spokenDist = if (distNext >= 100) "อีก $distNext เมตร " else ""
                    tts.speak("$spokenDist${targetStep.instruction}")
                }
            }
        }

        // Check off-route distance to polyline; reroute if > 70m and cooldown > 12s
        val minPolyDist = minDistanceToRouteMeters(lat, lon, route.coordinates)
        val now = System.currentTimeMillis()
        if (minPolyDist > 70.0 && now - lastRerouteMs > 12_000L) {
            lastRerouteMs = now
            routeTo(place, speakStart = false)
        }
    }

    fun updateSearchQuery(query: String) {
        _ui.update { it.copy(searchQuery = query) }
    }

    fun search(queryOverride: String? = null) {
        val q = (queryOverride ?: _ui.value.searchQuery).trim()
        if (q.isEmpty()) return
        _ui.update { it.copy(searchQuery = q, isSearching = true, searchError = null) }
        searchJob?.cancel()
        searchJob = scope.launch {
            val st = _ui.value
            apiClient.searchPlaces(q, st.currentLat, st.currentLon)
                .onSuccess { list ->
                    _ui.update {
                        it.copy(
                            isSearching = false,
                            searchResults = list,
                            searchError = if (list.isEmpty()) "ไม่พบสถานที่ \"$q\" ลองกดปุ่มค้นหาจาก Google ด้านล่าง" else null
                        )
                    }
                }
                .onFailure { err ->
                    _ui.update {
                        it.copy(isSearching = false, searchError = err.message ?: "ค้นหาไม่สำเร็จ")
                    }
                }
        }
    }

    fun clearSearchResults() {
        _ui.update { it.copy(searchResults = emptyList(), searchError = null) }
    }

    fun selectAndRoute(place: PlaceResult) {
        _ui.update {
            it.copy(
                selectedPlace = place,
                searchResults = emptyList(),
                searchError = null,
                routeError = null
            )
        }
        routeTo(place, speakStart = true)
    }

    fun routeToCoordinates(lat: Double, lon: Double, label: String) {
        val place = PlaceResult(
            name = label.ifBlank { "ปลายทาง" },
            address = String.format("%.5f, %.5f", lat, lon),
            lat = lat,
            lon = lon,
            source = "google"
        )
        selectAndRoute(place)
    }

    private fun routeTo(place: PlaceResult, speakStart: Boolean) {
        val st = _ui.value
        _ui.update { it.copy(isRouting = true, routeError = null) }
        routeJob?.cancel()
        routeJob = scope.launch {
            apiClient.fetchRoute(st.currentLat, st.currentLon, place.lat, place.lon)
                .onSuccess { route ->
                    activeRoute = route
                    currentStepIndex = 0
                    lastSpokenStep = -1
                    val firstInstr = route.steps.getOrNull(1)?.instruction
                        ?: route.steps.firstOrNull()?.instruction
                        ?: "มุ่งหน้าไปยัง ${place.name}"
                    val firstDist = route.steps.getOrNull(1)?.distanceMeters ?: route.distanceMeters

                    _ui.update {
                        it.copy(
                            isRouting = false,
                            isNavigating = true,
                            followCar = true,
                            activeInstruction = firstInstr,
                            distanceToNextStepMeters = firstDist,
                            remainingDistanceMeters = route.distanceMeters,
                            remainingDurationSeconds = route.durationSeconds,
                            routeError = null
                        )
                    }
                    redrawRouteAndDest(mapLibreMap?.style)
                    fitRouteOrCenterOnCar(route)
                    if (speakStart && _ui.value.ttsEnabled) {
                        tts.speak("เริ่มนำทางไปยัง ${place.name} $firstInstr")
                    }
                }
                .onFailure { err ->
                    _ui.update {
                        it.copy(isRouting = false, routeError = err.message ?: "คำนวณเส้นทางไม่สำเร็จ")
                    }
                    redrawRouteAndDest(mapLibreMap?.style)
                    mapLibreMap?.animateCamera(
                        CameraUpdateFactory.newLatLngZoom(LatLng(place.lat, place.lon), 15.0),
                        700
                    )
                }
        }
    }

    private fun fitRouteOrCenterOnCar(route: RouteData) {
        val map = mapLibreMap ?: return
        if (route.coordinates.size >= 2) {
            val builder = LatLngBounds.Builder()
            route.coordinates.forEach { (lon, lat) -> builder.include(LatLng(lat, lon)) }
            runCatching {
                map.animateCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 110), 800)
            }
        }
    }

    fun stopNavigation() {
        routeJob?.cancel()
        activeRoute = null
        currentStepIndex = 0
        lastSpokenStep = -1
        tts.stop()
        _ui.update {
            it.copy(
                selectedPlace = null,
                isRouting = false,
                isNavigating = false,
                activeInstruction = "",
                distanceToNextStepMeters = 0,
                remainingDistanceMeters = 0,
                remainingDurationSeconds = 0,
                routeError = null,
                followCar = true
            )
        }
        redrawRouteAndDest(mapLibreMap?.style)
        recenterOnCar()
    }

    fun recenterOnCar() {
        val st = _ui.value
        _ui.update { it.copy(followCar = true) }
        mapLibreMap?.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder()
                    .target(LatLng(st.currentLat, st.currentLon))
                    .zoom(if (st.isNavigating) 16.5 else 15.0)
                    .tilt(if (st.isNavigating) 45.0 else 0.0)
                    .build()
            ),
            650
        )
    }

    fun toggleTraffic() {
        val next = !_ui.value.trafficEnabled
        _ui.update { it.copy(trafficEnabled = next) }
        applyTrafficLayer(mapLibreMap?.style)
    }

    fun setTrafficEnabled(enabled: Boolean) {
        _ui.update { it.copy(trafficEnabled = enabled) }
        applyTrafficLayer(mapLibreMap?.style)
    }

    fun toggleDarkStyle() {
        _ui.update { it.copy(isDarkStyle = !it.isDarkStyle) }
        loadCurrentStyle()
    }

    fun toggleTts() {
        val next = !_ui.value.ttsEnabled
        if (!next) tts.stop()
        _ui.update { it.copy(ttsEnabled = next) }
    }

    fun release() {
        searchJob?.cancel()
        routeJob?.cancel()
        if (listeningGps) {
            runCatching { locationManager.removeUpdates(locationListener) }
            listeningGps = false
        }
        tts.release()
        mapLibreMap = null
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun minDistanceToRouteMeters(lat: Double, lon: Double, coords: List<Pair<Double, Double>>): Double {
        var min = Double.MAX_VALUE
        // Sample every 3rd point for speed on long routes
        val step = if (coords.size > 300) 3 else 1
        var i = 0
        while (i < coords.size) {
            val (pLon, pLat) = coords[i]
            val d = haversineMeters(lat, lon, pLat, pLon)
            if (d < min) min = d
            i += step
        }
        return min
    }

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }

    companion object {
        private const val SOURCE_TRAFFIC = "tomtom-traffic-src"
        private const val LAYER_TRAFFIC = "tomtom-traffic-layer"
        private const val SOURCE_ROUTE = "jaecoo-route-src"
        private const val LAYER_ROUTE = "jaecoo-route-layer"
        private const val LAYER_ROUTE_CASING = "jaecoo-route-casing"
        private const val SOURCE_DEST = "jaecoo-dest-src"
        private const val LAYER_DEST = "jaecoo-dest-layer"
        private const val LAYER_DEST_RING = "jaecoo-dest-ring"
    }
}
