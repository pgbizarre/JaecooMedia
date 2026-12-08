package com.jaecoo.media.data

import android.content.ContentValues
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.jaecoo.media.BuildConfig
import com.jaecoo.media.dhizuku.DhizukuAppManager
import com.jaecoo.media.dhizuku.ManagedAppItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

enum class ServiceCleanMode {
    UNINSTALL_USER_APPS,
    HIDE_USER_APPS
}

data class ServiceBackupAppEntry(
    val packageName: String,
    val label: String,
    val isHidden: Boolean,
    val sizeMb: Double,
    val isCoreApp: Boolean = false
)

data class ServiceCenterUiState(
    val userApps: List<ServiceBackupAppEntry> = emptyList(),
    val hiddenAppsCount: Int = 0,
    val serviceHiddenCount: Int = 0,
    val latestBackupName: String? = null,
    val latestBackupSizeBytes: Long = 0L,
    val latestBackupAppCount: Int = 0,
    val isBusy: Boolean = false,
    val progressText: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class ServiceCenterManager(
    private val context: Context,
    private val dhizukuAppManager: DhizukuAppManager,
    private val m3uRepository: M3uRepository,
    private val radioRepository: RadioRepository
) {
    private val servicePrefs = context.getSharedPreferences(PREFS_SERVICE, Context.MODE_PRIVATE)
    private val backupDir = File(context.filesDir, "service_backups").apply { mkdirs() }

    private val _uiState = MutableStateFlow(ServiceCenterUiState())
    val uiState: StateFlow<ServiceCenterUiState> = _uiState.asStateFlow()

    suspend fun refreshSummary() = withContext(Dispatchers.IO) {
        val allApps = dhizukuAppManager.loadInstalledApps()
        val userApps = allApps
            .filter { isBackingUpUserApp(it) || isCoreBackupPackage(it.packageName) }
            .sortedWith(
                compareBy<ManagedAppItem> {
                    when (it.packageName) {
                        context.packageName -> 0
                        DhizukuAppManager.DHIZUKU_PACKAGE -> 1
                        else -> 2
                    }
                }.thenBy { it.label.lowercase(Locale.ROOT) }
            )
            .map { item ->
                val sizeMb = computeApkSizeBytes(item.packageName) / (1024.0 * 1024.0)
                ServiceBackupAppEntry(
                    packageName = item.packageName,
                    label = item.label,
                    isHidden = !item.isEnabled,
                    sizeMb = sizeMb,
                    isCoreApp = isCoreBackupPackage(item.packageName)
                )
            }
        val hiddenCount = allApps.count { !it.isEnabled }
        val serviceHiddenSet = getServiceHiddenPackages()
        val latest = getLatestBackupFile()
        val latestAppCount = latest?.let { readManifestAppCount(it) } ?: 0

        _uiState.update {
            it.copy(
                userApps = userApps,
                hiddenAppsCount = hiddenCount,
                serviceHiddenCount = serviceHiddenSet.size,
                latestBackupName = latest?.name,
                latestBackupSizeBytes = latest?.length() ?: 0L,
                latestBackupAppCount = latestAppCount
            )
        }
    }

    fun getLatestBackupFile(): File? {
        return backupDir.listFiles { f -> f.isFile && f.name.endsWith(".zip") }
            ?.maxByOrNull { it.lastModified() }
    }

    suspend fun createBackupZip(
        selectedPackages: Set<String>? = null,
        exportToDownloads: Boolean = false
    ): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                _uiState.update {
                    it.copy(
                        isBusy = true,
                        progressText = "กำลังรวบรวมรายชื่อแอปและตั้งค่า...",
                        statusMessage = null,
                        errorMessage = null
                    )
                }
                val allApps = dhizukuAppManager.loadInstalledApps()
                val userApps = allApps
                    .filter { app ->
                        (isBackingUpUserApp(app) || isCoreBackupPackage(app.packageName)) &&
                            (selectedPackages == null || selectedPackages.contains(app.packageName))
                    }
                    .sortedWith(
                        compareBy<ManagedAppItem> {
                            when (it.packageName) {
                                context.packageName -> 0
                                DhizukuAppManager.DHIZUKU_PACKAGE -> 1
                                else -> 2
                            }
                        }.thenBy { it.label.lowercase(Locale.ROOT) }
                    )
                val hiddenPackages = allApps.filter { !it.isEnabled }.map { it.packageName }

                val timestamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                val outFile = File(backupDir, "JaecooMedia-Backup-$timestamp.zip")

                val resolvedApps = userApps.mapNotNull { app ->
                    val apkFiles = resolveInstalledApkFiles(app.packageName)
                    if (apkFiles.isNotEmpty()) app to apkFiles else null
                }

                val appsJson = JSONArray()
                resolvedApps.forEach { (app, apkFiles) ->
                    val entriesArr = JSONArray()
                    apkFiles.forEachIndexed { splitIdx, _ ->
                        entriesArr.put("apks/${app.packageName}/part_$splitIdx.apk")
                    }
                    appsJson.put(
                        JSONObject().apply {
                            put("packageName", app.packageName)
                            put("label", app.label)
                            put("isHidden", !app.isEnabled)
                            put("apkEntries", entriesArr)
                        }
                    )
                }

                val manifest = JSONObject().apply {
                    put("formatVersion", 1)
                    put("createdAt", System.currentTimeMillis())
                    put("deviceModel", Build.MODEL ?: "")
                    put("jaecooVersion", BuildConfig.VERSION_NAME)
                    put("apps", appsJson)
                    put("hiddenPackages", JSONArray(hiddenPackages))
                    put("prefs", exportSharedPrefsJson())
                }

                ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { zos ->
                    // APKs are already ZIP-compressed, so level 0 is fast and avoids CPU overhead
                    zos.setLevel(Deflater.NO_COMPRESSION)

                    // Write manifest and settings first for instant metadata lookup
                    zos.putNextEntry(ZipEntry("backup_manifest.json"))
                    zos.write(manifest.toString(2).toByteArray(Charsets.UTF_8))
                    zos.closeEntry()

                    val m3uFile = File(context.filesDir, "m3u_profiles_v2.json")
                    if (m3uFile.exists()) {
                        zos.putNextEntry(ZipEntry("settings/m3u_profiles_v2.json"))
                        m3uFile.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }

                    resolvedApps.forEachIndexed { idx, (app, apkFiles) ->
                        _uiState.update {
                            it.copy(progressText = "กำลังสำรอง (${idx + 1}/${resolvedApps.size}): ${app.label}...")
                        }
                        apkFiles.forEachIndexed { splitIdx, srcApk ->
                            val entryName = "apks/${app.packageName}/part_$splitIdx.apk"
                            zos.putNextEntry(ZipEntry(entryName))
                            FileInputStream(srcApk).use { input ->
                                input.copyTo(zos, bufferSize = 65_536)
                            }
                            zos.closeEntry()
                        }
                    }
                }

                // Keep only the 2 most recent backup zips to preserve car storage
                backupDir.listFiles { f -> f.isFile && f.name.endsWith(".zip") }
                    ?.sortedByDescending { it.lastModified() }
                    ?.drop(2)
                    ?.forEach { runCatching { it.delete() } }

                if (exportToDownloads) {
                    saveZipToDownloads(outFile)
                }

                refreshSummary()
                val sizeMb = String.format(Locale.US, "%.1f MB", outFile.length() / (1024.0 * 1024.0))
                val msg = "สำรองข้อมูลสำเร็จ ${appsJson.length()} แอป ($sizeMb) พร้อมตั้งค่าทั้งหมด (${outFile.name})"
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        progressText = null,
                        statusMessage = msg,
                        errorMessage = null
                    )
                }
                outFile
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        progressText = null,
                        errorMessage = err.message ?: "สำรองข้อมูลไม่สำเร็จ"
                    )
                }
            }
        }

    suspend fun prepareForServiceCenter(
        mode: ServiceCleanMode,
        autoBackupFirst: Boolean = true,
        selectedPackages: Set<String>? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (mode == ServiceCleanMode.UNINSTALL_USER_APPS && !dhizukuAppManager.isDirectDeviceOwner()) {
                error("การลบแอปอัตโนมัติต้องโอนสิทธิ์ Device Owner ให้ JaecooMedia โดยตรงก่อน (หรือเลือกใช้โหมดซ่อนแอป)")
            }

            if (autoBackupFirst) {
                createBackupZip(selectedPackages = selectedPackages, exportToDownloads = false).getOrThrow()
            }

            _uiState.update {
                it.copy(
                    isBusy = true,
                    progressText = "กำลังเตรียมรายชื่อแอปเข้าศูนย์...",
                    statusMessage = null,
                    errorMessage = null
                )
            }

            val allApps = dhizukuAppManager.loadInstalledApps()
            val targets = allApps.filter { app ->
                isBackingUpUserApp(app) && (selectedPackages == null || selectedPackages.contains(app.packageName))
            }
            if (targets.isEmpty()) {
                refreshSummary()
                val msg = "ไม่มีแอปที่ติดตั้งเพิ่มเติมให้จัดการแล้ว"
                _uiState.update { it.copy(isBusy = false, progressText = null, statusMessage = msg) }
                return@runCatching msg
            }

            var okCount = 0
            val failed = mutableListOf<String>()
            val hiddenRecord = getServiceHiddenPackages().toMutableSet()

            targets.forEachIndexed { idx, app ->
                val actionLabel = if (mode == ServiceCleanMode.UNINSTALL_USER_APPS) "ลบ" else "ซ่อน"
                _uiState.update {
                    it.copy(progressText = "กำลัง$actionLabel (${idx + 1}/${targets.size}): ${app.label}...")
                }
                if (mode == ServiceCleanMode.UNINSTALL_USER_APPS) {
                    dhizukuAppManager.uninstallPackage(app.packageName)
                        .onSuccess { okCount++ }
                        .onFailure { failed.add(app.label) }
                } else {
                    if (app.isEnabled) {
                        dhizukuAppManager.setPackageVisible(app.packageName, visible = false)
                            .onSuccess {
                                okCount++
                                hiddenRecord.add(app.packageName)
                            }
                            .onFailure { failed.add(app.label) }
                    }
                }
            }

            if (mode == ServiceCleanMode.HIDE_USER_APPS) {
                saveServiceHiddenPackages(hiddenRecord)
            }
            dhizukuAppManager.refreshHomeLauncher()
            refreshSummary()

            val msg = buildString {
                if (mode == ServiceCleanMode.UNINSTALL_USER_APPS) {
                    append("เตรียมเข้าศูนย์สำเร็จ: ลบแอปเสริมแล้ว $okCount/${targets.size} แอป")
                } else {
                    append("เตรียมเข้าศูนย์สำเร็จ: ซ่อนแอปเสริมแล้ว $okCount แอป (ข้อมูลภายในแอปยังอยู่ครบ)")
                }
                if (failed.isNotEmpty()) {
                    append(" • ไม่สำเร็จ (${failed.size}): ${failed.take(4).joinToString(", ")}")
                }
            }
            _uiState.update {
                it.copy(
                    isBusy = false,
                    progressText = null,
                    statusMessage = msg,
                    errorMessage = null
                )
            }
            msg
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    isBusy = false,
                    progressText = null,
                    errorMessage = err.message ?: "เตรียมเข้าศูนย์ไม่สำเร็จ"
                )
            }
        }
    }

    suspend fun restoreHiddenAppsAfterService(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    progressText = "กำลังเปิดแสดงแอปที่ซ่อนไว้ทั้งหมด...",
                    statusMessage = null,
                    errorMessage = null
                )
            }
            val serviceHidden = getServiceHiddenPackages()
            val allHidden = dhizukuAppManager.loadInstalledApps()
                .filter { !it.isEnabled && (serviceHidden.isEmpty() || serviceHidden.contains(it.packageName)) }

            var restored = 0
            allHidden.forEachIndexed { idx, app ->
                _uiState.update {
                    it.copy(progressText = "กำลังเปิดแสดง (${idx + 1}/${allHidden.size}): ${app.label}...")
                }
                if (dhizukuAppManager.setPackageVisible(app.packageName, visible = true).isSuccess) {
                    restored++
                }
            }
            saveServiceHiddenPackages(emptySet())
            dhizukuAppManager.refreshHomeLauncher()
            refreshSummary()

            val msg = "เปิดแสดงแอปคืนค่าเรียบร้อย $restored แอป"
            _uiState.update { it.copy(isBusy = false, progressText = null, statusMessage = msg) }
            msg
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    isBusy = false,
                    progressText = null,
                    errorMessage = err.message ?: "คืนค่าแอปที่ซ่อนไม่สำเร็จ"
                )
            }
        }
    }

    suspend fun resetCarToFactoryStock(
        autoBackupFirst: Boolean = true,
        selectedPackages: Set<String>? = null,
        promptSelfDeleteOnDevice: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (autoBackupFirst) {
                createBackupZip(selectedPackages = selectedPackages, exportToDownloads = true).getOrThrow()
            }

            _uiState.update {
                it.copy(
                    isBusy = true,
                    progressText = "กำลังเปิดแสดงแอปทั้งหมดที่เคยซ่อนไว้ (คืนค่าระบบเดิม)...",
                    statusMessage = null,
                    errorMessage = null
                )
            }

            val allApps = dhizukuAppManager.loadInstalledApps()

            // 1) Unhide EVERY hidden app (including hidden stock/system apps) before removing DO
            val hiddenApps = allApps.filter { !it.isEnabled && it.packageName != context.packageName }
            var unhiddenCount = 0
            hiddenApps.forEachIndexed { idx, app ->
                _uiState.update {
                    it.copy(progressText = "กำลังเปิดแสดงแอปเดิม (${idx + 1}/${hiddenApps.size}): ${app.label}...")
                }
                if (dhizukuAppManager.setPackageVisible(app.packageName, visible = true).isSuccess) {
                    unhiddenCount++
                }
            }
            saveServiceHiddenPackages(emptySet())

            // 2) Uninstall user-installed apps, then clear Device Owner FIRST
            //    BEFORE touching Dhizuku (uninstalling Dhizuku revokes its permission and kills this app immediately).
            val isDirect = dhizukuAppManager.isDirectDeviceOwner()
            var removedCount = 0
            val targets = allApps.filter { app ->
                isStrictUserInstalledApp(app.packageName) &&
                    (selectedPackages == null || selectedPackages.isEmpty() || selectedPackages.contains(app.packageName))
            }
            if (isDirect) {
                targets.forEachIndexed { idx, app ->
                    _uiState.update {
                        it.copy(progressText = "กำลังลบแอปเสริม (${idx + 1}/${targets.size}): ${app.label}...")
                    }
                    if (dhizukuAppManager.uninstallPackage(app.packageName).isSuccess) {
                        removedCount++
                    }
                }
                _uiState.update { it.copy(progressText = "กำลังยกเลิกสิทธิ์ Device Owner ของ JaecooMedia...") }
                dhizukuAppManager.clearDirectDeviceOwner().getOrThrow()
            }

            dhizukuAppManager.refreshHomeLauncher()
            refreshSummary()

            val msg = buildString {
                append("เตรียมรถเดิมเข้าศูนย์สำเร็จ: เปิดแสดงแอปที่ซ่อน $unhiddenCount แอป")
                if (isDirect) {
                    append(" • ลบแอปเสริม $removedCount/${targets.size} แอป • ล้างสิทธิ์ Device Owner แล้ว")
                } else {
                    append(" • โปรดลบ JaecooMedia และ Dhizuku เพื่อกลับเป็นรถเดิม 100%")
                }
            }
            _uiState.update {
                it.copy(
                    isBusy = false,
                    progressText = null,
                    statusMessage = msg,
                    errorMessage = null
                )
            }

            if (promptSelfDeleteOnDevice) {
                kotlinx.coroutines.delay(350L)
                dhizukuAppManager.promptUninstallPackage(context.packageName)
                if (dhizukuAppManager.isDhizukuInstalled()) {
                    dhizukuAppManager.promptUninstallPackage(DhizukuAppManager.DHIZUKU_PACKAGE)
                }
            }
            msg
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    isBusy = false,
                    progressText = null,
                    errorMessage = err.message ?: "ล้างรถกลับเป็นค่าเดิมไม่สำเร็จ"
                )
            }
        }
    }

    suspend fun restoreFromBackupZip(zipFile: File): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!zipFile.exists() || zipFile.length() == 0L) {
                error("ไม่พบไฟล์สำรอง .zip")
            }
            _uiState.update {
                it.copy(
                    isBusy = true,
                    progressText = "กำลังแตกไฟล์สำรองและอ่านข้อมูล...",
                    statusMessage = null,
                    errorMessage = null
                )
            }

            val stageDir = File(context.cacheDir, "service_restore_stage").apply {
                deleteRecursively()
                mkdirs()
            }

            try {
                try {
                    ZipFile(zipFile).use { zip ->
                        val allEntries = zip.entries().asSequence().toList()
                        val fileEntries = allEntries.filter { entry ->
                            if (entry.isDirectory) return@filter false
                            val normalized = entry.name.replace('\\', '/').trimStart('/')
                            normalized.isNotEmpty() &&
                                !normalized.startsWith("__MACOSX/") &&
                                !normalized.endsWith("/.DS_Store") &&
                                normalized != ".DS_Store"
                        }
                        val totalFiles = maxOf(1, fileEntries.size)
                        fileEntries.forEachIndexed { index, entry ->
                            val cleanName = entry.name.replace('\\', '/').trimStart('/')
                            val outFile = File(stageDir, cleanName)
                            if (!outFile.canonicalPath.startsWith(stageDir.canonicalPath + File.separator)) {
                                error("ไฟล์ ZIP ไม่ถูกต้อง")
                            }
                            outFile.parentFile?.mkdirs()
                            zip.getInputStream(entry).use { zis ->
                                BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
                                    zis.copyTo(bos, bufferSize = 65_536)
                                }
                            }
                            if (index == fileEntries.lastIndex || index % 3 == 0) {
                                val pct = ((index + 1) * 100) / totalFiles
                                _uiState.update {
                                    it.copy(progressText = "กำลังแตกไฟล์สำรอง ($pct%)...")
                                }
                            }
                        }
                    }
                } catch (ze: ZipException) {
                    error("ไฟล์ .zip ไม่สมบูรณ์หรืออัปโหลดไม่ครบ (${ze.message ?: "invalid zip"}) กรุณาลองใหม่อีกครั้ง")
                }

                val rootManifest = File(stageDir, "backup_manifest.json")
                val manifestFile = if (rootManifest.exists()) {
                    rootManifest
                } else {
                    stageDir.walkTopDown().firstOrNull { it.isFile && it.name == "backup_manifest.json" }
                }
                if (manifestFile == null || !manifestFile.exists()) {
                    val found = stageDir.listFiles()
                        ?.take(5)
                        ?.joinToString(", ") { it.name }
                        .orEmpty()
                    val detail = if (found.isNotBlank()) " (พบในไฟล์: $found)" else ""
                    error("ไม่พบ backup_manifest.json ในไฟล์สำรองนี้$detail")
                }
                val contentRoot = manifestFile.parentFile ?: stageDir
                val manifest = JSONObject(manifestFile.readText())

                // 1) Restore JaecooMedia M3U profiles + preferences
                val m3uBackup = File(contentRoot, "settings/m3u_profiles_v2.json")
                if (m3uBackup.exists()) {
                    m3uBackup.copyTo(File(context.filesDir, "m3u_profiles_v2.json"), overwrite = true)
                    m3uRepository.reloadFromDisk()
                }
                manifest.optJSONObject("prefs")?.let { prefsObj ->
                    importSharedPrefsJson(prefsObj)
                    radioRepository.reloadFromPrefs()
                }

                // 2) Install every backed up app APK / Split APKs
                val appsArr = manifest.optJSONArray("apps") ?: JSONArray()
                var installedOk = 0
                val failedApps = mutableListOf<String>()
                for (i in 0 until appsArr.length()) {
                    val appObj = appsArr.optJSONObject(i) ?: continue
                    val pkg = appObj.optString("packageName")
                    val label = appObj.optString("label").ifBlank { pkg }
                    if (pkg.isBlank() || pkg == context.packageName) continue

                    _uiState.update {
                        it.copy(progressText = "กำลังติดตั้งคืน (${i + 1}/${appsArr.length()}): $label...")
                    }

                    val entriesArr = appObj.optJSONArray("apkEntries") ?: JSONArray()
                    val apkFiles = buildList {
                        for (j in 0 until entriesArr.length()) {
                            val rel = entriesArr.optString(j)
                            if (rel.isNotBlank()) {
                                val normalizedRel = rel.replace('\\', '/').trimStart('/')
                                val f = File(contentRoot, normalizedRel)
                                if (f.exists()) add(f)
                            }
                        }
                    }

                    if (apkFiles.isNotEmpty()) {
                        dhizukuAppManager.installPackageApks(apkFiles)
                            .onSuccess { installedOk++ }
                            .onFailure { failedApps.add(label) }
                    }
                }

                // 3) Re-apply hidden app states
                val hiddenArr = manifest.optJSONArray("hiddenPackages") ?: JSONArray()
                for (i in 0 until hiddenArr.length()) {
                    val hPkg = hiddenArr.optString(i)
                    if (hPkg.isNotBlank() && hPkg != context.packageName) {
                        dhizukuAppManager.setPackageVisible(hPkg, visible = false)
                    }
                }

                dhizukuAppManager.refreshHomeLauncher()
                refreshSummary()

                val msg = buildString {
                    append("คืนค่าสำเร็จ: ติดตั้งคืน $installedOk/${appsArr.length()} แอป และกู้คืนตั้งค่า JaecooMedia แล้ว")
                    if (failedApps.isNotEmpty()) {
                        append(" • ไม่สำเร็จ (${failedApps.size}): ${failedApps.take(4).joinToString(", ")}")
                    }
                }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        progressText = null,
                        statusMessage = msg,
                        errorMessage = null
                    )
                }
                msg
            } finally {
                stageDir.deleteRecursively()
            }
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    isBusy = false,
                    progressText = null,
                    errorMessage = err.message ?: "คืนค่าจากไฟล์สำรองไม่สำเร็จ"
                )
            }
        }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    private fun isCoreBackupPackage(packageName: String): Boolean {
        return packageName == context.packageName ||
            packageName == DhizukuAppManager.DHIZUKU_PACKAGE
    }

    private fun isBackingUpUserApp(item: ManagedAppItem): Boolean {
        return !item.isSystemApp &&
            !item.isProtected &&
            item.packageName != context.packageName &&
            !isReservedStockPrefix(item.packageName)
    }

    fun isUserAppSafeToUninstall(packageName: String): Boolean {
        return isStrictUserInstalledApp(packageName)
    }

    /**
     * Extra-strict guard for factory reset: checks live ApplicationInfo flags & APK path
     * so pre-installed or updated car/system apps are NEVER uninstalled.
     */
    private fun isStrictUserInstalledApp(packageName: String): Boolean {
        if (packageName == context.packageName ||
            packageName == DhizukuAppManager.DHIZUKU_PACKAGE ||
            isReservedStockPrefix(packageName)
        ) {
            return false
        }
        val appInfo = runCatching {
            context.packageManager.getApplicationInfo(packageName, 0)
        }.getOrNull() ?: return false
        val isSys = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
        val isUpdatedSys = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        if (isSys || isUpdatedSys) return false
        val srcDir = appInfo.sourceDir.orEmpty()
        return srcDir.startsWith("/data/app")
    }

    private fun isReservedStockPrefix(pkg: String): Boolean {
        return pkg == "android" ||
            pkg.startsWith("com.android.car.") ||
            pkg == "com.android.car" ||
            pkg.startsWith("com.android.systemui") ||
            pkg.startsWith("com.android.settings") ||
            pkg.startsWith("com.android.providers.") ||
            pkg.startsWith("com.chery.") ||
            pkg.startsWith("com.jaecoo.car") ||
            pkg.startsWith("com.omoda.") ||
            pkg.startsWith("com.desay") ||
            pkg.startsWith("com.flyaudio") ||
            pkg.startsWith("com.android.vending") ||
            pkg.startsWith("com.google.android.gms") ||
            pkg.startsWith("com.google.android.gsf")
    }

    private fun resolveInstalledApkFiles(packageName: String): List<File> {
        val pm = context.packageManager
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, flags)
            }
        }.getOrNull() ?: return emptyList()

        val result = mutableListOf<File>()
        info.sourceDir?.let { src ->
            val f = File(src)
            if (f.exists() && f.canRead()) result.add(f)
        }
        info.splitSourceDirs?.forEach { split ->
            val f = File(split)
            if (f.exists() && f.canRead()) result.add(f)
        }
        return result
    }

    private fun computeApkSizeBytes(packageName: String): Long {
        return resolveInstalledApkFiles(packageName).sumOf { it.length() }
    }

    private fun readManifestAppCount(zipFile: File): Int {
        return runCatching {
            ZipFile(zipFile).use { zip ->
                val entry = zip.getEntry("backup_manifest.json")
                    ?: zip.entries().asSequence().firstOrNull { e ->
                        !e.isDirectory && e.name.replace('\\', '/').endsWith("/backup_manifest.json")
                    }
                    ?: return 0
                zip.getInputStream(entry).use { input ->
                    val json = JSONObject(input.bufferedReader().readText())
                    json.optJSONArray("apps")?.length() ?: 0
                }
            }
        }.getOrDefault(0)
    }

    private fun exportSharedPrefsJson(): JSONObject {
        val allPrefs = JSONObject()
        APP_PREF_FILES.forEach { prefName ->
            val prefs = context.getSharedPreferences(prefName, Context.MODE_PRIVATE)
            val entries = JSONObject()
            prefs.all.forEach { (key, value) ->
                val entry = when (value) {
                    is Boolean -> JSONObject().put("t", "bool").put("v", value)
                    is Int -> JSONObject().put("t", "int").put("v", value)
                    is Long -> JSONObject().put("t", "long").put("v", value)
                    is Float -> JSONObject().put("t", "float").put("v", value.toDouble())
                    is String -> JSONObject().put("t", "string").put("v", value)
                    is Set<*> -> JSONObject().put("t", "set").put("v", JSONArray(value.filterIsInstance<String>()))
                    else -> null
                }
                if (entry != null) entries.put(key, entry)
            }
            allPrefs.put(prefName, entries)
        }
        return allPrefs
    }

    private fun importSharedPrefsJson(allPrefs: JSONObject) {
        APP_PREF_FILES.forEach { prefName ->
            val entries = allPrefs.optJSONObject(prefName) ?: return@forEach
            val editor = context.getSharedPreferences(prefName, Context.MODE_PRIVATE).edit()
            val keys = entries.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = entries.optJSONObject(key) ?: continue
                when (obj.optString("t")) {
                    "bool" -> editor.putBoolean(key, obj.optBoolean("v"))
                    "int" -> editor.putInt(key, obj.optInt("v"))
                    "long" -> editor.putLong(key, obj.optLong("v"))
                    "float" -> editor.putFloat(key, obj.optDouble("v").toFloat())
                    "string" -> editor.putString(key, obj.optString("v"))
                    "set" -> {
                        val arr = obj.optJSONArray("v") ?: JSONArray()
                        val set = buildSet {
                            for (i in 0 until arr.length()) add(arr.optString(i))
                        }
                        editor.putStringSet(key, set)
                    }
                }
            }
            editor.commit()
        }
    }

    private fun getServiceHiddenPackages(): Set<String> {
        return servicePrefs.getStringSet(KEY_SERVICE_HIDDEN_PKGS, emptySet()) ?: emptySet()
    }

    private fun saveServiceHiddenPackages(pkgs: Set<String>) {
        servicePrefs.edit().putStringSet(KEY_SERVICE_HIDDEN_PKGS, pkgs).apply()
    }

    private fun saveZipToDownloads(zipFile: File) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, zipFile.name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
                resolver.openOutputStream(uri)?.use { out ->
                    zipFile.inputStream().use { it.copyTo(out) }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } else {
                @Suppress("DEPRECATION")
                val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                dl.mkdirs()
                zipFile.copyTo(File(dl, zipFile.name), overwrite = true)
            }
        }
    }

    companion object {
        private const val PREFS_SERVICE = "service_center_prefs"
        private const val KEY_SERVICE_HIDDEN_PKGS = "service_hidden_packages"
        private val APP_PREF_FILES = listOf(
            "audio_prefs",
            "radio_prefs",
            "youtube_prefs",
            "wifi_prefs",
            "jaecoo_updater",
            "smarttube_auth"
        )
    }
}
