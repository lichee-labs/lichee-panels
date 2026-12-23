package com.lichee.panels

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Toast

/** Idle cost: this service and one small handle view. No polling, timers or alarms. */
class PanelService : Service(), HandleView.Callback {
    private lateinit var wm: WindowManager
    private var handle: HandleView? = null
    private lateinit var lp: WindowManager.LayoutParams
    private var moveFrom = 0
    private var panel: Panel? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        setTheme(R.style.Lichee)
        wm = getSystemService(WindowManager::class.java)
        goForeground()
        if (!Settings.canDrawOverlays(this) || !Store.enabled) { stopSelf(); return }
        addHandle()
        Store.load {} // Warm the saved icons list so the first open is instant.
    }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        showHandle() // Opening Lichee also brings a hidden handle back.
        return START_STICKY
    }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        // Low, not minimum: Android adds its own "running" notice for minimum-importance services.
        nm.createNotificationChannel(
            NotificationChannel("panel", "Edge panel", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val n = Notification.Builder(this, "panel")
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(C.ROSE)
            .setContentTitle("Lichee Panels is on")
            .setContentText("Tap for settings")
            .setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, SetupActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
        runCatching { nm.deleteNotificationChannel("handle") } // Build 001's channel.
    }

    private fun screenHeight() =
        if (Build.VERSION.SDK_INT >= 30) wm.currentWindowMetrics.bounds.height() else resources.displayMetrics.heightPixels

    private fun place() {
        val h = screenHeight()
        lp.y = (Store.handleY * h).toInt().coerceIn(0, h - lp.height)
    }

    private fun addHandle() {
        lp = WindowManager.LayoutParams(
            dp(20), dp(160), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            title = "LicheeHandle"
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        place()
        handle = HandleView(this, this).also { wm.addView(it, lp) }
    }

    private fun newPanel(): Panel {
        panel?.remove()
        handle?.alpha = 0f
        return Panel(this) { panel = null; handle?.alpha = 1f }.also { panel = it }
    }

    override fun onTap() = newPanel().open()
    override fun onDragStart() { newPanel() }
    override fun onDrag(dx: Float) { panel?.drag(dx) }
    override fun onDragEnd(dx: Float, velocity: Float) { panel?.dragEnd(dx, velocity) }

    private var moving = false
    override fun onMove(dy: Float) {
        if (!moving) { moving = true; moveFrom = lp.y }
        lp.y = (moveFrom + dy.toInt()).coerceIn(0, screenHeight() - lp.height)
        handle?.let { wm.updateViewLayout(it, lp) }
    }

    override fun onMoveEnd() {
        if (moving) Store.handleY = lp.y / screenHeight().toFloat()
        moving = false
    }

    // --- Hidden until the screen next turns on. The listener exists only while hidden.

    private var screenOn: BroadcastReceiver? = null

    override fun onHide() {
        if (screenOn != null) return
        handle?.visibility = View.GONE
        screenOn = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = showHandle()
        }.also { registerReceiver(it, IntentFilter(Intent.ACTION_SCREEN_ON)) }
        Toast.makeText(this, "Hidden until screen on", Toast.LENGTH_SHORT).show()
    }

    private fun showHandle() {
        screenOn?.let(::unregisterReceiver)
        screenOn = null
        handle?.visibility = View.VISIBLE
    }

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        Store.configurationChanged()
        panel?.remove()
        handle?.let { place(); wm.updateViewLayout(it, lp) }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // UI_HIDDEN fires on every panel close; clearing then would only make the next open slower.
        @Suppress("DEPRECATION") if (level != TRIM_MEMORY_UI_HIDDEN) Store.trim()
    }

    override fun onDestroy() {
        panel?.remove()
        screenOn?.let(::unregisterReceiver)
        screenOn = null
        handle?.let(wm::removeViewImmediate)
        handle = null
        super.onDestroy()
    }

    companion object {
        /** Matches the service and the boot receiver to the on/off switch. */
        fun sync(ctx: Context) {
            Store.init(ctx)
            val on = Store.enabled
            ctx.packageManager.setComponentEnabledSetting(
                ComponentName(ctx, BootReceiver::class.java),
                if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP)
            val i = Intent(ctx, PanelService::class.java)
            if (on && Settings.canDrawOverlays(ctx)) ctx.startForegroundService(i) else ctx.stopService(i)
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED) PanelService.sync(ctx)
    }
}
