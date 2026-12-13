package io.github.hiroshikazui.notifpost

import java.util.Calendar

/** 端末の日付（タイムゾーン）での「今日」を扱う。 */
object Day {
    /** その時刻の日付を 20261213 のような数にする */
    fun key(t: Long): Int {
        val c = Calendar.getInstance().apply { timeInMillis = t }
        return c.get(Calendar.YEAR) * 10000 + (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH)
    }

    /** その時刻と同じ日の 0:00:00.000 */
    fun start(t: Long): Long =
        Calendar.getInstance().apply {
            timeInMillis = t
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    fun isToday(t: Long, now: Long): Boolean = t != 0L && key(t) == key(now)
}
