package com.lichee.panels

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration

/** The slim edge pill: a rosy stem with one lychee on it. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class HandleView(ctx: Context, private val cb: Callback) : View(ctx) {
    interface Callback {
        fun onTap()
        fun onDragStart()
        fun onDrag(dx: Float)
        fun onDragEnd(dx: Float, velocity: Float)
        fun onMove(dy: Float)
        fun onMoveEnd()
        fun onHide()
    }

    private val fruit = ctx.getDrawable(R.drawable.lychee)!!
    private val pill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private enum class Mode { NONE, PENDING, SWIPE, MOVE }
    private var mode = Mode.NONE
    private var x0 = 0f
    private var y0 = 0f
    private var moved = false
    private var vt: VelocityTracker? = null
    private val longPress = Runnable {
        mode = Mode.MOVE
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        animate().scaleX(1.25f).scaleY(1.08f).setDuration(120)
    }

    init {
        contentDescription = "Open Lichee Panels"
        pivotX = ctx.dp(20).toFloat()
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        systemGestureExclusionRects = listOf(Rect(0, 0, width, height))
        pivotX = width.toFloat()
        val c = context
        pill.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), 0xE6FF8CA0.toInt(), 0xE6A81C3E.toInt(), Shader.TileMode.CLAMP)
        val s = c.dp(17)
        fruit.setBounds(width - s - c.dp(1), (height - s) / 2, width - c.dp(1), (height + s) / 2)
    }

    override fun onDraw(canvas: Canvas) {
        val c = context
        val w = c.dp(5).toFloat()
        val r = width - c.dp(3).toFloat()
        val half = c.dp(38)
        canvas.drawRoundRect(r - w, height / 2f - half, r, height / 2f + half, w / 2, w / 2, pill)
        fruit.draw(canvas)
    }

    override fun performClick(): Boolean { super.performClick(); cb.onTap(); return true }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                mode = Mode.PENDING
                moved = false
                x0 = e.rawX; y0 = e.rawY
                vt = VelocityTracker.obtain()
                track(e)
                postDelayed(longPress, HOLD_MS)
            }
            MotionEvent.ACTION_MOVE -> {
                track(e)
                val dx = x0 - e.rawX
                val dy = e.rawY - y0
                if (mode == Mode.PENDING && (dx > slop || Math.abs(dy) > slop * 2)) {
                    removeCallbacks(longPress)
                    if (dx > slop) { mode = Mode.SWIPE; cb.onDragStart() } else mode = Mode.NONE
                }
                if (mode == Mode.SWIPE) cb.onDrag(dx)
                if (mode == Mode.MOVE) {
                    if (Math.abs(dy) > slop) moved = true
                    if (moved) cb.onMove(dy)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress)
                val up = e.actionMasked == MotionEvent.ACTION_UP
                val was = mode
                mode = Mode.NONE
                track(e)
                val v = vt?.run { computeCurrentVelocity(1000); -xVelocity } ?: 0f
                vt?.recycle(); vt = null
                when (was) {
                    Mode.PENDING -> if (up) performClick()
                    Mode.SWIPE -> cb.onDragEnd(x0 - e.rawX, if (up) v else 0f)
                    Mode.MOVE -> {
                        animate().scaleX(1f).scaleY(1f).setDuration(120)
                        // Held and let go in place: hide. A cancelled touch never hides.
                        if (moved) cb.onMoveEnd() else if (up) cb.onHide()
                    }
                    Mode.NONE -> Unit
                }
            }
        }
        return true
    }

    private companion object { const val HOLD_MS = 700L }

    /** The window itself moves while repositioning, so velocity uses screen coordinates. */
    private fun track(e: MotionEvent) {
        val m = MotionEvent.obtain(e)
        m.setLocation(e.rawX, e.rawY)
        vt?.addMovement(m)
        m.recycle()
    }
}
