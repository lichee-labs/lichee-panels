package com.lichee.panels

import com.lichee.panels.SmartEngine.Event
import com.lichee.panels.SmartEngine.Kind.END
import com.lichee.panels.SmartEngine.Kind.RESUME
import org.junit.Assert.*
import org.junit.Test

class SmartEngineTest {
    private val t0 = 1_000L * SmartEngine.DAY
    private val all: (String) -> Boolean = { true }
    private fun SmartEngine.feed(now: Long, vararg e: Event) = ingest(e.asSequence(), now, all)
    private fun SmartEngine.give(pkg: String, score: Double, at: Long = t0) {
        apps[pkg] = SmartEngine.App(score, at, at, at)
    }
    /** a..i fill the slots with scores 10..18, so "a" is weakest. */
    private fun full() = SmartEngine().apply {
        "abcdefghi".forEachIndexed { i, c -> give("$c", 10.0 + i) }
        updateSlots(t0, all)
    }

    @Test fun scoreHalvesInSevenDays() {
        val e = SmartEngine().apply { give("a", 8.0) }
        assertEquals(4.0, e.score("a", t0 + 7 * SmartEngine.DAY), 1e-9)
        assertEquals(2.0, e.score("a", t0 + 14 * SmartEngine.DAY), 1e-9)
    }

    @Test fun opensUnderThreeSecondsDoNotCount() {
        val e = SmartEngine()
        e.feed(t0 + 9_000, Event(t0, RESUME, "a"), Event(t0 + 2_999, RESUME, "b"), Event(t0 + 5_999, END))
        assertEquals(0.0, e.score("a", t0), 0.0)
        assertEquals(1.0, e.apps["b"]!!.score, 1e-9)
    }

    @Test fun reopenNeedsMoreThanThirtySeconds() {
        for ((gap, expected) in listOf(30_000L to 1.0, 30_001L to 2.0)) {
            val e = SmartEngine()
            val back = t0 + 5_000 + gap
            e.feed(back + 9_000, Event(t0, RESUME, "a"), Event(t0 + 5_000, END),
                Event(back, RESUME, "a"), Event(back + 5_000, END))
            assertEquals(expected, e.apps["a"]!!.score, 1e-3)
        }
    }

    @Test fun activitiesInOnePackageAreOneSession() {
        val e = SmartEngine()
        e.feed(t0 + 99_000, Event(t0, RESUME, "a"), Event(t0 + 40_000, RESUME, "a"),
            Event(t0 + 80_000, RESUME, "a"), Event(t0 + 90_000, END))
        assertEquals(1.0, e.apps["a"]!!.score, 1e-9)
    }

    @Test fun sessionSpanningTwoReadsCountsOnce() {
        val e = SmartEngine()
        e.feed(t0 + 1_000, Event(t0, RESUME, "a"))
        assertEquals(0.0, e.score("a", t0 + 1_000), 0.0)
        e.feed(t0 + 10_000)
        e.feed(t0 + 60_000, Event(t0 + 50_000, END))
        assertEquals(1.0, e.apps["a"]!!.score, 1e-3)
    }

    @Test fun swapNeedsTwentyPercentMoreAndKeepsOtherSlots() {
        val e = full()
        val before = e.slots.toList()
        e.give("x", 12.0); e.updateSlots(t0, all)
        assertEquals(before, e.slots.toList())
        e.give("x", 12.1); e.updateSlots(t0, all)
        assertEquals(before.map { if (it == "a") "x" else it }, e.slots.toList())
    }

    @Test fun onlyOneSwapPerDay() {
        val e = full()
        e.give("x", 50.0); e.give("y", 40.0)
        e.updateSlots(t0, all)
        assertTrue("x" in e.slots && "y" !in e.slots)
        e.updateSlots(t0 + SmartEngine.DAY - 1, all)
        assertFalse("y" in e.slots)
        e.updateSlots(t0 + SmartEngine.DAY, all)
        assertTrue("y" in e.slots)
    }

    @Test fun pinnedIconIsNeverReplaced() {
        val e = full()
        val at = e.slots.indexOf("a")
        assertTrue(e.pin("a", t0))
        e.give("x", 99.0); e.updateSlots(t0, all)
        assertEquals("a", e.slots[at])
        assertFalse("b" in e.slots)
    }

    @Test fun demotionUnpinsAndRefillsTheSameSlotDespiteDailyLimit() {
        val e = full()
        e.give("x", 1.0); e.lastSwap = t0
        e.pin("c", t0)
        val at = e.slots.indexOf("c")
        e.demote("c"); e.updateSlots(t0, all)
        assertEquals("x", e.slots[at])
        assertFalse("c" in e.pins)
        assertFalse("c" in e.recent(all))
        e.restore("c")
        assertTrue("c" in e.recent(all))
    }

    @Test fun demotedMyAppReturnsToItsOldPosition() {
        val e = SmartEngine()
        listOf("a", "b", "c").forEach(e::addMyApp)
        e.demote("b"); e.restore("b")
        assertEquals(listOf("a", "b", "c"), e.myApps)
    }

    @Test fun uninstalledAppLosesSlotAndPin() {
        val e = full()
        e.pin("h", t0); e.updateSlots(t0) { it != "h" }
        assertFalse("h" in e.slots || "h" in e.pins)
    }

    @Test fun recentIsNewestFirstWithoutForegroundOrMyApps() {
        val e = SmartEngine()
        e.feed(t0 + 50_000, Event(t0, RESUME, "a"), Event(t0 + 10_000, RESUME, "b"),
            Event(t0 + 20_000, RESUME, "c"), Event(t0 + 30_000, RESUME, "m"), Event(t0 + 40_000, RESUME, "d"))
        e.addMyApp("m")
        assertEquals(listOf("c", "b", "a"), e.recent(all))
    }
}
