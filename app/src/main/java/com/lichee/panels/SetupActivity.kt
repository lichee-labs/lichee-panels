package com.lichee.panels

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

@Suppress("UseSwitchCompatOrMaterialCode")
class SetupActivity : Activity() {
    private class Row(val status: TextView, val button: TextView, val granted: () -> Boolean)

    private val rows = ArrayList<Row>()
    private lateinit var switch: Switch
    private lateinit var state: TextView
    private val self by lazy { Uri.fromParts("package", packageName, null) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Store.init(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; pad(20, 20) }
        setContentView(ScrollView(this).apply {
            addView(col)
            clipToPadding = false
            setOnApplyWindowInsetsListener { v, i ->
                if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    .let { v.setPadding(it.left, it.top, it.right, it.bottom) }
                else @Suppress("DEPRECATION") v.setPadding(0, i.systemWindowInsetTop, 0, i.systemWindowInsetBottom)
                i
            }
        })

        col.addView(ImageView(this).apply { setImageResource(R.drawable.lychee_pair) },
            LinearLayout.LayoutParams(dp(132), dp(132)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        col.addView(text("Lichee Panels", 28f, bold = true).apply { gravity = Gravity.CENTER })
        col.addView(text("Swipe in from the lychee on the right edge", 14f, C.MUTED).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(2), 0, dp(18))
        })

        state = text("", 13f, C.MUTED)
        switch = Switch(this).apply {
            contentDescription = "Edge panel"
            setOnClickListener {
                Store.enabled = isChecked
                if (isChecked && !Settings.canDrawOverlays(this@SetupActivity)) grantOverlay()
                refresh()
            }
        }
        col.addView(card().apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(texts("Edge panel", state), LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(switch)
        })

        col.addView(heading("Options"))
        shortRow = option(col, "Short smart row", "Show one row of 3 icons instead of 9. The other 6 are kept.") { on ->
            Store.edit(::show) { it.rowSize = if (on) COLUMNS else SmartEngine.SLOTS }
        }
        haptics = option(col, "Vibration", "A light tick when the panel opens and when you open an app.") { Store.haptics = it }
        neverTitle = heading("")
        neverList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(neverTitle)
        col.addView(neverList)

        col.addView(heading("Permissions"))
        permission(col, "Display over other apps", "Required. Shows the handle and panel on top of what you're doing.",
            { Settings.canDrawOverlays(this) }, ::grantOverlay)
        permission(col, "Usage access", "Learns your most used and recent apps. Nothing leaves the phone; Lichee has no internet permission.",
            { Store.hasUsageAccess(this) }) { open(Settings.ACTION_USAGE_ACCESS_SETTINGS, true) }
        permission(col, "Notifications", "Not needed. Leave off for a cleaner drawer; the handle works either way.",
            { Build.VERSION.SDK_INT < 33 || has(Manifest.permission.POST_NOTIFICATIONS) }, ::grantNotifications)
        permission(col, "Foreground service", "Keeps the handle on screen. Granted at install.",
            { has(Manifest.permission.FOREGROUND_SERVICE) }, ::appInfo)
        permission(col, "Start after reboot", "Brings the handle back when the phone restarts. Granted at install.",
            { has(Manifest.permission.RECEIVE_BOOT_COMPLETED) }, ::appInfo)

        col.addView(text("Grant greyed out? Open App info, tap the menu at the top right, then Allow restricted settings.", 13f, C.MUTED)
            .apply { pad(6, 10) })
        col.addView(LinearLayout(this).apply {
            addView(button("App info") { appInfo() }, LinearLayout.LayoutParams(WRAP, dp(44)))
            addView(button("Notifications") { notificationSettings() },
                LinearLayout.LayoutParams(WRAP, dp(44)).apply { leftMargin = dp(8) })
        })
        // Appropriate Legal Notice: see NOTICE. Keep the credit in modified versions.
        col.addView(text(getString(R.string.legal), 12f, C.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(24), 0, dp(8)) })
    }

    override fun onResume() { super.onResume(); refresh() }
    override fun onRequestPermissionsResult(c: Int, p: Array<String>, r: IntArray) = refresh()

    private fun refresh() {
        val overlay = Settings.canDrawOverlays(this)
        switch.isChecked = Store.enabled
        state.text = when {
            !Store.enabled -> "Off. No handle and nothing running."
            overlay -> "On. Hold and drag the handle to move it. Hold and let go to hide it until the screen next turns on."
            else -> "Waiting for Display over other apps."
        }
        for (r in rows) {
            val ok = r.granted()
            r.status.text = if (ok) "Granted" else "Not granted"
            r.status.setTextColor(if (ok) C.LEAF else C.BLUSH)
            r.button.visibility = if (ok) View.GONE else View.VISIBLE
        }
        haptics.isChecked = Store.haptics
        Store.load(::show)
        PanelService.sync(this)
    }

    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun open(action: String, forSelf: Boolean) {
        // Not every page accepts a package; fall back to the full list.
        if (!forSelf || runCatching { startActivity(Intent(action, self)) }.isFailure)
            runCatching { startActivity(Intent(action)) }
    }

    private fun grantOverlay() = open(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, true)
    private fun appInfo() = open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, true)

    private var askedNotifications = false
    private fun grantNotifications() {
        if (Build.VERSION.SDK_INT < 33) return
        if (askedNotifications) notificationSettings()
        else requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        askedNotifications = true
    }

    private fun notificationSettings() = startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))

    private lateinit var shortRow: Switch
    private lateinit var haptics: Switch
    private lateinit var neverTitle: TextView
    private lateinit var neverList: LinearLayout

    private fun show(s: Snapshot) {
        shortRow.isChecked = s.rowSize == COLUMNS
        neverTitle.text = "Never suggested (${s.never.size})"
        neverTitle.visibility = if (s.never.isEmpty()) View.GONE else View.VISIBLE
        neverList.removeAllViews()
        for (pkg in s.never) neverList.addView(card().apply {
            gravity = Gravity.CENTER_VERTICAL
            val label = s.labels[pkg] ?: pkg
            addView(text(label, 16f), LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(button("Restore") { Store.edit(::show) { it.suggestAgain(pkg) } }
                .apply { contentDescription = "Restore $label" }, LinearLayout.LayoutParams(WRAP, dp(44)))
        })
    }

    private fun heading(s: String) = text(s, 13f, C.BLUSH, true).apply { setPadding(dp(6), dp(14), 0, dp(8)) }

    private fun option(col: LinearLayout, title: String, why: String, change: (Boolean) -> Unit): Switch {
        val sw = Switch(this).apply { contentDescription = title; setOnClickListener { change(isChecked) } }
        col.addView(card().apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(texts(title, text(why, 13f, C.MUTED)), LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(sw)
        })
        return sw
    }

    private fun card() = LinearLayout(this).apply {
        background = round(C.CARD, 22, 0x22FFB3C1)
        pad(16, 14)
        layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(8) }
    }

    private fun texts(title: String, vararg under: TextView) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(text(title, 16f, bold = true))
        under.forEach { addView(it) }
    }

    private fun button(label: String, action: () -> Unit) = text(label, 14f, bold = true).apply {
        gravity = Gravity.CENTER
        background = ripple(round(0xFFC22F52.toInt(), 22), 22)
        pad(20, 0)
        setOnClickListener { action() }
    }

    private fun permission(col: LinearLayout, title: String, why: String, granted: () -> Boolean, grant: () -> Unit) {
        val status = text("", 12f, bold = true).apply { setPadding(0, dp(4), 0, 0) }
        val btn = button("Grant", grant).apply { contentDescription = "Grant $title" }
        col.addView(card().apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(texts(title, text(why, 13f, C.MUTED), status), LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(btn, LinearLayout.LayoutParams(WRAP, dp(44)).apply { leftMargin = dp(12) })
        })
        rows.add(Row(status, btn, granted))
    }
}
