package io.github.hiroshikazui.notifpost

import android.content.Context
import android.content.SharedPreferences

/** 送信先URL・合言葉と、送信状況の記録。端末内のアプリ専用領域にだけ保存する。 */
class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("notif_post", Context.MODE_PRIVATE)

    var url: String
        get() = sp.getString(KEY_URL, "") ?: ""
        set(v) = sp.edit().putString(KEY_URL, v.trim()).apply()

    var token: String
        get() = sp.getString(KEY_TOKEN, "") ?: ""
        set(v) = sp.edit().putString(KEY_TOKEN, v.trim()).apply()

    /** 送った通知を消すか（初期値はオン）。オフのときは通知を残したまま送るだけ。 */
    var dismiss: Boolean
        get() = sp.getBoolean(KEY_DISMISS, true)
        set(v) = sp.edit().putBoolean(KEY_DISMISS, v).apply()

    val isConfigured: Boolean
        get() = url.startsWith("https://") && token.isNotEmpty()

    /** 最後に送れた時刻。画面には今日のものだけを出す。 */
    val lastSuccessAt: Long
        get() = sp.getLong(KEY_LAST_SUCCESS, 0L)

    var lastError: String
        get() = sp.getString(KEY_LAST_ERROR, "") ?: ""
        set(v) = sp.edit().putString(KEY_LAST_ERROR, v).apply()

    var lastErrorAt: Long
        get() = sp.getLong(KEY_LAST_ERROR_AT, 0L)
        set(v) = sp.edit().putLong(KEY_LAST_ERROR_AT, v).apply()

    /** 送れた1件を記録する。日付が変わっていたら今日の件数を数え直す。 */
    fun recordSuccess(now: Long) {
        val today = Day.key(now)
        val count = if (sp.getInt(KEY_SENT_DAY, 0) == today) sp.getLong(KEY_SENT_TODAY, 0L) else 0L
        sp.edit()
            .putInt(KEY_SENT_DAY, today)
            .putLong(KEY_SENT_TODAY, count + 1)
            .putLong(KEY_LAST_SUCCESS, now)
            .putInt(KEY_FAIL_STREAK, 0)
            .apply()
    }

    /** 今日（端末の日付で0:00〜23:59:59）に送れた件数 */
    fun sentToday(now: Long): Long =
        if (sp.getInt(KEY_SENT_DAY, 0) == Day.key(now)) sp.getLong(KEY_SENT_TODAY, 0L) else 0L

    /** 送信エラーが続いた回数。成功するか、送信を再開すると0に戻る。 */
    val failStreak: Int
        get() = sp.getInt(KEY_FAIL_STREAK, 0)

    /** 送信エラーを1回記録する。続けて MAX_FAIL_STREAK 回になったら送信を止める。止めたらtrue。 */
    fun recordFailure(now: Long, reason: String): Boolean {
        val streak = failStreak + 1
        val stop = streak >= MAX_FAIL_STREAK
        sp.edit()
            .putString(KEY_LAST_ERROR, reason)
            .putLong(KEY_LAST_ERROR_AT, now)
            .putInt(KEY_FAIL_STREAK, streak)
            .putBoolean(KEY_PAUSED, stop || paused)
            .apply()
        return stop
    }

    /** 送信を止めているか（エラーが続いたため）。止めている間は送らず、キューにためるだけ。 */
    val paused: Boolean
        get() = sp.getBoolean(KEY_PAUSED, false)

    /** 「送信を再開」用。止めていた状態とエラーの連続回数を戻す。 */
    fun resume() {
        sp.edit().putBoolean(KEY_PAUSED, false).putInt(KEY_FAIL_STREAK, 0).apply()
    }

    companion object {
        /** 対象アプリ（Discord）のパッケージ名 */
        const val TARGET_PACKAGE = "com.discord"

        private const val KEY_URL = "url"
        private const val KEY_TOKEN = "token"
        private const val KEY_DISMISS = "dismiss"
        private const val KEY_LAST_SUCCESS = "last_success_at"
        private const val KEY_LAST_ERROR = "last_error"
        private const val KEY_LAST_ERROR_AT = "last_error_at"
        private const val KEY_SENT_DAY = "sent_day"
        private const val KEY_SENT_TODAY = "sent_today"
        private const val KEY_FAIL_STREAK = "fail_streak"
        private const val KEY_PAUSED = "paused"

        /** この回数だけ続けて送信エラーになったら、送信を止める */
        const val MAX_FAIL_STREAK = 3
    }
}
