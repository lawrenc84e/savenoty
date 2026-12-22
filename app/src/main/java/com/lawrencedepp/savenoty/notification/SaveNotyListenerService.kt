package com.lawrencedepp.savenoty.notification

import android.app.Notification
import android.graphics.Bitmap
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import com.lawrencedepp.savenoty.data.NotificationStore

class SaveNotyListenerService : NotificationListenerService() {

    private lateinit var worker: ExecutorService

    override fun onCreate() {
        super.onCreate()
        worker = Executors.newSingleThreadExecutor()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        updateServiceState(true, null)
    }

    override fun onListenerDisconnected() {
        updateServiceState(false, "انقطع اتصال خدمة الإشعارات")
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val notification = sbn.notification ?: return
        val extras = notification.extras ?: Bundle.EMPTY

        val extracted = extractContent(extras)
        if (extracted.title.isBlank() && extracted.body.isBlank() && extracted.picture == null) return

        val appName = try {
            packageManager.getApplicationLabel(
                packageManager.getApplicationInfo(sbn.packageName, 0)
            ).toString()
        } catch (_: Exception) {
            sbn.packageName
        }

        // A single worker serializes callbacks so bursts cannot race the database.
        worker.execute {
            try {
                val attachmentPath = extracted.picture?.let { savePicture(sbn.key, sbn.postTime, it) }
                NotificationStore(applicationContext).use { store ->
                    store.save(
                        key = sbn.key,
                        packageName = sbn.packageName,
                        appName = appName,
                        title = extracted.title,
                        body = extracted.body,
                        postedAt = sbn.postTime,
                        sender = extracted.sender,
                        attachmentPath = attachmentPath
                    )
                }
                updateServiceState(true, null)
            } catch (error: Exception) {
                updateServiceState(true, error.message ?: "تعذّر حفظ أحد الإشعارات")
            }
        }
    }

    // Removing a notification from the shade must not remove its archived copy.
    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        super.onNotificationRemoved(sbn)
    }

    override fun onDestroy() {
        if (::worker.isInitialized) worker.shutdown()
        super.onDestroy()
    }

    private data class ExtractedContent(
        val title: String,
        val body: String,
        val sender: String,
        val picture: Bitmap?
    )

    private fun extractContent(extras: Bundle): ExtractedContent {
        val title = (
            extras.getCharSequence(Notification.EXTRA_TITLE_BIG)
                ?: extras.getCharSequence(Notification.EXTRA_TITLE)
            )?.toString()?.trim().orEmpty()

        val messageBundles = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            ?.mapNotNull { it as? Bundle }
            .orEmpty()

        var sender = ""
        val messageTexts = messageBundles.mapNotNull { message ->
            val text = message.getCharSequence("text")?.toString()?.trim().orEmpty()
            if (sender.isBlank()) {
                sender = message.getCharSequence("sender")?.toString()?.trim().orEmpty()
            }
            text.takeIf { it.isNotBlank() }
        }.distinct()

        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotBlank) }
            .orEmpty()

        val body = when {
            messageTexts.isNotEmpty() -> messageTexts.joinToString("\n")
            !extras.getCharSequence(Notification.EXTRA_BIG_TEXT).isNullOrBlank() ->
                extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString().trim()
            lines.isNotEmpty() -> lines.joinToString("\n")
            else -> extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        }

        val picture = extras.getParcelable(Notification.EXTRA_PICTURE) as? Bitmap
        return ExtractedContent(title, body, sender, picture)
    }

    private fun savePicture(key: String, postedAt: Long, bitmap: Bitmap): String {
        val directory = File(filesDir, "attachments").apply { mkdirs() }
        val safeName = sha256("$key|$postedAt").take(32) + ".jpg"
        val target = File(directory, safeName)
        if (!target.exists()) {
            FileOutputStream(target).use { output ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 92, output)) {
                    throw IllegalStateException("تعذّر حفظ الصورة المرفقة")
                }
                output.flush()
            }
        }
        return target.absolutePath
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun updateServiceState(connected: Boolean, error: String?) {
        getSharedPreferences("savenoty_status", MODE_PRIVATE).edit()
            .putBoolean("listener_connected", connected)
            .putString("last_capture_error", error)
            .putLong("last_status_update", System.currentTimeMillis())
            .apply()
    }
}
