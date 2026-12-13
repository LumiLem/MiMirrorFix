package com.xiaomi.mirror.fix.ui

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * 模块端 SQLite 本地归档库：
 * - 宿主侧（超级小爱 / 设备互联）仅保留短期热缓存（300 条），避免跨进程 Binder 超过 1MB 上限；
 * - 模块侧按 `(channel, entry_id)` 增量 Upsert 归档（同步反映焦点通知就地折叠与自动撤回更新），
 *   并按用户选定的保留周期与条数上限自动滚存清理，兼顾长期排查与查询性能。
 */
internal class NotifyHistoryArchiveStore(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DB_NAME,
    null,
    DB_VERSION
) {
    private val lock = Any()

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_ARCHIVE (
                channel TEXT NOT NULL,
                entry_id TEXT NOT NULL,
                sort_time_ms INTEGER NOT NULL,
                timestamp_ms INTEGER NOT NULL,
                last_timestamp_ms INTEGER NOT NULL,
                direction TEXT NOT NULL,
                package_name TEXT NOT NULL,
                app_name TEXT NOT NULL,
                peer_id TEXT NOT NULL,
                peer_name TEXT NOT NULL,
                title TEXT NOT NULL,
                content TEXT NOT NULL,
                transport TEXT NOT NULL,
                status TEXT NOT NULL,
                reason TEXT NOT NULL,
                extra TEXT NOT NULL,
                debug_info TEXT NOT NULL DEFAULT '',
                repeat_count INTEGER NOT NULL,
                PRIMARY KEY (channel, entry_id)
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_history_sort_time ON $TABLE_ARCHIVE(sort_time_ms DESC)"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_DELETED (
                channel TEXT NOT NULL,
                entry_id TEXT NOT NULL,
                deleted_at_ms INTEGER NOT NULL,
                PRIMARY KEY (channel, entry_id)
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
        if (oldVersion < 2) {
            runCatching {
                db.execSQL("ALTER TABLE $TABLE_ARCHIVE ADD COLUMN debug_info TEXT NOT NULL DEFAULT ''")
            }
        }
    }

    fun upsertAndQuery(
        incoming: List<NotifyHistoryEntry>,
        policy: HistoryRetentionPolicy
    ): List<NotifyHistoryEntry> = synchronized(lock) {
        val db = writableDatabase
        val deletedKeys = queryDeletedKeysLocked(db)
        db.beginTransaction()
        try {
            val cv = ContentValues()
            incoming.forEach { item ->
                val entryId = item.id.ifBlank {
                    "${item.channel}_${item.timestampMs}_${item.packageName.hashCode()}"
                }
                if ((item.channel to entryId) in deletedKeys) {
                    return@forEach
                }
                val sortTime = maxOf(item.timestampMs, item.lastTimestampMs)
                cv.clear()
                cv.put("channel", item.channel)
                cv.put("entry_id", entryId)
                cv.put("sort_time_ms", sortTime)
                cv.put("timestamp_ms", item.timestampMs)
                cv.put("last_timestamp_ms", item.lastTimestampMs)
                cv.put("direction", item.direction)
                cv.put("package_name", item.packageName)
                cv.put("app_name", item.appName)
                cv.put("peer_id", item.peerId)
                cv.put("peer_name", item.peerName)
                cv.put("title", item.title)
                cv.put("content", item.content)
                cv.put("transport", item.transport)
                cv.put("status", item.status)
                cv.put("reason", item.reason)
                cv.put("extra", item.extra)
                cv.put("debug_info", item.debugInfo)
                cv.put("repeat_count", item.repeatCount.coerceAtLeast(1))
                db.insertWithOnConflict(TABLE_ARCHIVE, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            pruneLocked(db, policy)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return queryEntriesLocked(db, policy.maxEntries)
    }

    fun queryEntries(policy: HistoryRetentionPolicy): List<NotifyHistoryEntry> = synchronized(lock) {
        return queryEntriesLocked(readableDatabase, policy.maxEntries)
    }

    fun pruneAndQuery(policy: HistoryRetentionPolicy): List<NotifyHistoryEntry> = synchronized(lock) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            pruneLocked(db, policy)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return queryEntriesLocked(db, policy.maxEntries)
    }

    fun deleteEntry(channel: String, entryId: String): Boolean = synchronized(lock) {
        if (channel.isBlank() || entryId.isBlank()) return false
        return runCatching {
            val db = writableDatabase
            db.beginTransaction()
            try {
                db.delete(
                    TABLE_ARCHIVE,
                    "channel = ? AND entry_id = ?",
                    arrayOf(channel, entryId)
                )
                val cv = ContentValues().apply {
                    put("channel", channel)
                    put("entry_id", entryId)
                    put("deleted_at_ms", System.currentTimeMillis())
                }
                db.insertWithOnConflict(TABLE_DELETED, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            true
        }.getOrDefault(false)
    }

    fun clear(channel: String?): Boolean = synchronized(lock) {
        return runCatching {
            val db = writableDatabase
            if (channel.isNullOrBlank()) {
                db.delete(TABLE_ARCHIVE, null, null)
                db.delete(TABLE_DELETED, null, null)
            } else {
                db.delete(TABLE_ARCHIVE, "channel = ?", arrayOf(channel))
                db.delete(TABLE_DELETED, "channel = ?", arrayOf(channel))
            }
            true
        }.getOrDefault(false)
    }

    private fun queryDeletedKeysLocked(db: SQLiteDatabase): Set<Pair<String, String>> {
        val keys = HashSet<Pair<String, String>>()
        runCatching {
            db.rawQuery("SELECT channel, entry_id FROM $TABLE_DELETED", null).use { cursor ->
                while (cursor.moveToNext()) {
                    keys.add(cursor.getString(0) to cursor.getString(1))
                }
            }
        }
        return keys
    }

    private fun pruneLocked(db: SQLiteDatabase, policy: HistoryRetentionPolicy) {
        val now = System.currentTimeMillis()
        val cutoffMs = now - policy.maxAgeDays * DAY_MS
        if (cutoffMs > 0L) {
            db.delete(
                TABLE_ARCHIVE,
                "sort_time_ms > 0 AND sort_time_ms < ?",
                arrayOf(cutoffMs.toString())
            )
        }
        val tombstoneCutoffMs = now - TOMBSTONE_RETENTION_DAYS * DAY_MS
        if (tombstoneCutoffMs > 0L) {
            db.delete(
                TABLE_DELETED,
                "deleted_at_ms > 0 AND deleted_at_ms < ?",
                arrayOf(tombstoneCutoffMs.toString())
            )
        }
        db.execSQL(
            """
            DELETE FROM $TABLE_ARCHIVE
            WHERE rowid IN (
                SELECT rowid FROM $TABLE_ARCHIVE
                ORDER BY sort_time_ms DESC
                LIMIT -1 OFFSET ${policy.maxEntries}
            )
            """.trimIndent()
        )
    }

    private fun queryEntriesLocked(db: SQLiteDatabase, limit: Int): List<NotifyHistoryEntry> {
        val out = ArrayList<NotifyHistoryEntry>(minOf(limit, 512))
        db.rawQuery(
            """
            SELECT channel, entry_id, timestamp_ms, last_timestamp_ms, direction,
                   package_name, app_name, peer_id, peer_name, title, content,
                   transport, status, reason, extra, repeat_count, debug_info
            FROM $TABLE_ARCHIVE
            ORDER BY sort_time_ms DESC
            LIMIT ?
            """.trimIndent(),
            arrayOf(limit.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                out.add(
                    NotifyHistoryEntry(
                        id = cursor.getString(1),
                        timestampMs = cursor.getLong(2),
                        channel = cursor.getString(0),
                        direction = cursor.getString(4),
                        packageName = cursor.getString(5),
                        appName = cursor.getString(6),
                        peerId = cursor.getString(7),
                        peerName = cursor.getString(8),
                        title = cursor.getString(9),
                        content = cursor.getString(10),
                        transport = cursor.getString(11),
                        status = cursor.getString(12),
                        reason = cursor.getString(13),
                        extra = cursor.getString(14),
                        debugInfo = cursor.getString(16),
                        repeatCount = cursor.getInt(15).coerceAtLeast(1),
                        lastTimestampMs = cursor.getLong(3)
                    )
                )
            }
        }
        return out
    }

    private companion object {
        const val DB_NAME = "mmf_history_archive.db"
        const val DB_VERSION = 3
        const val TABLE_ARCHIVE = "notify_history_archive"
        const val TABLE_DELETED = "deleted_history_ids"
        const val DAY_MS = 86_400_000L
        const val TOMBSTONE_RETENTION_DAYS = 30
    }
}
