package com.lichee.panels

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

/** Lychee palette: rosy shell, creamy flesh, leaf and seed. */
object C {
    const val NIGHT = 0xFF1E0C12.toInt()
    const val CARD = 0xFF2B131B.toInt()
    const val RAISED = 0xFF40202B.toInt()
    const val ROSE = 0xFFE8476A.toInt()
    const val BLUSH = 0xFFFFB3C1.toInt()
    const val FLESH = 0xFFFFF3EE.toInt()
    const val MUTED = 0xFFCDA9B1.toInt()
    const val LEAF = 0xFF8CC777.toInt()
    const val RIPPLE = 0x40FFB3C1
}

fun Context.dp(v: Int) = (v * resources.displayMetrics.density + .5f).toInt()

fun Context.text(s: CharSequence, sp: Float, color: Int = C.FLESH, bold: Boolean = false) = TextView(this).apply {
    text = s
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    setTextColor(color)
    if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
}

fun Context.round(color: Int, radius: Int, stroke: Int = 0) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
    if (stroke != 0) setStroke(dp(1), stroke)
}

fun Context.ripple(bg: Drawable?, radius: Int) =
    RippleDrawable(ColorStateList.valueOf(C.RIPPLE), bg, round(-1, radius))

/** Equal columns; rows as tall as their tallest child. */
class IconGrid(ctx: Context) : ViewGroup(ctx) {
    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        val cw = MeasureSpec.makeMeasureSpec(w / COLUMNS, MeasureSpec.EXACTLY)
        var h = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            c.measure(cw, MeasureSpec.UNSPECIFIED)
            if (i % COLUMNS == 0) h += rowHeight(i)
        }
        setMeasuredDimension(w, h)
    }

    // Tiles are uniform (one-line labels), so the first tile sets the row height.
    private fun rowHeight(first: Int) = getChildAt(first).measuredHeight

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val cw = (r - l) / COLUMNS
        var y = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            val x = (i % COLUMNS) * cw
            c.layout(x, y, x + cw, y + c.measuredHeight)
            if (i % COLUMNS == COLUMNS - 1) y += rowHeight(i - COLUMNS + 1)
        }
    }
}

/** Icons across the panel. */
const val COLUMNS = 3

val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
fun View.pad(h: Int, v: Int) = context.run { setPadding(dp(h), dp(v), dp(h), dp(v)) }
