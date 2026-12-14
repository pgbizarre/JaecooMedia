package com.jaecoo.media.ui.components

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.SeekBar
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import com.jaecoo.media.R
import kotlin.math.roundToInt

/**
 * Large touch-friendly cyan SeekBar matching PopupPlayerService's SeekBar style
 * for normal and fullscreen ExoPlayer surfaces.
 */
class CyanSeekTimeBar(context: Context) : FrameLayout(context) {

    private val density = context.resources.displayMetrics.density
    private fun dp(value: Int): Int = (value * density).roundToInt()

    private val seekBar = SeekBar(context).apply {
        max = MAX_PROGRESS
        progressDrawable = ContextCompat.getDrawable(context, R.drawable.player_seekbar_progress)
        thumb = ContextCompat.getDrawable(context, R.drawable.player_seekbar_thumb)
        splitTrack = false
        setPadding(dp(20), 0, dp(20), 0)
        isFocusable = false
    }

    private var boundPlayer: Player? = null
    private var isScrubbing = false

    private val uiHandler = Handler(Looper.getMainLooper())
    private val updateRunnable = object : Runnable {
        override fun run() {
            syncFromPlayer()
            if (isAttachedToWindow && boundPlayer != null) {
                uiHandler.postDelayed(this, 200L)
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) = syncFromPlayer()
        override fun onIsPlayingChanged(isPlaying: Boolean) = syncFromPlayer()
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) = syncFromPlayer()
    }

    init {
        addView(
            seekBar,
            LayoutParams(LayoutParams.MATCH_PARENT, dp(58), Gravity.CENTER_VERTICAL)
        )
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                // Keep UI responsive; seek on release
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {
                isScrubbing = true
            }

            override fun onStopTrackingTouch(sb: SeekBar?) {
                val p = boundPlayer
                val dur = p?.duration ?: 0L
                if (p != null && dur > 0L && sb != null) {
                    val targetMs = (dur * sb.progress) / MAX_PROGRESS.toLong()
                    p.seekTo(targetMs)
                }
                isScrubbing = false
                syncFromPlayer()
            }
        })
    }

    fun bindPlayer(player: Player?) {
        if (boundPlayer === player) return
        boundPlayer?.removeListener(playerListener)
        boundPlayer = player
        player?.addListener(playerListener)
        restartTicker()
        syncFromPlayer()
    }

    private fun syncFromPlayer() {
        val p = boundPlayer ?: return
        val dur = p.duration
        if (dur <= 0L) {
            seekBar.isEnabled = false
            if (!isScrubbing) {
                seekBar.progress = 0
                seekBar.secondaryProgress = 0
            }
            return
        }
        seekBar.isEnabled = p.isCurrentMediaItemSeekable
        if (!isScrubbing) {
            val pos = p.currentPosition.coerceIn(0L, dur)
            val buf = p.bufferedPosition.coerceIn(0L, dur)
            seekBar.progress = ((pos * MAX_PROGRESS) / dur).toInt().coerceIn(0, MAX_PROGRESS)
            seekBar.secondaryProgress = ((buf * MAX_PROGRESS) / dur).toInt().coerceIn(0, MAX_PROGRESS)
        }
    }

    private fun restartTicker() {
        uiHandler.removeCallbacks(updateRunnable)
        if (isAttachedToWindow && boundPlayer != null) {
            uiHandler.post(updateRunnable)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        restartTicker()
    }

    override fun onDetachedFromWindow() {
        uiHandler.removeCallbacks(updateRunnable)
        super.onDetachedFromWindow()
    }

    fun release() {
        uiHandler.removeCallbacks(updateRunnable)
        boundPlayer?.removeListener(playerListener)
        boundPlayer = null
    }

    companion object {
        private const val MAX_PROGRESS = 1000
    }
}
