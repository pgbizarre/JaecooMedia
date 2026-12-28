package com.jaecoo.media.player

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.GestureDetector
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import com.jaecoo.media.JaecooMediaApp
import com.jaecoo.media.MainActivity
import com.jaecoo.media.R
import com.jaecoo.media.data.ActiveMedia
import com.jaecoo.media.remote.QrCodeHelper
import com.jaecoo.media.remote.WebRemoteServer
import com.jaecoo.media.remote.WebRemoteStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

class PopupPlayerService : Service() {

    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null
    private var playerView: PlayerView? = null
    private var controlsContainer: View? = null
    private var playPauseBtn: ImageButton? = null
    private var prevBtn: ImageButton? = null
    private var nextBtn: ImageButton? = null
    private var repeatBtn: ImageButton? = null
    private var upNextContainer: View? = null
    private var upNextHeader: TextView? = null
    private var upNextList: LinearLayout? = null
    private var remotePanel: View? = null
    private var remoteQrView: ImageView? = null
    private var remoteUrlView: TextView? = null
    private var remoteHintView: TextView? = null
    private var seekBar: SeekBar? = null
    private var timeTextView: TextView? = null
    private var seekFeedbackView: TextView? = null
    private var titleView: TextView? = null
    private var lastQrUrl: String? = null
    private var isUserScrubbing = false
    private lateinit var layoutParams: WindowManager.LayoutParams

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val hideHandler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable {
        controlsContainer?.visibility = View.GONE
    }
    private val seekHideRunnable = Runnable {
        seekFeedbackView?.visibility = View.GONE
    }

    private val playerManager: PlayerManager
        get() = (application as JaecooMediaApp).playerManager

    private val webRemoteServer: WebRemoteServer
        get() = (application as JaecooMediaApp).webRemoteServer

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updatePlayPauseIcon(isPlaying)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        startAsForeground()
        showOverlay()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                playerManager.stopAndClear()
                stopSelf()
            }
            ACTION_RETURN_TO_APP -> {
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startAsForeground() {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingOpen = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, PopupPlayerService::class.java).apply {
            action = ACTION_STOP
        }
        val pendingStop = PendingIntent.getService(
            this,
            101,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = playerManager.uiState.value.activeMedia?.title ?: "JaecooMedia Popup"
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_play)
            .setContentTitle("กำลังเล่นหน้าต่างลอย (Popup)")
            .setContentText(title)
            .setContentIntent(pendingOpen)
            .addAction(R.drawable.ic_close, "ปิด", pendingStop)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    @SuppressLint("ClickableViewAccessibility", "InflateParams")
    private fun showOverlay() {
        if (overlayView != null) return

        val metrics = resources.displayMetrics
        val screenWidth = metrics.widthPixels
        val screenHeight = metrics.heightPixels
        val maxWidthByHeight = (screenHeight * 0.82f * 16f / 9f).roundToInt()
        val initialWidth = minOf(
            (screenWidth * 0.74f).roundToInt(),
            maxWidthByHeight
        ).coerceAtLeast(dpToPx(320).coerceAtMost(screenWidth))
        val initialHeight = (initialWidth * 9f / 16f).roundToInt()

        layoutParams = WindowManager.LayoutParams(
            initialWidth,
            initialHeight,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (screenWidth - initialWidth) / 2
            y = ((screenHeight - initialHeight) / 3).coerceIn(dpToPx(16), (screenHeight - initialHeight).coerceAtLeast(0))
        }

        val view = LayoutInflater.from(this).inflate(R.layout.popup_overlay, null)
        overlayView = view
        playerView = view.findViewById(R.id.popup_player_view)
        controlsContainer = view.findViewById(R.id.popup_controls)
        playPauseBtn = view.findViewById(R.id.btn_popup_play_pause)
        prevBtn = view.findViewById(R.id.btn_popup_prev)
        nextBtn = view.findViewById(R.id.btn_popup_next)
        repeatBtn = view.findViewById(R.id.btn_popup_repeat)
        upNextContainer = view.findViewById(R.id.popup_up_next_container)
        upNextHeader = view.findViewById(R.id.popup_up_next_header)
        upNextList = view.findViewById(R.id.popup_up_next_list)
        remotePanel = view.findViewById(R.id.popup_remote_panel)
        remoteQrView = view.findViewById(R.id.popup_remote_qr)
        remoteUrlView = view.findViewById(R.id.popup_remote_url)
        remoteHintView = view.findViewById(R.id.popup_remote_hint)
        seekBar = view.findViewById(R.id.popup_seek_bar)
        timeTextView = view.findViewById(R.id.popup_time_text)
        seekFeedbackView = view.findViewById(R.id.popup_seek_feedback)
        titleView = view.findViewById(R.id.popup_title)

        val remoteBtn = view.findViewById<ImageButton>(R.id.btn_popup_remote)
        val remoteRefreshBtn = view.findViewById<ImageButton>(R.id.btn_popup_remote_refresh)
        val remoteCloseBtn = view.findViewById<ImageButton>(R.id.btn_popup_remote_close)
        val expandBtn = view.findViewById<ImageButton>(R.id.btn_popup_expand)
        val closeBtn = view.findViewById<ImageButton>(R.id.btn_popup_close)

        playerManager.setPopupActive(true)
        playerView?.player = playerManager.player
        playerManager.player.addListener(playerListener)
        updatePlayPauseIcon(playerManager.player.isPlaying)

        serviceScope.launch {
            playerManager.uiState.collect { state ->
                titleView?.text = state.activeMedia?.title ?: "JaecooMedia"
                val isYouTube = state.activeMedia is ActiveMedia.YouTube
                val skipVisibility = if (isYouTube) View.VISIBLE else View.GONE
                prevBtn?.visibility = skipVisibility
                nextBtn?.visibility = skipVisibility
                repeatBtn?.visibility = skipVisibility
                updateRepeatButton(state.youtubeRepeatMode)
                updateUpNextQueue(isYouTube, playerManager.playNextQueue.value)
                updatePlayPauseIcon(state.isPlaying)
                updateProgressBar()
            }
        }

        serviceScope.launch {
            playerManager.playNextQueue.collect { queue ->
                val isYouTube = playerManager.uiState.value.activeMedia is ActiveMedia.YouTube
                updateUpNextQueue(isYouTube, queue)
            }
        }

        serviceScope.launch {
            webRemoteServer.status.collect { status ->
                updateRemotePanelUi(status)
            }
        }

        serviceScope.launch {
            while (isActive) {
                if (controlsContainer?.visibility == View.VISIBLE && !isUserScrubbing) {
                    updateProgressBar()
                }
                delay(400L)
            }
        }

        seekBar?.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val dur = playerManager.player.duration
                if (dur > 0L) {
                    val targetMs = (dur * progress) / 1000L
                    timeTextView?.text = "${formatMs(targetMs)} / ${formatMs(dur)}"
                }
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {
                isUserScrubbing = true
                hideHandler.removeCallbacks(hideRunnable)
            }

            override fun onStopTrackingTouch(sb: SeekBar?) {
                val dur = playerManager.player.duration
                if (dur > 0L && sb != null) {
                    val targetMs = (dur * sb.progress) / 1000L
                    playerManager.player.seekTo(targetMs)
                }
                isUserScrubbing = false
                scheduleControlsAutoHide()
            }
        })

        playPauseBtn?.setOnClickListener {
            playerManager.togglePlayPause()
            scheduleControlsAutoHide()
        }

        prevBtn?.setOnClickListener {
            playerManager.skipYouTubePrevious()
            scheduleControlsAutoHide()
        }

        nextBtn?.setOnClickListener {
            playerManager.skipYouTubeNext()
            scheduleControlsAutoHide()
        }

        repeatBtn?.setOnClickListener {
            playerManager.cycleYouTubeRepeatMode()
            scheduleControlsAutoHide()
        }

        remoteBtn.setOnClickListener {
            openRemotePanel()
        }

        remoteRefreshBtn.setOnClickListener {
            if (!webRemoteServer.status.value.isRunning) {
                webRemoteServer.start()
            } else {
                webRemoteServer.refreshAddresses()
            }
        }

        remoteCloseBtn.setOnClickListener {
            closeRemotePanel()
        }

        expandBtn.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            startActivity(intent)
            stopSelf()
        }

        closeBtn.setOnClickListener {
            playerManager.stopAndClear()
            stopSelf()
        }

        val minWidth = dpToPx(360).coerceAtMost(screenWidth)
        val maxWidthFromHeight = (screenHeight * 0.94f * 16f / 9f).roundToInt()
        val maxWidth = minOf((screenWidth * 0.96f).roundToInt(), maxWidthFromHeight).coerceAtLeast(minWidth)
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop

        var dragStartX = 0
        var dragStartY = 0
        var touchStartRawX = 0f
        var touchStartRawY = 0f
        var isDragging = false
        var wasPinching = false

        val scaleDetector = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                    wasPinching = true
                    hideHandler.removeCallbacks(hideRunnable)
                    return true
                }

                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val oldWidth = layoutParams.width
                    val oldHeight = layoutParams.height
                    val newWidth = (oldWidth * detector.scaleFactor)
                        .roundToInt()
                        .coerceIn(minWidth, maxWidth)
                    val newHeight = (newWidth * 9f / 16f).roundToInt()

                    if (newWidth != oldWidth || newHeight != oldHeight) {
                        val centerX = layoutParams.x + oldWidth / 2
                        val centerY = layoutParams.y + oldHeight / 2
                        val maxX = (screenWidth - newWidth).coerceAtLeast(0)
                        val maxY = (screenHeight - newHeight).coerceAtLeast(0)

                        layoutParams.width = newWidth
                        layoutParams.height = newHeight
                        layoutParams.x = (centerX - newWidth / 2).coerceIn(0, maxX)
                        layoutParams.y = (centerY - newHeight / 2).coerceIn(0, maxY)
                        windowManager.updateViewLayout(view, layoutParams)
                        updateRemoteQrSize()
                    }
                    return true
                }

                override fun onScaleEnd(detector: ScaleGestureDetector) {
                    scheduleControlsAutoHide()
                }
            }
        )

        val tapGestureDetector = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    if (!isDragging && !wasPinching) {
                        toggleControls()
                    }
                    return true
                }

                override fun onDoubleTap(e: MotionEvent): Boolean {
                    if (isDragging || wasPinching) return false
                    if (playerManager.uiState.value.activeMedia !is ActiveMedia.YouTube) return false
                    val isLeftHalf = e.x < (view.width / 2f)
                    playerManager.seekRelative(if (isLeftHalf) -10_000L else 10_000L)
                    showSeekFeedback(isLeftHalf)
                    return true
                }
            }
        )

        view.setOnTouchListener { _, event ->
            scaleDetector.onTouchEvent(event)

            if (event.pointerCount >= 2) {
                wasPinching = true
                return@setOnTouchListener true
            }

            if (!wasPinching && !scaleDetector.isInProgress) {
                tapGestureDetector.onTouchEvent(event)
            }

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragStartX = layoutParams.x
                    dragStartY = layoutParams.y
                    touchStartRawX = event.rawX
                    touchStartRawY = event.rawY
                    isDragging = false
                    wasPinching = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!wasPinching && !scaleDetector.isInProgress) {
                        val dx = (event.rawX - touchStartRawX).roundToInt()
                        val dy = (event.rawY - touchStartRawY).roundToInt()
                        if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                            isDragging = true
                            val maxX = (screenWidth - layoutParams.width).coerceAtLeast(0)
                            val maxY = (screenHeight - layoutParams.height).coerceAtLeast(0)
                            layoutParams.x = (dragStartX + dx).coerceIn(0, maxX)
                            layoutParams.y = (dragStartY + dy).coerceIn(0, maxY)
                            windowManager.updateViewLayout(view, layoutParams)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isDragging = false
                    wasPinching = false
                    true
                }
                else -> true
            }
        }

        windowManager.addView(view, layoutParams)
        updateRemoteQrSize()
        scheduleControlsAutoHide()
    }

    private fun updateRemoteQrSize() {
        val qrView = remoteQrView ?: return
        val availableH = (layoutParams.height - dpToPx(130)).coerceAtLeast(dpToPx(96))
        val availableW = (layoutParams.width * 0.42f).roundToInt().coerceAtLeast(dpToPx(96))
        val targetSize = minOf(availableH, availableW, dpToPx(320)).coerceAtLeast(dpToPx(110))
        val lp = qrView.layoutParams ?: return
        if (lp.width != targetSize || lp.height != targetSize) {
            lp.width = targetSize
            lp.height = targetSize
            qrView.layoutParams = lp
        }
    }

    private fun showSeekFeedback(isRewind: Boolean) {
        val label = seekFeedbackView ?: return
        val lp = label.layoutParams as? FrameLayout.LayoutParams
        if (lp != null) {
            lp.gravity = (if (isRewind) Gravity.START else Gravity.END) or Gravity.CENTER_VERTICAL
            label.layoutParams = lp
        }
        label.text = if (isRewind) "⏪ -10 วิ" else "+10 วิ ⏩"
        label.visibility = View.VISIBLE
        hideHandler.removeCallbacks(seekHideRunnable)
        hideHandler.postDelayed(seekHideRunnable, 850L)
    }

    private fun openRemotePanel() {
        hideHandler.removeCallbacks(hideRunnable)
        controlsContainer?.visibility = View.GONE
        remotePanel?.visibility = View.VISIBLE
        if (!webRemoteServer.status.value.isRunning) {
            webRemoteServer.start()
        } else {
            webRemoteServer.refreshAddresses()
        }
        updateRemoteQrSize()
        updateRemotePanelUi(webRemoteServer.status.value)
    }

    private fun closeRemotePanel() {
        remotePanel?.visibility = View.GONE
        controlsContainer?.visibility = View.VISIBLE
        scheduleControlsAutoHide()
    }

    private fun updateRemotePanelUi(status: WebRemoteStatus) {
        val urlView = remoteUrlView ?: return
        val hintView = remoteHintView ?: return
        val qrView = remoteQrView ?: return
        val primaryUrl = status.urls.firstOrNull()
        if (!status.isRunning) {
            urlView.text = "กำลังเปิดรีโมต..."
            hintView.text = status.errorMessage ?: "รอสักครู่..."
            qrView.visibility = View.INVISIBLE
            lastQrUrl = null
            return
        }
        if (primaryUrl != null) {
            urlView.text = primaryUrl
            hintView.text = com.jaecoo.media.i18n.AppLangManager.pick(
                "สแกน QR ด้วยกล้องมือถือในวง Wi-Fi / Hotspot เดียวกัน",
                "Scan QR with your mobile camera on the same Wi-Fi / Hotspot"
            )
            qrView.visibility = View.VISIBLE
            if (primaryUrl != lastQrUrl) {
                lastQrUrl = primaryUrl
                qrView.setImageBitmap(QrCodeHelper.generateQrBitmap(primaryUrl, 720))
            }
        } else {
            urlView.text = com.jaecoo.media.i18n.AppLangManager.pick(
                "ยังไม่พบ IP Wi-Fi / Hotspot",
                "Wi-Fi / Hotspot IP not found"
            )
            hintView.text = com.jaecoo.media.i18n.AppLangManager.pick(
                "ต่อ Wi-Fi หรือ Hotspot ของมือถือ แล้วกดปุ่มรีเฟรชด้านบน",
                "Connect to your mobile Wi-Fi or Hotspot, then tap Refresh above"
            )
            qrView.visibility = View.INVISIBLE
            lastQrUrl = null
        }
    }

    private fun toggleControls() {
        if (remotePanel?.visibility == View.VISIBLE) {
            closeRemotePanel()
            return
        }
        val controls = controlsContainer ?: return
        if (controls.visibility == View.VISIBLE) {
            controls.visibility = View.GONE
            hideHandler.removeCallbacks(hideRunnable)
        } else {
            controls.visibility = View.VISIBLE
            scheduleControlsAutoHide()
        }
    }

    private fun scheduleControlsAutoHide() {
        hideHandler.removeCallbacks(hideRunnable)
        hideHandler.postDelayed(hideRunnable, 3500L)
    }

    private fun updatePlayPauseIcon(isPlaying: Boolean) {
        playPauseBtn?.setImageResource(
            if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play
        )
    }

    private fun updateProgressBar() {
        val sb = seekBar ?: return
        val tv = timeTextView ?: return
        val player = playerManager.player
        val dur = player.duration
        if (dur > 0L) {
            val pos = player.currentPosition.coerceIn(0L, dur)
            val buf = player.bufferedPosition.coerceIn(0L, dur)
            sb.isEnabled = true
            sb.progress = ((pos * 1000L) / dur).toInt().coerceIn(0, 1000)
            sb.secondaryProgress = ((buf * 1000L) / dur).toInt().coerceIn(0, 1000)
            tv.text = "${formatMs(pos)} / ${formatMs(dur)}"
        } else {
            sb.isEnabled = false
            sb.progress = 1000
            sb.secondaryProgress = 1000
            tv.text = "LIVE"
        }
    }

    private fun formatMs(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
    }

    private fun updateRepeatButton(mode: YouTubeRepeatMode) {
        val btn = repeatBtn ?: return
        when (mode) {
            YouTubeRepeatMode.OFF -> {
                btn.setImageResource(R.drawable.ic_repeat)
                btn.setColorFilter(Color.parseColor("#94A3B8"))
                btn.alpha = 0.78f
            }
            YouTubeRepeatMode.REPEAT_ALL -> {
                btn.setImageResource(R.drawable.ic_repeat)
                btn.setColorFilter(Color.parseColor("#22D3EE"))
                btn.alpha = 1.0f
            }
            YouTubeRepeatMode.REPEAT_ONE -> {
                btn.setImageResource(R.drawable.ic_repeat_one)
                btn.setColorFilter(Color.parseColor("#FACC15"))
                btn.alpha = 1.0f
            }
        }
    }

    private fun updateUpNextQueue(
        isYouTube: Boolean,
        queue: List<com.jaecoo.media.data.YouTubeVideoItem>
    ) {
        val container = upNextContainer ?: return
        val list = upNextList ?: return
        val upcoming = if (isYouTube) queue.take(5) else emptyList()
        if (upcoming.isEmpty()) {
            container.visibility = View.GONE
            list.removeAllViews()
            return
        }
        container.visibility = View.VISIBLE
        upNextHeader?.text = "เล่นถัดไป (${upcoming.size} รายการ)"
        list.removeAllViews()

        val cardWidth = dpToPx(220)
        val padH = dpToPx(12)
        val padV = dpToPx(8)
        val gap = dpToPx(10)

        upcoming.forEachIndexed { idx, video ->
            val cardBg = GradientDrawable().apply {
                setColor(Color.parseColor("#D9111827"))
                cornerRadius = dpToPx(10).toFloat()
                setStroke(dpToPx(1), Color.parseColor(if (idx == 0) "#22D3EE" else "#334155"))
            }
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = cardBg
                setPadding(padH, padV, padH, padV)
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    cardWidth,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx < upcoming.lastIndex) marginEnd = gap
                }
                setOnClickListener {
                    playerManager.requestPlayYouTubeItem(video)
                    scheduleControlsAutoHide()
                }
            }

            val metaParts = buildList {
                add("#${idx + 1}")
                if (video.durationText.isNotBlank()) add(video.durationText)
                if (video.channelName.isNotBlank()) add(video.channelName)
            }.joinToString(" • ")

            val metaTv = TextView(this).apply {
                text = metaParts
                setTextColor(Color.parseColor(if (idx == 0) "#22D3EE" else "#94A3B8"))
                textSize = 12f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            val titleTv = TextView(this).apply {
                text = video.title
                setTextColor(Color.WHITE)
                textSize = 14f
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(0, dpToPx(3), 0, 0)
            }

            card.addView(metaTv)
            card.addView(titleTv)
            list.addView(card)
        }
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).roundToInt()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Popup Floating Player",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "ควบคุมเครื่องเล่นวิดีโอแบบหน้าต่างลอย"
        }
        manager.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        hideHandler.removeCallbacks(hideRunnable)
        hideHandler.removeCallbacks(seekHideRunnable)
        serviceScope.cancel()
        playerManager.player.removeListener(playerListener)
        playerView?.player = null
        playerManager.setPopupActive(false)
        overlayView?.let {
            runCatching { windowManager.removeView(it) }
        }
        overlayView = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "jaecoo_popup_channel"
        private const val NOTIFICATION_ID = 7001
        const val ACTION_STOP = "com.jaecoo.media.ACTION_STOP_POPUP"
        const val ACTION_RETURN_TO_APP = "com.jaecoo.media.ACTION_RETURN_TO_APP"

        fun start(context: Context) {
            val intent = Intent(context, PopupPlayerService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PopupPlayerService::class.java))
        }
    }
}
