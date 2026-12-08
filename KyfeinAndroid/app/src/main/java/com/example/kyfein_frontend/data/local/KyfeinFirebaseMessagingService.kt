package com.example.kyfein_frontend.data.local

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.kyfein_frontend.R
import com.example.kyfein_frontend.data.model.KyfeinNotification
import com.example.kyfein_frontend.data.remote.RtdbClient
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

object NotificationBus {
    private val _incoming = MutableSharedFlow<KyfeinNotification>(extraBufferCapacity = 16)
    val incoming = _incoming.asSharedFlow()

    fun emit(item: KyfeinNotification) {
        _incoming.tryEmit(item)
    }
}

class KyfeinFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val userId = SessionManager(applicationContext).getSavedUserId() ?: return
        CoroutineScope(Dispatchers.IO).launch {
            try {
                RtdbClient.updateRecord("karyawan", userId, mapOf("fcm_token" to token))
            } catch (_: Exception) {
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val title = message.notification?.title ?: message.data["title"] ?: "Notifikasi Kyfein"
        val body = message.notification?.body ?: message.data["body"] ?: ""
        val item = KyfeinNotification(
            id = RtdbClient.newId("notif"),
            title = title,
            body = body,
            time = RtdbClient.nowLocalIso(),
            data = message.data
        )
        SessionManager(applicationContext).addNotification(item)
        NotificationBus.emit(item)
        showSystemNotification(title, body)
    }

    private fun showSystemNotification(title: String, body: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "kyfein_ops_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Kyfein Operasional",
                NotificationManager.IMPORTANCE_HIGH
            )
            manager.createNotificationChannel(channel)
        }
        val notif = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        manager.notify(System.currentTimeMillis().toInt(), notif)
    }
}
