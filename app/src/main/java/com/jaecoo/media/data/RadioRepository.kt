package com.jaecoo.media.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class RadioRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("radio_prefs", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val _stations = MutableStateFlow<List<RadioStation>>(emptyList())
    val stations: StateFlow<List<RadioStation>> = _stations.asStateFlow()

    init {
        loadLocalInitial()
    }

    private fun getFavoriteIds(): MutableSet<String> {
        return prefs.getStringSet(KEY_FAVORITES, emptySet())?.toMutableSet() ?: mutableSetOf()
    }

    fun reloadFromPrefs() {
        loadLocalInitial()
    }

    private fun loadLocalInitial() {
        val cachedJson = prefs.getString(KEY_CACHED_JSON, null)
        val rawText = if (!cachedJson.isNullOrBlank()) {
            cachedJson
        } else {
            runCatching {
                context.assets.open("thai_radio_fallback.json").bufferedReader().use { it.readText() }
            }.getOrNull().orEmpty()
        }
        if (rawText.isNotBlank()) {
            val favs = getFavoriteIds()
            _stations.value = parseStationArray(rawText, favs)
        }
    }

    suspend fun refreshFromOnline(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val mirrors = listOf(
                "https://de1.api.radio-browser.info/json/stations/bycountrycodeexact/TH?hidebroken=true&order=votes&reverse=true&limit=250",
                "https://nl1.api.radio-browser.info/json/stations/bycountrycodeexact/TH?hidebroken=true&order=votes&reverse=true&limit=250",
                "https://at1.api.radio-browser.info/json/stations/bycountrycodeexact/TH?hidebroken=true&order=votes&reverse=true&limit=250"
            )

            var bodyStr: String? = null
            var lastErr: Throwable? = null
            for (url in mirrors) {
                try {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", "JaecooMedia/3.2")
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            bodyStr = resp.body?.string()
                        } else {
                            lastErr = IllegalStateException("HTTP ${resp.code}")
                        }
                    }
                    if (!bodyStr.isNullOrBlank()) break
                } catch (t: Throwable) {
                    lastErr = t
                }
            }

            val raw = bodyStr ?: throw (lastErr ?: IllegalStateException("เชื่อมต่อคลังสถานีวิทยุไม่สำเร็จ"))
            val arr = JSONArray(raw)
            val normalized = JSONArray()
            val seen = HashSet<String>()

            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optInt("lastcheckok", 1) != 1) continue
                val streamUrl = o.optString("url_resolved").ifBlank { o.optString("url") }.trim()
                val name = o.optString("name").trim()
                val tags = o.optString("tags").trim()
                if (name.isBlank() || streamUrl.isBlank()) continue
                if (tags.contains("hls video", ignoreCase = true) ||
                    (name.contains("TV", ignoreCase = false) && streamUrl.contains(".m3u8"))
                ) {
                    continue
                }
                val key = "${name.lowercase()}|$streamUrl"
                if (!seen.add(key)) continue
                normalized.put(
                    JSONObject()
                        .put("id", o.optString("stationuuid").ifBlank { "th_$i" })
                        .put("name", name)
                        .put("url", streamUrl)
                        .put("favicon", o.optString("favicon").trim())
                        .put("tags", tags)
                        .put("state", o.optString("state").trim())
                        .put("codec", o.optString("codec").trim())
                        .put("bitrate", o.optInt("bitrate", 0))
                )
            }

            if (normalized.length() == 0) {
                error("ไม่พบสถานีวิทยุที่ออนไลน์อยู่")
            }

            val normalizedJson = normalized.toString()
            prefs.edit().putString(KEY_CACHED_JSON, normalizedJson).apply()
            val parsed = parseStationArray(normalizedJson, getFavoriteIds())
            _stations.value = parsed
            parsed.size
        }
    }

    fun toggleFavorite(stationId: String) {
        val favs = getFavoriteIds()
        if (favs.contains(stationId)) {
            favs.remove(stationId)
        } else {
            favs.add(stationId)
        }
        prefs.edit().putStringSet(KEY_FAVORITES, favs).apply()
        _stations.value = _stations.value.map { st ->
            st.copy(isFavorite = favs.contains(st.id))
        }
    }

    private fun parseStationArray(jsonStr: String, favs: Set<String>): List<RadioStation> {
        return runCatching {
            val arr = JSONArray(jsonStr)
            val list = mutableListOf<RadioStation>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { "th_$i" }
                val name = o.optString("name").trim()
                val url = o.optString("url").trim()
                if (name.isBlank() || url.isBlank()) continue
                val tags = o.optString("tags").trim()
                val state = o.optString("state").trim()
                val category = classifyCategory(name, tags, state)
                list.add(
                    RadioStation(
                        id = id,
                        name = name,
                        streamUrl = url,
                        category = category,
                        tags = tags,
                        state = state,
                        logoUrl = o.optString("favicon").takeIf { it.isNotBlank() },
                        codec = o.optString("codec").trim(),
                        bitrate = o.optInt("bitrate", 0),
                        isFavorite = favs.contains(id)
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun classifyCategory(name: String, tags: String, state: String): String {
        val text = "$name $tags".lowercase()
        return when {
            text.contains("ลูกทุ่ง") || text.contains("looktung") || text.contains("รักไทย") ||
                text.contains("เพื่อชีวิต") || text.contains("หมอลำ") || text.contains("morlam") -> "ลูกทุ่ง / เพื่อชีวิต"
            text.contains("ข่าว") || text.contains("news") || text.contains("สวพ") ||
                text.contains("จส.") || text.contains("js100") || text.contains("traffic") ||
                text.contains("100.5") || text.contains("96.5") || text.contains("mcot") ||
                text.contains("ธัมมะ") || text.contains("ธรรมะ") || text.contains("talk") -> "ข่าว / จราจร / สาระ"
            text.contains("edm") || text.contains("dance") || text.contains("chill") ||
                text.contains("jazz") || text.contains("rock") || text.contains("lofi") ||
                text.contains("alternative") || text.contains("eazy") || text.contains("met 107") ||
                text.contains("retro") || text.contains("80s") || text.contains("90s") -> "สากล / ชิลล์"
            text.contains("pop") || text.contains("hits") || text.contains("top 40") ||
                text.contains("cool") || text.contains("green wave") || text.contains("flex") ||
                text.contains("efm") || text.contains("bkk") || text.contains("smile") ||
                text.contains("music") -> "เพลงฮิต / สตริง"
            state.isNotBlank() -> "ภูมิภาค / ทั่วไป"
            else -> "ภูมิภาค / ทั่วไป"
        }
    }

    companion object {
        private const val KEY_FAVORITES = "radio_favorite_ids"
        private const val KEY_CACHED_JSON = "radio_cached_stations_v1"
    }
}
