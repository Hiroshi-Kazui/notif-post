package io.github.hiroshikazui.notifpost

import android.app.Activity
import android.content.Intent
import android.os.Bundle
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)

        accessStatus = findViewById(R.id.accessStatus)
        queueStatus = findViewById(R.id.queueStatus)
        urlEdit = findViewById(R.id.url)
        tokenEdit = findViewById(R.id.token)

        val dismissSwitch = findViewById<Switch>(R.id.dismiss)
        dismissSwitch.isChecked = prefs.dismiss
        dismissSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.dismiss = checked
            toast(if (checked) "通知を消します" else "通知は残したまま送ります")
        }

        urlEdit.setText(prefs.url)
        tokenEdit.setText(prefs.token)

        findViewById<Button>(R.id.openAccess).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        findViewById<Button>(R.id.save).setOnClickListener {
            prefs.url = urlEdit.text.toString()
            prefs.token = tokenEdit.text.toString()
            if (prefs.isConfigured) {
                SendWorker.sendNow(this)
                toast("保存しました")
            } else {
                toast("URL（https://〜）と合言葉の両方を入れてください")
            }
            refresh()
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
                runOnUiThread { queueStatus.text = "接続テスト: $result\n\n" + statusText() }
            }.start()
        }
        findViewById<Button>(R.id.sendNow).setOnClickListener {
            SendWorker.sendNow(this)
            toast("送信を予約しました（オンラインならすぐ送ります）")
        }
        findViewById<Button>(R.id.refresh).setOnClickListener { refresh() }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val granted = NotificationManagerCompat.getEnabledListenerPackages(this)
            .contains(packageName)
        accessStatus.text = if (granted) "通知へのアクセス：許可済み"
        else "通知へのアクセス：未許可（下のボタンから notif-post を許可してください）"
        queueStatus.text = statusText()
    }

    private fun statusText(): String {
        val count = QueueDb.get(this).count()
        val sb = StringBuilder()
        sb.append("送信待ち：").append(count).append("件\n")
        sb.append("送信済み：").append(prefs.sentCount).append("件\n")
        sb.append("記録されず捨てた：").append(prefs.droppedCount).append("件\n")
        sb.append("最後の成功：").append(format(prefs.lastSuccessAt)).append('\n')
        if (prefs.lastError.isNotEmpty()) {
            sb.append("最後のエラー：").append(format(prefs.lastErrorAt))
                .append(' ').append(prefs.lastError)
        }
        return sb.toString()
    }

    private fun format(t: Long): String =
        if (t == 0L) "なし"
        else SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.JAPAN).format(Date(t))

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
