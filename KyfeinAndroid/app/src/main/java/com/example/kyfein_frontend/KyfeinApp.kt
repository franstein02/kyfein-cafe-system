package com.example.kyfein_frontend

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.inappmessaging.FirebaseInAppMessaging
import org.osmdroid.config.Configuration

class KyfeinApp : Application() {
    override fun onCreate() {
        super.onCreate()
        FirebaseApp.initializeApp(this)
        try {
            FirebaseDatabase.getInstance(BuildConfig.FIREBASE_RTDB_URL).setPersistenceEnabled(true)
        } catch (_: Exception) {
            // Persistence may already be enabled across process recreation
        }
        try {
            // Enable Firebase In-App Messaging campaign delivery & trigger app_open event
            FirebaseInAppMessaging.getInstance().isAutomaticDataCollectionEnabled = true
            FirebaseInAppMessaging.getInstance().setMessagesSuppressed(false)
            FirebaseInAppMessaging.getInstance().triggerEvent("app_open")
        } catch (_: Exception) {
        }
        // Configure OSMDroid tile cache & compliant user agent
        Configuration.getInstance().userAgentValue = "KyfeinApp/1.0 (com.example.kyfein_frontend)"
    }
}
