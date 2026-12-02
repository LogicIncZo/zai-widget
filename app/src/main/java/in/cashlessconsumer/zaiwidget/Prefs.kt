package `in`.cashlessconsumer.zaiwidget

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONObject

object Prefs {
    private const val FILE = "zai_widget_prefs"

    private fun secure(ctx: Context) = EncryptedSharedPreferences.create(
        ctx, FILE,
        MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    fun apiKey(ctx: Context): String? =
        secure(ctx).getString("api_key", null)?.takeIf { it.isNotBlank() }

    fun saveKey(ctx: Context, key: String) {
        secure(ctx).edit().putString("api_key", key.trim()).apply()
    }

    private fun cache(ctx: Context) = ctx.getSharedPreferences("zai_widget_cache", Context.MODE_PRIVATE)

    /** Last successful reading, kept so transient failures show stale data instead of an error. */
    fun saveView(ctx: Context, v: Runway.View, fetchedAt: Long) {
        val o = JSONObject().put("fetchedAt", fetchedAt)
        winToJson(v.five)?.let { o.put("five", it) }
        winToJson(v.week)?.let { o.put("week", it) }
        o.put("toolsPct", v.toolsPct ?: -1)
        o.put("packsNote", v.packsNote ?: "")
        o.put("planLevel", v.planLevel ?: "")
        cache(ctx).edit().putString("last_good", o.toString()).apply()
    }

    private fun winToJson(w: Runway.Win?): JSONObject? = w?.let {
        JSONObject()
            .put("pct", it.pct ?: -1)
            .put("resetAt", it.resetAt ?: -1)
            .put("used", it.used ?: -1.0)
            .put("total", it.total ?: -1.0)
            .put("hours", it.hours)
            .put("credits", it.credits)
    }

    fun loadView(ctx: Context): Pair<Runway.View, Long>? = try {
        val raw = cache(ctx).getString("last_good", null) ?: return null
        val o = JSONObject(raw)
        val fetchedAt = o.getLong("fetchedAt")
        // Migration from the pre-0.5 flat cache (fivePct/fiveResetAt/weekPct).
        val five = winFromJson(o.optJSONObject("five")) ?: o.let {
            val pct = it.optInt("fivePct", -1).takeIf { p -> p >= 0 } ?: return@let null
            Runway.Win(pct, it.optLong("fiveResetAt", -1).takeIf { t -> t >= 0 }, null, null, 5.0, true)
        }
        val week = winFromJson(o.optJSONObject("week")) ?: o.let {
            val pct = it.optInt("weekPct", -1).takeIf { p -> p >= 0 } ?: return@let null
            Runway.Win(pct, null, null, null, 168.0, true)
        }
        Runway.View(
            five = five,
            week = week,
            toolsPct = o.optInt("toolsPct", -1).takeIf { it >= 0 },
            packsNote = o.optString("packsNote", "").ifEmpty { null },
            planLevel = o.optString("planLevel", "").ifEmpty { null },
        ) to fetchedAt
    } catch (e: Exception) {
        null
    }

    private fun winFromJson(o: JSONObject?): Runway.Win? {
        o ?: return null
        return Runway.Win(
            pct = o.optInt("pct", -1).takeIf { it >= 0 },
            resetAt = o.optLong("resetAt", -1).takeIf { it >= 0 },
            used = o.optDouble("used", -1.0).takeIf { it >= 0 },
            total = o.optDouble("total", -1.0).takeIf { it >= 0 },
            hours = o.optDouble("hours", 5.0),
            credits = o.optBoolean("credits", true),
        )
    }

    fun lastUpdateCheck(ctx: Context): Long = cache(ctx).getLong("update_check_at", 0)
    fun setLastUpdateCheck(ctx: Context, at: Long) = cache(ctx).edit().putLong("update_check_at", at).apply()

    fun showClock(ctx: Context): Boolean = cache(ctx).getBoolean("show_clock", true)
    fun setShowClock(ctx: Context, v: Boolean) = cache(ctx).edit().putBoolean("show_clock", v).apply()

    fun showStats(ctx: Context): Boolean = cache(ctx).getBoolean("show_stats", true)
    fun setShowStats(ctx: Context, v: Boolean) = cache(ctx).edit().putBoolean("show_stats", v).apply()

    fun updateTag(ctx: Context): String? = cache(ctx).getString("update_tag", null)?.ifEmpty { null }
    fun updateUrl(ctx: Context): String = cache(ctx).getString("update_url", null) ?: UpdateChecker.RELEASES_URL
    fun setUpdate(ctx: Context, tag: String?, url: String) =
        cache(ctx).edit().putString("update_tag", tag ?: "").putString("update_url", url).apply()
}
