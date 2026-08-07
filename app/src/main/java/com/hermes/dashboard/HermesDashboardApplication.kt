package com.hermes.dashboard

import android.app.Application
import com.hermes.dashboard.notifications.NotificationChannels

class HermesDashboardApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        NotificationChannels.create(this)
        container = DefaultAppContainer(this)
    }
}
