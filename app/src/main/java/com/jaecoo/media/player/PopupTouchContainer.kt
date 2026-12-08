package com.jaecoo.media.player

import android.content.Context
import android.graphics.Rect
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.SeekBar
import kotlin.math.abs

class PopupTouchContainer @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downRawX = 0f
    private var downRawY = 0f
    private var touchingSeekBar = false
    private val tmpRect = Rect()

    private fun isInsideVisibleSeekBar(root: View, evX: Float, evY: Float): Boolean {
        val sb = findSeekBar(root) ?: return false
        if (!sb.isShown || !sb.isEnabled) return false
        sb.getDrawingRect(tmpRect)
        offsetDescendantRectToMyCoords(sb, tmpRect)
        // Expand vertical hit area slightly for easy driving touch
        tmpRect.inset(0, -16)
        return tmpRect.contains(evX.toInt(), evY.toInt())
    }

    private fun findSeekBar(view: View): SeekBar? {
        if (view is SeekBar) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                findSeekBar(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.pointerCount >= 2) {
            touchingSeekBar = false
            return true
        }
        return when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = ev.rawX
                downRawY = ev.rawY
                touchingSeekBar = isInsideVisibleSeekBar(this, ev.x, ev.y)
                false
            }
            MotionEvent.ACTION_MOVE -> {
                if (touchingSeekBar) {
                    false
                } else {
                    val dx = abs(ev.rawX - downRawX)
                    val dy = abs(ev.rawY - downRawY)
                    dx > touchSlop || dy > touchSlop
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touchingSeekBar = false
                false
            }
            else -> false
        }
    }
}
