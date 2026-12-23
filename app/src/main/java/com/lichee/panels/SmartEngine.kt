package com.lichee.panels

import kotlin.math.pow

/** Learns which apps matter. Pure Kotlin: no Android imports, so it runs in JVM unit tests. */
class SmartEngine {
    enum class Kind { RESUME, END }
    class Event(val time: Long, val kind: Kind, val pkg: String = "")
    class App(var score: Double = 0.0, var scoreAt: Long = 0, var lastUsed: Long = 0, var lastLeft: Long = 0)

    val apps = HashMap<String, App>()
    val slots = arrayOfNulls<String>(SLOTS)
    val pins = HashSet<String>()
    val demoted = LinkedHashSet<String>()
    val myApps = ArrayList<String>()
    /** Kept out of the smart row for good, until restored on the setup screen. */
    val never = LinkedHashSet<String>()
    var recentMode = false
    /** Icons shown: one row or all of them. Slots past it keep their apps and pins, unseen. */
    var rowSize = SLOTS
    var lastEventTime = 0L
    var lastSwap = 0L

    // The session in progress; it can span two reads.
    var current: String? = null
    var currentStart = 0L
    var currentCounted = false

    fun score(pkg: String, now: Long): Double {
        val a = apps[pkg] ?: return 0.0
        return a.score * 0.5.pow((now - a.scoreAt).coerceAtLeast(0).toDouble() / HALF_LIFE)
    }

    private fun app(pkg: String) = apps.getOrPut(pkg) { App() }

    private fun addOpen(pkg: String, time: Long) {
        val s = score(pkg, time)
        app(pkg).run { score = s + 1; scoreAt = time }
    }

    /** Feeds new usage events in time order. [track] says which packages are worth scoring. */
    fun ingest(events: Sequence<Event>, now: Long, track: (String) -> Boolean) {
        for (e in events) when (e.kind) {
            Kind.END -> endSession(e.time, track)
            Kind.RESUME -> if (e.pkg != current) {
                endSession(e.time, track)
                current = e.pkg
                currentStart = e.time
                currentCounted = e.time - (apps[e.pkg]?.lastLeft ?: 0L) <= REOPEN_GAP
            }
        }
        current?.let { if (track(it)) touch(it, now) }
        lastEventTime = now
    }

    private fun touch(pkg: String, time: Long) {
        if (!currentCounted && time - currentStart >= MIN_SESSION) {
            addOpen(pkg, time)
            currentCounted = true
        }
        app(pkg).lastUsed = time
    }

    private fun endSession(time: Long, track: (String) -> Boolean) {
        val pkg = current ?: return
        current = null
        if (!track(pkg)) return
        touch(pkg, time)
        app(pkg).lastLeft = time
    }

    /** Learning without usage access: only launches made in the panel are known. */
    fun panelLaunch(pkg: String, now: Long) {
        addOpen(pkg, now)
        app(pkg).lastUsed = now
        if (lastEventTime > 0) lastEventTime = now
    }

    /** Drops panel-only learning before the first real usage history is read, so nothing counts twice. */
    fun resetLearning() {
        apps.clear()
        for (i in slots.indices) if (slots[i] !in pins) slots[i] = null
        lastSwap = 0
    }

    private fun allowed(pkg: String, eligible: (String) -> Boolean) =
        eligible(pkg) && pkg !in demoted && pkg !in myApps && pkg !in never

    /** Refills empty slots at once; otherwise swaps at most one icon a day, in place. */
    fun updateSlots(now: Long, eligible: (String) -> Boolean) {
        for (i in slots.indices) slots[i]?.let {
            if (!allowed(it, eligible)) { slots[i] = null; pins.remove(it) }
        }
        val outsiders = apps.keys
            .filter { it !in slots && allowed(it, eligible) && score(it, now) > 0 }
            .sortedWith(compareByDescending<String> { score(it, now) }.thenBy { it })
            .toMutableList()
        for (i in slots.indices) if (slots[i] == null) {
            // A visible gap may take an app from a hidden slot, which is then refilled in turn.
            val h = if (i < rowSize) bestHidden(now) else -1
            val out = outsiders.firstOrNull()
            if (h >= 0 && (out == null || score(slots[h]!!, now) >= score(out, now))) {
                slots[i] = slots[h]; slots[h] = null
            } else if (out != null) slots[i] = outsiders.removeAt(0)
        }

        if (now - lastSwap in 0 until SWAP_EVERY) return
        val weakest = weakestSlot(now)
        if (weakest < 0) return
        val h = bestHidden(now)
        val out = outsiders.firstOrNull()
        val hidden = h >= 0 && (out == null || score(slots[h]!!, now) >= score(out, now))
        val challenger = (if (hidden) slots[h] else out) ?: return
        if (score(challenger, now) > SWAP_MARGIN * score(slots[weakest]!!, now)) {
            if (hidden) slots[h] = slots[weakest]
            slots[weakest] = challenger
            lastSwap = now
        }
    }

    private fun bestHidden(now: Long) = (rowSize until SLOTS)
        .filter { slots[it] != null && slots[it] !in pins }
        .maxByOrNull { score(slots[it]!!, now) } ?: -1

    private fun weakestSlot(now: Long) = (0 until rowSize)
        .filter { slots[it] != null && slots[it] !in pins }
        .minByOrNull { score(slots[it]!!, now) } ?: -1

    fun recent(eligible: (String) -> Boolean): List<String> = apps.entries
        .filter { it.value.lastUsed > 0 && it.key != current && allowed(it.key, eligible) }
        .sortedByDescending { it.value.lastUsed }
        .take(rowSize).map { it.key }

    fun demote(pkg: String) {
        demoted.add(pkg)
        pins.remove(pkg)
        clearSlot(pkg)
    }

    fun restore(pkg: String) { demoted.remove(pkg) }

    fun neverSuggest(pkg: String) {
        never.add(pkg)
        pins.remove(pkg)
        clearSlot(pkg)
    }

    fun suggestAgain(pkg: String) { never.remove(pkg) }

    /** Pins an app to its slot; an app without one takes an empty or the weakest slot. */
    fun pin(pkg: String, now: Long): Boolean {
        val from = slots.indexOf(pkg)
        if (from !in 0 until rowSize) {
            val i = (0 until rowSize).firstOrNull { slots[it] == null } ?: weakestSlot(now)
            if (i < 0) return false
            if (from >= 0) slots[from] = slots[i]
            slots[i] = pkg
        }
        return pins.add(pkg)
    }

    fun unpin(pkg: String) { pins.remove(pkg) }

    fun addMyApp(pkg: String) {
        demoted.remove(pkg)
        if (pkg !in myApps) myApps.add(pkg)
        pins.remove(pkg)
        clearSlot(pkg)
    }

    fun removeMyApp(pkg: String) { myApps.remove(pkg) }

    private fun clearSlot(pkg: String) {
        val i = slots.indexOf(pkg)
        if (i >= 0) slots[i] = null
    }

    companion object {
        const val SLOTS = 9
        const val MIN_SESSION = 3_000L
        const val REOPEN_GAP = 30_000L
        const val DAY = 86_400_000L
        const val HALF_LIFE = 7.0 * DAY
        const val SWAP_EVERY = DAY
        const val SWAP_MARGIN = 1.2
    }
}
