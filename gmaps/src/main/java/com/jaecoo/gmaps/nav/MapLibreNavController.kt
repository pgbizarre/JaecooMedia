package com.jaecoo.gmaps.nav

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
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
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.BackgroundLayer
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillExtrusionLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.RasterSource
import org.maplibre.android.style.sources.TileSet
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import java.util.Calendar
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
    private val savedPlaces = SavedPlacesManager(appContext)
    private val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private val initialThemeMode = savedPlaces.loadThemeMode()
    private val _ui = MutableStateFlow(
        MapLibreUiState(
            themeMode = initialThemeMode,
            effectiveDarkStyle = resolveIsDark(initialThemeMode),
            carMarkerStyle = savedPlaces.loadCarMarkerStyle(),
            homePlace = savedPlaces.loadHome(),
            favorites = savedPlaces.loadFavorites(),
            searchHistory = savedPlaces.loadHistory(),
            avoidTolls = savedPlaces.loadAvoidTolls(),
            avoidFerries = savedPlaces.loadAvoidFerries()
        )
    )
    val ui: StateFlow<MapLibreUiState> = _ui.asStateFlow()

    private var mapLibreMap: MapLibreMap? = null
    private var currentConfig = MapsRemoteConfig()
    private var activeRoute: RouteData? = null
    private var currentStepIndex = 0
    private var lastSpokenStep = -1
    private var lastRerouteMs = 0L
    private var searchJob: Job? = null
    private var debounceJob: Job? = null
    private var routeJob: Job? = null
    private var reverseJob: Job? = null
    private var listeningGps = false
    private var lastSearchCenter: Pair<Double, Double>? = null
    private var activeSearchKeyword: String? = null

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
            _ui.update {
                it.copy(
                    trafficAvailable = currentConfig.trafficEnabled,
                    trafficProbe = currentConfig.trafficProbe
                )
            }
            applyTrafficLayer(mapLibreMap?.style)
        }
    }

    private fun resolveIsDark(mode: MapThemeMode): Boolean {
        return when (mode) {
            MapThemeMode.DARK -> true
            MapThemeMode.LIGHT -> false
            MapThemeMode.AUTO_SUN -> {
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                hour < 6 || hour >= 18
            }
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

        map.addOnCameraMoveListener {
            _ui.update { it.copy(cameraBearing = map.cameraPosition.bearing) }
        }

        map.addOnCameraIdleListener {
            val target = map.cameraPosition.target ?: return@addOnCameraIdleListener
            val prevSearch = lastSearchCenter
            val showAreaBtn = activeSearchKeyword != null &&
                prevSearch != null &&
                haversineMeters(target.latitude, target.longitude, prevSearch.first, prevSearch.second) > 600.0
            _ui.update {
                it.copy(
                    cameraLat = target.latitude,
                    cameraLon = target.longitude,
                    cameraBearing = map.cameraPosition.bearing,
                    showSearchThisArea = showAreaBtn
                )
            }
        }

        map.addOnMapClickListener { point ->
            val screenPt = map.projection.toScreenLocation(point)
            val features = map.queryRenderedFeatures(screenPt, LAYER_SEARCH_PINS)
            val tapped = features.firstOrNull()
            if (tapped != null) {
                val idx = tapped.getNumberProperty("idx")?.toInt()
                val place = idx?.let { _ui.value.searchResults.getOrNull(it) }
                if (place != null) {
                    _ui.update { it.copy(inspectedPlace = place) }
                    return@addOnMapClickListener true
                }
            }
            false
        }

        map.addOnMapLongClickListener { latLng ->
            inspectCoordinates(latLng.latitude, latLng.longitude)
            true
        }

        seedLastKnownLocationImmediate()
        loadCurrentStyle()
        startLocationUpdates()
        scope.launch {
            currentConfig = apiClient.fetchConfig()
            _ui.update {
                it.copy(
                    trafficAvailable = currentConfig.trafficEnabled,
                    trafficProbe = currentConfig.trafficProbe
                )
            }
            applyTrafficLayer(mapLibreMap?.style)
        }
    }

    fun onPermissionGranted() {
        seedLastKnownLocationImmediate()
        startLocationUpdates()
        mapLibreMap?.style?.let { enableLocationComponent(it) }
    }

    @SuppressLint("MissingPermission")
    private fun seedLastKnownLocationImmediate() {
        if (!hasLocationPermission()) return
        runCatching {
            val last = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                ?: locationManager.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
            if (last != null) {
                onGpsLocation(last)
            }
        }
    }

    private fun loadCurrentStyle() {
        val map = mapLibreMap ?: return
        val isDark = resolveIsDark(_ui.value.themeMode)
        _ui.update { it.copy(effectiveDarkStyle = isDark) }
        val styleUrl = if (isDark) {
            currentConfig.basemapDarkStyle
        } else {
            currentConfig.basemapLightStyle
        }
        map.setStyle(Style.Builder().fromUri(styleUrl)) { style ->
            if (isDark) {
                applyDark3dAndPoiLayers(style)
            }
            applyTrafficLayer(style)
            applyRouteDestAndPinLayers(style)
            applyCarMarkerLayer(style)
            enableLocationComponent(style)

            val st = _ui.value
            val zoom = if (st.isNavigating) 16.5 else 15.0
            map.moveCamera(
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder()
                        .target(LatLng(st.currentLat, st.currentLon))
                        .zoom(zoom)
                        .tilt(if (st.isNavigating) 48.0 else 30.0)
                        .build()
                )
            )
        }
    }

    /**
     * Adds 3D extruded buildings and Thai POI labels when in Dark Mode (since OpenFreeMap dark
     * omits both compared to liberty).
     */
    private fun applyDark3dAndPoiLayers(style: Style) {
        // Boost OpenFreeMap dark layer contrast so roads, water, parks, and labels are clearly visible in a car
        style.layers.forEach { layer ->
            val id = layer.id.lowercase()
            if (id.startsWith("jaecoo-") || id.startsWith("tomtom-")) return@forEach
            when (layer) {
                is BackgroundLayer -> {
                    layer.setProperties(PropertyFactory.backgroundColor(Color.parseColor("#0F172A")))
                }
                is FillLayer -> {
                    if (id.contains("water")) {
                        layer.setProperties(PropertyFactory.fillColor(Color.parseColor("#0C2D57")))
                    } else if (id.contains("park") || id.contains("grass") || id.contains("wood") || id.contains("forest")) {
                        layer.setProperties(PropertyFactory.fillColor(Color.parseColor("#12352A")))
                    }
                }
                is LineLayer -> {
                    when {
                        id.contains("motorway") || id.contains("trunk") -> {
                            layer.setProperties(PropertyFactory.lineColor(Color.parseColor("#F59E0B")))
                        }
                        id.contains("primary") || id.contains("secondary") -> {
                            layer.setProperties(PropertyFactory.lineColor(Color.parseColor("#64748B")))
                        }
                        id.contains("road") || id.contains("street") || id.contains("minor") || id.contains("tertiary") || id.contains("service") || id.contains("path") -> {
                            layer.setProperties(PropertyFactory.lineColor(Color.parseColor("#334155")))
                        }
                        id.contains("water") -> {
                            layer.setProperties(PropertyFactory.lineColor(Color.parseColor("#1D4ED8")))
                        }
                    }
                }
                is SymbolLayer -> {
                    layer.setProperties(
                        PropertyFactory.textColor(Color.parseColor("#E2E8F0")),
                        PropertyFactory.textHaloColor(Color.parseColor("#0F172A")),
                        PropertyFactory.textHaloWidth(1.5f)
                    )
                }
            }
        }

        val vectorSource = style.sources.firstOrNull { it.id == "openmaptiles" } ?: return
        val sourceId = vectorSource.id

        runCatching {
            if (style.getLayer(LAYER_DARK_3D_BUILDINGS) == null) {
                val buildingLayer = FillExtrusionLayer(LAYER_DARK_3D_BUILDINGS, sourceId).apply {
                    sourceLayer = "building"
                    minZoom = 14.2f
                    setProperties(
                        PropertyFactory.fillExtrusionColor(Color.parseColor("#1E293B")),
                        PropertyFactory.fillExtrusionOpacity(0.85f),
                        PropertyFactory.fillExtrusionHeight(
                            Expression.coalesce(
                                Expression.get("render_height"),
                                Expression.literal(12)
                            )
                        ),
                        PropertyFactory.fillExtrusionBase(
                            Expression.coalesce(
                                Expression.get("render_min_height"),
                                Expression.literal(0)
                            )
                        )
                    )
                }
                val labelAnchor = style.layers.firstOrNull {
                    it is SymbolLayer || it.id.contains("label", ignoreCase = true)
                }
                if (labelAnchor != null) {
                    style.addLayerBelow(buildingLayer, labelAnchor.id)
                } else {
                    style.addLayer(buildingLayer)
                }
            }
        }

        runCatching {
            if (style.getLayer(LAYER_DARK_POI_LABELS) == null) {
                val poiLayer = SymbolLayer(LAYER_DARK_POI_LABELS, sourceId).apply {
                    sourceLayer = "poi"
                    minZoom = 15.2f
                    setProperties(
                        PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                        PropertyFactory.textField(
                            Expression.coalesce(
                                Expression.get("name:th"),
                                Expression.get("name:latin"),
                                Expression.get("name")
                            )
                        ),
                        PropertyFactory.textSize(11f),
                        PropertyFactory.textColor(Color.parseColor("#CBD5E1")),
                        PropertyFactory.textOpacity(0.85f),
                        PropertyFactory.textHaloColor(Color.parseColor("#0F172A")),
                        PropertyFactory.textHaloWidth(1.4f),
                        PropertyFactory.textPadding(24f),
                        PropertyFactory.symbolAvoidEdges(true),
                        PropertyFactory.textAllowOverlap(false),
                        PropertyFactory.textIgnorePlacement(false),
                        PropertyFactory.textOptional(true),
                        PropertyFactory.textMaxWidth(8f)
                    )
                }
                style.addLayer(poiLayer)
            }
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
            scheme = "xyz"
        }
        runCatching {
            if (style.getSource(SOURCE_TRAFFIC) == null) {
                style.addSource(RasterSource(SOURCE_TRAFFIC, tileSet, 256))
            }
            val layer = RasterLayer(LAYER_TRAFFIC, SOURCE_TRAFFIC).withProperties(
                PropertyFactory.rasterOpacity(0.9f),
                PropertyFactory.visibility(if (visible) Property.VISIBLE else Property.NONE)
            )
            if (style.getLayer(LAYER_ROUTE_CASING) != null) {
                style.addLayerBelow(layer, LAYER_ROUTE_CASING)
            } else {
                style.addLayer(layer)
            }
        }
    }

    private fun applyRouteDestAndPinLayers(style: Style?) {
        if (style == null || !style.isFullyLoaded) return

        if (style.getSource(SOURCE_ROUTE) == null) {
            style.addSource(GeoJsonSource(SOURCE_ROUTE))
            style.addLayer(
                LineLayer(LAYER_ROUTE_CASING, SOURCE_ROUTE).withProperties(
                    PropertyFactory.lineColor(Color.parseColor("#0F172A")),
                    PropertyFactory.lineWidth(11f),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
                )
            )
            style.addLayer(
                LineLayer(LAYER_ROUTE, SOURCE_ROUTE).withProperties(
                    PropertyFactory.lineColor(Color.parseColor("#22D3EE")),
                    PropertyFactory.lineWidth(6.5f),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
                )
            )
        }

        if (style.getSource(SOURCE_SEARCH_PINS) == null) {
            style.addSource(GeoJsonSource(SOURCE_SEARCH_PINS))
            style.addLayer(
                CircleLayer(LAYER_SEARCH_PINS, SOURCE_SEARCH_PINS).withProperties(
                    PropertyFactory.circleRadius(14f),
                    PropertyFactory.circleColor(Color.parseColor("#F97316")),
                    PropertyFactory.circleStrokeWidth(3f),
                    PropertyFactory.circleStrokeColor(Color.WHITE)
                )
            )
            style.addLayer(
                SymbolLayer(LAYER_SEARCH_LABELS, SOURCE_SEARCH_PINS).withProperties(
                    PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                    PropertyFactory.textField(Expression.get("name")),
                    PropertyFactory.textSize(13f),
                    PropertyFactory.textOffset(arrayOf(0f, 1.5f)),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                    PropertyFactory.textColor(Color.parseColor("#FFFFFF")),
                    PropertyFactory.textHaloColor(Color.parseColor("#0F172A")),
                    PropertyFactory.textHaloWidth(1.8f),
                    PropertyFactory.textAllowOverlap(false)
                )
            )
        }

        if (style.getSource(SOURCE_DEST) == null) {
            style.addSource(GeoJsonSource(SOURCE_DEST))
            style.addLayer(
                CircleLayer(LAYER_DEST_RING, SOURCE_DEST).withProperties(
                    PropertyFactory.circleRadius(16f),
                    PropertyFactory.circleColor(Color.parseColor("#EF4444")),
                    PropertyFactory.circleOpacity(0.35f)
                )
            )
            style.addLayer(
                CircleLayer(LAYER_DEST, SOURCE_DEST).withProperties(
                    PropertyFactory.circleRadius(9f),
                    PropertyFactory.circleColor(Color.parseColor("#EF4444")),
                    PropertyFactory.circleStrokeWidth(3f),
                    PropertyFactory.circleStrokeColor(Color.WHITE)
                )
            )
        }

        redrawRouteDestAndPins(style)
    }

    private fun applyCarMarkerLayer(style: Style?) {
        if (style == null || !style.isFullyLoaded) return
        runCatching {
            if (style.getImage(IMG_CAR) == null) {
                style.addImage(IMG_CAR, createCarBitmap())
            }
            if (style.getImage(IMG_ARROW) == null) {
                style.addImage(IMG_ARROW, createArrowBitmap())
            }
            if (style.getSource(SOURCE_CAR) == null) {
                style.addSource(GeoJsonSource(SOURCE_CAR))
                style.addLayer(
                    CircleLayer(LAYER_CAR_PULSE, SOURCE_CAR).withProperties(
                        PropertyFactory.circleRadius(18f),
                        PropertyFactory.circleColor(Color.parseColor("#38BDF8")),
                        PropertyFactory.circleOpacity(0.28f)
                    )
                )
                style.addLayer(
                    CircleLayer(LAYER_CAR_DOT, SOURCE_CAR).withProperties(
                        PropertyFactory.circleRadius(9f),
                        PropertyFactory.circleColor(Color.parseColor("#0284C7")),
                        PropertyFactory.circleStrokeWidth(3f),
                        PropertyFactory.circleStrokeColor(Color.WHITE)
                    )
                )
                style.addLayer(
                    SymbolLayer(LAYER_CAR_ICON, SOURCE_CAR).withProperties(
                        PropertyFactory.iconAllowOverlap(true),
                        PropertyFactory.iconIgnorePlacement(true),
                        PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                        PropertyFactory.iconSize(1.0f)
                    )
                )
            }
            updateCarMarkerStyleAndPosition(style)
        }
    }

    private fun updateCarMarkerStyleAndPosition(style: Style?) {
        if (style == null || !style.isFullyLoaded) return
        val st = _ui.value
        val src = style.getSourceAs<GeoJsonSource>(SOURCE_CAR)
        src?.setGeoJson(
            Feature.fromGeometry(Point.fromLngLat(st.currentLon, st.currentLat))
        )

        val dotLayer = style.getLayer(LAYER_CAR_DOT)
        val pulseLayer = style.getLayer(LAYER_CAR_PULSE)
        val iconLayer = style.getLayer(LAYER_CAR_ICON)

        when (st.carMarkerStyle) {
            CarMarkerStyle.BLUE_DOT -> {
                dotLayer?.setProperties(PropertyFactory.visibility(Property.VISIBLE))
                pulseLayer?.setProperties(PropertyFactory.visibility(Property.VISIBLE))
                iconLayer?.setProperties(PropertyFactory.visibility(Property.NONE))
            }
            CarMarkerStyle.CAR -> {
                dotLayer?.setProperties(PropertyFactory.visibility(Property.NONE))
                pulseLayer?.setProperties(PropertyFactory.visibility(Property.VISIBLE))
                iconLayer?.setProperties(
                    PropertyFactory.visibility(Property.VISIBLE),
                    PropertyFactory.iconImage(IMG_CAR),
                    PropertyFactory.iconRotate(st.currentBearing)
                )
            }
            CarMarkerStyle.ARROW -> {
                dotLayer?.setProperties(PropertyFactory.visibility(Property.NONE))
                pulseLayer?.setProperties(PropertyFactory.visibility(Property.VISIBLE))
                iconLayer?.setProperties(
                    PropertyFactory.visibility(Property.VISIBLE),
                    PropertyFactory.iconImage(IMG_ARROW),
                    PropertyFactory.iconRotate(st.currentBearing)
                )
            }
        }
    }

    private fun redrawRouteDestAndPins(style: Style?) {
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

        val pinsSource = style.getSourceAs<GeoJsonSource>(SOURCE_SEARCH_PINS)
        val results = _ui.value.searchResults
        if (pinsSource != null) {
            if (results.isNotEmpty()) {
                val features = results.mapIndexed { index, place ->
                    Feature.fromGeometry(Point.fromLngLat(place.lon, place.lat)).apply {
                        addStringProperty("name", place.name)
                        addNumberProperty("idx", index)
                    }
                }
                pinsSource.setGeoJson(FeatureCollection.fromFeatures(features))
            } else {
                pinsSource.setGeoJson("{\"type\":\"FeatureCollection\",\"features\":[]}")
            }
        }

        val destSource = style.getSourceAs<GeoJsonSource>(SOURCE_DEST)
        val pinTarget = _ui.value.selectedPlace ?: _ui.value.inspectedPlace
        if (destSource != null) {
            if (pinTarget != null) {
                destSource.setGeoJson(Feature.fromGeometry(Point.fromLngLat(pinTarget.lon, pinTarget.lat)))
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
                .pulseEnabled(false)
                .foregroundTintColor(Color.TRANSPARENT)
                .backgroundTintColor(Color.TRANSPARENT)
                .bearingTintColor(Color.TRANSPARENT)
                .accuracyAlpha(0f)
                .build()
            val activation = LocationComponentActivationOptions.builder(appContext, style)
                .locationComponentOptions(options)
                .useDefaultLocationEngine(false)
                .build()
            map.locationComponent.apply {
                activateLocationComponent(activation)
                isLocationComponentEnabled = true
                renderMode = RenderMode.NORMAL
                cameraMode = CameraMode.NONE
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startLocationUpdates() {
        if (listeningGps || !hasLocationPermission()) return
        listeningGps = true
        runCatching {
            seedLastKnownLocationImmediate()
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 2f, locationListener)
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 4000L, 10f, locationListener)
            }
        }
    }

    private fun onGpsLocation(location: Location) {
        val speedKmh = if (location.hasSpeed()) (location.speed * 3.6f).toInt().coerceAtLeast(0) else 0
        val bearing = if (location.hasBearing()) location.bearing else _ui.value.currentBearing
        val wasFirstFix = !_ui.value.hasGpsFix
        _ui.update {
            it.copy(
                currentLat = location.latitude,
                currentLon = location.longitude,
                currentBearing = bearing,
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
        updateCarMarkerStyleAndPosition(mapLibreMap?.style)

        if (wasFirstFix || _ui.value.followCar) {
            val map = mapLibreMap
            if (map != null) {
                val nav = _ui.value.isNavigating
                val targetBearing = if (!_ui.value.isNorthUpLocked && nav && location.hasBearing()) {
                    location.bearing.toDouble()
                } else {
                    0.0
                }
                val cam = CameraPosition.Builder()
                    .target(LatLng(location.latitude, location.longitude))
                    .zoom(if (nav) 16.5 else 15.0)
                    .tilt(if (nav) 48.0 else 30.0)
                    .bearing(targetBearing)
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

        val minPolyDist = minDistanceToRouteMeters(lat, lon, route.coordinates)
        val now = System.currentTimeMillis()
        if (minPolyDist > 70.0 && now - lastRerouteMs > 12_000L) {
            lastRerouteMs = now
            routeTo(place, speakStart = false)
        }
    }

    fun updateSearchQuery(query: String) {
        _ui.update { it.copy(searchQuery = query, activeCategoryLabel = null) }
        debounceJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length >= 2 && !trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            debounceJob = scope.launch {
                delay(450L)
                // Do not overwrite user's live input (preserves trailing spaces while typing!)
                search(queryOverride = trimmed, fitPins = false, preserveInput = true)
            }
        } else if (trimmed.isEmpty()) {
            clearSearchResults()
        }
    }

    fun searchCategory(label: String, keyword: String) {
        debounceJob?.cancel()
        activeSearchKeyword = keyword
        val st = _ui.value
        val refLat = st.currentLat
        val refLon = st.currentLon
        lastSearchCenter = refLat to refLon

        // Keep searchQuery empty so tapping the search box lets user type a new place right away
        _ui.update {
            it.copy(
                searchQuery = "",
                activeCategoryLabel = label,
                isSearching = true,
                isDropdownExpanded = true,
                searchError = null,
                showSearchThisArea = false
            )
        }
        searchJob?.cancel()
        searchJob = scope.launch {
            apiClient.searchPlaces(keyword, refLat, refLon)
                .onSuccess { list ->
                    _ui.update {
                        it.copy(
                            isSearching = false,
                            isDropdownExpanded = true,
                            searchResults = list,
                            searchError = if (list.isEmpty()) "ไม่พบสถานที่ \"$keyword\" ลองกดปุ่มค้นหาจาก Google ด้านล่าง" else null
                        )
                    }
                    redrawRouteDestAndPins(mapLibreMap?.style)
                }
                .onFailure { err ->
                    _ui.update {
                        it.copy(isSearching = false, searchError = err.message ?: "ค้นหาไม่สำเร็จ")
                    }
                }
        }
    }

    fun searchInCurrentArea() {
        val kw = activeSearchKeyword ?: _ui.value.searchQuery.trim()
        if (kw.isBlank()) return
        val st = _ui.value
        val keepCategory = _ui.value.activeCategoryLabel
        search(kw, centerLat = st.cameraLat, centerLon = st.cameraLon, fitPins = false, categoryLabel = keepCategory)
    }

    fun setDropdownExpanded(expanded: Boolean) {
        _ui.update { it.copy(isDropdownExpanded = expanded) }
    }

    fun search(
        queryOverride: String? = null,
        centerLat: Double? = null,
        centerLon: Double? = null,
        fitPins: Boolean = false,
        categoryLabel: String? = null,
        preserveInput: Boolean = false
    ) {
        val q = (queryOverride ?: _ui.value.searchQuery).trim()
        if (q.isEmpty()) return
        debounceJob?.cancel()
        activeSearchKeyword = q
        val st = _ui.value
        val refLat = centerLat ?: st.currentLat
        val refLon = centerLon ?: st.currentLon
        lastSearchCenter = refLat to refLon

        _ui.update {
            it.copy(
                searchQuery = when {
                    categoryLabel != null -> ""
                    preserveInput -> it.searchQuery
                    else -> q
                },
                activeCategoryLabel = categoryLabel,
                isSearching = true,
                isDropdownExpanded = true,
                searchError = null,
                showSearchThisArea = false
            )
        }
        searchJob?.cancel()
        searchJob = scope.launch {
            apiClient.searchPlaces(q, refLat, refLon)
                .onSuccess { list ->
                    _ui.update {
                        it.copy(
                            isSearching = false,
                            isDropdownExpanded = true,
                            searchResults = list,
                            searchError = if (list.isEmpty()) "ไม่พบสถานที่ \"$q\" ลองกดปุ่มค้นหาจาก Google ด้านล่าง" else null
                        )
                    }
                    redrawRouteDestAndPins(mapLibreMap?.style)
                    if (fitPins && list.isNotEmpty()) {
                        fitSearchResultsBounds(list, refLat, refLon)
                    }
                }
                .onFailure { err ->
                    _ui.update {
                        it.copy(isSearching = false, searchError = err.message ?: "ค้นหาไม่สำเร็จ")
                    }
                }
        }
    }

    private fun fitSearchResultsBounds(list: List<PlaceResult>, refLat: Double, refLon: Double) {
        val map = mapLibreMap ?: return
        val builder = LatLngBounds.Builder().include(LatLng(refLat, refLon))
        list.take(8).forEach { builder.include(LatLng(it.lat, it.lon)) }
        _ui.update { it.copy(followCar = false) }
        runCatching {
            map.animateCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 130), 750)
        }
    }

    fun clearSearchResults() {
        debounceJob?.cancel()
        activeSearchKeyword = null
        lastSearchCenter = null
        _ui.update {
            it.copy(
                isDropdownExpanded = false,
                searchResults = emptyList(),
                searchError = null,
                showSearchThisArea = false
            )
        }
        redrawRouteDestAndPins(mapLibreMap?.style)
    }

    fun inspectCoordinates(lat: Double, lon: Double) {
        val initial = PlaceResult(
            name = "กำลังอ่านชื่อสถานที่...",
            address = String.format("%.5f, %.5f", lat, lon),
            lat = lat,
            lon = lon,
            distanceMeters = haversineMeters(_ui.value.currentLat, _ui.value.currentLon, lat, lon).toInt()
        )
        _ui.update { it.copy(inspectedPlace = initial, isReversingPlace = true, followCar = false) }
        redrawRouteDestAndPins(mapLibreMap?.style)
        mapLibreMap?.animateCamera(CameraUpdateFactory.newLatLng(LatLng(lat, lon)), 450)

        reverseJob?.cancel()
        reverseJob = scope.launch {
            val resolved = apiClient.reverseGeocode(lat, lon).getOrDefault(
                initial.copy(name = "จุดที่ปักหมุดบนแผนที่")
            )
            val dist = haversineMeters(_ui.value.currentLat, _ui.value.currentLon, lat, lon).toInt()
            _ui.update {
                it.copy(
                    inspectedPlace = resolved.copy(distanceMeters = dist),
                    isReversingPlace = false
                )
            }
        }
    }

    fun dismissInspectedPlace() {
        reverseJob?.cancel()
        _ui.update { it.copy(inspectedPlace = null, isReversingPlace = false) }
        redrawRouteDestAndPins(mapLibreMap?.style)
    }

    fun selectAndRoute(place: PlaceResult) {
        val updatedHistory = savedPlaces.addHistory(place)
        _ui.update {
            it.copy(
                selectedPlace = place,
                inspectedPlace = null,
                isDropdownExpanded = false,
                searchResults = emptyList(),
                searchError = null,
                showSearchThisArea = false,
                routeError = null,
                searchHistory = updatedHistory
            )
        }
        routeTo(place, speakStart = true)
    }

    fun clearSearchHistory() {
        val cleared = savedPlaces.clearHistory()
        _ui.update { it.copy(searchHistory = cleared) }
    }

    fun toggleAvoidTolls() {
        val next = !_ui.value.avoidTolls
        savedPlaces.saveAvoidTolls(next)
        _ui.update { it.copy(avoidTolls = next) }
        val activeDest = _ui.value.selectedPlace
        if (_ui.value.isNavigating && activeDest != null) {
            routeTo(activeDest, speakStart = false)
        }
    }

    fun toggleAvoidFerries() {
        val next = !_ui.value.avoidFerries
        savedPlaces.saveAvoidFerries(next)
        _ui.update { it.copy(avoidFerries = next) }
        val activeDest = _ui.value.selectedPlace
        if (_ui.value.isNavigating && activeDest != null) {
            routeTo(activeDest, speakStart = false)
        }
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

    fun navigateHome(): Boolean {
        val home = _ui.value.homePlace ?: return false
        selectAndRoute(home)
        return true
    }

    fun saveHome(place: PlaceResult) {
        val home = place.copy(category = "home")
        savedPlaces.saveHome(home)
        _ui.update { it.copy(homePlace = home) }
    }

    fun isFavorite(place: PlaceResult): Boolean {
        return _ui.value.favorites.any {
            it.name.equals(place.name, ignoreCase = true) &&
                kotlin.math.abs(it.lat - place.lat) < 0.0008 &&
                kotlin.math.abs(it.lon - place.lon) < 0.0008
        }
    }

    fun toggleFavorite(place: PlaceResult) {
        val updated = if (isFavorite(place)) {
            savedPlaces.removeFavorite(place)
        } else {
            savedPlaces.addFavorite(place)
        }
        _ui.update { it.copy(favorites = updated) }
    }

    fun removeFavorite(place: PlaceResult) {
        val updated = savedPlaces.removeFavorite(place)
        _ui.update { it.copy(favorites = updated) }
    }

    private fun routeTo(place: PlaceResult, speakStart: Boolean) {
        val st = _ui.value
        _ui.update { it.copy(isRouting = true, routeError = null) }
        routeJob?.cancel()
        routeJob = scope.launch {
            apiClient.fetchRoute(
                fromLat = st.currentLat,
                fromLon = st.currentLon,
                toLat = place.lat,
                toLon = place.lon,
                avoidTolls = st.avoidTolls,
                avoidFerries = st.avoidFerries
            )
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
                    redrawRouteDestAndPins(mapLibreMap?.style)
                    fitRouteOrCenterOnCar(route)
                    if (speakStart && _ui.value.ttsEnabled) {
                        tts.speak("เริ่มนำทางไปยัง ${place.name} $firstInstr")
                    }
                }
                .onFailure { err ->
                    _ui.update {
                        it.copy(isRouting = false, routeError = err.message ?: "คำนวณเส้นทางไม่สำเร็จ")
                    }
                    redrawRouteDestAndPins(mapLibreMap?.style)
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
                map.animateCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 120), 800)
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
        redrawRouteDestAndPins(mapLibreMap?.style)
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
                    .tilt(if (st.isNavigating) 48.0 else 30.0)
                    .bearing(if (st.isNorthUpLocked) 0.0 else st.currentBearing.toDouble())
                    .build()
            ),
            650
        )
    }

    fun searchAlongRoute(label: String, keyword: String) {
        val route = activeRoute
        val (refLat, refLon) = if (route != null && route.coordinates.size >= 4) {
            val mid = route.coordinates[(route.coordinates.size * 0.35).toInt()]
            mid.second to mid.first
        } else {
            _ui.value.currentLat to _ui.value.currentLon
        }
        search(
            queryOverride = keyword,
            centerLat = refLat,
            centerLon = refLon,
            fitPins = false,
            categoryLabel = label
        )
    }

    fun showRouteOverview() {
        val route = activeRoute ?: return
        _ui.update { it.copy(followCar = false) }
        fitRouteOrCenterOnCar(route)
    }

    fun toggleNorthUpLock() {
        val nextLocked = !_ui.value.isNorthUpLocked
        _ui.update { it.copy(isNorthUpLocked = nextLocked, cameraBearing = 0.0) }
        val map = mapLibreMap ?: return
        val cur = map.cameraPosition
        map.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder(cur)
                    .bearing(0.0)
                    .build()
            ),
            450
        )
    }

    fun toggleTraffic() {
        val next = !_ui.value.trafficEnabled
        _ui.update { it.copy(trafficEnabled = next) }
        applyTrafficLayer(mapLibreMap?.style)
    }

    fun setThemeMode(mode: MapThemeMode) {
        savedPlaces.saveThemeMode(mode)
        _ui.update { it.copy(themeMode = mode, effectiveDarkStyle = resolveIsDark(mode)) }
        loadCurrentStyle()
    }

    fun setCarMarkerStyle(styleMode: CarMarkerStyle) {
        savedPlaces.saveCarMarkerStyle(styleMode)
        _ui.update { it.copy(carMarkerStyle = styleMode) }
        updateCarMarkerStyleAndPosition(mapLibreMap?.style)
    }

    fun toggleTts() {
        val next = !_ui.value.ttsEnabled
        if (!next) tts.stop()
        _ui.update { it.copy(ttsEnabled = next) }
    }

    fun release() {
        searchJob?.cancel()
        debounceJob?.cancel()
        routeJob?.cancel()
        reverseJob?.cancel()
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

    private fun createCarBitmap(): Bitmap {
        val size = 84
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = size / 2f
        val cy = size / 2f

        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(110, 0, 0, 0) }
        c.drawRoundRect(RectF(cx - 19f, cy - 28f, cx + 19f, cy + 32f), 11f, 11f, shadow)

        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        c.drawRoundRect(RectF(cx - 16f, cy - 30f, cx + 16f, cy + 28f), 10f, 10f, body)

        val roof = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0284C7") }
        c.drawRoundRect(RectF(cx - 12f, cy - 16f, cx + 12f, cy + 16f), 6f, 6f, roof)

        val glass = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A") }
        c.drawRoundRect(RectF(cx - 11f, cy - 18f, cx + 11f, cy - 6f), 4f, 4f, glass)

        val headlight = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#22D3EE") }
        c.drawCircle(cx - 9f, cy - 26f, 3f, headlight)
        c.drawCircle(cx + 9f, cy - 26f, 3f, headlight)
        return bmp
    }

    private fun createArrowBitmap(): Bitmap {
        val size = 84
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = size / 2f
        val cy = size / 2f

        val path = Path().apply {
            moveTo(cx, cy - 30f)
            lineTo(cx + 24f, cy + 24f)
            lineTo(cx, cy + 12f)
            lineTo(cx - 24f, cy + 24f)
            close()
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#22D3EE") }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 4.5f
            strokeJoin = Paint.Join.ROUND
        }
        c.drawPath(path, fill)
        c.drawPath(path, stroke)
        return bmp
    }

    companion object {
        private const val SOURCE_TRAFFIC = "tomtom-traffic-src"
        private const val LAYER_TRAFFIC = "tomtom-traffic-layer"
        private const val SOURCE_ROUTE = "jaecoo-route-src"
        private const val LAYER_ROUTE = "jaecoo-route-layer"
        private const val LAYER_ROUTE_CASING = "jaecoo-route-casing"
        private const val SOURCE_SEARCH_PINS = "jaecoo-search-pins-src"
        private const val LAYER_SEARCH_PINS = "jaecoo-search-pins-layer"
        private const val LAYER_SEARCH_LABELS = "jaecoo-search-labels-layer"
        private const val SOURCE_DEST = "jaecoo-dest-src"
        private const val LAYER_DEST = "jaecoo-dest-layer"
        private const val LAYER_DEST_RING = "jaecoo-dest-ring"
        private const val SOURCE_CAR = "jaecoo-car-src"
        private const val LAYER_CAR_PULSE = "jaecoo-car-pulse"
        private const val LAYER_CAR_DOT = "jaecoo-car-dot"
        private const val LAYER_CAR_ICON = "jaecoo-car-icon"
        private const val IMG_CAR = "jaecoo-car-img"
        private const val IMG_ARROW = "jaecoo-arrow-img"
        private const val LAYER_DARK_3D_BUILDINGS = "jaecoo-dark-3d-buildings"
        private const val LAYER_DARK_POI_LABELS = "jaecoo-dark-poi-labels"
    }
}
