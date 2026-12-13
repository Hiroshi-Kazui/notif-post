package io.github.hiroshikazui.notifpost

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** 送信待ちの通知を、受け取った順にためておくキュー（端末内のSQLite）。 */
class QueueDb private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "queue.db", null, 2) {

    data class Item(val id: Long, val payload: String, val attempts: Int)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE queue (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                dedup TEXT NOT NULL UNIQUE,
                payload TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                attempts INTEGER NOT NULL DEFAULT 0,
                last_error TEXT
            )
            """.trimIndent()
        )
        createSeen(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createSeen(db)
    }

    /**
     * 一度キューに入れた通知の記録。送信済みでキューから消えたあとも、
     * 同じ通知（通知を消さない設定で残っているもの）をもう一度送らないために使う。
     */
    private fun createSeen(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS seen (dedup TEXT PRIMARY KEY, seen_at INTEGER NOT NULL)")
    }

    /** 追加する。同じ通知（dedupが同じ）を以前に入れていれば何もしない。追加できたらtrue。 */
    fun add(dedup: String, payload: String): Boolean {
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            val seen = ContentValues().apply {
                put("dedup", dedup)
                put("seen_at", now)
            }
            if (db.insertWithOnConflict("seen", null, seen, SQLiteDatabase.CONFLICT_IGNORE) == -1L) {
                return false
            }
            val values = ContentValues().apply {
                put("dedup", dedup)
                put("payload", payload)
                put("created_at", now)
            }
            db.insertWithOnConflict("queue", null, values, SQLiteDatabase.CONFLICT_IGNORE)
            // 古い記録は捨てる（端末に残る通知を見分けるには数日分あれば足りる）
            db.delete("seen", "seen_at < ?", arrayOf((now - SEEN_KEEP_MS).toString()))
            db.setTransactionSuccessful()
            return true
        } finally {
            db.endTransaction()
        }
    }

    fun oldest(limit: Int): List<Item> {
        val list = ArrayList<Item>()
        readableDatabase.query(
            "queue", arrayOf("id", "payload", "attempts"),
            null, null, null, null, "id ASC", limit.toString()
        ).use { c ->
            while (c.moveToNext()) list.add(Item(c.getLong(0), c.getString(1), c.getInt(2)))
        }
        return list
    }

    fun delete(id: Long) {
        writableDatabase.delete("queue", "id = ?", arrayOf(id.toString()))
    }

    fun markFailed(id: Long, error: String) {
        writableDatabase.execSQL(
            "UPDATE queue SET attempts = attempts + 1, last_error = ? WHERE id = ?",
            arrayOf<Any>(error, id)
        )
    }

    /** この時刻以降にキューへ入った、まだ送れていない件数 */
    fun countSince(from: Long): Long =
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM queue WHERE created_at >= ?", arrayOf(from.toString())
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }

    companion object {
        private const val SEEN_KEEP_MS = 14L * 24 * 60 * 60 * 1000

        @Volatile private var instance: QueueDb? = null
        fun get(context: Context): QueueDb =
            instance ?: synchronized(this) {
                instance ?: QueueDb(context).also { instance = it }
            }
    }
}
