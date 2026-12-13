package io.github.hiroshikazui.notifpost

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * キューの中身を古い順にGASへ送る。
 * - 通信がつながっているときだけ動く（オフラインの間は待ち、つながったら自動で動く）
 * - 成功したらキューから消す
 * - 失敗したら時間を置いて（30秒から倍々）送り直す
 * - 続けて3回失敗したら送信を止める（画面の「送信を再開」で再開する）
 */
class SendWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = Prefs(applicationContext)
        // URLや合言葉が未設定なら何もしない（保存したときに改めて予約する）
        if (!prefs.isConfigured) return@withContext Result.success()
        // エラーが続いて止めている間は送らない（キューにはたまり続ける）
        if (prefs.paused) return@withContext Result.success()

        val db = QueueDb.get(applicationContext)
        while (true) {
            val batch = db.oldest(BATCH)
            if (batch.isEmpty()) break
            for (item in batch) {
                when (val r = Poster.post(prefs.url, prefs.token, item.payload)) {
                    is Poster.Result.Ok -> {
                        db.delete(item.id)
                        prefs.recordSuccess(System.currentTimeMillis())
                    }
                    is Poster.Result.Rejected -> {
                        // 受け取り側が「記録しない内容」と返したもの。送り直さずに消す
                        db.delete(item.id)
                    }
                    is Poster.Result.Retry -> {
                        db.markFailed(item.id, r.reason)
                        val stopped = prefs.recordFailure(System.currentTimeMillis(), r.reason)
                        // 続けて失敗したら止める。そうでなければ、順番を守るためここで止めて後で送り直す
                        return@withContext if (stopped) Result.success() else Result.retry()
                    }
                }
            }
        }
        Result.success()
    }

    companion object {
        private const val UNIQUE_NOW = "send-now"
        private const val UNIQUE_PERIODIC = "send-periodic"
        private const val BATCH = 50

        private val online = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        /** 送信を予約する。すでに予約済みならそれに任せる。 */
        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<SendWorker>()
                .setConstraints(online)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_NOW, ExistingWorkPolicy.KEEP, request)
            ensurePeriodic(context)
        }

        /** 「今すぐ送信」用。待っている予約を置き換えて、すぐ（オンラインなら）動かす。 */
        fun sendNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<SendWorker>()
                .setConstraints(online)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_NOW, ExistingWorkPolicy.REPLACE, request)
            ensurePeriodic(context)
        }

        /** 取りこぼし防止に、1時間ごとにもキューを確認する */
        private fun ensurePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<SendWorker>(1, TimeUnit.HOURS)
                .setConstraints(online)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request
            )
        }
    }
}
