package io.github.hiroshikazui.notifpost

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** GASのWebアプリへのPOST。GASは302で結果のURLへ転送するので、その先はGETで読む。 */
object Poster {

    sealed class Result {
        /** 記録できた（重複として捨てられた場合も含む） */
        object Ok : Result()
        /** 何度送っても記録されない内容（空など）。キューから捨てる。 */
        data class Rejected(val reason: String) : Result()
        /** 時間を置いて送り直す */
        data class Retry(val reason: String) : Result()
    }

    /** GAS側で「この内容は記録しない」と返す理由 */
    private val PERMANENT_ERRORS = setOf("empty", "unexpanded")

    fun post(url: String, token: String, payload: String): Result {
        val body = JSONObject(payload).put("token", token).toString()
        return try {
            val response = request(url, "POST", body)
            interpret(response)
        } catch (e: IOException) {
            Result.Retry("通信エラー: " + (e.message ?: e.javaClass.simpleName))
        } catch (e: Exception) {
            Result.Retry("エラー: " + (e.message ?: e.javaClass.simpleName))
        }
    }

    /**
     * 接続テスト用。合言葉だけをPOSTして、GASの返事で合言葉が正しいかを見る。
     * タイトルも本文も空なので、GASは何も記録せずに「empty」を返す（合言葉が違えば「unauthorized」）。
     */
    fun checkToken(url: String, token: String): String = try {
        val body = JSONObject().put("token", token).toString()
        val r = request(url, "POST", body)
        if (r.code !in 200..299) {
            "HTTP ${r.code}: ${r.body.take(200)}"
        } else {
            val json = try { JSONObject(r.body) } catch (e: Exception) { null }
            val error = json?.optString("error", "").orEmpty()
            when {
                json == null -> "想定外の応答: ${r.body.take(200)}"
                error == "empty" -> "合言葉OK（記録はしていません）"
                error == "unauthorized" -> "合言葉が違います"
                else -> "応答: ${r.body.take(200)}"
            }
        }
    } catch (e: Exception) {
        "通信エラー: " + (e.message ?: e.javaClass.simpleName)
    }

    private fun interpret(r: Response): Result {
        if (r.code !in 200..299) return Result.Retry("HTTP ${r.code}")
        val json = try {
            JSONObject(r.body)
        } catch (e: Exception) {
            return Result.Retry("想定外の応答: " + r.body.take(120))
        }
        if (json.optBoolean("ok", false)) return Result.Ok
        val error = json.optString("error", "")
        return if (error in PERMANENT_ERRORS) Result.Rejected(error)
        else Result.Retry("GASエラー: $error")
    }

    private class Response(val code: Int, val body: String)

    private fun request(startUrl: String, startMethod: String, body: String?): Response {
        var url = startUrl
        var method = startMethod
        var sendBody = body
        repeat(MAX_REDIRECTS) {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                requestMethod = method
                if (sendBody != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            try {
                if (sendBody != null) {
                    conn.outputStream.use { it.write(sendBody!!.toByteArray(Charsets.UTF_8)) }
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                        ?: return Response(code, "")
                    url = URL(URL(url), location).toString()
                    // 301/302/303 の転送先はGETで読む（307/308はそのまま）
                    if (code != 307 && code != 308) {
                        method = "GET"
                        sendBody = null
                    }
                    return@repeat
                }
                val stream = if (code >= 400) conn.errorStream else conn.inputStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                return Response(code, text)
            } finally {
                conn.disconnect()
            }
        }
        throw IOException("転送が多すぎます")
    }

    private const val MAX_REDIRECTS = 5
}
