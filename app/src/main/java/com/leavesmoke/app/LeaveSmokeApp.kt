package com.leavesmoke.app

import android.app.Application
import com.leavesmoke.app.notify.NotificationScheduler

class LeaveSmokeApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        NotificationScheduler.init(this)
    }
}
