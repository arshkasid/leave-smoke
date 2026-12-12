package com.leavesmoke.app.domain

import com.leavesmoke.app.data.db.Slip
import com.leavesmoke.app.data.prefs.UserPrefs
import java.text.NumberFormat
import java.util.Currency
import kotlin.math.max

/** Snapshot of progress numbers derived from the profile and slip log. Pure, easy to unit test. */
data class QuitStats(
    val elapsedMillis: Long,
    val cigarettesAvoided: Long,
    val cigarettesSmokedSinceQuit: Int,
    val moneySaved: Double,
    /** Rough estimate: each cigarette costs ~11 minutes of life expectancy (Shaw et al., BMJ 2000). */
    val lifeRegainedMinutes: Long,
    val currentStreakMillis: Long,
    val longestStreakMillis: Long,
    val currencyCode: String,
) {
    val days: Long get() = elapsedMillis / DAY
    val currentStreakDays: Long get() = currentStreakMillis / DAY

    fun formatMoney(amount: Double = moneySaved): String = formatCurrency(amount, currencyCode)

    companion object {
        const val DAY = 24L * 60 * 60 * 1000
        const val MINUTES_PER_CIGARETTE = 11

        fun compute(prefs: UserPrefs, slips: List<Slip>, now: Long = System.currentTimeMillis()): QuitStats {
            val quit = prefs.quitDateMillis
            if (quit <= 0L || now < quit) {
                return QuitStats(0, 0, 0, 0.0, 0, 0, 0, prefs.currencyCode)
            }
            val elapsed = now - quit
            val smoked = slips.filter { it.timestamp >= quit }.sumOf { it.count }
            val expected = (elapsed.toDouble() / DAY * prefs.cigsPerDay).toLong()
            val avoided = max(0L, expected - smoked)
            val pricePerCig = if (prefs.packSize > 0) prefs.packPrice / prefs.packSize else 0.0
            val sortedSlipTimes = slips.map { it.timestamp }.filter { it >= quit }.sorted()
            val lastSlip = sortedSlipTimes.lastOrNull()
            val current = now - (lastSlip ?: quit)
            var longest = 0L
            var prev = quit
            for (t in sortedSlipTimes) { longest = max(longest, t - prev); prev = t }
            longest = max(longest, now - prev)
            return QuitStats(
                elapsedMillis = elapsed,
                cigarettesAvoided = avoided,
                cigarettesSmokedSinceQuit = smoked,
                moneySaved = avoided * pricePerCig,
                lifeRegainedMinutes = avoided * MINUTES_PER_CIGARETTE,
                currentStreakMillis = current,
                longestStreakMillis = longest,
                currencyCode = prefs.currencyCode,
            )
        }
    }
}

fun formatCurrency(amount: Double, currencyCode: String): String = runCatching {
    NumberFormat.getCurrencyInstance().apply {
        currency = Currency.getInstance(currencyCode)
        maximumFractionDigits = if (amount >= 100) 0 else 2
    }.format(amount)
}.getOrElse { "%.0f %s".format(amount, currencyCode) }

/** "3d 4h 12m" style duration. */
fun formatDuration(millis: Long, withSeconds: Boolean = false): String {
    val s = millis / 1000
    val d = s / 86400
    val h = (s % 86400) / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return buildString {
        if (d > 0) append("${d}d ")
        if (d > 0 || h > 0) append("${h}h ")
        append("${m}m")
        if (withSeconds) append(" ${sec}s")
    }
}
