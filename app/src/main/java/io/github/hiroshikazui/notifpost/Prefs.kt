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

    var lastSuccessAt: Long
        get() = sp.getLong(KEY_LAST_SUCCESS, 0L)
        set(v) = sp.edit().putLong(KEY_LAST_SUCCESS, v).apply()

    var lastError: String
        get() = sp.getString(KEY_LAST_ERROR, "") ?: ""
        set(v) = sp.edit().putString(KEY_LAST_ERROR, v).apply()

    var lastErrorAt: Long
        get() = sp.getLong(KEY_LAST_ERROR_AT, 0L)
        set(v) = sp.edit().putLong(KEY_LAST_ERROR_AT, v).apply()

    var sentCount: Long
        get() = sp.getLong(KEY_SENT, 0L)
        set(v) = sp.edit().putLong(KEY_SENT, v).apply()

    var droppedCount: Long
        get() = sp.getLong(KEY_DROPPED, 0L)
        set(v) = sp.edit().putLong(KEY_DROPPED, v).apply()

    companion object {
        /** 対象アプリ（Discord）のパッケージ名 */
        const val TARGET_PACKAGE = "com.discord"

        private const val KEY_URL = "url"
        private const val KEY_TOKEN = "token"
        private const val KEY_DISMISS = "dismiss"
        private const val KEY_LAST_SUCCESS = "last_success_at"
        private const val KEY_LAST_ERROR = "last_error"
        private const val KEY_LAST_ERROR_AT = "last_error_at"
        private const val KEY_SENT = "sent_count"
        private const val KEY_DROPPED = "dropped_count"
    }
}
