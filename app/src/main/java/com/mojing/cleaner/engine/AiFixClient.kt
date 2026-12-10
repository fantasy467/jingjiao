package com.mojing.cleaner.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object AiFixClient {
    suspend fun fixChapter(
        endpoint: String,
        apiKey: String,
        model: String,
        chapterText: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL(endpoint.trim())
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20000
                readTimeout = 60000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            }
            val payload = JSONObject().apply {
                put("model", model.trim().ifEmpty { "deepseek-chat" })
                put("temperature", 0.2)
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", "你是小说校对助手。只修复文本中的残余广告、错别字和敏感词谐音/拼音替代，保持原剧情和分段不变，不要续写或润色。")
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", chapterText.take(6000))
                    })
                })
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                it.write(payload.toString())
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream.bufferedReader(Charsets.UTF_8).readText()
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code: $body")
            }
            val json = JSONObject(body)
            json.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
                .trim()
        }
    }
}
