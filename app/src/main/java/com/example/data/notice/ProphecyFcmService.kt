package com.example.data.notice

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class ProphecyFcmService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        FcmTokenManager.registerToken(applicationContext, token, force = true)
        FcmTokenManager.subscribeDefaultTopics()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        val notif = message.notification

        val notificationId = data["notificationId"]?.takeIf { it.isNotBlank() }
            ?: message.messageId
            ?: "fcm_${System.currentTimeMillis()}"
        val title = data["title"]?.takeIf { it.isNotBlank() }
            ?: notif?.title
            ?: "Prophecy Verse"
        val body = data["body"]?.takeIf { it.isNotBlank() }
            ?: notif?.body
            ?: ""
        val imageUrl = data["imageUrl"]?.takeIf { it.isNotBlank() && it != "null" }
            ?: notif?.imageUrl?.toString()
        val deepLink = data["deepLink"]?.takeIf { it.isNotBlank() }
            ?: data["destination"]?.takeIf { it.isNotBlank() }
        val category = data["category"]?.takeIf { it.isNotBlank() } ?: "general_announcement"

        NoticeManager.getInstance(applicationContext).displayFcmNotification(
            ctx = applicationContext,
            notificationId = notificationId,
            title = title,
            body = body,
            imageUrl = imageUrl,
            deepLink = deepLink,
            category = category
        )
    }
}
