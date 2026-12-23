package com.lichee.panels

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.StateListAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.PowerManager
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

/** One opening of the panel. Built on open, dropped on close. */
@SuppressLint("ClickableViewAccessibility", "ViewConstructor")
class Panel(private val ctx: Context, private val onClosed: () -> Unit) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val cardWidth = minOf(ctx.dp(20 + 73 * COLUMNS), ctx.resources.displayMetrics.widthPixels - ctx.dp(24))
    private val travel = (cardWidth + ctx.dp(12)).toFloat()
    private val iconPx = ctx.dp(48)

    private val scrim = View(ctx).apply { setBackgroundColor(0xFF0E0508.toInt()); alpha = 0f }
    private val card = FrameLayout(ctx)
    private val root = Root()
    private val content = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val scroller = ScrollView(ctx)
    private var picker: View? = null
    private var menu: View? = null

    private var progress = 0f
    private var anim: ValueAnimator? = null
    private var closing = false
    private var gone = false
    private var shown: Snapshot? = null
    private var drawerOpen = false
    // Checked once per open: battery saver turns the open and close animations off.
    private val still = ctx.getSystemService(PowerManager::class.java).isPowerSaveMode
    private var stagger = !still
    private val haptics = Store.haptics
    private var ticked = false
    private var backCallback: OnBackInvokedCallback? = null

    private val screenEvents = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_SCREEN_OFF) remove() else close()
        }
    }

    init {
        card.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF3A1A25.toInt(), C.CARD, C.NIGHT)).apply {
            cornerRadius = ctx.dp(28).toFloat()
            setStroke(ctx.dp(1), 0x33FFB3C1)
        }
        card.clipToOutline = true
        card.isClickable = true
        // Lychee branch, faint, in the lower corner.
        card.addView(ImageView(ctx).apply { setImageResource(R.drawable.lychee_pair); alpha = .10f },
            FrameLayout.LayoutParams(ctx.dp(170), ctx.dp(170), Gravity.BOTTOM or Gravity.END).apply {
                rightMargin = -ctx.dp(36); bottomMargin = -ctx.dp(34)
            })
        content.pad(10, 12)
        scroller.isVerticalScrollBarEnabled = false
        scroller.addView(content)
        card.addView(scroller, FrameLayout.LayoutParams(MATCH, WRAP))
        root.addView(scrim, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(card, FrameLayout.LayoutParams(cardWidth, WRAP, Gravity.CENTER_VERTICAL or Gravity.END).apply {
            rightMargin = ctx.dp(8)
        })
        setProgress(0f)

        wm.addView(root, WindowManager.LayoutParams(
            MATCH, MATCH, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            title = "LicheePanel"
            if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0 // Dim behind the system bars too.
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        })
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        @Suppress("DEPRECATION") filter.addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
        if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(screenEvents, filter, Context.RECEIVER_NOT_EXPORTED)
        else ctx.registerReceiver(screenEvents, filter)

        Store.snapshot?.let(::render)
        // Saved icons first, then whatever new usage changes.
        Store.load { render(it); Store.refresh(::render) }
    }

    // --- Motion

    private fun setProgress(p: Float) {
        progress = p.coerceIn(0f, 1f)
        card.translationX = (1 - progress) * travel
        scrim.alpha = progress * .45f
    }

    fun drag(dx: Float) { if (!closing) setProgress(dx / travel) }

    fun dragEnd(dx: Float, velocity: Float) {
        val fling = ctx.dp(300)
        if (velocity > fling || (velocity > -fling && dx > travel * .3f)) open() else close()
    }

    fun open() {
        if (closing) return
        if (!ticked) { ticked = true; tick() }
        animateTo(1f, 260) {}
    }

    private fun tick() { if (haptics) root.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK) }

    fun close() {
        if (closing) return
        closing = true
        animateTo(0f, 180) { remove() }
    }

    private fun animateTo(target: Float, ms: Long, end: () -> Unit) {
        anim?.run { removeAllListeners(); cancel() }
        if (still) {
            setProgress(target)
            root.post { end() } // Never remove the window from inside its own touch event.
            return
        }
        anim = ValueAnimator.ofFloat(progress, target).apply {
            duration = ms
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener { setProgress(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: Animator) = end()
            })
            start()
        }
    }

    fun remove() {
        if (gone) return
        gone = true
        closing = true
        anim?.run { removeAllListeners(); cancel() }
        ctx.unregisterReceiver(screenEvents)
        wm.removeViewImmediate(root)
        Store.releaseIcons()
        onClosed()
    }

    private fun back() {
        when {
            menu != null -> closeMenu()
            picker != null -> closePicker()
            else -> close()
        }
    }

    // --- Content

    private fun render(s: Snapshot) {
        if (gone || s == shown) return
        val first = shown == null
        shown = s
        content.removeAllViews()
        content.addView(header(s))

        if (s.smart.isEmpty()) {
            val granted = Store.hasUsageAccess(ctx)
            content.addView(ctx.text(
                if (granted) "Your apps will ripen here as you use your apps."
                else "Tap to grant usage access, so this row can learn your apps.", 13f, C.MUTED
            ).apply {
                pad(12, 18)
                if (!granted) setOnClickListener { openSetup() }
            })
        } else content.addView(IconGrid(ctx).apply {
            s.smart.forEachIndexed { i, pkg ->
                addView(tile(pkg, s, pinned = !s.recentMode && pkg in s.pins, stagger = if (first && stagger) i else -1) { smartMenu(pkg, s) })
            }
        })

        content.addView(section("My apps"))
        content.addView(IconGrid(ctx).apply {
            for (pkg in s.my) addView(tile(pkg, s) {
                listOf(
                    "Move to lesser drawer" to { edit { it.demote(pkg) } },
                    "Remove from My apps" to { edit { it.removeMyApp(pkg) } },
                )
            })
            addView(plusTile())
        })

        content.addView(drawerRow(s))
        if (drawerOpen && s.demoted.isNotEmpty()) content.addView(IconGrid(ctx).apply {
            for (pkg in s.demoted) addView(tile(pkg, s, dim = true) {
                listOf("Restore" to { edit { it.restore(pkg) } })
            })
        })
    }

    private fun edit(change: (SmartEngine) -> Unit) = Store.edit(::render, change)

    private fun smartMenu(pkg: String, s: Snapshot): List<Pair<String, () -> Unit>> = listOf(
        "Move to lesser drawer" to { edit { it.demote(pkg) } },
        if (pkg in s.pins) "Unpin" to { edit { it.unpin(pkg) } }
        else "Pin in place" to { edit { it.pin(pkg, System.currentTimeMillis()) } },
        "Add to My apps" to { edit { it.addMyApp(pkg) } },
        "Never suggest" to { edit { it.neverSuggest(pkg) } },
    )

    private fun header(s: Snapshot) = LinearLayout(ctx).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(ctx.dp(6), 0, ctx.dp(6), ctx.dp(10))
        addView(ImageView(ctx).apply {
            setImageResource(R.drawable.lychee)
            contentDescription = "Lichee Panels settings"
            background = ctx.ripple(null, 20)
            pad(4, 4)
            setOnClickListener { openSetup() }
        }, LinearLayout.LayoutParams(ctx.dp(40), ctx.dp(40)))
        addView(LinearLayout(ctx).apply {
            background = ctx.round(0x40000000, 18)
            pad(3, 3)
            fun option(label: String, recent: Boolean) {
                val on = s.recentMode == recent
                addView(ctx.text(label, 13f, if (on) C.FLESH else C.MUTED, true).apply {
                    gravity = Gravity.CENTER
                    isSelected = on
                    background = ctx.ripple(if (on) ctx.round(0xFFC22F52.toInt(), 15) else null, 15)
                    setOnClickListener { if (!on) edit { it.recentMode = recent } }
                }, LinearLayout.LayoutParams(0, ctx.dp(32), 1f))
            }
            option("Most used", false)
            option("Recent", true)
        }, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = ctx.dp(8) })
    }

    private fun section(title: String) = ctx.text(title, 12f, C.BLUSH, true).apply {
        setPadding(ctx.dp(10), ctx.dp(12), 0, ctx.dp(4))
    }

    private fun drawerRow(s: Snapshot) = LinearLayout(ctx).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = ctx.ripple(ctx.round(0x33000000, 16), 16)
        pad(10, 8)
        addView(ImageView(ctx).apply { setImageResource(R.drawable.seed) }, LinearLayout.LayoutParams(ctx.dp(22), ctx.dp(22)))
        addView(ctx.text("Lesser drawer", 13f, C.MUTED, true),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = ctx.dp(10) })
        addView(ctx.text("${s.demoted.size}", 12f, C.BLUSH, true).apply {
            background = ctx.round(C.RAISED, 10); pad(8, 2)
        })
        setOnClickListener {
            if (s.demoted.isEmpty()) return@setOnClickListener
            drawerOpen = !drawerOpen
            shown = null; stagger = false
            render(s)
            if (drawerOpen) scroller.post { scroller.smoothScrollTo(0, content.height) }
        }
        layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply {
            setMargins(ctx.dp(6), ctx.dp(10), ctx.dp(6), ctx.dp(4))
        }
    }

    private fun tileFrame(icon: View, label: String) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(ctx.dp(2), ctx.dp(7), ctx.dp(2), ctx.dp(5))
        addView(icon, LinearLayout.LayoutParams(iconPx, iconPx))
        addView(ctx.text(label, 11f).apply {
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(4) })
        stateListAnimator = StateListAnimator().also { sla ->
            fun to(v: Float) = ObjectAnimator.ofPropertyValuesHolder(this,
                PropertyValuesHolder.ofFloat(View.SCALE_X, v), PropertyValuesHolder.ofFloat(View.SCALE_Y, v)).setDuration(110)
            sla.addState(intArrayOf(android.R.attr.state_pressed), to(.9f))
            sla.addState(intArrayOf(), to(1f))
        }
    }

    private fun tile(
        pkg: String, s: Snapshot, pinned: Boolean = false, dim: Boolean = false, stagger: Int = -1,
        items: () -> List<Pair<String, () -> Unit>>,
    ): View {
        val icon = ImageView(ctx)
        Store.icon(pkg, icon, iconPx)
        val holder = FrameLayout(ctx)
        holder.addView(icon, FrameLayout.LayoutParams(MATCH, MATCH))
        if (pinned) holder.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.lychee)
            contentDescription = "Pinned"
            background = ctx.round(C.CARD, 9)
            pad(1, 1)
        }, FrameLayout.LayoutParams(ctx.dp(18), ctx.dp(18), Gravity.TOP or Gravity.END))
        if (dim) holder.alpha = .6f
        if (stagger >= 0) {
            holder.alpha = 0f; holder.scaleX = .7f; holder.scaleY = .7f
            holder.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setStartDelay(40L + 12L * stagger).setDuration(180).setInterpolator(DecelerateInterpolator())
        }
        return tileFrame(holder, s.labels[pkg] ?: pkg).apply {
            setOnClickListener { launch(pkg) }
            setOnLongClickListener { openMenu(this, s.labels[pkg] ?: pkg, items()); true }
        }
    }

    private fun plusTile() = tileFrame(ctx.text("+", 24f, C.BLUSH).apply {
        gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x22E8476A)
            setStroke(ctx.dp(1), C.ROSE, ctx.dp(4).toFloat(), ctx.dp(3).toFloat())
        }
    }, "Add").apply {
        contentDescription = "Add to My apps"
        setOnClickListener { openPicker() }
    }

    private fun launch(pkg: String) {
        // Started while the overlay is visible: that is what permits a background start.
        val ok = runCatching { ctx.startActivity(Store.launchIntent(pkg)!!) }.isSuccess
        if (ok) { tick(); Store.launched(pkg); close() }
        else { Toast.makeText(ctx, "That app can't be opened", Toast.LENGTH_SHORT).show(); Store.refresh(::render) }
    }

    private fun openSetup() {
        ctx.startActivity(Intent(ctx, SetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        close()
    }

    // --- Long-press menu, inside our own window

    private fun openMenu(anchor: View, title: String, items: List<Pair<String, () -> Unit>>) {
        closeMenu()
        val width = ctx.dp(216)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.round(C.RAISED, 18, 0x55FFB3C1)
            elevation = ctx.dp(8).toFloat()
            pad(6, 6)
            isClickable = true
            addView(ctx.text(title, 12f, C.BLUSH, true).apply {
                pad(12, 8); isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
            })
            for ((label, action) in items) addView(ctx.text(label, 15f).apply {
                gravity = Gravity.CENTER_VERTICAL
                minHeight = ctx.dp(46)
                pad(12, 4)
                background = ctx.ripple(null, 12)
                setOnClickListener { closeMenu(); action() }
            }, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        val layer = FrameLayout(ctx).apply { setOnClickListener { closeMenu() } }
        layer.addView(box, FrameLayout.LayoutParams(width, WRAP))
        root.addView(layer, FrameLayout.LayoutParams(MATCH, MATCH))
        menu = layer

        box.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        val at = IntArray(2); anchor.getLocationInWindow(at)
        val gap = ctx.dp(8)
        val below = at[1] + anchor.height
        val y = if (below + box.measuredHeight + gap < root.height) below else at[1] - box.measuredHeight
        box.translationX = (at[0] + anchor.width / 2 - width / 2).coerceIn(gap, maxOf(gap, root.width - width - gap)).toFloat()
        box.translationY = maxOf(gap, y).toFloat()
        box.alpha = 0f; box.scaleX = .92f; box.scaleY = .92f
        box.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(130)
    }

    private fun closeMenu() { menu?.let(root::removeView); menu = null }

    // --- A to Z picker

    private fun openPicker() {
        if (picker != null) return
        val list = ListView(ctx).apply { divider = null; isFastScrollEnabled = true; isVerticalScrollBarEnabled = false }
        val loading = ctx.text("Picking your apps…", 14f, C.MUTED).apply { gravity = Gravity.CENTER; pad(18, 24) }
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C.CARD)
            isClickable = true
            addView(ctx.text("‹   Add to My apps", 16f, C.FLESH, true).apply {
                gravity = Gravity.CENTER_VERTICAL
                pad(18, 0)
                background = ctx.ripple(null, 0)
                contentDescription = "Back to panel"
                setOnClickListener { closePicker() }
            }, LinearLayout.LayoutParams(MATCH, ctx.dp(52)))
            addView(loading, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(list, LinearLayout.LayoutParams(MATCH, 0, 1f))
        }
        picker = box
        scroller.visibility = View.GONE
        card.addView(box, FrameLayout.LayoutParams(MATCH, (root.height * .75f).toInt()))
        Store.allApps { if (picker === box) { loading.visibility = View.GONE; list.adapter = PickerAdapter(it) } }
    }

    private fun closePicker() {
        picker?.let(card::removeView)
        picker = null
        scroller.visibility = View.VISIBLE
    }

    private inner class PickerAdapter(private val apps: List<Pair<String, String>>) : BaseAdapter() {
        override fun getCount() = apps.size
        override fun getItem(i: Int) = apps[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, old: View?, parent: ViewGroup): View {
            val row = old as? LinearLayout ?: LinearLayout(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL
                pad(18, 6)
                background = ctx.ripple(null, 0)
                addView(ImageView(ctx), LinearLayout.LayoutParams(ctx.dp(40), ctx.dp(40)))
                addView(ctx.text("", 15f).apply { isSingleLine = true; ellipsize = TextUtils.TruncateAt.END },
                    LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = ctx.dp(14) })
                addView(ctx.text("✓", 18f, C.LEAF, true))
            }
            val (pkg, label) = apps[i]
            Store.icon(pkg, row.getChildAt(0) as ImageView, iconPx)
            (row.getChildAt(1) as TextView).text = label
            val added = shown?.my?.contains(pkg) == true
            row.getChildAt(2).visibility = if (added) View.VISIBLE else View.INVISIBLE
            row.setOnClickListener {
                Store.edit({ render(it); notifyDataSetChanged() }) { if (added) it.removeMyApp(pkg) else it.addMyApp(pkg) }
            }
            return row
        }
    }

    // --- Window root: Back, tap outside, swipe right to close

    private inner class Root : FrameLayout(ctx) {
        private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        private var x0 = 0f
        private var y0 = 0f
        private var swiping = false
        private var vt: VelocityTracker? = null

        init { isFocusableInTouchMode = true }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            requestFocus()
            if (Build.VERSION.SDK_INT >= 33) backCallback = OnBackInvokedCallback { back() }.also {
                findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, it)
            }
        }

        override fun onDetachedFromWindow() {
            if (Build.VERSION.SDK_INT >= 33) backCallback?.let { findOnBackInvokedDispatcher()?.unregisterOnBackInvokedCallback(it) }
            backCallback = null
            super.onDetachedFromWindow()
        }

        override fun onMeasure(ws: Int, hs: Int) {
            // Cap the card at three quarters of the screen; the content scrolls inside it.
            val max = (MeasureSpec.getSize(hs) * .75f).toInt()
            super.onMeasure(ws, hs)
            if (card.measuredHeight > max) card.measure(
                MeasureSpec.makeMeasureSpec(cardWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(max, MeasureSpec.EXACTLY))
        }

        override fun dispatchKeyEvent(e: KeyEvent): Boolean {
            if (e.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e)
            if (e.action == KeyEvent.ACTION_UP && !e.isCanceled) back()
            return true
        }

        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) { vt?.recycle(); vt = VelocityTracker.obtain() }
            vt?.addMovement(e)
            return super.dispatchTouchEvent(e)
        }

        private fun check(e: MotionEvent): Boolean {
            val dx = e.x - x0
            if (!swiping && !closing && menu == null && dx > slop && dx > Math.abs(e.y - y0) * 1.5f) {
                swiping = true
                anim?.run { removeAllListeners(); cancel() }
            }
            return swiping
        }

        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) { x0 = e.x; y0 = e.y; swiping = false }
            return e.actionMasked == MotionEvent.ACTION_MOVE && check(e)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> if (check(e)) setProgress(1 - (e.x - x0) / travel)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (swiping) {
                        val v = vt?.run { computeCurrentVelocity(1000); xVelocity } ?: 0f
                        if (v > ctx.dp(300) || progress < .7f) close() else open()
                    } else if (e.actionMasked == MotionEvent.ACTION_UP) close()
                    swiping = false
                }
            }
            return true
        }
    }
}
