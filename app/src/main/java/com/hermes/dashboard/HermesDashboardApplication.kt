package com.hermes.dashboard

import android.app.Application
import com.hermes.dashboard.notifications.NotificationChannels
import com.hermes.dashboard.notifications.NotificationEnrollmentCoordinator

class HermesDashboardApplication : Application() {
    lateinit var container: AppContainer
        private set
    lateinit var notificationEnrollment: NotificationEnrollmentCoordinator
        private set

    override fun onCreate() {
        super.onCreate()
        NotificationChannels.create(this)
        container = DefaultAppContainer(this)
        notificationEnrollment = NotificationEnrollmentCoordinator(
            context = this,
            endpointStore = container.endpointStore,
        )
        notificationEnrollment.start()
    }
}
