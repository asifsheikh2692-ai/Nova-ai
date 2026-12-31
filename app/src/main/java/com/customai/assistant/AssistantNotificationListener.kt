package com.customai.assistant

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CachedNotification(
    val app: String,
    val title: String,
    val text: String,
    val time: String
)

class AssistantNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        isConnected = false
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        if (sbn.packageName == packageName) return
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val appLabel = try {
            val ai = packageManager.getApplicationInfo(sbn.packageName, 0)
            packageManager.getApplicationLabel(ai).toString()
        } catch (_: Exception) {
            sbn.packageName
        }

        val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(sbn.postTime))
        synchronized(recent) {
            recent.add(0, CachedNotification(appLabel, title, text, timeStr))
            while (recent.size > 30) recent.removeAt(recent.lastIndex)
        }
    }

    companion object {
        @Volatile
        var isConnected: Boolean = false

        private val recent = mutableListOf<CachedNotification>()

        fun getSummary(limit: Int = 10): String {
            val copy = synchronized(recent) { recent.take(limit) }
            if (copy.isEmpty()) return "No recent notifications captured yet."
            return copy.joinToString("\n") { "[${it.time}] ${it.app} - ${it.title}: ${it.text}" }
        }
    }
}
