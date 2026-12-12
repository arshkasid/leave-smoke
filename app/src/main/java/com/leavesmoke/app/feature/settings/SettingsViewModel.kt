package com.leavesmoke.app.feature.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leavesmoke.app.AppContainer
import com.leavesmoke.app.data.prefs.UserPrefs
import com.leavesmoke.app.feature.journal.JournalMedia
import com.leavesmoke.app.feature.journal.ShareFiles
import com.leavesmoke.app.notify.NotificationScheduler
import com.leavesmoke.app.security.AppLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class SettingsViewModel(private val c: AppContainer) : ViewModel() {

    val prefs: StateFlow<UserPrefs?> = c.prefsStore.prefs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun update(transform: (UserPrefs) -> UserPrefs) {
        viewModelScope.launch { c.prefsStore.update(transform) }
    }

    /** Updates notification settings and re-schedules reminders. */
    fun updateNotifications(transform: (UserPrefs) -> UserPrefs) {
        viewModelScope.launch {
            c.prefsStore.update(transform)
            runCatching { NotificationScheduler.init(c.appContext) }
        }
    }

    fun appVersion(context: Context): String = runCatching {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: "1.0"

    /** Writes every table plus the profile to a JSON file in cacheDir/exports/. */
    suspend fun exportAllData(context: Context): File = withContext(Dispatchers.IO) {
        val db = c.db
        val now = System.currentTimeMillis()
        val obj = DataExport.build(
            prefs = c.prefsStore.current(),
            cravings = db.cravingDao().all(),
            slips = db.slipDao().all(),
            journal = db.journalDao().all(),
            nrt = db.nrtDao().observeAll().first(),
            achievements = db.achievementDao().all(),
            exportedAt = now,
            appVersion = appVersion(context),
        )
        val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd").format(Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()))
        val file = File(ShareFiles.exportsDir(context), "leave-smoke-data-$stamp.json")
        file.writeText(DataExport.toJsonString(obj))
        file
    }

    /**
     * Permanently deletes everything: all tables, photos and voice notes, exported files and settings.
     * Resetting prefs marks the user as not onboarded, which returns the app to onboarding.
     */
    suspend fun deleteAllData(context: Context): Unit = withContext(NonCancellable) {
        // NonCancellable: resetting prefs navigates away from this screen, which must not interrupt the wipe.
        withContext(Dispatchers.IO) {
            c.db.clearAllTables()
            JournalMedia.mediaDir(context).deleteRecursively()
            File(context.cacheDir, "exports").deleteRecursively()
        }
        // Keep only the location of a downloaded on-device AI model (not personal data, and large to re-download).
        c.prefsStore.update { old -> UserPrefs(localModelPath = old.localModelPath) }
        AppLock.markUnlocked()
        runCatching { NotificationScheduler.init(c.appContext) }
        Unit
    }
}
