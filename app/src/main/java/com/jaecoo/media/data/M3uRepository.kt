package com.jaecoo.media.data

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

class M3uRepository(private val context: Context) {
    private val stateFile = File(context.filesDir, "m3u_profiles_v2.json")
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _profiles = MutableStateFlow<List<M3uProfile>>(emptyList())
    val profiles: StateFlow<List<M3uProfile>> = _profiles.asStateFlow()

    private val _favorites = MutableStateFlow<Set<String>>(emptySet())
    val favorites: StateFlow<Set<String>> = _favorites.asStateFlow()

    init {
        loadFromDisk()
    }

    suspend fun addUrlProfile(name: String, url: String): Result<M3uProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = url.trim()
            val parsed = fetchAndParseUrl(cleanUrl)
            val profileName = name.trim().ifBlank {
                cleanUrl.substringAfterLast('/').substringBefore('?').ifBlank { "โปรไฟล์ M3U" }
            }
            val profile = M3uProfile(
                id = UUID.randomUUID().toString(),
                name = profileName,
                location = cleanUrl,
                isLocalFile = false,
                channels = parsed,
                updatedAt = System.currentTimeMillis()
            )
            _profiles.value = listOf(profile) + _profiles.value
            saveToDisk()
            profile
        }
    }

    suspend fun updateProfile(
        profileId: String,
        newName: String,
        newLocation: String
    ): Result<M3uProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val existing = _profiles.value.firstOrNull { it.id == profileId }
                ?: error("ไม่พบโปรไฟล์ที่ต้องการแก้ไข")

            val cleanName = newName.trim().ifBlank { existing.name }
            val cleanLoc = newLocation.trim().ifBlank { existing.location }

            val updatedChannels = if (!existing.isLocalFile && cleanLoc != existing.location) {
                fetchAndParseUrl(cleanLoc)
            } else {
                existing.channels
            }

            val updated = existing.copy(
                name = cleanName,
                location = cleanLoc,
                channels = updatedChannels,
                updatedAt = System.currentTimeMillis()
            )
            _profiles.value = _profiles.value.map { if (it.id == profileId) updated else it }
            saveToDisk()
            updated
        }
    }

    suspend fun refreshProfile(profileId: String): Result<M3uProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val existing = _profiles.value.firstOrNull { it.id == profileId }
                ?: error("ไม่พบโปรไฟล์")

            val parsed = if (existing.isLocalFile) {
                val uri = Uri.parse(existing.location)
                val content = if (uri.scheme == "file" || existing.location.startsWith("/")) {
                    val file = File(uri.path ?: existing.location)
                    if (!file.exists()) error("ไม่พบไฟล์ ${file.name}")
                    file.readText()
                } else {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                        it.readText()
                    } ?: error("ไม่สามารถอ่านไฟล์เดิมได้ (อาจต้องเลือกไฟล์ใหม่อีกครั้ง)")
                }
                M3uParser.parse(content, _favorites.value).also {
                    if (it.isEmpty()) error("ไม่พบรายการช่องในไฟล์นี้")
                }
            } else {
                fetchAndParseUrl(existing.location)
            }

            val updated = existing.copy(
                channels = parsed,
                updatedAt = System.currentTimeMillis()
            )
            _profiles.value = _profiles.value.map { if (it.id == profileId) updated else it }
            saveToDisk()
            updated
        }
    }

    suspend fun addUriProfile(customName: String?, uri: Uri): Result<M3uProfile> = withContext(Dispatchers.IO) {
        runCatching {
            // Try to persist URI read permission when supported
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                it.readText()
            } ?: error("ไม่สามารถเปิดไฟล์ที่เลือกได้")

            val parsed = M3uParser.parse(content, _favorites.value)
            if (parsed.isEmpty()) error("ไม่พบรายการช่องในไฟล์ M3U นี้")

            val resolvedName = customName?.trim()?.takeIf { it.isNotEmpty() }
                ?: queryDisplayName(uri)
                ?: "ไฟล์ M3U"

            val profile = M3uProfile(
                id = UUID.randomUUID().toString(),
                name = resolvedName,
                location = uri.toString(),
                isLocalFile = true,
                channels = parsed,
                updatedAt = System.currentTimeMillis()
            )
            _profiles.value = listOf(profile) + _profiles.value
            saveToDisk()
            profile
        }
    }

    suspend fun addLocalFileProfile(file: File): Result<M3uProfile> = withContext(Dispatchers.IO) {
        runCatching {
            if (!file.exists() || !file.canRead()) {
                error("ไม่สามารถอ่านไฟล์ ${file.name} ได้")
            }
            val content = file.readText()
            val parsed = M3uParser.parse(content, _favorites.value)
            if (parsed.isEmpty()) error("ไม่พบรายการช่องในไฟล์ ${file.name}")

            val profile = M3uProfile(
                id = UUID.randomUUID().toString(),
                name = file.nameWithoutExtension.ifBlank { file.name },
                location = file.absolutePath,
                isLocalFile = true,
                channels = parsed,
                updatedAt = System.currentTimeMillis()
            )
            _profiles.value = listOf(profile) + _profiles.value
            saveToDisk()
            profile
        }
    }

    suspend fun addTextProfile(customName: String?, rawContent: String): Result<M3uProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = M3uParser.parse(rawContent, _favorites.value)
            if (parsed.isEmpty()) error("ไม่พบรายการช่องในไฟล์ M3U ที่อัปโหลด")

            val importsDir = File(context.filesDir, "m3u_imports").apply { mkdirs() }
            val id = UUID.randomUUID().toString()
            val savedFile = File(importsDir, "$id.m3u")
            savedFile.writeText(rawContent)

            val resolvedName = customName?.trim()?.takeIf { it.isNotEmpty() } ?: "ไฟล์ M3U (รีโมต)"
            val profile = M3uProfile(
                id = id,
                name = resolvedName,
                location = savedFile.absolutePath,
                isLocalFile = true,
                channels = parsed,
                updatedAt = System.currentTimeMillis()
            )
            _profiles.value = listOf(profile) + _profiles.value
            saveToDisk()
            profile
        }
    }

    suspend fun addDemoProfile(): Result<M3uProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val demoM3u = """
                #EXTM3U
                #EXTINF:-1 group-title="ทดสอบระบบ",Big Buck Bunny (HLS Test)
                https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8
                #EXTINF:-1 group-title="ทดสอบระบบ",Sintel Trailer (MP4 Test)
                https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4
            """.trimIndent()
            val parsed = M3uParser.parse(demoM3u, _favorites.value)
            val profile = M3uProfile(
                id = "demo-profile",
                name = "ช่องทดสอบระบบ",
                location = "local://demo",
                isLocalFile = true,
                channels = parsed,
                updatedAt = System.currentTimeMillis()
            )
            _profiles.value = listOf(profile) + _profiles.value.filterNot { it.id == "demo-profile" }
            saveToDisk()
            profile
        }
    }

    suspend fun scanCommonM3uFiles(): List<File> = withContext(Dispatchers.IO) {
        val roots = listOfNotNull(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            File(Environment.getExternalStorageDirectory(), "LocalSend"),
            Environment.getExternalStorageDirectory()
        ).distinctBy { it.absolutePath }

        val found = mutableListOf<File>()
        roots.forEach { dir ->
            if (dir.exists() && dir.isDirectory && dir.canRead()) {
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && (f.name.endsWith(".m3u", true) || f.name.endsWith(".m3u8", true))) {
                        found.add(f)
                    } else if (f.isDirectory && f.canRead() && dir == Environment.getExternalStorageDirectory()) {
                        // check 1 level deep in storage root folders like Download/LocalSend
                        f.listFiles()?.forEach { sub ->
                            if (sub.isFile && (sub.name.endsWith(".m3u", true) || sub.name.endsWith(".m3u8", true))) {
                                found.add(sub)
                            }
                        }
                    }
                }
            }
        }
        found.distinctBy { it.absolutePath }.sortedByDescending { it.lastModified() }
    }

    fun deleteProfile(profileId: String) {
        _profiles.value = _profiles.value.filterNot { it.id == profileId }
        saveToDisk()
    }

    fun toggleFavorite(channel: M3uChannel) {
        val updatedFavs = _favorites.value.toMutableSet()
        if (!updatedFavs.add(channel.url)) {
            updatedFavs.remove(channel.url)
        }
        _favorites.value = updatedFavs
        _profiles.value = _profiles.value.map { profile ->
            profile.copy(
                channels = profile.channels.map {
                    if (it.url == channel.url) it.copy(isFavorite = updatedFavs.contains(it.url)) else it
                }
            )
        }
        saveToDisk()
    }

    private fun fetchAndParseUrl(cleanUrl: String): List<M3uChannel> {
        val req = Request.Builder()
            .url(cleanUrl)
            .header("User-Agent", DownloaderImpl.USER_AGENT)
            .build()
        val body = try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("ดาวน์โหลดไม่สำเร็จ (HTTP ${resp.code})")
                resp.body?.string() ?: error("ไฟล์ M3U ว่างเปล่า")
            }
        } catch (e: java.net.UnknownHostException) {
            error("ไม่มีอินเทอร์เน็ต หรือเข้าถึงเว็บนี้ไม่ได้ (${e.message ?: "ตรวจสอบ Wi-Fi / Hotspot บนรถ"})")
        } catch (e: java.net.SocketTimeoutException) {
            error("เชื่อมต่อเซิร์ฟเวอร์หมดเวลา (Timeout) กรุณาลองใหม่")
        } catch (e: java.io.IOException) {
            error("เชื่อมต่อไม่ได้: ${e.message ?: "ตรวจสอบอินเทอร์เน็ต"}")
        }
        val parsed = M3uParser.parse(body, _favorites.value)
        if (parsed.isEmpty()) error("ไม่พบรายการช่องในลิงก์นี้")
        return parsed
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getString(0)?.substringBeforeLast('.')
                    } else null
                }
        }.getOrNull()
    }

    private fun saveToDisk() {
        runCatching {
            val root = JSONObject()
            val favArray = JSONArray().apply {
                _favorites.value.forEach { put(it) }
            }
            val profilesArray = JSONArray().apply {
                _profiles.value.forEach { profile ->
                    val chArray = JSONArray().apply {
                        profile.channels.forEach { ch ->
                            put(
                                JSONObject().apply {
                                    put("id", ch.id)
                                    put("name", ch.name)
                                    put("url", ch.url)
                                    put("group", ch.group)
                                    put("logoUrl", ch.logoUrl ?: "")
                                }
                            )
                        }
                    }
                    put(
                        JSONObject().apply {
                            put("id", profile.id)
                            put("name", profile.name)
                            put("location", profile.location)
                            put("isLocalFile", profile.isLocalFile)
                            put("updatedAt", profile.updatedAt)
                            put("channels", chArray)
                        }
                    )
                }
            }
            root.put("favorites", favArray)
            root.put("profiles", profilesArray)
            stateFile.writeText(root.toString())
        }
    }

    fun reloadFromDisk() {
        loadFromDisk()
    }

    private fun loadFromDisk() {
        if (!stateFile.exists()) return
        runCatching {
            val root = JSONObject(stateFile.readText())
            val favs = buildSet {
                val arr = root.optJSONArray("favorites") ?: JSONArray()
                for (i in 0 until arr.length()) add(arr.getString(i))
            }
            val profilesList = buildList {
                val pArr = root.optJSONArray("profiles") ?: JSONArray()
                for (i in 0 until pArr.length()) {
                    val po = pArr.getJSONObject(i)
                    val chArr = po.optJSONArray("channels") ?: JSONArray()
                    val channels = buildList {
                        for (j in 0 until chArr.length()) {
                            val co = chArr.getJSONObject(j)
                            val url = co.optString("url")
                            add(
                                M3uChannel(
                                    id = co.optString("id"),
                                    name = co.optString("name"),
                                    url = url,
                                    group = co.optString("group", "ทั่วไป"),
                                    logoUrl = co.optString("logoUrl").ifBlank { null },
                                    isFavorite = favs.contains(url)
                                )
                            )
                        }
                    }
                    add(
                        M3uProfile(
                            id = po.optString("id"),
                            name = po.optString("name"),
                            location = po.optString("location"),
                            isLocalFile = po.optBoolean("isLocalFile"),
                            channels = channels,
                            updatedAt = po.optLong("updatedAt", System.currentTimeMillis())
                        )
                    )
                }
            }
            _favorites.value = favs
            _profiles.value = profilesList
        }
    }
}
