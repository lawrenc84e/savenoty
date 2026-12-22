package com.lawrencedepp.savenoty.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.security.MessageDigest

data class SavedNotification(
    val id: Long,
    val packageName: String,
    val appName: String,
    val title: String,
    val body: String,
    val postedAt: Long,
    val isFavorite: Boolean,
    val deletedAt: Long?,
    val sender: String = "",
    val revisionNo: Int = 1,
    val previousVersionId: Long? = null,
    val attachmentPath: String? = null
)

class NotificationStore(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "savenoty.db", null, 3) {

    override fun onCreate(db: SQLiteDatabase) {
        createNotificationsTable(db, "notifications")
        createIndexes(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 3) {
            // Rebuild instead of ALTER: v2 made notification_key UNIQUE, which
            // prevented keeping the previous content when an app edits a notice.
            db.execSQL(
                """CREATE TABLE notifications_new (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    notification_key TEXT NOT NULL,
                    package_name TEXT NOT NULL,
                    app_name TEXT NOT NULL,
                    title TEXT NOT NULL,
                    body TEXT NOT NULL,
                    posted_at INTEGER NOT NULL,
                    is_favorite INTEGER NOT NULL DEFAULT 0,
                    deleted_at INTEGER,
                    sender TEXT NOT NULL DEFAULT '',
                    revision_no INTEGER NOT NULL DEFAULT 1,
                    previous_version_id INTEGER,
                    attachment_path TEXT,
                    event_fingerprint TEXT
                )"""
            )
            val columns = mutableSetOf<String>()
            db.rawQuery("PRAGMA table_info(notifications)", null).use { cursor ->
                while (cursor.moveToNext()) columns += cursor.getString(1)
            }
            val idExpr = if ("id" in columns) "id" else "rowid"
            val favoriteExpr = if ("is_favorite" in columns) "is_favorite" else "0"
            val deletedExpr = if ("deleted_at" in columns) "deleted_at" else "NULL"
            val senderExpr = if ("sender" in columns) "sender" else "''"
            val revisionExpr = if ("revision_no" in columns) "revision_no" else "1"
            val previousExpr = if ("previous_version_id" in columns) "previous_version_id" else "NULL"
            val attachmentExpr = if ("attachment_path" in columns) "attachment_path" else "NULL"
            val fingerprintExpr = if ("event_fingerprint" in columns) "event_fingerprint" else "NULL"
            db.execSQL(
                """INSERT INTO notifications_new
                   (id, notification_key, package_name, app_name, title, body, posted_at,
                    is_favorite, deleted_at, sender, revision_no, previous_version_id,
                    attachment_path, event_fingerprint)
                   SELECT $idExpr, notification_key, package_name, app_name, title, body, posted_at,
                          $favoriteExpr, $deletedExpr, $senderExpr, $revisionExpr, $previousExpr,
                          $attachmentExpr, $fingerprintExpr
                   FROM notifications"""
            )
            db.execSQL("DROP TABLE notifications")
            db.execSQL("ALTER TABLE notifications_new RENAME TO notifications")
            createIndexes(db)
        }
    }

    private fun createNotificationsTable(db: SQLiteDatabase, table: String) {
        db.execSQL(
            """CREATE TABLE $table (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                notification_key TEXT NOT NULL,
                package_name TEXT NOT NULL,
                app_name TEXT NOT NULL,
                title TEXT NOT NULL,
                body TEXT NOT NULL,
                posted_at INTEGER NOT NULL,
                is_favorite INTEGER NOT NULL DEFAULT 0,
                deleted_at INTEGER,
                sender TEXT NOT NULL DEFAULT '',
                revision_no INTEGER NOT NULL DEFAULT 1,
                previous_version_id INTEGER,
                attachment_path TEXT,
                event_fingerprint TEXT
            )"""
        )
    }

    private fun createIndexes(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_notifications_posted_at ON notifications(posted_at DESC)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_notifications_package ON notifications(package_name)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_notifications_key_revision ON notifications(notification_key, revision_no)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_notifications_event_fingerprint ON notifications(event_fingerprint) WHERE event_fingerprint IS NOT NULL")
    }

    /**
     * Stores each distinct state of a notification. Re-delivery of the same
     * callback is idempotent; changed content becomes a new immutable revision.
     */
    fun save(
        key: String,
        packageName: String,
        appName: String,
        title: String,
        body: String,
        postedAt: Long,
        sender: String = "",
        attachmentPath: String? = null
    ): Long {
        val fingerprint = fingerprint(key, postedAt, title, body, sender, attachmentPath)
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.query(
                "notifications",
                arrayOf("id"),
                "event_fingerprint = ?",
                arrayOf(fingerprint),
                null, null, null, "1"
            ).use { cursor ->
                if (cursor.moveToFirst()) {
                    val existingId = cursor.getLong(0)
                    db.setTransactionSuccessful()
                    return existingId
                }
            }

            var previousId: Long? = null
            var revision = 1
            db.query(
                "notifications",
                arrayOf("id", "revision_no"),
                "notification_key = ?",
                arrayOf(key),
                null, null, "revision_no DESC, id DESC", "1"
            ).use { cursor ->
                if (cursor.moveToFirst()) {
                    previousId = cursor.getLong(0)
                    revision = cursor.getInt(1) + 1
                }
            }

            val values = ContentValues().apply {
                put("notification_key", key)
                put("package_name", packageName)
                put("app_name", appName)
                put("title", title)
                put("body", body)
                put("posted_at", postedAt)
                put("sender", sender)
                put("revision_no", revision)
                if (previousId == null) putNull("previous_version_id") else put("previous_version_id", previousId)
                if (attachmentPath == null) putNull("attachment_path") else put("attachment_path", attachmentPath)
                put("event_fingerprint", fingerprint)
            }
            val id = db.insertOrThrow("notifications", null, values)
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    private fun fingerprint(
        key: String,
        postedAt: Long,
        title: String,
        body: String,
        sender: String,
        attachmentPath: String?
    ): String {
        val raw = listOf(key, postedAt.toString(), title, body, sender, attachmentPath.orEmpty())
            .joinToString("\u001f")
        return MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    fun setFavorite(id: Long, favorite: Boolean) {
        writableDatabase.update(
            "notifications",
            ContentValues().apply { put("is_favorite", if (favorite) 1 else 0) },
            "id = ? AND deleted_at IS NULL",
            arrayOf(id.toString())
        )
    }

    fun moveToTrash(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        val now = System.currentTimeMillis()
        writableDatabase.beginTransaction()
        try {
            ids.forEach { id ->
                writableDatabase.update(
                    "notifications",
                    ContentValues().apply { put("deleted_at", now) },
                    "id = ? AND deleted_at IS NULL",
                    arrayOf(id.toString())
                )
            }
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    fun restore(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        writableDatabase.beginTransaction()
        try {
            ids.forEach { id ->
                writableDatabase.update(
                    "notifications",
                    ContentValues().apply { putNull("deleted_at") },
                    "id = ?",
                    arrayOf(id.toString())
                )
            }
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    fun deletePermanently(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        writableDatabase.beginTransaction()
        try {
            ids.forEach { id ->
                writableDatabase.delete("notifications", "id = ?", arrayOf(id.toString()))
            }
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    fun recent(limit: Int = 300): List<SavedNotification> =
        readNotifications("deleted_at IS NULL", limit)

    fun trash(limit: Int = 300): List<SavedNotification> =
        readNotifications("deleted_at IS NOT NULL", limit, "deleted_at DESC, id DESC")

    fun favorites(limit: Int = 300): List<SavedNotification> =
        readNotifications("deleted_at IS NULL AND is_favorite = 1", limit)

    fun history(notificationKey: String): List<SavedNotification> =
        readNotifications(
            "notification_key = ?",
            1000,
            "revision_no ASC, id ASC",
            arrayOf(notificationKey)
        )

    private fun readNotifications(
        selection: String,
        limit: Int,
        orderBy: String = "posted_at DESC, id DESC",
        selectionArgs: Array<String>? = null
    ): List<SavedNotification> {
        val result = mutableListOf<SavedNotification>()
        readableDatabase.query(
            "notifications",
            arrayOf(
                "id", "package_name", "app_name", "title", "body", "posted_at",
                "is_favorite", "deleted_at", "sender", "revision_no",
                "previous_version_id", "attachment_path"
            ),
            selection, selectionArgs, null, null, orderBy, limit.toString()
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += SavedNotification(
                    id = cursor.getLong(0),
                    packageName = cursor.getString(1),
                    appName = cursor.getString(2),
                    title = cursor.getString(3),
                    body = cursor.getString(4),
                    postedAt = cursor.getLong(5),
                    isFavorite = cursor.getInt(6) == 1,
                    deletedAt = if (cursor.isNull(7)) null else cursor.getLong(7),
                    sender = cursor.getString(8) ?: "",
                    revisionNo = cursor.getInt(9),
                    previousVersionId = if (cursor.isNull(10)) null else cursor.getLong(10),
                    attachmentPath = if (cursor.isNull(11)) null else cursor.getString(11)
                )
            }
        }
        return result
    }
}
