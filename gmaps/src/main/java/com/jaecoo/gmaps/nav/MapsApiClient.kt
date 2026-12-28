package com.jaecoo.gmaps.nav

import com.jaecoo.gmaps.PremiumLicenseManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

data class MapsRemoteConfig(
    val longdoEnabled: Boolean = false,
    val trafficEnabled: Boolean = false,
    val trafficProbe: String = "",
    val basemapDarkStyle: String = DEFAULT_DARK_STYLE,
    val basemapLightStyle: String = DEFAULT_LIGHT_STYLE
) {
    companion object {
        const val DEFAULT_DARK_STYLE = "https://tiles.openfreemap.org/styles/dark"
        const val DEFAULT_LIGHT_STYLE = "https://tiles.openfreemap.org/styles/liberty"
    }
}

class MapsApiClient(private val licenseManager: PremiumLicenseManager) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun trafficTileUrlTemplate(): String {
        val (serverUrl, token, deviceId) = licenseManager.getAuthCredentials()
        val encToken = URLEncoder.encode(token, StandardCharsets.UTF_8.name())
        val encDev = URLEncoder.encode(deviceId, StandardCharsets.UTF_8.name())
        return "$serverUrl/api/maps/traffic-tile/{z}/{x}/{y}?token=$encToken&deviceId=$encDev"
    }

    suspend fun fetchConfig(): MapsRemoteConfig = withContext(Dispatchers.IO) {
        val (serverUrl, token, deviceId) = licenseManager.getAuthCredentials()
        if (token.isBlank()) return@withContext MapsRemoteConfig()
        runCatching {
            val req = Request.Builder()
                .url("$serverUrl/api/maps/config")
                .header("Authorization", "Bearer $token")
                .header("X-Device-Id", deviceId)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching MapsRemoteConfig()
                val json = JSONObject(resp.body?.string().orEmpty())
                MapsRemoteConfig(
                    longdoEnabled = json.optBoolean("longdoEnabled", false),
                    trafficEnabled = json.optBoolean("trafficEnabled", false),
                    trafficProbe = json.optString("trafficProbe", ""),
                    basemapDarkStyle = json.optString("basemapDarkStyle", MapsRemoteConfig.DEFAULT_DARK_STYLE),
                    basemapLightStyle = json.optString("basemapLightStyle", MapsRemoteConfig.DEFAULT_LIGHT_STYLE)
                )
            }
        }.getOrDefault(MapsRemoteConfig())
    }

    suspend fun searchPlaces(
        query: String,
        lat: Double? = null,
        lon: Double? = null
    ): Result<List<PlaceResult>> = withContext(Dispatchers.IO) {
        val (serverUrl, token, deviceId) = licenseManager.getAuthCredentials()
        if (token.isBlank()) {
            return@withContext Result.failure(IllegalStateException("กรุณาเข้าสู่ระบบ Premium ก่อนค้นหา"))
        }
        runCatching {
            val encQ = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name())
            val sb = StringBuilder("$serverUrl/api/maps/search?q=$encQ")
            if (lat != null && lon != null) {
                sb.append("&lat=").append(lat).append("&lon=").append(lon)
            }
            val req = Request.Builder()
                .url(sb.toString())
                .header("Authorization", "Bearer $token")
                .header("X-Device-Id", deviceId)
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull() ?: JSONObject()
                if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                    error(json.optString("error").ifBlank { "ค้นหาสถานที่ล้มเหลว (HTTP ${resp.code})" })
                }
                val arr = json.optJSONArray("results")
                val out = mutableListOf<PlaceResult>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val pLat = obj.optDouble("lat", Double.NaN)
                        val pLon = obj.optDouble("lon", Double.NaN)
                        if (pLat.isNaN() || pLon.isNaN()) continue
                        out.add(
                            PlaceResult(
                                name = obj.optString("name", "สถานที่"),
                                address = obj.optString("address", ""),
                                lat = pLat,
                                lon = pLon,
                                source = obj.optString("source", ""),
                                category = obj.optString("category", ""),
                                distanceMeters = if (obj.isNull("distanceMeters")) null else obj.optInt("distanceMeters")
                            )
                        )
                    }
                }
                out
            }
        }
    }

    suspend fun fetchRoute(
        fromLat: Double,
        fromLon: Double,
        toLat: Double,
        toLon: Double,
        avoidTolls: Boolean = false,
        avoidFerries: Boolean = false
    ): Result<RouteData> = withContext(Dispatchers.IO) {
        val (serverUrl, token, deviceId) = licenseManager.getAuthCredentials()
        if (token.isBlank()) {
            return@withContext Result.failure(IllegalStateException("กรุณาเข้าสู่ระบบ Premium"))
        }
        runCatching {
            val url = "$serverUrl/api/maps/route?fromLat=$fromLat&fromLon=$fromLon&toLat=$toLat&toLon=$toLon" +
                "&avoidTolls=${if (avoidTolls) "1" else "0"}&avoidFerries=${if (avoidFerries) "1" else "0"}"
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .header("X-Device-Id", deviceId)
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull() ?: JSONObject()
                if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                    error(json.optString("error").ifBlank { "คำนวณเส้นทางไม่สำเร็จ (HTTP ${resp.code})" })
                }
                val coordsArr = json.optJSONArray("coordinates") ?: error("ไม่พบพิกัดเส้นทาง")
                val coords = ArrayList<Pair<Double, Double>>(coordsArr.length())
                for (i in 0 until coordsArr.length()) {
                    val pair = coordsArr.getJSONArray(i)
                    coords.add(pair.getDouble(0) to pair.getDouble(1))
                }
                val stepsArr = json.optJSONArray("steps")
                val steps = mutableListOf<RouteStep>()
                if (stepsArr != null) {
                    for (i in 0 until stepsArr.length()) {
                        val s = stepsArr.getJSONObject(i)
                        steps.add(
                            RouteStep(
                                instruction = s.optString("instruction", "ขับตรงไป"),
                                distanceMeters = s.optInt("distanceMeters", 0),
                                durationSeconds = s.optInt("durationSeconds", 0),
                                maneuverType = s.optString("maneuverType", ""),
                                maneuverModifier = s.optString("maneuverModifier", ""),
                                lat = s.optDouble("lat", toLat),
                                lon = s.optDouble("lon", toLon)
                            )
                        )
                    }
                }
                RouteData(
                    provider = json.optString("provider", "osrm"),
                    distanceMeters = json.optInt("distanceMeters", 0),
                    durationSeconds = json.optInt("durationSeconds", 0),
                    coordinates = coords,
                    steps = steps
                )
            }
        }
    }

    suspend fun reverseGeocode(lat: Double, lon: Double): Result<PlaceResult> = withContext(Dispatchers.IO) {
        val (serverUrl, token, deviceId) = licenseManager.getAuthCredentials()
        if (token.isBlank()) {
            return@withContext Result.success(
                PlaceResult(
                    name = "จุดที่ปักหมุดบนแผนที่",
                    address = String.format("%.5f, %.5f", lat, lon),
                    lat = lat,
                    lon = lon,
                    source = "coords"
                )
            )
        }
        runCatching {
            val req = Request.Builder()
                .url("$serverUrl/api/maps/reverse?lat=$lat&lon=$lon")
                .header("Authorization", "Bearer $token")
                .header("X-Device-Id", deviceId)
                .build()
            client.newCall(req).execute().use { resp ->
                val json = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrNull() ?: JSONObject()
                if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                    error(json.optString("error").ifBlank { "ไม่สามารถดึงชื่อจุดนี้ได้" })
                }
                PlaceResult(
                    name = json.optString("name", "จุดที่ปักหมุดบนแผนที่"),
                    address = json.optString("address", String.format("%.5f, %.5f", lat, lon)),
                    lat = lat,
                    lon = lon,
                    source = json.optString("source", "reverse")
                )
            }
        }
    }

    /**
     * Resolves short links (maps.app.goo.gl / goo.gl/maps) if needed and extracts coordinates.
     */
    suspend fun resolveGoogleUrlOrText(input: String): ParsedGoogleCoords? = withContext(Dispatchers.IO) {
        val direct = parseGoogleMapsCoordinates(input)
        if (direct != null) return@withContext direct

        val trimmed = input.trim()
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) return@withContext null

        runCatching {
            val req = Request.Builder()
                .url(trimmed)
                .header("User-Agent", "Mozilla/5.0")
                .build()
            client.newCall(req).execute().use { resp ->
                val finalUrl = resp.request.url.toString()
                parseGoogleMapsCoordinates(finalUrl)
            }
        }.getOrNull()
    }

    companion object {
        fun parseGoogleMapsCoordinates(rawUrl: String): ParsedGoogleCoords? {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return null

            // Check raw "lat,lon" input
            Regex("""^\s*(-?\d{1,2}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)\s*$""")
                .find(trimmed)?.let { m ->
                    val lat = m.groupValues[1].toDoubleOrNull()
                    val lon = m.groupValues[2].toDoubleOrNull()
                    if (lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0) {
                        return ParsedGoogleCoords(lat, lon, "พิกัดที่เลือก")
                    }
                }

            val placeTitle = Regex("""/maps/place/([^/@?]+)""")
                .find(trimmed)?.groupValues?.get(1)?.let {
                    runCatching { URLDecoder.decode(it, StandardCharsets.UTF_8.name()) }.getOrNull()?.replace('+', ' ')
                }.orEmpty()

            // !3dLAT!4dLNG (exact pin coordinate in Google Maps URLs)
            Regex("""!3d(-?\d+\.\d+)!4d(-?\d+\.\d+)""").find(trimmed)?.let { m ->
                val lat = m.groupValues[1].toDoubleOrNull()
                val lon = m.groupValues[2].toDoubleOrNull()
                if (lat != null && lon != null) {
                    return ParsedGoogleCoords(lat, lon, placeTitle.ifBlank { "หมุดจาก Google Maps" })
                }
            }

            // ?q=lat,lon or &destination=lat,lon or &ll=lat,lon
            Regex("""[?&](?:q|query|destination|ll|center)=(-?\d+\.\d+),(-?\d+\.\d+)""").find(trimmed)?.let { m ->
                val lat = m.groupValues[1].toDoubleOrNull()
                val lon = m.groupValues[2].toDoubleOrNull()
                if (lat != null && lon != null) {
                    return ParsedGoogleCoords(lat, lon, placeTitle.ifBlank { "หมุดจาก Google Maps" })
                }
            }

            // @lat,lon,zoom
            Regex("""@(-?\d+\.\d+),(-?\d+\.\d+)""").find(trimmed)?.let { m ->
                val lat = m.groupValues[1].toDoubleOrNull()
                val lon = m.groupValues[2].toDoubleOrNull()
                if (lat != null && lon != null) {
                    return ParsedGoogleCoords(lat, lon, placeTitle.ifBlank { "ตำแหน่งจาก Google Maps" })
                }
            }

            return null
        }
    }
}
