package `in`.cashlessconsumer.zaiwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunwayTest {

    private val now = 1_700_000_000_000L

    private fun win(pct: Int?, hours: Double, resetIn: Long?, used: Double? = null, total: Double? = null, credits: Boolean = true) =
        Runway.Win(pct, resetIn?.let { now + it }, used, total, hours, credits)

    private fun view(five: Runway.Win? = null, week: Runway.Win? = null, toolsPct: Int? = null, level: String? = null) =
        Runway.View(five, week, toolsPct, null, level)

    @Test
    fun `etaHours is infinite before any usage`() {
        assertTrue(Runway.etaHours(0.0, 1.0, 5.0) == Double.POSITIVE_INFINITY)
    }

    @Test
    fun `etaHours is zero when quota exhausted or window nearly over`() {
        assertEquals(0.0, Runway.etaHours(100.0, 1.0, 5.0)!!, 1e-9)
        assertEquals(0.0, Runway.etaHours(20.0, 0.1, 5.0)!!, 1e-9)
    }

    @Test
    fun `etaHours caps at remaining window`() {
        assertEquals(1.0, Runway.etaHours(50.0, 1.0, 5.0)!!, 1e-9)
        assertEquals(4.5, Runway.etaHours(10.0, 0.5, 5.0)!!, 1e-9)
    }

    @Test
    fun `weekly eta uses a 168 hour window`() {
        // Half the weekly credits burned halfway through the week → one week of runway left,
        // capped at the 84h remaining in the window.
        assertEquals(84.0, Runway.etaHours(50.0, 84.0, 168.0)!!, 1e-9)
        // 20% after 24h → 4 days of runway, inside the remainder.
        assertEquals(96.0, Runway.etaHours(20.0, 24.0, 168.0)!!, 1e-9)
    }

    @Test
    fun `hoursInto returns null when reset missing or stale`() {
        assertNull(Runway.hoursInto(null, now, 5.0))
        assertNull(Runway.hoursInto(now - 3_600_000, now, 5.0))
    }

    @Test
    fun `hoursInto measures elapsed window from reset timestamp`() {
        assertEquals(2.5, Runway.hoursInto(now + 2 * 3_600_000 + 1_800_000, now, 5.0)!!, 1e-9)
        assertEquals(84.0, Runway.hoursInto(now + 84 * 3_600_000, now, 168.0)!!, 1e-9)
        // legacy 5-hour overload stays intact
        assertEquals(2.5, Runway.hoursInto(now + 2 * 3_600_000 + 1_800_000, now)!!, 1e-9)
    }

    @Test
    fun `five hour window is the primary dial when present`() {
        val v = view(five = win(47, 5.0, 133 * 60_000), week = win(12, 168.0, 3 * 86_400_000L), toolsPct = 38)
        assertEquals("5h", v.primaryLabel)
        assertEquals(47, v.primary!!.pct)
        assertEquals(12, v.week!!.pct)
        assertEquals(38, v.toolsPct)
    }

    @Test
    fun `weekly window becomes primary when the 5h window is inactive`() {
        val v = view(week = win(64, 168.0, 2 * 86_400_000L), level = "lite")
        assertNull(v.five)
        assertEquals("wk", v.primaryLabel)
        assertEquals(64, v.primary!!.pct)
        assertEquals("lite", v.planLevel)
    }

    @Test
    fun `needle sweeps a full circle across the window`() {
        val v = view(five = win(1, 5.0, 5 * 3_600_000))
        assertEquals(0f, v.primary!!.needleDegrees(now))
        val v2 = view(five = win(1, 5.0, 2 * 3_600_000 + 1_800_000))
        assertEquals(180f, v2.primary!!.needleDegrees(now))
    }

    @Test
    fun `countdowns show days once past 24 hours`() {
        assertEquals("2h 13m", Runway.countDown(now + 133 * 60_000, now))
        assertEquals("6d 22h", Runway.countDown(now + (6 * 24 + 22) * 3_600_000L, now))
        assertEquals("resetting…", Runway.countDown(now - 60_000, now))
    }

    @Test
    fun `weekly bar shows only when the 5h window owns the dial`() {
        val both = view(five = win(3, 5.0, 2 * 3_600_000L), week = win(20, 168.0, 5 * 86_400_000L))
        assertEquals(20, Runway.weeklyBarPct(both))
        // Weekly-only plan: the dial itself is weekly, so no duplicate bar.
        val weeklyOnly = view(week = win(64, 168.0, 2 * 86_400_000L))
        assertNull(Runway.weeklyBarPct(weeklyOnly))
        // 5h alone: nothing to bar.
        assertNull(Runway.weeklyBarPct(view(five = win(3, 5.0, 2 * 3_600_000L))))
    }

    @Test
    fun `view notes available reset packs`() {
        val s = Snapshot(
            Quota(listOf(Limit("CREDIT_LIMIT", 3, 5, 47, 940.0, 2000.0, 1060.0, now + 133 * 60_000))),
            Resets(listOf(ResetPack(true, now + 47 * 86_400_000L)), emptyList()),
            now,
        )
        val v = Runway.view(s)
        assertEquals(47, v.five!!.pct)
        assertTrue(v.packsNote!!.contains("1 reset pack"))
    }
}
