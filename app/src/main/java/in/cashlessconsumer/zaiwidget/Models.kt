package `in`.cashlessconsumer.zaiwidget

/**
 * One quota row from /api/monitor/usage/quota/limit.
 *
 * `type` is CREDIT_LIMIT on credit plans (V3), TOKENS_LIMIT on legacy plans, TIME_LIMIT for tools.
 * `unit` + `number` identify the window: 3 = hours (number 5 → 5h), 6 = week (number 1 → weekly), 5 = month.
 */
data class Limit(
    val type: String,
    val unit: Int,
    val number: Int,
    val percentage: Int?,
    val used: Double?,
    val total: Double?,
    val remaining: Double?,
    val nextResetTime: Long?,
) {
    /** Tools/search quota (TIME_LIMIT) is not a token window. */
    val isTokenLike: Boolean get() = type != "TIME_LIMIT"

    val windowHours: Double?
        get() = when (unit) {
            3 -> (if (number in 1..24) number else 5).toDouble()
            6 -> (if (number in 1..4) number else 1) * 168.0
            else -> null
        }
}

data class Quota(val limits: List<Limit>, val level: String? = null, val planName: String? = null)
data class ResetPack(val available: Boolean, val expireTime: Long?)
data class Resets(val fiveHourResets: List<ResetPack>, val weekResets: List<ResetPack>)
data class Snapshot(val quota: Quota, val resets: Resets, val fetchedAt: Long)
