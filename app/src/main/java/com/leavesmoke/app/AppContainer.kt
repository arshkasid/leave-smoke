package com.leavesmoke.app

import android.content.Context
import com.leavesmoke.app.data.db.AppDatabase
import com.leavesmoke.app.data.prefs.PrefsStore

/** Simple manual dependency container (no DI framework needed for an app this size). */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val db: AppDatabase by lazy { AppDatabase.create(appContext) }
    val prefsStore: PrefsStore by lazy { PrefsStore(appContext) }
}
