package com.lawrencedepp.savenoty.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class SavedNotification(
    val id: Long,
    val packageName: String,
    val appName: String,
    val title: String,
    val body: String,
    val postedAt: Long,
    val isFavorite: Boolean,
    val deletedAt: Long?
)

class NotificationStore(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "savenoty.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE notifications (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                notification_key TEXT NOT NULL UNIQUE,
                package_name TEXT NOT NULL,
                app_name TEXT NOT NULL,
                title TEXT NOT NULL,
                body TEXT NOT NULL,
                posted_at INTEGER NOT NULL,
                is_favorite INTEGER NOT NULL DEFAULT 0,
                deleted_at INTEGER
            )"""
        )
        db.execSQL("CREATE INDEX idx_notifications_posted_at ON notifications(posted_at DESC)")
        db.execSQL("CREATE INDEX idx_notifications_package ON notifications(package_name)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            val columns = mutableSetOf<String>()
            db.rawQuery("PRAGMA table_info(notifications)", null).use { cursor ->
                while (cursor.moveToNext()) columns += cursor.getString(1)
            }
            if ("id" !in columns) {
                db.execSQL(
                    """CREATE TABLE notifications_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        notification_key TEXT NOT NULL UNIQUE,
                        package_name TEXT NOT NULL,
                        app_name TEXT NOT NULL,
                        title TEXT NOT NULL,
                        body TEXT NOT NULL,
                        posted_at INTEGER NOT NULL,
                        is_favorite INTEGER NOT NULL DEFAULT 0,
                        deleted_at INTEGER
                    )"""
                )
                db.execSQL(
                    """INSERT INTO notifications_new
                       (notification_key, package_name, app_name, title, body, posted_at, is_favorite)
                       SELECT notification_key, package_name, app_name, title, body, posted_at, is_favorite
                       FROM notifications"""
                )
                db.execSQL("DROP TABLE notifications")
                db.execSQL("ALTER TABLE notifications_new RENAME TO notifications")
            } else {
                db.execSQL("ALTER TABLE notifications ADD COLUMN deleted_at INTEGER")
            }
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_notifications_posted_at ON notifications(posted_at DESC)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_notifications_package ON notifications(package_name)")
        }
    }

    fun save(
        key: String,
        packageName: String,
        appName: String,
        title: String,
        body: String,
        postedAt: Long
    ) {
        val values = ContentValues().apply {
            put("notification_key", key)
            put("package_name", packageName)
            put("app_name", appName)
            put("title", title)
            put("body", body)
            put("posted_at", postedAt)
        }
        val updated = writableDatabase.update(
            "notifications", values, "notification_key = ?", arrayOf(key)
        )
        if (updated == 0) {
            writableDatabase.insertWithOnConflict(
                "notifications", null, values, SQLiteDatabase.CONFLICT_IGNORE
            )
        }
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
        ids.forEach { id ->
            writableDatabase.update(
                "notifications",
                ContentValues().apply { putNull("deleted_at") },
                "id = ?",
                arrayOf(id.toString())
            )
        }
    }

    fun deletePermanently(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        ids.forEach { id ->
            writableDatabase.delete("notifications", "id = ?", arrayOf(id.toString()))
        }
    }

    fun recent(limit: Int = 300): List<SavedNotification> =
        readNotifications("deleted_at IS NULL", limit)

    fun trash(limit: Int = 300): List<SavedNotification> =
        readNotifications("deleted_at IS NOT NULL", limit, "deleted_at DESC")

    fun favorites(limit: Int = 300): List<SavedNotification> =
        readNotifications("deleted_at IS NULL AND is_favorite = 1", limit)

    private fun readNotifications(
        selection: String,
        limit: Int,
        orderBy: String = "posted_at DESC"
    ): List<SavedNotification> {
        val result = mutableListOf<SavedNotification>()
        readableDatabase.query(
            "notifications",
            arrayOf("id", "package_name", "app_name", "title", "body", "posted_at", "is_favorite", "deleted_at"),
            selection, null, null, null, orderBy, limit.toString()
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
                    deletedAt = if (cursor.isNull(7)) null else cursor.getLong(7)
                )
            }
        }
        return result
    }
}
