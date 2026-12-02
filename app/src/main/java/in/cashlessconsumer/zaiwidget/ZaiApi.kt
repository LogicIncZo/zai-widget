package `in`.cashlessconsumer.zaiwidget

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class ApiException(message: String) : Exception(message)

object ZaiApi {
    private const val BASE = "https://api.z.ai/api"

    private fun get(path: String, key: String): JSONObject {
        val conn = URL("$BASE$path").openConnection() as HttpURLConnection
        conn.connectTimeout = 8_000
        conn.readTimeout = 8_000
        conn.setRequestProperty("Authorization", "Bearer $key")
        conn.setRequestProperty("Accept", "application/json")
        try {
            if (conn.responseCode !in 200..299) throw ApiException("HTTP ${conn.responseCode}")
            val body = conn.inputStream.bufferedReader().readText()
            val obj = JSONObject(body)
            // Newer responses report code=200 with success=true; older ones only success.
            val ok = obj.optBoolean("success", false) || obj.optInt("code", -1) == 200
            if (!ok) throw ApiException(obj.optString("msg", "API error"))
            return obj
        } finally {
            conn.disconnect()
        }
    }

    fun snapshot(key: String): Snapshot {
        val quotaBody = get("/monitor/usage/quota/limit", key)
        val resets = try {
            resetsFrom(get("/biz/customer-package-reset/list?targetType=PERSONAL", key))
        } catch (e: Exception) {
            Resets(emptyList(), emptyList())
        }
        return parseSnapshot(quotaBody, resets, System.currentTimeMillis())
    }

    /**
     * Parses /monitor/usage/quota/limit. Two generations of schema:
     *  - legacy: data.limits[] = { type: "TOKENS_LIMIT", unit: 3|6|5, percentage, nextResetTime }
     *  - credits (2026 V3 plans): type "CREDIT_LIMIT", plus usage/currentValue/remaining/number, data.level
     * `percentage` may be absent on some responses; then derive it from currentValue/usage.
     */
    fun parseSnapshot(body: JSONObject, resets: Resets, fetchedAt: Long): Snapshot {
        val dataObj = body.optJSONObject("data")
        val dataArr = body.optJSONArray("data")
        val limitsArr = dataObj?.optJSONArray("limits") ?: dataArr ?: JSONArray()
        val limits = (0 until limitsArr.length()).mapNotNull { i ->
            limitsArr.optJSONObject(i)?.let(::parseLimit)
        }
        return Snapshot(
            Quota(
                limits = limits,
                level = dataObj?.optString("level")?.ifBlank { null },
                planName = dataObj?.optString("planName")?.ifBlank { null },
            ),
            resets,
            fetchedAt,
        )
    }

    private fun parseLimit(o: JSONObject): Limit? {
        val type = o.optString("type", "").ifBlank { "TOKENS_LIMIT" }
        val unit = when (val u = o.opt("unit")) {
            is Int -> u
            is Number -> u.toInt()
            is String -> u.trim().toIntOrNull() ?: 0
            else -> 0
        }
        if (unit == 0 && !o.has("unit")) return null

        var used = optDouble(o, "currentValue") ?: optDouble(o, "used")
        var total = optDouble(o, "usage") ?: optDouble(o, "total")
        val remaining = optDouble(o, "remaining")
        if (total == null && used != null && remaining != null) total = used + remaining
        if (used == null && total != null && remaining != null) used = total - remaining

        val pct = optDouble(o, "percentage")?.toInt()?.coerceIn(0, 100)
            ?: if (used != null && total != null && total > 0) {
                (used / total * 100.0).toInt().coerceIn(0, 100)
            } else null

        val resetAt = optLong(o, "nextResetTime") ?: Runway.parseZ8(o.optString("nextResetTime", ""))

        return Limit(
            type = type,
            unit = unit,
            number = o.optInt("number", 0),
            percentage = pct,
            used = used,
            total = total,
            remaining = remaining,
            nextResetTime = resetAt,
        )
    }

    private fun optDouble(o: JSONObject, key: String): Double? {
        if (!o.has(key) || o.isNull(key)) return null
        return when (val v = o.opt(key)) {
            is Number -> v.toDouble()
            is String -> v.trim().toDoubleOrNull()
            else -> null
        }
    }

    private fun optLong(o: JSONObject, key: String): Long? {
        if (!o.has(key) || o.isNull(key)) return null
        return when (val v = o.opt(key)) {
            is Number -> v.toLong()
            is String -> v.trim().toLongOrNull()
            else -> null
        }
    }

    /** Reset packs: fiveHourResets / weekResets, tolerating alternate spellings and object-or-array payloads. */
    fun resetsFrom(body: JSONObject): Resets {
        val data = body.optJSONObject("data") ?: return Resets(emptyList(), emptyList())
        return Resets(
            fiveHourResets = packs(data, "fiveHourResets", "five_hour_resets", "fiveHourResetsList"),
            weekResets = packs(data, "weekResets", "weeklyResets", "week_resets"),
        )
    }

    private fun packs(data: JSONObject, vararg fields: String): List<ResetPack> {
        for (f in fields) {
            val arr = data.optJSONArray(f) ?: continue
            return (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val expire = optLong(o, "expireTime") ?: Runway.parseZ8(o.optString("expireTime", ""))
                ResetPack(available = o.optBoolean("available", false), expireTime = expire)
            }
        }
        return emptyList()
    }
}
