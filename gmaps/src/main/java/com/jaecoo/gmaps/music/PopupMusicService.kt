package com.jaecoo.gmaps.music

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.text.TextUtils
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.jaecoo.gmaps.JaecooGMapsApp
import com.jaecoo.gmaps.MainActivity
import com.jaecoo.gmaps.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URL
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Independent floating overlay window for YouTube Music + MV playback.
 * Supports 1-finger drag, 2-finger pinch-to-resize, Play/Pause, Prev/Next,
 * Return to JaecooGMaps, and Close.
 */
@OptIn(UnstableApi::class)
class PopupMusicService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var layoutParams: WindowManager.LayoutParams
    private var rootView: FrameLayout? = null
    private var playerView: PlayerView? = null
    private var coverArtView: ImageView? = null
    private var controlsOverlay: FrameLayout? = null
    private var titleText: TextView? = null
    private var artistText: TextView? = null
    private var playPauseBtn: ImageButton? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val hideHandler = Handler(Looper.getMainLooper())
    private val hideControlsRunnable = Runnable {
        controlsOverlay?.visibility = View.GONE
    }
    private var loadedThumbUrl: String? = null

    private val musicPlayer: MusicPlayerManager
        get() = (application as JaecooGMapsApp).musicPlayerManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createChannel()
        startForegroundCompat()
        showOverlay()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                musicPlayer.stopAndClear()
                stopSelf()
            }
            ACTION_HIDE_POPUP -> {
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundCompat() {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingOpen = PendingIntent.getActivity(
            this,
            201,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, PopupMusicService::class.java).apply {
            action = ACTION_STOP
        }
        val pendingStop = PendingIntent.getService(
            this,
            202,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = musicPlayer.state.value.currentTrack?.title ?: "JaecooGMaps YouTube Music"
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("YouTube Music Popup")
            .setContentText(title)
            .setContentIntent(pendingOpen)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "ปิด", pendingStop)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showOverlay() {
        if (rootView != null) return

        val metrics = resources.displayMetrics
        val screenW = metrics.widthPixels
        val screenH = metrics.heightPixels
        val initW = (screenW * 0.68f).roundToInt().coerceIn(dp(280).coerceAtMost(screenW), screenW)
        val initH = (initW * 9f / 16f).roundToInt().coerceAtLeast(dp(180))

        layoutParams = WindowManager.LayoutParams(
            initW,
            initH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (screenW - initW) / 2
            y = dp(76).coerceAtMost((screenH - initH).coerceAtLeast(0))
        }

        val container = object : FrameLayout(this) {
            override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean {
                // Allow child buttons on taps, but intercept drags / multi-finger pinches
                if (ev != null && ev.pointerCount >= 2) return true
                return super.onInterceptTouchEvent(ev)
            }
        }.apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE0B1120"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(2), Color.parseColor("#6622D3EE"))
            }
            clipToOutline = true
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }

        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.parseColor("#0F172A"))
        }
        coverArtView = cover
        container.addView(cover, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val pv = PlayerView(this).apply {
            useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setShutterBackgroundColor(Color.TRANSPARENT)
            player = musicPlayer.player
        }
        playerView = pv
        container.addView(pv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val controls = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#77000000"))
        }
        controlsOverlay = controls

        // Top Bar: Title + Return to Maps + Close
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(6))
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val tView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titleText = tView
        val aView = TextView(this).apply {
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 11.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        artistText = aView
        titleCol.addView(tView)
        titleCol.addView(aView)
        topRow.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val returnBtn = makeCircleButton(android.R.drawable.ic_menu_mylocation, "#3322D3EE") {
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            startActivity(intent)
            stopSelf()
        }
        val closeBtn = makeCircleButton(android.R.drawable.ic_menu_close_clear_cancel, "#CCEF4444") {
            musicPlayer.stopAndClear()
            stopSelf()
        }
        topRow.addView(returnBtn, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginStart = dp(8) })
        topRow.addView(closeBtn, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginStart = dp(8) })
        controls.addView(
            topRow,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP)
        )

        // Center Controls: Prev / Play-Pause / Next
        val centerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val prevBtn = makeCircleButton(android.R.drawable.ic_media_previous, "#991E293B") {
            musicPlayer.playPrevious()
            scheduleHide()
        }
        val ppBtn = makeCircleButton(android.R.drawable.ic_media_pause, "#CC10B981") {
            musicPlayer.togglePlayPause()
            scheduleHide()
        }
        playPauseBtn = ppBtn
        val nextBtn = makeCircleButton(android.R.drawable.ic_media_next, "#991E293B") {
            musicPlayer.playNext()
            scheduleHide()
        }
        centerRow.addView(prevBtn, LinearLayout.LayoutParams(dp(50), dp(50)))
        centerRow.addView(ppBtn, LinearLayout.LayoutParams(dp(60), dp(60)).apply {
            marginStart = dp(16)
            marginEnd = dp(16)
        })
        centerRow.addView(nextBtn, LinearLayout.LayoutParams(dp(50), dp(50)))
        controls.addView(
            centerRow,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )

        val hintView = TextView(this).apply {
            text = "ลากเพื่อย้าย • จีบ/ถ่าง 2 นิ้วเพื่อย่อ-ขยาย • แตะเพื่อซ่อนปุ่ม"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(4), dp(8), dp(8))
        }
        controls.addView(
            hintView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        )

        container.addView(controls, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // Gesture handling (drag + 2-finger pinch resize + tap toggle)
        val minW = dp(260).coerceAtMost(screenW)
        val maxW = (screenW * 0.94f).roundToInt().coerceAtLeast(minW)
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var startX = 0
        var startY = 0
        var rawStartX = 0f
        var rawStartY = 0f
        var dragging = false
        var pinching = false

        val scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                pinching = true
                hideHandler.removeCallbacks(hideControlsRunnable)
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val oldW = layoutParams.width
                val oldH = layoutParams.height
                val newW = (oldW * detector.scaleFactor).roundToInt().coerceIn(minW, maxW)
                val newH = (newW * 9f / 16f).roundToInt().coerceAtLeast(dp(160))
                if (newW != oldW || newH != oldH) {
                    val cx = layoutParams.x + oldW / 2
                    val cy = layoutParams.y + oldH / 2
                    layoutParams.width = newW
                    layoutParams.height = newH
                    layoutParams.x = (cx - newW / 2).coerceIn(0, (screenW - newW).coerceAtLeast(0))
                    layoutParams.y = (cy - newH / 2).coerceIn(0, (screenH - newH).coerceAtLeast(0))
                    windowManager.updateViewLayout(container, layoutParams)
                }
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                scheduleHide()
            }
        })

        val tapDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (!dragging && !pinching) {
                    if (controls.visibility == View.VISIBLE) {
                        controls.visibility = View.GONE
                        hideHandler.removeCallbacks(hideControlsRunnable)
                    } else {
                        controls.visibility = View.VISIBLE
                        scheduleHide()
                    }
                }
                return true
            }
        })

        container.setOnTouchListener { _, event ->
            scaleDetector.onTouchEvent(event)
            if (event.pointerCount >= 2) {
                pinching = true
                return@setOnTouchListener true
            }
            if (!pinching && !scaleDetector.isInProgress) {
                tapDetector.onTouchEvent(event)
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = layoutParams.x
                    startY = layoutParams.y
                    rawStartX = event.rawX
                    rawStartY = event.rawY
                    dragging = false
                    pinching = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!pinching && !scaleDetector.isInProgress) {
                        val dx = (event.rawX - rawStartX).roundToInt()
                        val dy = (event.rawY - rawStartY).roundToInt()
                        if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                            dragging = true
                            layoutParams.x = (startX + dx).coerceIn(0, (screenW - layoutParams.width).coerceAtLeast(0))
                            layoutParams.y = (startY + dy).coerceIn(0, (screenH - layoutParams.height).coerceAtLeast(0))
                            windowManager.updateViewLayout(container, layoutParams)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    pinching = false
                    true
                }
                else -> true
            }
        }

        rootView = container
        musicPlayer.setPopupActive(true)
        windowManager.addView(container, layoutParams)
        scheduleHide()

        scope.launch {
            musicPlayer.state.collect { st ->
                titleText?.text = st.currentTrack?.title ?: "YouTube Music"
                artistText?.text = st.currentTrack?.artist ?: ""
                playPauseBtn?.setImageResource(
                    if (st.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
                )
                val thumb = st.currentTrack?.thumbnailUrl
                if (!thumb.isNullOrBlank() && thumb != loadedThumbUrl) {
                    loadedThumbUrl = thumb
                    loadCoverBitmap(thumb)
                }
            }
        }
    }

    private fun loadCoverBitmap(url: String) {
        scope.launch {
            val bmp = withContext(Dispatchers.IO) {
                runCatching {
                    URL(url).openStream().use { BitmapFactory.decodeStream(it) }
                }.getOrNull()
            }
            if (bmp != null) {
                coverArtView?.setImageBitmap(bmp)
            }
        }
    }

    private fun makeCircleButton(iconRes: Int, hexBg: String, onClick: () -> Unit): ImageButton {
        return ImageButton(this).apply {
            setImageResource(iconRes)
            setColorFilter(Color.WHITE)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(hexBg))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun scheduleHide() {
        hideHandler.removeCallbacks(hideControlsRunnable)
        hideHandler.postDelayed(hideControlsRunnable, 4000L)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private fun createChannel() {
        val mgr = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(CHANNEL_ID, "YouTube Music Popup", NotificationManager.IMPORTANCE_LOW)
        mgr.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        hideHandler.removeCallbacks(hideControlsRunnable)
        scope.cancel()
        playerView?.player = null
        musicPlayer.setPopupActive(false)
        rootView?.let { runCatching { windowManager.removeView(it) } }
        rootView = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "jaecoo_gmaps_popup"
        private const val NOTIFICATION_ID = 8101
        const val ACTION_STOP = "com.jaecoo.gmaps.ACTION_STOP_POPUP"
        const val ACTION_HIDE_POPUP = "com.jaecoo.gmaps.ACTION_HIDE_POPUP"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, PopupMusicService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PopupMusicService::class.java))
        }
    }
}
