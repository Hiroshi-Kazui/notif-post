package io.github.hiroshikazui.notifpost

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Discordの通知を受け取ったら、
 * 1. 内容をキュー（端末内のSQLite）に保存し、
 * 2. その通知を消し（設定で「通知を消す」がオンのとき）、
 * 3. 送信の仕事（SendWorker）を予約する。
 * 送信そのものはここでは行わない。
 */
class DiscordListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        // サービスが止まっていた間に届いて残っている通知も拾う
        try {
            activeNotifications?.forEach { handle(it) }
        } catch (e: Exception) {
            Log.w(TAG, "activeNotifications failed", e)
        }
        SendWorker.enqueue(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (handle(sbn)) SendWorker.enqueue(this)
    }

    /** 対象の通知なら処理してtrueを返す */
    private fun handle(sbn: StatusBarNotification): Boolean {
        if (sbn.packageName != Prefs.TARGET_PACKAGE) return false
        // 通話中など、消せない通知には触らない
        if (!sbn.isClearable) return false

        val n = sbn.notification
        val isSummary = (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        if (!isSummary) {
            val payload = buildPayload(sbn)
            if (payload != null) {
                // 保存してから消す。保存に失敗したら通知は残す。
                try {
                    QueueDb.get(this).add(dedupKey(sbn, payload), payload.toString())
                } catch (e: Exception) {
                    Log.e(TAG, "queue add failed; keep notification", e)
                    return false
                }
            }
        }
        if (Prefs(this).dismiss) cancelNotification(sbn.key)
        return true
    }

    /** MacroDroidから送っていたのと同じ項目名で送る（GAS側の変更なし） */
    private fun buildPayload(sbn: StatusBarNotification): JSONObject? {
        val ex = sbn.notification.extras ?: return null
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val textRaw = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val big = ex.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val sub = ex.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        val lines = ex.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.joinToString("\n") { it.toString() }.orEmpty()
        val ticker = sbn.notification.tickerText?.toString().orEmpty()

        // 本文は通常の本文を使い、展開表示用の本文のほうが長ければそちらを使う
        val text = if (big.length > textRaw.length) big else textRaw
        if (title.isEmpty() && text.isEmpty()) return null

        return JSONObject().apply {
            put("source", "android")
            put("title", title)
            put("text", text)
            put("time", sbn.postTime)
            put("big", big)
            put("sub", sub)
            put("lines", lines)
            put("ticker", ticker)
        }
    }

    private fun dedupKey(sbn: StatusBarNotification, payload: JSONObject): String {
        val raw = sbn.key + "|" + sbn.postTime + "|" + payload.optString("title") + "|" +
            payload.optString("text")
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val TAG = "NotifPost"
    }
}
