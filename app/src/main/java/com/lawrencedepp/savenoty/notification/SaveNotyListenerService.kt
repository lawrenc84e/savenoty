package com.lawrencedepp.savenoty.notification

import android.app.Notification
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.lawrencedepp.savenoty.data.NotificationStore

class SaveNotyListenerService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return

        val notification = sbn.notification ?: return
        val extras = notification.extras ?: Bundle.EMPTY
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)
            ?.toString()?.trim().orEmpty()
        val body = buildString {
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
                ?.takeIf { it.isNotBlank() }?.let { append(it) }
            if (isEmpty()) {
                extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
                    ?.takeIf { it.isNotBlank() }?.let { append(it) }
            }
            val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            if (!lines.isNullOrEmpty()) {
                lines.map { it?.toString()?.trim().orEmpty() }
                    .filter { it.isNotBlank() }
                    .forEach { line ->
                        if (isNotEmpty()) append('\n')
                        append(line)
                    }
            }
            val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            if (!messages.isNullOrEmpty()) {
                messages.forEach { item ->
                    val message = item as? Bundle ?: return@forEach
                    val text = message.getCharSequence("text")?.toString()?.trim().orEmpty()
                    if (text.isNotBlank() && !contains(text)) {
                        if (isNotEmpty()) append('\n')
                        append(text)
                    }
                }
            }
        }.trim()

        if (title.isBlank() && body.isBlank()) return

        val appName = try {
            packageManager.getApplicationLabel(
                packageManager.getApplicationInfo(sbn.packageName, 0)
            ).toString()
        } catch (_: Exception) {
            sbn.packageName
        }

        try {
            NotificationStore(applicationContext).use { store ->
                store.save(
                    key = sbn.key,
                    packageName = sbn.packageName,
                    appName = appName,
                    title = title,
                    body = body,
                    postedAt = sbn.postTime
                )
            }
        } catch (_: Exception) {
            // A notification must never crash the system listener.
        }
    }
}
