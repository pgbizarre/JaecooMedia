package com.jaecoo.gmaps.nav

enum class AppDisplayMode {
    MAPLIBRE,
    GOOGLE_WEB,
    BROWSER
}

enum class MapThemeMode(val label: String) {
    AUTO_SUN("อัตโนมัติ (พระอาทิตย์ขึ้น-ตก)"),
    DARK("โหมดมืด 3D"),
    LIGHT("โหมดสว่าง 3D")
}

enum class CarMarkerStyle(val label: String) {
    BLUE_DOT("จุดสีฟ้า"),
    CAR("รูปรถยนต์"),
    ARROW("ลูกศรนำทาง")
}

data class PlaceResult(
    val name: String,
    val address: String,
    val lat: Double,
    val lon: Double,
    val source: String = "",
    val category: String = "",
    val distanceMeters: Int? = null
) {
    fun distanceText(): String {
        val d = distanceMeters ?: return ""
        return if (d >= 1000) String.format("%.1f กม.", d / 1000.0) else "$d ม."
    }
}

data class RouteStep(
    val instruction: String,
    val distanceMeters: Int,
    val durationSeconds: Int,
    val maneuverType: String = "",
    val maneuverModifier: String = "",
    val lat: Double,
    val lon: Double
)

data class RouteData(
    val provider: String,
    val distanceMeters: Int,
    val durationSeconds: Int,
    val coordinates: List<Pair<Double, Double>>, // (lon, lat)
    val steps: List<RouteStep>
)

data class ParsedGoogleCoords(
    val lat: Double,
    val lon: Double,
    val label: String
)

data class MapLibreUiState(
    val searchQuery: String = "",
    val activeCategoryLabel: String? = null,
    val isSearching: Boolean = false,
    val isDropdownExpanded: Boolean = false,
    val searchResults: List<PlaceResult> = emptyList(),
    val searchError: String? = null,
    val showSearchThisArea: Boolean = false,
    val cameraLat: Double = 13.7563,
    val cameraLon: Double = 100.5018,
    val cameraBearing: Double = 0.0,
    val isNorthUpLocked: Boolean = false,
    val themeMode: MapThemeMode = MapThemeMode.AUTO_SUN,
    val effectiveDarkStyle: Boolean = true,
    val carMarkerStyle: CarMarkerStyle = CarMarkerStyle.CAR,
    val trafficEnabled: Boolean = true,
    val trafficAvailable: Boolean = true,
    val trafficProbe: String = "",
    val followCar: Boolean = true,
    val ttsEnabled: Boolean = true,
    val currentLat: Double = 13.7563,
    val currentLon: Double = 100.5018,
    val currentBearing: Float = 0f,
    val hasGpsFix: Boolean = false,
    val speedKmh: Int = 0,
    val inspectedPlace: PlaceResult? = null,
    val isReversingPlace: Boolean = false,
    val selectedPlace: PlaceResult? = null,
    val isRouting: Boolean = false,
    val isNavigating: Boolean = false,
    val activeInstruction: String = "",
    val distanceToNextStepMeters: Int = 0,
    val remainingDistanceMeters: Int = 0,
    val remainingDurationSeconds: Int = 0,
    val routeError: String? = null,
    val homePlace: PlaceResult? = null,
    val favorites: List<PlaceResult> = emptyList(),
    val searchHistory: List<PlaceResult> = emptyList(),
    val avoidTolls: Boolean = false,
    val avoidFerries: Boolean = false
)
