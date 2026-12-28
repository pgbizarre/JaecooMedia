package com.jaecoo.gmaps.nav

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class SavedPlacesManager(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadHome(): PlaceResult? {
        val raw = prefs.getString(KEY_HOME, null) ?: return null
        return runCatching { jsonToPlace(JSONObject(raw)) }.getOrNull()
    }

    fun saveHome(place: PlaceResult?) {
        if (place == null) {
            prefs.edit().remove(KEY_HOME).apply()
        } else {
            prefs.edit().putString(KEY_HOME, placeToJson(place).toString()).apply()
        }
    }

    fun loadFavorites(): List<PlaceResult> {
        val raw = prefs.getString(KEY_FAVORITES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    add(jsonToPlace(arr.getJSONObject(i)))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun addFavorite(place: PlaceResult): List<PlaceResult> {
        val current = loadFavorites().toMutableList()
        current.removeAll {
            it.name.equals(place.name, ignoreCase = true) &&
                kotlin.math.abs(it.lat - place.lat) < 0.0008 &&
                kotlin.math.abs(it.lon - place.lon) < 0.0008
        }
        current.add(0, place)
        saveFavoritesList(current)
        return current
    }

    fun removeFavorite(place: PlaceResult): List<PlaceResult> {
        val current = loadFavorites().filterNot {
            it.name == place.name &&
                kotlin.math.abs(it.lat - place.lat) < 0.0008 &&
                kotlin.math.abs(it.lon - place.lon) < 0.0008
        }
        saveFavoritesList(current)
        return current
    }

    private fun saveFavoritesList(list: List<PlaceResult>) {
        val arr = JSONArray()
        list.forEach { arr.put(placeToJson(it)) }
        prefs.edit().putString(KEY_FAVORITES, arr.toString()).apply()
    }

    fun loadThemeMode(): MapThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, MapThemeMode.AUTO_SUN.name).orEmpty()
        return runCatching { MapThemeMode.valueOf(raw) }.getOrDefault(MapThemeMode.AUTO_SUN)
    }

    fun saveThemeMode(mode: MapThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    fun loadCarMarkerStyle(): CarMarkerStyle {
        val raw = prefs.getString(KEY_CAR_MARKER, CarMarkerStyle.CAR.name).orEmpty()
        return runCatching { CarMarkerStyle.valueOf(raw) }.getOrDefault(CarMarkerStyle.CAR)
    }

    fun saveCarMarkerStyle(style: CarMarkerStyle) {
        prefs.edit().putString(KEY_CAR_MARKER, style.name).apply()
    }

    fun loadAvoidTolls(): Boolean = prefs.getBoolean(KEY_AVOID_TOLLS, false)
    fun saveAvoidTolls(avoid: Boolean) = prefs.edit().putBoolean(KEY_AVOID_TOLLS, avoid).apply()

    fun loadAvoidFerries(): Boolean = prefs.getBoolean(KEY_AVOID_FERRIES, false)
    fun saveAvoidFerries(avoid: Boolean) = prefs.edit().putBoolean(KEY_AVOID_FERRIES, avoid).apply()

    fun loadHistory(): List<PlaceResult> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    add(jsonToPlace(arr.getJSONObject(i)))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun addHistory(place: PlaceResult): List<PlaceResult> {
        val current = loadHistory().toMutableList()
        current.removeAll {
            it.name.equals(place.name, ignoreCase = true) &&
                kotlin.math.abs(it.lat - place.lat) < 0.0008 &&
                kotlin.math.abs(it.lon - place.lon) < 0.0008
        }
        current.add(0, place)
        val trimmed = current.take(25)
        val arr = JSONArray()
        trimmed.forEach { arr.put(placeToJson(it)) }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
        return trimmed
    }

    fun clearHistory(): List<PlaceResult> {
        prefs.edit().remove(KEY_HISTORY).apply()
        return emptyList()
    }

    private fun placeToJson(p: PlaceResult): JSONObject = JSONObject()
        .put("name", p.name)
        .put("address", p.address)
        .put("lat", p.lat)
        .put("lon", p.lon)
        .put("source", p.source)
        .put("category", p.category)

    private fun jsonToPlace(obj: JSONObject): PlaceResult = PlaceResult(
        name = obj.optString("name", "สถานที่"),
        address = obj.optString("address", ""),
        lat = obj.optDouble("lat", 13.7563),
        lon = obj.optDouble("lon", 100.5018),
        source = obj.optString("source", ""),
        category = obj.optString("category", "")
    )

    companion object {
        private const val PREFS_NAME = "jaecoo_gmaps_saved_places"
        private const val KEY_HOME = "home_place"
        private const val KEY_FAVORITES = "favorites_list"
        private const val KEY_HISTORY = "search_history_list"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_CAR_MARKER = "car_marker_style"
        private const val KEY_AVOID_TOLLS = "avoid_tolls"
        private const val KEY_AVOID_FERRIES = "avoid_ferries"
    }
}
