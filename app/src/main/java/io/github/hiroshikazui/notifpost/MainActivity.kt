package io.github.hiroshikazui.notifpost

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var accessStatus: TextView
    private lateinit var queueStatus: TextView
    private lateinit var urlEdit: EditText
    private lateinit var tokenEdit: EditText
    private lateinit var testResult: TextView
    private lateinit var pausedMessage: TextView
    private lateinit var resumeButton: Button
    private lateinit var sendNowButton: Button

    // URLか合言葉を変えたら、画面を離れるときに送信を試す
    private var settingsChanged = false

    // 画面を開いている間、1秒ごとに表示を更新する
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, REFRESH_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)

        accessStatus = findViewById(R.id.accessStatus)
        queueStatus = findViewById(R.id.queueStatus)
        urlEdit = findViewById(R.id.url)
        tokenEdit = findViewById(R.id.token)
        testResult = findViewById(R.id.testResult)
        pausedMessage = findViewById(R.id.pausedMessage)
        resumeButton = findViewById(R.id.resume)
        sendNowButton = findViewById(R.id.sendNow)

        val dismissSwitch = findViewById<Switch>(R.id.dismiss)
        dismissSwitch.isChecked = prefs.dismiss
        dismissSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.dismiss = checked
            toast(if (checked) "通知を消します" else "通知は残したまま送ります")
        }

        urlEdit.setText(prefs.url)
        tokenEdit.setText(prefs.token)
        // 入力した時点で保存する（「保存」ボタンはない）
        urlEdit.addTextChangedListener(saver { prefs.url = it })
        tokenEdit.addTextChangedListener(saver { prefs.token = it })

        findViewById<Button>(R.id.openAccess).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        findViewById<Button>(R.id.test).setOnClickListener {
            val url = urlEdit.text.toString().trim()
            val token = tokenEdit.text.toString().trim()
            if (!url.startsWith("https://")) {
                toast("URLは https:// で始めてください")
                return@setOnClickListener
            }
            if (token.isEmpty()) {
                toast("合言葉を入れてください")
                return@setOnClickListener
            }
            toast("確認中…")
            Thread {
                val result = Poster.checkToken(url, token)
                runOnUiThread { testResult.text = "接続テスト：$result" }
            }.start()
        }
        sendNowButton.setOnClickListener {
            SendWorker.sendNow(this)
            toast("送信を予約しました（オンラインならすぐ送ります）")
        }
        resumeButton.setOnClickListener {
            prefs.resume()
            SendWorker.sendNow(this)
            toast("送信を再開しました（オンラインならすぐ送ります）")
            refresh()
        }
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
        // 設定を変えて画面を離れたら、たまっている分の送信を試す（止めている間は送らない）
        if (settingsChanged && prefs.isConfigured) SendWorker.sendNow(this)
        settingsChanged = false
    }

    private fun saver(save: (String) -> Unit) = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) {
            save(s?.toString().orEmpty())
            settingsChanged = true
        }
    }

    private fun refresh() {
        val granted = NotificationManagerCompat.getEnabledListenerPackages(this)
            .contains(packageName)
        accessStatus.text = if (granted) "通知へのアクセス：許可済み"
        else "通知へのアクセス：未許可（下のボタンから notif-post を許可してください）"
        queueStatus.text = statusText()
        val paused = prefs.paused
        pausedMessage.visibility = if (paused) View.VISIBLE else View.GONE
        resumeButton.visibility = if (paused) View.VISIBLE else View.GONE
        sendNowButton.visibility = if (paused) View.GONE else View.VISIBLE
    }

    /** 送信待ち・送信済み・最後の成功は、今日（0:00〜23:59:59）の分だけ */
    private fun statusText(): String {
        val now = System.currentTimeMillis()
        val pending = QueueDb.get(this).countSince(Day.start(now))
        val last = prefs.lastSuccessAt
        val sb = StringBuilder()
        sb.append("送信待ち：").append(pending).append("件\n")
        sb.append("送信済み：").append(prefs.sentToday(now)).append("件\n")
        sb.append("最後の成功：").append(if (Day.isToday(last, now)) format(last) else "なし")
        if (prefs.lastError.isNotEmpty()) {
            sb.append("\n最後のエラー：").append(format(prefs.lastErrorAt))
                .append(' ').append(prefs.lastError)
        }
        return sb.toString()
    }

    private fun format(t: Long): String =
        if (t == 0L) "なし"
        else SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.JAPAN).format(Date(t))

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    companion object {
        private const val REFRESH_MS = 1000L
    }
}
