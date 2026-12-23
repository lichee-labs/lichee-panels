package com.lichee.panels

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.LruCache
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** What the panel draws. Immutable, so it can cross threads and be compared. */
data class Snapshot(
    val recentMode: Boolean,
    val smart: List<String>,
    val my: List<String>,
    val demoted: List<String>,
    val never: List<String>,
    val rowSize: Int,
    val pins: Set<String>,
    val labels: Map<String, String>,
)

class Db(ctx: Context) : SQLiteOpenHelper(ctx, "lichee.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE app(pkg TEXT PRIMARY KEY, score REAL NOT NULL, score_at INTEGER NOT NULL, " +
                "last_used INTEGER NOT NULL, last_left INTEGER NOT NULL)"
        )
        // kind: slot | pin | demoted | my | never
        db.execSQL("CREATE TABLE place(kind TEXT NOT NULL, pos INTEGER NOT NULL, pkg TEXT NOT NULL, PRIMARY KEY(kind, pkg))")
        db.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY, v TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = Unit

    fun meta(k: String): String? = readableDatabase.rawQuery("SELECT v FROM meta WHERE k=?", arrayOf(k))
        .use { if (it.moveToFirst()) it.getString(0) else null }

    fun setMeta(k: String, v: String) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO meta VALUES(?, ?)", arrayOf(k, v))
    }
}

/** Owns the engine, database and icons. The engine is only touched on the single worker thread. */
object Store {
    private val main = Handler(Looper.getMainLooper())
    private val worker = ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, LinkedBlockingQueue()).apply {
        allowCoreThreadTimeOut(true)
    }
    private val icons = object : LruCache<String, Bitmap>(2 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private val labels = ConcurrentHashMap<String, String>()

    private lateinit var app: Context
    private lateinit var db: Db
    private var engine: SmartEngine? = null
    private var launchable: Map<String, ComponentName> = emptyMap()
    private var excluded: Set<String> = emptySet()

    @Volatile var snapshot: Snapshot? = null
        private set

    fun init(ctx: Context) {
        if (::app.isInitialized) return
        app = ctx.applicationContext
        db = Db(app)
    }

    // --- Small settings, read on the main thread at service start only.
    var enabled: Boolean
        get() = db.meta("enabled") != "0"
        set(v) = db.setMeta("enabled", if (v) "1" else "0")

    /** One tick on open and on launch. */
    var haptics: Boolean
        get() = db.meta("haptics") == "1"
        set(v) = db.setMeta("haptics", if (v) "1" else "0")

    /** Top of the handle as a fraction of screen height. The default is in easy thumb reach. */
    var handleY: Float
        get() = db.meta("handle_y")?.toFloatOrNull() ?: 0.61f
        set(v) = db.setMeta("handle_y", v.toString())

    fun hasUsageAccess(ctx: Context): Boolean {
        val mode = ctx.getSystemService(AppOpsManager::class.java)
            .unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Saved state only: quick. */
    fun load(cb: (Snapshot) -> Unit) = work(cb) { engine() }

    /** Reads new usage events, then updates the smart row. */
    fun refresh(cb: (Snapshot) -> Unit) = work(cb) {
        val e = engine()
        readPackages()
        if (hasUsageAccess(app)) ingest(e)
        settle(e)
    }

    fun edit(cb: (Snapshot) -> Unit, change: (SmartEngine) -> Unit) = work(cb) {
        val e = engine()
        change(e)
        settle(e)
    }

    fun launched(pkg: String) = worker.execute {
        if (!hasUsageAccess(app)) {
            val e = engine()
            e.panelLaunch(pkg, System.currentTimeMillis())
            settle(e)
            snapshot = snap(e)
        }
    }

    private fun work(cb: (Snapshot) -> Unit, job: () -> Unit) = worker.execute {
        job()
        val s = snap(engine())
        snapshot = s
        main.post { cb(s) }
    }

    fun launchIntent(pkg: String): Intent? = app.packageManager.getLaunchIntentForPackage(pkg)
        ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

    /** Every launchable app, A to Z. */
    fun allApps(cb: (List<Pair<String, String>>) -> Unit) = worker.execute {
        engine()
        // Each first label opens that app's resources, so read them in parallel.
        launchable.keys.parallelStream().forEach { label(it) }
        val list = launchable.keys.filter { it != app.packageName }.map { it to label(it) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.second })
        main.post { cb(list) }
    }

    fun icon(pkg: String, into: ImageView, px: Int) {
        into.tag = pkg
        icons.get(pkg)?.let { into.setImageBitmap(it); return }
        into.setImageDrawable(null)
        worker.execute {
            val bmp = icons.get(pkg) ?: runCatching {
                val pm = app.packageManager
                val d = launchable[pkg]?.let { pm.getActivityIcon(it) } ?: pm.getApplicationIcon(pkg)
                Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also {
                    d.setBounds(0, 0, px, px)
                    d.draw(Canvas(it))
                    icons.put(pkg, it)
                }
            }.getOrNull()
            main.post { if (into.tag == pkg) into.setImageBitmap(bmp) }
        }
    }

    fun trim() = icons.evictAll()

    /** On close, only the smart row stays cached (about 0.5 MB), so the next open is still instant. */
    fun releaseIcons() {
        val keep = snapshot?.smart.orEmpty()
        icons.snapshot().keys.forEach { if (it !in keep) icons.remove(it) }
    }

    fun configurationChanged() = labels.clear()

    // --- Worker thread only below.

    private fun label(pkg: String) = labels.getOrPut(pkg) {
        runCatching {
            val pm = app.packageManager
            (launchable[pkg]?.let { pm.getActivityInfo(it, 0).loadLabel(pm) }
                ?: pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0))).toString()
        }.getOrDefault(pkg)
    }

    private fun readPackages() {
        val pm = app.packageManager
        fun query(category: String) =
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0).map { it.activityInfo }
        val map = HashMap<String, ComponentName>()
        for (a in query(Intent.CATEGORY_LAUNCHER)) map.getOrPut(a.packageName) { ComponentName(a.packageName, a.name) }
        launchable = map
        val out = HashSet<String>()
        query(Intent.CATEGORY_HOME).mapTo(out) { it.packageName }
        out.remove("com.android.settings") // Its FallbackHome is not a real launcher.
        // Voice-only input methods are skipped: the Google app declares one but is not a keyboard.
        app.getSystemService(InputMethodManager::class.java).enabledInputMethodList
            .filter { m -> m.subtypeCount == 0 || (0 until m.subtypeCount).any { !m.getSubtypeAt(it).isAuxiliary } }
            .mapTo(out) { it.packageName }
        out.add("com.android.systemui")
        out.add(app.packageName)
        excluded = out
    }

    private fun installed(pkg: String) = pkg in launchable
    private fun eligible(pkg: String) = pkg in launchable && pkg !in excluded

    private fun ingest(e: SmartEngine) {
        val now = System.currentTimeMillis()
        if (e.lastEventTime == 0L) e.resetLearning()
        val from = e.lastEventTime.coerceAtMost(now)
        val events = app.getSystemService(UsageStatsManager::class.java).queryEvents(from, now) ?: return
        val seq = sequence {
            val ev = UsageEvents.Event()
            while (events.getNextEvent(ev)) when (ev.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED ->
                    yield(SmartEngine.Event(ev.timeStamp, SmartEngine.Kind.RESUME, ev.packageName))
                UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.DEVICE_SHUTDOWN ->
                    yield(SmartEngine.Event(ev.timeStamp, SmartEngine.Kind.END))
            }
        }
        e.ingest(seq, now, ::eligible)
    }

    private fun settle(e: SmartEngine) {
        e.updateSlots(System.currentTimeMillis(), ::eligible)
        save(e)
    }

    private fun snap(e: SmartEngine): Snapshot {
        val smart = if (e.recentMode) e.recent(::eligible) else e.slots.take(e.rowSize).filterNotNull().filter(::eligible)
        val my = e.myApps.filter { installed(it) && it !in e.demoted }
        val demoted = e.demoted.filter(::installed)
        val never = e.never.filter(::installed)
        return Snapshot(e.recentMode, smart, my, demoted, never, e.rowSize, e.pins.toSet(),
            (smart + my + demoted + never).associateWith(::label))
    }

    private fun engine(): SmartEngine = engine ?: SmartEngine().also { e ->
        readPackages()
        val r = db.readableDatabase
        r.rawQuery("SELECT pkg, score, score_at, last_used, last_left FROM app", null).use {
            while (it.moveToNext())
                e.apps[it.getString(0)] = SmartEngine.App(it.getDouble(1), it.getLong(2), it.getLong(3), it.getLong(4))
        }
        r.rawQuery("SELECT kind, pos, pkg FROM place ORDER BY pos", null).use {
            while (it.moveToNext()) {
                val pkg = it.getString(2)
                when (it.getString(0)) {
                    "slot" -> e.slots[it.getInt(1)] = pkg
                    "pin" -> e.pins.add(pkg)
                    "demoted" -> e.demoted.add(pkg)
                    "my" -> e.myApps.add(pkg)
                    "never" -> e.never.add(pkg)
                }
            }
        }
        fun long(k: String) = db.meta(k)?.toLongOrNull() ?: 0L
        e.recentMode = db.meta("mode") == "recent"
        e.rowSize = if (long("row") in 1L..4L) COLUMNS else SmartEngine.SLOTS
        e.lastEventTime = long("last_event")
        e.lastSwap = long("last_swap")
        e.current = db.meta("cur")?.ifEmpty { null }
        e.currentStart = long("cur_start")
        e.currentCounted = long("cur_counted") == 1L
        engine = e
    }

    private fun save(e: SmartEngine) {
        val w = db.writableDatabase
        w.beginTransaction()
        try {
            w.delete("app", null, null)
            val v = ContentValues()
            for ((pkg, a) in e.apps) {
                v.put("pkg", pkg); v.put("score", a.score); v.put("score_at", a.scoreAt)
                v.put("last_used", a.lastUsed); v.put("last_left", a.lastLeft)
                w.insert("app", null, v)
            }
            w.delete("place", null, null)
            fun place(kind: String, list: Iterable<String?>) = list.forEachIndexed { i, pkg ->
                if (pkg != null) w.execSQL("INSERT INTO place VALUES(?, ?, ?)", arrayOf<Any>(kind, i, pkg))
            }
            place("slot", e.slots.asIterable())
            place("pin", e.pins)
            place("demoted", e.demoted)
            place("my", e.myApps)
            place("never", e.never)
            db.setMeta("row", e.rowSize.toString())
            db.setMeta("mode", if (e.recentMode) "recent" else "most")
            db.setMeta("last_event", e.lastEventTime.toString())
            db.setMeta("last_swap", e.lastSwap.toString())
            db.setMeta("cur", e.current ?: "")
            db.setMeta("cur_start", e.currentStart.toString())
            db.setMeta("cur_counted", if (e.currentCounted) "1" else "0")
            w.setTransactionSuccessful()
        } finally {
            w.endTransaction()
        }
    }
}
