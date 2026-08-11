package com.hermes.dashboard

import android.content.Intent
import android.os.Bundle
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.edit
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

class MainActivity : ComponentActivity() {
    private var deepLinkIntent by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deepLinkIntent = intent
        enableEdgeToEdge()

        val container = (application as HermesDashboardApplication).container
        setContent {
            AppTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppNav(
                        container = container,
                        deepLinkIntent = deepLinkIntent,
                        onDashboardOpened = ::requestNotificationPermissionIfNeeded,
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as HermesDashboardApplication).notificationEnrollment.refresh()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (!BuildConfig.FIREBASE_CONFIGURED) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val preferences = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
        if (preferences.getBoolean(NOTIFICATION_PERMISSION_REQUESTED_KEY, false)) return
        preferences.edit {
            putBoolean(NOTIFICATION_PERMISSION_REQUESTED_KEY, true)
        }
        requestPermissions(
            arrayOf(Manifest.permission.POST_NOTIFICATIONS),
            NOTIFICATION_PERMISSION_REQUEST_CODE,
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLinkIntent = intent
    }

    private companion object {
        const val PREFERENCES_NAME = "hermes_dashboard_ui"
        const val NOTIFICATION_PERMISSION_REQUESTED_KEY = "notification_permission_requested"
        const val NOTIFICATION_PERMISSION_REQUEST_CODE = 7001
    }
}
