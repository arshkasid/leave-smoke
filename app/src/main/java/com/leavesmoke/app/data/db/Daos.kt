package com.leavesmoke.app.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CravingDao {
    @Insert suspend fun insert(craving: Craving): Long
    @Update suspend fun update(craving: Craving)
    @Delete suspend fun delete(craving: Craving)
    @Query("SELECT * FROM cravings ORDER BY timestamp DESC") fun observeAll(): Flow<List<Craving>>
    @Query("SELECT * FROM cravings WHERE timestamp >= :from ORDER BY timestamp DESC") fun observeSince(from: Long): Flow<List<Craving>>
    @Query("SELECT * FROM cravings WHERE timestamp >= :from ORDER BY timestamp DESC") suspend fun since(from: Long): List<Craving>
    @Query("SELECT * FROM cravings ORDER BY timestamp DESC") suspend fun all(): List<Craving>
    @Query("SELECT * FROM cravings WHERE id = :id") suspend fun byId(id: Long): Craving?
    @Query("SELECT COUNT(*) FROM cravings WHERE outcome = 'RESISTED'") fun observeResistedCount(): Flow<Int>
}

@Dao
interface SlipDao {
    @Insert suspend fun insert(slip: Slip): Long
    @Update suspend fun update(slip: Slip)
    @Delete suspend fun delete(slip: Slip)
    @Query("SELECT * FROM slips ORDER BY timestamp DESC") fun observeAll(): Flow<List<Slip>>
    @Query("SELECT * FROM slips ORDER BY timestamp DESC") suspend fun all(): List<Slip>
    @Query("SELECT * FROM slips WHERE id = :id") suspend fun byId(id: Long): Slip?
}

@Dao
interface JournalDao {
    @Insert suspend fun insert(entry: JournalEntry): Long
    @Update suspend fun update(entry: JournalEntry)
    @Delete suspend fun delete(entry: JournalEntry)
    @Query("SELECT * FROM journal_entries ORDER BY createdAt DESC") fun observeAll(): Flow<List<JournalEntry>>
    @Query("SELECT * FROM journal_entries ORDER BY createdAt DESC") suspend fun all(): List<JournalEntry>
    @Query("SELECT * FROM journal_entries WHERE id = :id") suspend fun byId(id: Long): JournalEntry?
    @Query("SELECT * FROM journal_entries WHERE id = :id") fun observeById(id: Long): Flow<JournalEntry?>
    @Query("SELECT * FROM journal_entries WHERE createdAt BETWEEN :from AND :to ORDER BY createdAt DESC")
    suspend fun between(from: Long, to: Long): List<JournalEntry>

    /** Full-text search. [query] uses FTS4 MATCH syntax, e.g. "work*". */
    @Query(
        """SELECT journal_entries.* FROM journal_entries
           JOIN journal_fts ON journal_entries.rowid = journal_fts.rowid
           WHERE journal_fts MATCH :query ORDER BY createdAt DESC"""
    )
    suspend fun search(query: String): List<JournalEntry>
}

@Dao
interface NrtDao {
    @Insert suspend fun insert(dose: NrtDose): Long
    @Delete suspend fun delete(dose: NrtDose)
    @Query("SELECT * FROM nrt_doses ORDER BY timestamp DESC") fun observeAll(): Flow<List<NrtDose>>
    @Query("SELECT * FROM nrt_doses WHERE timestamp >= :from ORDER BY timestamp DESC") suspend fun since(from: Long): List<NrtDose>
}

@Dao
interface AchievementDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun unlock(a: UnlockedAchievement): Long
    @Query("SELECT * FROM achievements") fun observeAll(): Flow<List<UnlockedAchievement>>
    @Query("SELECT * FROM achievements") suspend fun all(): List<UnlockedAchievement>
}

@Dao
interface CoachDao {
    @Insert suspend fun insert(m: CoachMessage): Long
    @Query("SELECT * FROM coach_messages ORDER BY timestamp ASC, id ASC") fun observeAll(): Flow<List<CoachMessage>>
    @Query("SELECT * FROM coach_messages ORDER BY timestamp DESC, id DESC LIMIT :n") suspend fun latest(n: Int): List<CoachMessage>
    @Query("DELETE FROM coach_messages") suspend fun clear()
}
