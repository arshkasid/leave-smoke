package com.leavesmoke.app.coach.agent

import com.leavesmoke.app.AppContainer
import com.leavesmoke.app.data.db.Craving
import com.leavesmoke.app.data.db.JournalEntry
import com.leavesmoke.app.data.db.Slip
import com.leavesmoke.app.data.prefs.UserPrefs

/** [CoachDataSource] backed by the app's encrypted database and prefs. */
class AppCoachDataSource(private val container: AppContainer) : CoachDataSource {
    override suspend fun prefs(): UserPrefs = container.prefsStore.current()
    override suspend fun slips(): List<Slip> = container.db.slipDao().all()
    override suspend fun cravingsSince(from: Long): List<Craving> = container.db.cravingDao().since(from)
    override suspend fun journalBetween(from: Long, to: Long): List<JournalEntry> = container.db.journalDao().between(from, to)
    override suspend fun searchJournal(ftsQuery: String): List<JournalEntry> = container.db.journalDao().search(ftsQuery)
    override suspend fun insertCraving(craving: Craving): Long = container.db.cravingDao().insert(craving)
}
