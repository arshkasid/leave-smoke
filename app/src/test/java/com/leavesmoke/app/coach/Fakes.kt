package com.leavesmoke.app.coach

import com.leavesmoke.app.coach.agent.CheckinScheduler
import com.leavesmoke.app.coach.agent.CoachDataSource
import com.leavesmoke.app.coach.agent.CoachToolbox
import com.leavesmoke.app.coach.engine.CoachEngine
import com.leavesmoke.app.coach.engine.EngineKind
import com.leavesmoke.app.coach.engine.EngineStatus
import com.leavesmoke.app.data.db.Craving
import com.leavesmoke.app.data.db.JournalEntry
import com.leavesmoke.app.data.db.Slip
import com.leavesmoke.app.data.prefs.UserPrefs
import java.util.TimeZone

const val HOUR = 60L * 60 * 1000
const val DAY = 24 * HOUR

/** 2026-01-15 12:00 UTC */
const val NOW = 1_768_478_400_000L

class FakeData(
    var prefs: UserPrefs = UserPrefs(
        onboarded = true, name = "Sam Lee", quitDateMillis = NOW - 10 * DAY, cigsPerDay = 10,
        packPrice = 200.0, packSize = 20, currencyCode = "USD", reason = "my kids",
    ),
    val slips: MutableList<Slip> = mutableListOf(),
    val cravings: MutableList<Craving> = mutableListOf(),
    val journal: MutableList<JournalEntry> = mutableListOf(),
) : CoachDataSource {
    val searches = mutableListOf<String>()

    override suspend fun prefs() = prefs
    override suspend fun slips() = slips.toList()
    override suspend fun cravingsSince(from: Long) = cravings.filter { it.timestamp >= from }
    override suspend fun journalBetween(from: Long, to: Long) = journal.filter { it.createdAt in from..to }
    override suspend fun searchJournal(ftsQuery: String): List<JournalEntry> {
        searches += ftsQuery
        val terms = ftsQuery.split(" OR ").map { it.removeSuffix("*") }
        return journal.filter { e -> terms.any { t -> e.text.lowercase().contains(t) } }
    }
    override suspend fun insertCraving(craving: Craving): Long {
        cravings += craving.copy(id = cravings.size + 1L)
        return cravings.size.toLong()
    }
}

class FakeScheduler(var allowed: Boolean = true) : CheckinScheduler {
    val scheduled = mutableListOf<Int>()
    override suspend fun schedule(minutes: Int, message: String): Boolean {
        scheduled += minutes
        return allowed
    }
}

/** Returns scripted outputs in order and records prompts. */
class ScriptedEngine(vararg outputs: String, override val kind: EngineKind = EngineKind.LOCAL_MODEL) : CoachEngine {
    private val queue = ArrayDeque(outputs.toList())
    val prompts = mutableListOf<String>()
    var throwOnGenerate: Throwable? = null

    override suspend fun status() = EngineStatus(true, "ok")
    override suspend fun generate(system: String, prompt: String): String {
        throwOnGenerate?.let { throw it }
        prompts += prompt
        return queue.removeFirstOrNull() ?: "Okay."
    }
}

fun toolbox(data: FakeData = FakeData(), scheduler: FakeScheduler = FakeScheduler()) =
    CoachToolbox(data, scheduler, now = { NOW }, zone = TimeZone.getTimeZone("UTC"))

fun craving(hoursAgo: Long, trigger: String, outcome: String = Craving.OUTCOME_RESISTED, intensity: Int = 3) =
    Craving(timestamp = NOW - hoursAgo * HOUR, intensity = intensity, trigger = trigger, outcome = outcome)
