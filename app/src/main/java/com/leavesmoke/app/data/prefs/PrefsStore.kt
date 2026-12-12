package com.leavesmoke.app.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "user_prefs")

class PrefsStore(private val context: Context) {
    private val key = stringPreferencesKey("prefs_json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val prefs: Flow<UserPrefs> = context.dataStore.data.map { p ->
        p[key]?.let { runCatching { json.decodeFromString(UserPrefs.serializer(), it) }.getOrNull() } ?: UserPrefs()
    }

    suspend fun current(): UserPrefs = prefs.first()

    suspend fun update(transform: (UserPrefs) -> UserPrefs) {
        context.dataStore.edit { p ->
            val cur = p[key]?.let { runCatching { json.decodeFromString(UserPrefs.serializer(), it) }.getOrNull() } ?: UserPrefs()
            p[key] = json.encodeToString(UserPrefs.serializer(), transform(cur))
        }
    }
}
