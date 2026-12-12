package com.leavesmoke.app.feature.achievements

import com.leavesmoke.app.AppContainer
import com.leavesmoke.app.data.db.Craving
import com.leavesmoke.app.data.db.UnlockedAchievement
import com.leavesmoke.app.data.prefs.QuitMethod
import com.leavesmoke.app.domain.QuitStats
import java.time.Instant
import java.time.ZoneId

enum class AchievementCategory(val label: String) {
    TIME("Smoke-free time"),
    MONEY("Money saved"),
    CRAVINGS("Cravings beaten"),
    JOURNAL("Reflection"),
    PLAN("Your plan"),
}

/** A badge the user can earn. [threshold] meaning depends on [category]. */
data class Achievement(
    val id: String,
    val title: String,
    val description: String,
    val category: AchievementCategory,
    val threshold: Long,
)

/** Everything the engine needs to decide what is unlocked. Plain values so it is easy to test. */
data class AchievementInputs(
    val now: Long,
    val quitDateMillis: Long,
    val elapsedMillis: Long,
    val moneySaved: Double,
    val packPrice: Double,
    val cravingsResisted: Int,
    val journalEntries: Int,
    val slipReflections: Int,
    val method: String,
    val taperStartMillis: Long,
    val taperWeeks: Int,
    /** Number of distinct days with at least one logged NRT dose. */
    val nrtDaysLogged: Int,
)

object AchievementEngine {
    private const val DAY = QuitStats.DAY
    const val NRT_DAYS_GOAL = 28

    val all: List<Achievement> = listOf(
        Achievement("time_1d", "First day", "24 hours smoke-free. The hardest stretch is behind you.", AchievementCategory.TIME, 1 * DAY),
        Achievement("time_3d", "Three days strong", "Nicotine has left your body.", AchievementCategory.TIME, 3 * DAY),
        Achievement("time_1w", "One week", "A whole week of new habits.", AchievementCategory.TIME, 7 * DAY),
        Achievement("time_2w", "Two weeks", "Fourteen days of choosing yourself.", AchievementCategory.TIME, 14 * DAY),
        Achievement("time_1m", "One month", "A month smoke-free. That is real change.", AchievementCategory.TIME, 30 * DAY),
        Achievement("time_3m", "Three months", "A season of fresh air.", AchievementCategory.TIME, 90 * DAY),
        Achievement("time_6m", "Half a year", "Six months. Look how far you have come.", AchievementCategory.TIME, 182 * DAY),
        Achievement("time_1y", "One year", "A full year smoke-free. Celebrate it.", AchievementCategory.TIME, 365 * DAY),
        Achievement("money_1p", "First pack saved", "You kept the price of a pack in your pocket.", AchievementCategory.MONEY, 1),
        Achievement("money_10p", "Ten packs saved", "The savings are adding up.", AchievementCategory.MONEY, 10),
        Achievement("money_50p", "Fifty packs saved", "That is a treat, a trip or a cushion for later.", AchievementCategory.MONEY, 50),
        Achievement("crave_1", "First craving beaten", "You rode out a craving. You know you can do it.", AchievementCategory.CRAVINGS, 1),
        Achievement("crave_10", "Ten cravings beaten", "Every craving you beat makes the next one easier.", AchievementCategory.CRAVINGS, 10),
        Achievement("crave_50", "Craving tamer", "Fifty cravings beaten.", AchievementCategory.CRAVINGS, 50),
        Achievement("crave_100", "Unshakable", "One hundred cravings beaten.", AchievementCategory.CRAVINGS, 100),
        Achievement("journal_1", "First entry", "You started your journal.", AchievementCategory.JOURNAL, 1),
        Achievement("journal_7", "Seven entries", "Writing it down helps you see your patterns.", AchievementCategory.JOURNAL, 7),
        Achievement("journal_30", "Thirty entries", "A real habit of reflection.", AchievementCategory.JOURNAL, 30),
        Achievement("slip_reflect", "Learning moment", "You reflected on a slip and turned it into insight.", AchievementCategory.JOURNAL, 1),
        Achievement("taper_done", "Taper complete", "You finished your cut-down plan.", AchievementCategory.PLAN, 1),
        Achievement("nrt_28", "Steady support", "You logged nicotine replacement on $NRT_DAYS_GOAL different days.", AchievementCategory.PLAN, NRT_DAYS_GOAL.toLong()),
    )

    private val byId = all.associateBy { it.id }
    fun byId(id: String): Achievement? = byId[id]

    /** Pure: ids of every achievement the inputs qualify for. */
    fun unlockedIds(i: AchievementInputs): Set<String> {
        val out = LinkedHashSet<String>()
        val started = i.quitDateMillis > 0 && i.now >= i.quitDateMillis
        for (a in all) {
            val ok = when (a.category) {
                AchievementCategory.TIME -> started && i.elapsedMillis >= a.threshold
                AchievementCategory.MONEY -> started && i.packPrice > 0 && i.moneySaved >= i.packPrice * a.threshold
                AchievementCategory.CRAVINGS -> i.cravingsResisted >= a.threshold
                AchievementCategory.JOURNAL ->
                    if (a.id == "slip_reflect") i.slipReflections >= 1 else i.journalEntries >= a.threshold
                AchievementCategory.PLAN -> when (a.id) {
                    "taper_done" -> i.method == QuitMethod.TAPER.name && i.taperStartMillis > 0 && i.taperWeeks > 0 &&
                        i.now >= i.taperStartMillis + i.taperWeeks * 7 * DAY
                    "nrt_28" -> i.nrtDaysLogged >= NRT_DAYS_GOAL
                    else -> false
                }
            }
            if (ok) out += a.id
        }
        return out
    }

    /** Pure: progress 0f..1f toward [a]. 1f when unlocked. */
    fun progress(a: Achievement, i: AchievementInputs): Float {
        if (a.id in unlockedIds(i)) return 1f
        val started = i.quitDateMillis > 0 && i.now >= i.quitDateMillis
        val p = when (a.category) {
            AchievementCategory.TIME -> if (started) i.elapsedMillis.toFloat() / a.threshold else 0f
            AchievementCategory.MONEY ->
                if (started && i.packPrice > 0) (i.moneySaved / (i.packPrice * a.threshold)).toFloat() else 0f
            AchievementCategory.CRAVINGS -> i.cravingsResisted.toFloat() / a.threshold
            AchievementCategory.JOURNAL ->
                if (a.id == "slip_reflect") 0f else i.journalEntries.toFloat() / a.threshold
            AchievementCategory.PLAN -> when (a.id) {
                "taper_done" -> if (i.method == QuitMethod.TAPER.name && i.taperStartMillis > 0 && i.taperWeeks > 0) {
                    (i.now - i.taperStartMillis).toFloat() / (i.taperWeeks * 7 * DAY)
                } else 0f
                "nrt_28" -> i.nrtDaysLogged.toFloat() / NRT_DAYS_GOAL
                else -> 0f
            }
        }
        return p.coerceIn(0f, 0.99f)
    }

    /**
     * Best estimate of when an achievement was earned. Time-based ones have an exact moment
     * (quit date + threshold); for the rest we use [now], the moment we noticed.
     */
    fun unlockTime(a: Achievement, i: AchievementInputs): Long =
        if (a.category == AchievementCategory.TIME && i.quitDateMillis > 0) {
            minOf(i.now, i.quitDateMillis + a.threshold)
        } else i.now

    /** Gathers inputs from the database and prefs. Returns null until onboarding is complete. */
    suspend fun loadInputs(container: AppContainer, now: Long = System.currentTimeMillis()): AchievementInputs? {
        val prefs = container.prefsStore.current()
        if (!prefs.onboarded) return null
        val db = container.db
        val slips = db.slipDao().all()
        val stats = QuitStats.compute(prefs, slips, now)
        val resisted = db.cravingDao().all().count { it.outcome == Craving.OUTCOME_RESISTED }
        val journal = db.journalDao().all()
        val reflections = slips.count { !it.reflection.isNullOrBlank() } + journal.count { it.linkedSlipId != null }
        val zone = ZoneId.systemDefault()
        val nrtDays = db.nrtDao().since(0L).map { Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalDate() }.toSet().size
        return AchievementInputs(
            now = now,
            quitDateMillis = prefs.quitDateMillis,
            elapsedMillis = stats.elapsedMillis,
            moneySaved = stats.moneySaved,
            packPrice = prefs.packPrice,
            cravingsResisted = resisted,
            journalEntries = journal.size,
            slipReflections = reflections,
            method = prefs.method,
            taperStartMillis = prefs.taperStartMillis,
            taperWeeks = prefs.taperWeeks,
            nrtDaysLogged = nrtDays,
        )
    }

    /** Inserts newly unlocked achievements and returns them (empty if nothing new). */
    suspend fun sync(container: AppContainer): List<Achievement> {
        val inputs = loadInputs(container) ?: return emptyList()
        val dao = container.db.achievementDao()
        val existing = dao.all().map { it.id }.toSet()
        val fresh = unlockedIds(inputs).filter { it !in existing }.mapNotNull { byId(it) }
        val inserted = mutableListOf<Achievement>()
        for (a in fresh) {
            if (dao.unlock(UnlockedAchievement(a.id, unlockTime(a, inputs))) != -1L) inserted += a
        }
        return inserted
    }
}
