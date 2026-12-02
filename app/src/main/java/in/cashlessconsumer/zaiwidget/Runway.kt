package `in`.cashlessconsumer.zaiwidget

import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Pure runway math, ported from the zai-usage CLI (etaHours + Z8 time handling). */
object Runway {
    private val Z8 = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    /** One quota window: percent used, when it resets, and the absolute credit/token amounts behind it. */
    data class Win(
        val pct: Int?,
        val resetAt: Long?,
        val used: Double?,
        val total: Double?,
        val hours: Double,
        /** CREDIT_LIMIT rows count credits, legacy rows count tokens. */
        val credits: Boolean = true,
    ) {
        fun etaHours(now: Long): Double? {
            val p = pct?.toDouble() ?: return null
            val into = Runway.hoursInto(resetAt, now, hours) ?: return null
            return Runway.etaHours(p, into, hours)
        }

        /** Needle angle in degrees, 0 = pointing up (reset imminent), sweeping clockwise over the window. */
        fun needleDegrees(now: Long): Float {
            val into = Runway.hoursInto(resetAt, now, hours) ?: return 0f
            return (into.coerceIn(0.0, hours) / hours * 360.0).toFloat()
        }

        fun countdown(now: Long): String? = countDown(resetAt, now)
    }

    data class View(
        val five: Win?,
        val week: Win?,
        val toolsPct: Int?,
        val packsNote: String?,
        val planLevel: String?,
    ) {
        /** Weekly is the only window some fresh accounts report; fall back to it for the dial. */
        val primary: Win? get() = five ?: week
        val primaryLabel: String get() = if (five != null) "5h" else "wk"
    }

    /**
     * Weekly percentage to render as a horizontal bar. Only when the 5-hour window owns
     * the dial — on weekly-only plans the dial already is the weekly quota.
     */
    fun weeklyBarPct(v: View): Int? = if (v.five != null) v.week?.pct else null

    /**
     * Elapsed hours inside a window whose reset lands at [resetAt].
     * Z.ai's nextResetTime is the end of the window, so remaining = resetAt - now.
     */
    fun hoursInto(resetAt: Long?, now: Long, windowHours: Double): Double? {
        resetAt ?: return null
        val left = (resetAt - now) / 3_600_000.0
        if (left < -0.5) return null // stale reset time
        return (windowHours - left.coerceAtLeast(0.0)).coerceAtMost(windowHours)
    }

    /** 5-hour variant kept for the existing port of the CLI math. */
    fun hoursInto(resetAt: Long?, now: Long): Double? = hoursInto(resetAt, now, 5.0)

    /** Port of zai-usage etaHours: hours of run-left at the current burn rate. */
    fun etaHours(pctUsed: Double, hoursIntoWindow: Double, windowHours: Double): Double? {
        if (pctUsed <= 0) return Double.POSITIVE_INFINITY
        if (pctUsed >= 100 || hoursIntoWindow <= 0.25) return 0.0
        val rate = pctUsed / hoursIntoWindow
        if (rate <= 0) return null
        return ((100.0 - pctUsed) / rate).coerceAtMost(windowHours - hoursIntoWindow)
    }

    fun view(snap: Snapshot): View {
        val limits = snap.quota.limits
        val tokens = limits.filter { it.isTokenLike }
        val five = tokens.filter { it.unit == 3 }
            .minByOrNull { if (it.number in 1..24) it.number else 24 }
        val week = tokens.filter { it.unit == 6 }.minByOrNull { it.number }
        val tools = limits.firstOrNull { it.unit == 5 }
            ?: limits.firstOrNull { !it.isTokenLike }
        val packs = snap.resets.fiveHourResets.count { it.available } +
            snap.resets.weekResets.count { it.available }
        return View(
            five = winOf(five),
            week = winOf(week),
            toolsPct = tools?.percentage,
            packsNote = if (packs > 0) "$packs reset pack${if (packs == 1) "" else "s"}" else null,
            planLevel = snap.quota.level ?: snap.quota.planName,
        )
    }

    private fun winOf(l: Limit?): Win? {
        l ?: return null
        val hours = l.windowHours ?: return null
        return Win(
            pct = l.percentage,
            resetAt = l.nextResetTime,
            used = l.used,
            total = l.total,
            hours = hours,
            credits = l.type != "TOKENS_LIMIT",
        )
    }

    fun parseZ8(s: String?): Long? {
        s ?: return null
        return try {
            LocalDateTime.parse(s.trim().take(19), Z8).toInstant(ZoneOffset.ofHours(8)).toEpochMilli()
        } catch (e: Exception) {
            null
        }
    }

    fun countDown(resetAt: Long?, now: Long): String? {
        resetAt ?: return null
        val mins = ((resetAt - now) / 60_000).toInt()
        if (mins <= 0) return "resetting…"
        val d = mins / 1440
        val h = (mins % 1440) / 60
        val m = mins % 60
        return when {
            d > 0 -> "${d}d ${h}h"
            h > 0 -> "${h}h ${m}m"
            else -> "${m}m"
        }
    }
}
