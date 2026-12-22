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
                id INTEGER PRIMARY KEY AUTOINCREMENT,\n                notification_key TEXT NOT NULL UNIQUE,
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
            db.execSQL("ALTER TABLE notifications ADD COLUMN deleted_at INTEGER")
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

    fun recent(limit: Int = 300): List<SavedNotification> {
        val result = mutableListOf<SavedNotification>()
        readableDatabase.query(
            "notifications",
            arrayOf("id", "package_name", "app_name", "title", "body", "posted_at", "is_favorite", "deleted_at"),
            "deleted_at IS NULL", null, null, null, "posted_at DESC", limit.toString()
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
