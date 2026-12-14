package com.jaecoo.media.data

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Environment
import android.os.StatFs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

class OfflineVideoManager(
    context: Context,
    private val youTubeRepository: YouTubeRepository
) {
    private val appContext = context.applicationContext
    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val indexLock = Any()

    private val offlineDir: File by lazy {
        val base = appContext.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: appContext.filesDir
        File(base, "offline_videos").apply { mkdirs() }
    }
    private val indexFile: File by lazy { File(offlineDir, "offline_index.json") }

    private val httpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(4, 5, TimeUnit.MINUTES))
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private val _offlineVideos = MutableStateFlow<List<OfflineVideoItem>>(emptyList())
    val offlineVideos: StateFlow<List<OfflineVideoItem>> = _offlineVideos.asStateFlow()

    private val _activeDownloads = MutableStateFlow<Map<String, OfflineDownloadProgress>>(emptyMap())
    val activeDownloads: StateFlow<Map<String, OfflineDownloadProgress>> = _activeDownloads.asStateFlow()

    private val _storageInfo = MutableStateFlow(StorageUsageInfo(0L, 0L, 0L, 0L, 0))
    val storageInfo: StateFlow<StorageUsageInfo> = _storageInfo.asStateFlow()

    private val downloadJobs = ConcurrentHashMap<String, Job>()

    init {
        refreshAll()
    }

    fun refreshAll() {
        val items = synchronized(indexLock) {
            loadIndexLocked().filter { File(it.filePath).exists() }
        }
        synchronized(indexLock) {
            saveIndexLocked(items)
        }
        _offlineVideos.value = items.sortedByDescending { it.downloadedAt }
        refreshStorageInfoInternal(items)
    }

    fun refreshStorageInfo() {
        refreshStorageInfoInternal(_offlineVideos.value)
    }

    private fun refreshStorageInfoInternal(items: List<OfflineVideoItem>) {
        runCatching {
            offlineDir.mkdirs()
            val stat = StatFs(offlineDir.absolutePath)
            val total = stat.totalBytes.coerceAtLeast(0L)
            val free = stat.availableBytes.coerceAtLeast(0L)
            val sysUsed = (total - free).coerceAtLeast(0L)
            val offlineUsed = items.sumOf { File(it.filePath).takeIf { f -> f.exists() }?.length() ?: it.fileSizeBytes }
            _storageInfo.value = StorageUsageInfo(
                totalBytes = total,
                freeBytes = free,
                systemUsedBytes = sysUsed,
                offlineUsedBytes = offlineUsed,
                offlineCount = items.size
            )
        }
    }

    fun getOfflineVideoByUrl(videoUrl: String): OfflineVideoItem? {
        val id = resolveVideoKey(videoUrl)
        return _offlineVideos.value.firstOrNull {
            it.videoId == id && File(it.filePath).exists()
        }
    }

    fun startDownload(
        video: YouTubeVideoItem,
        onError: (String) -> Unit = {},
        onComplete: (OfflineVideoItem) -> Unit = {}
    ) {
        if (video.isLive) {
            onError("ไม่สามารถดาวน์โหลดสตรีมไลฟ์สดได้")
            return
        }
        val videoId = resolveVideoKey(video.url)
        if (downloadJobs.containsKey(videoId)) return
        if (getOfflineVideoByUrl(video.url) != null) return

        updateDownloadProgress(
            OfflineDownloadProgress(
                videoId = videoId,
                url = video.url,
                title = video.title,
                progressPercent = 0,
                downloadedBytes = 0L,
                totalBytes = 0L,
                stageLabel = "เตรียมลิงก์ดาวน์โหลด..."
            )
        )

        val job = managerScope.launch {
            val tempVideoFile = File(offlineDir, "${videoId}_vid.part")
            val tempAudioFile = File(offlineDir, "${videoId}_aud.part")
            var outFile: File? = null
            try {
                val extracted = youTubeRepository.extractStreams(
                    videoUrl = video.url,
                    preferredStartHeight = 720,
                    isLiveHint = false
                ).getOrThrow()

                val metaVideo = extracted.video
                if (metaVideo.isLive) {
                    error("ไม่สามารถดาวน์โหลดสตรีมไลฟ์สดได้")
                }

                val selectedPlan = pickBestOfflineOption(extracted)
                    ?: error("ไม่พบไฟล์วิดีโอ MP4/WebM ที่รองรับการดาวน์โหลดสำหรับคลิปนี้")

                val opt = selectedPlan.option
                val audioUrl = selectedPlan.audioUrl
                val ext = selectedPlan.extension
                val finalFile = File(offlineDir, "$videoId.$ext")
                val tempOutFile = File(offlineDir, "$videoId.$ext.part")
                outFile = tempOutFile

                val ua = YouTubeRepository.userAgentForClient(extracted.sourceClient, opt.videoUrl)

                if (audioUrl == null) {
                    downloadChunkedFile(
                        url = opt.videoUrl,
                        userAgent = ua,
                        destFile = tempOutFile,
                        onProgress = { dlBytes, totalBytes ->
                            val pct = if (totalBytes > 0L) ((dlBytes * 96L) / totalBytes).toInt().coerceIn(1, 96) else 10
                            updateDownloadProgress(
                                OfflineDownloadProgress(
                                    videoId = videoId,
                                    url = video.url,
                                    title = metaVideo.title,
                                    progressPercent = pct,
                                    downloadedBytes = dlBytes,
                                    totalBytes = totalBytes,
                                    stageLabel = "กำลังดาวน์โหลดวิดีโอ (${opt.label})..."
                                )
                            )
                        }
                    )
                } else {
                    var videoTotal = 0L
                    downloadChunkedFile(
                        url = opt.videoUrl,
                        userAgent = ua,
                        destFile = tempVideoFile,
                        onProgress = { dlBytes, totalBytes ->
                            videoTotal = totalBytes
                            val pct = if (totalBytes > 0L) ((dlBytes * 68L) / totalBytes).toInt().coerceIn(1, 68) else 10
                            updateDownloadProgress(
                                OfflineDownloadProgress(
                                    videoId = videoId,
                                    url = video.url,
                                    title = metaVideo.title,
                                    progressPercent = pct,
                                    downloadedBytes = dlBytes,
                                    totalBytes = totalBytes,
                                    stageLabel = "กำลังโหลดภาพ (${opt.label})..."
                                )
                            )
                        }
                    )

                    val audioUa = YouTubeRepository.userAgentForClient(extracted.sourceClient, audioUrl)
                    downloadChunkedFile(
                        url = audioUrl,
                        userAgent = audioUa,
                        destFile = tempAudioFile,
                        onProgress = { dlBytes, totalBytes ->
                            val pct = 68 + if (totalBytes > 0L) ((dlBytes * 22L) / totalBytes).toInt().coerceIn(1, 22) else 10
                            updateDownloadProgress(
                                OfflineDownloadProgress(
                                    videoId = videoId,
                                    url = video.url,
                                    title = metaVideo.title,
                                    progressPercent = pct.coerceIn(68, 90),
                                    downloadedBytes = videoTotal + dlBytes,
                                    totalBytes = if (totalBytes > 0L) videoTotal + totalBytes else 0L,
                                    stageLabel = "กำลังโหลดเสียง..."
                                )
                            )
                        }
                    )

                    updateDownloadProgress(
                        OfflineDownloadProgress(
                            videoId = videoId,
                            url = video.url,
                            title = metaVideo.title,
                            progressPercent = 92,
                            downloadedBytes = tempVideoFile.length() + tempAudioFile.length(),
                            totalBytes = tempVideoFile.length() + tempAudioFile.length(),
                            stageLabel = "กำลังรวมภาพและเสียง..."
                        )
                    )
                    muxVideoAndAudio(
                        videoFile = tempVideoFile,
                        audioFile = tempAudioFile,
                        outputFile = tempOutFile,
                        useWebm = ext == "webm"
                    )
                }

                if (finalFile.exists()) finalFile.delete()
                if (!tempOutFile.renameTo(finalFile)) {
                    tempOutFile.copyTo(finalFile, overwrite = true)
                    tempOutFile.delete()
                }

                val thumbPath = downloadThumbnailIfPossible(videoId, metaVideo.thumbnailUrl ?: video.thumbnailUrl)
                val finalSize = finalFile.length()
                val durationSec = if (metaVideo.durationSeconds > 0L) metaVideo.durationSeconds else video.durationSeconds
                val entry = OfflineVideoItem(
                    videoId = videoId,
                    url = metaVideo.url.ifBlank { video.url },
                    title = metaVideo.title.ifBlank { video.title },
                    channelName = metaVideo.channelName.ifBlank { video.channelName },
                    durationSeconds = durationSec,
                    durationText = metaVideo.durationText.ifBlank { video.durationText },
                    qualityLabel = opt.label,
                    filePath = finalFile.absolutePath,
                    thumbnailPath = thumbPath,
                    thumbnailUrl = metaVideo.thumbnailUrl ?: video.thumbnailUrl,
                    fileSizeBytes = finalSize,
                    downloadedAt = System.currentTimeMillis()
                )

                synchronized(indexLock) {
                    val updated = buildList {
                        add(entry)
                        loadIndexLocked()
                            .filterNot { it.videoId == videoId }
                            .forEach { add(it) }
                    }
                    saveIndexLocked(updated)
                }
                refreshAll()
                onComplete(entry)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                onError("ดาวน์โหลดไม่สำเร็จ (${video.title}): ${err.message ?: "โปรดลองใหม่"}")
            } finally {
                tempVideoFile.delete()
                tempAudioFile.delete()
                outFile?.delete()
                downloadJobs.remove(videoId)
                removeDownloadProgress(videoId)
            }
        }
        downloadJobs[videoId] = job
    }

    fun cancelDownload(videoId: String) {
        downloadJobs.remove(videoId)?.cancel()
        removeDownloadProgress(videoId)
    }

    fun deleteOfflineVideo(videoId: String) {
        managerScope.launch {
            deleteOfflineVideoNow(videoId)
        }
    }

    fun deleteOfflineVideoNow(videoId: String) {
        synchronized(indexLock) {
            val list = loadIndexLocked()
            val target = list.firstOrNull { it.videoId == videoId }
            if (target != null) {
                runCatching { File(target.filePath).delete() }
                target.thumbnailPath?.let { tp -> runCatching { File(tp).delete() } }
            }
            saveIndexLocked(list.filterNot { it.videoId == videoId })
        }
        refreshAll()
    }

    fun deleteAllOfflineVideos() {
        managerScope.launch {
            deleteAllOfflineVideosNow()
        }
    }

    fun deleteAllOfflineVideosNow() {
        synchronized(indexLock) {
            val list = loadIndexLocked()
            list.forEach { entry ->
                runCatching { File(entry.filePath).delete() }
                entry.thumbnailPath?.let { tp -> runCatching { File(tp).delete() } }
            }
            saveIndexLocked(emptyList())
        }
        refreshAll()
    }

    private data class OfflineDownloadPlan(
        val option: YouTubeStreamOption,
        val audioUrl: String?,
        val extension: String
    )

    private fun pickBestOfflineOption(extracted: YouTubeExtractedStreams): OfflineDownloadPlan? {
        val vodOptions = extracted.options.filter { !it.isHls }
        if (vodOptions.isEmpty()) return null

        val chosenAudio = extracted.audioTracks.getOrNull(extracted.selectedAudioIndex)
            ?: extracted.audioTracks.firstOrNull()

        // 1. Prefer MP4 video + M4A audio up to 720p (fast native MediaMuxer MPEG-4 muxing)
        val mp4Adaptive = vodOptions
            .filter { it.audioUrl != null && it.container == "mp4" && it.height in 1..720 }
            .sortedByDescending { it.height }
            .firstOrNull()
        val mp4AudioUrl = if (chosenAudio?.container == "mp4") {
            chosenAudio.audioUrl
        } else {
            extracted.audioTracks.firstOrNull { it.container == "mp4" }?.audioUrl
        }
        if (mp4Adaptive != null && mp4AudioUrl != null) {
            return OfflineDownloadPlan(mp4Adaptive, mp4AudioUrl, "mp4")
        }

        // 2. Fallback: progressive single-file MP4 (<= 720p)
        val progressiveMp4 = vodOptions
            .filter { it.audioUrl == null && it.height in 1..720 }
            .sortedByDescending { it.height }
            .firstOrNull()
        if (progressiveMp4 != null) {
            return OfflineDownloadPlan(progressiveMp4, null, "mp4")
        }

        // 3. Fallback: WebM VP9 + Opus muxing
        val webmAdaptive = vodOptions
            .filter { it.audioUrl != null && it.container == "webm" && it.height in 1..720 }
            .sortedByDescending { it.height }
            .firstOrNull()
        val webmAudioUrl = if (chosenAudio?.container == "webm") {
            chosenAudio.audioUrl
        } else {
            extracted.audioTracks.firstOrNull { it.container == "webm" }?.audioUrl
        }
        if (webmAdaptive != null && webmAudioUrl != null) {
            return OfflineDownloadPlan(webmAdaptive, webmAudioUrl, "webm")
        }

        // 4. Final fallback: any non-HLS progressive stream
        val anyProg = vodOptions.firstOrNull { it.audioUrl == null }
        if (anyProg != null) {
            return OfflineDownloadPlan(anyProg, null, anyProg.container)
        }
        return null
    }

    private suspend fun downloadChunkedFile(
        url: String,
        userAgent: String,
        destFile: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ) {
        val effectiveUa = userAgent.ifBlank { YouTubeRepository.userAgentForStreamUrl(url) }
        val chunkSize = 2L * 1024L * 1024L
        var offset = 0L
        var totalSize = -1L
        var useRange = true

        FileOutputStream(destFile, false).use { out ->
            val buf = ByteArray(64 * 1024)
            while (coroutineContext.isActive) {
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("User-Agent", effectiveUa)
                if (useRange) {
                    val end = if (totalSize > 0L) minOf(offset + chunkSize - 1L, totalSize - 1L) else (offset + chunkSize - 1L)
                    if (totalSize > 0L && offset >= totalSize) break
                    reqBuilder.header("Range", "bytes=$offset-$end")
                }

                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.code == 416 && offset > 0L) {
                        totalSize = offset
                        return@downloadChunkedFile
                    }
                    if (!resp.isSuccessful) {
                        error("HTTP ${resp.code}")
                    }
                    if (resp.code == 200) {
                        useRange = false
                        val cl = resp.body?.contentLength() ?: -1L
                        if (cl > 0L) totalSize = cl
                    } else if (resp.code == 206) {
                        parseTotalFromContentRange(resp.header("Content-Range"))?.let { total ->
                            totalSize = total
                        }
                    }

                    val bodyStream = resp.body?.byteStream() ?: error("Empty response stream")
                    var chunkBytes = 0L
                    while (coroutineContext.isActive) {
                        val read = bodyStream.read(buf)
                        if (read < 0) break
                        out.write(buf, 0, read)
                        offset += read
                        chunkBytes += read
                        onProgress(offset, totalSize)
                    }

                    if (!useRange || (totalSize > 0L && offset >= totalSize) || chunkBytes == 0L) {
                        return
                    }
                }
            }
        }
    }

    private fun parseTotalFromContentRange(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val slash = header.lastIndexOf('/')
        if (slash < 0 || slash >= header.length - 1) return null
        return header.substring(slash + 1).trim().toLongOrNull()
    }

    private fun muxVideoAndAudio(
        videoFile: File,
        audioFile: File,
        outputFile: File,
        useWebm: Boolean
    ) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(audioFile.absolutePath)

            val format = if (useWebm) {
                MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
            } else {
                MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            }
            muxer = MediaMuxer(outputFile.absolutePath, format)

            val videoTrackIdx = findTrackIndex(videoExtractor, "video/")
            val audioTrackIdx = findTrackIndex(audioExtractor, "audio/")
            if (videoTrackIdx < 0 || audioTrackIdx < 0) {
                error("Missing video/audio track in downloaded streams")
            }

            videoExtractor.selectTrack(videoTrackIdx)
            audioExtractor.selectTrack(audioTrackIdx)

            val vFormat = videoExtractor.getTrackFormat(videoTrackIdx)
            val aFormat = audioExtractor.getTrackFormat(audioTrackIdx)
            val muxVideoTrack = muxer.addTrack(vFormat)
            val muxAudioTrack = muxer.addTrack(aFormat)

            muxer.start()

            val maxInputVideo = if (vFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                vFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(256 * 1024)
            } else {
                1024 * 1024
            }
            val maxInputAudio = if (aFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                aFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(128 * 1024)
            } else {
                256 * 1024
            }
            val buffer = ByteBuffer.allocateDirect(maxOf(maxInputVideo, maxInputAudio, 1024 * 1024))
            val info = MediaCodec.BufferInfo()

            copySamples(videoExtractor, muxer, muxVideoTrack, buffer, info)
            copySamples(audioExtractor, muxer, muxAudioTrack, buffer, info)

            muxer.stop()
        } finally {
            runCatching { muxer?.release() }
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
        }
    }

    private fun findTrackIndex(extractor: MediaExtractor, prefix: String): Int {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith(prefix, ignoreCase = true)) return i
        }
        return -1
    }

    private fun copySamples(
        extractor: MediaExtractor,
        muxer: MediaMuxer,
        muxTrackIndex: Int,
        buffer: ByteBuffer,
        bufferInfo: MediaCodec.BufferInfo
    ) {
        var lastPts = -1L
        while (true) {
            buffer.clear()
            val sampleSize = extractor.readSampleData(buffer, 0)
            if (sampleSize < 0) break
            val pts = extractor.sampleTime.coerceAtLeast(0L)
            val safePts = if (pts <= lastPts) lastPts + 1L else pts
            lastPts = safePts

            bufferInfo.offset = 0
            bufferInfo.size = sampleSize
            bufferInfo.presentationTimeUs = safePts
            @Suppress("DEPRECATION")
            bufferInfo.flags = extractor.sampleFlags
            muxer.writeSampleData(muxTrackIndex, buffer, bufferInfo)
            extractor.advance()
        }
    }

    private fun downloadThumbnailIfPossible(videoId: String, thumbUrl: String?): String? {
        if (thumbUrl.isNullOrBlank()) return null
        return runCatching {
            val dest = File(offlineDir, "thumb_$videoId.jpg")
            val req = Request.Builder().url(thumbUrl).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val bytes = resp.body?.bytes() ?: return null
                dest.writeBytes(bytes)
                dest.absolutePath
            }
        }.getOrNull()
    }

    private fun updateDownloadProgress(progress: OfflineDownloadProgress) {
        _activeDownloads.update { it + (progress.videoId to progress) }
    }

    private fun removeDownloadProgress(videoId: String) {
        _activeDownloads.update { it - videoId }
    }

    fun resolveVideoKey(url: String): String {
        return youTubeRepository.extractVideoId(url)
            ?: url.hashCode().toUInt().toString(16)
    }

    private fun loadIndexLocked(): List<OfflineVideoItem> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(indexFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("videoId")
                    val path = obj.optString("filePath")
                    if (id.isBlank() || path.isBlank()) continue
                    add(
                        OfflineVideoItem(
                            videoId = id,
                            url = obj.optString("url"),
                            title = obj.optString("title"),
                            channelName = obj.optString("channelName", "YouTube"),
                            durationSeconds = obj.optLong("durationSeconds", 0L),
                            durationText = obj.optString("durationText"),
                            qualityLabel = obj.optString("qualityLabel", "720p"),
                            filePath = path,
                            thumbnailPath = obj.optString("thumbnailPath").takeIf { it.isNotBlank() },
                            thumbnailUrl = obj.optString("thumbnailUrl").takeIf { it.isNotBlank() },
                            fileSizeBytes = obj.optLong("fileSizeBytes", 0L),
                            downloadedAt = obj.optLong("downloadedAt", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveIndexLocked(items: List<OfflineVideoItem>) {
        val arr = JSONArray()
        items.forEach { entry ->
            arr.put(
                JSONObject().apply {
                    put("videoId", entry.videoId)
                    put("url", entry.url)
                    put("title", entry.title)
                    put("channelName", entry.channelName)
                    put("durationSeconds", entry.durationSeconds)
                    put("durationText", entry.durationText)
                    put("qualityLabel", entry.qualityLabel)
                    put("filePath", entry.filePath)
                    put("thumbnailPath", entry.thumbnailPath.orEmpty())
                    put("thumbnailUrl", entry.thumbnailUrl.orEmpty())
                    put("fileSizeBytes", entry.fileSizeBytes)
                    put("downloadedAt", entry.downloadedAt)
                }
            )
        }
        offlineDir.mkdirs()
        indexFile.writeText(arr.toString())
    }
}
