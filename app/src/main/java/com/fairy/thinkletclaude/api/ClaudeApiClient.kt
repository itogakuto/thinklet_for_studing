package com.fairy.thinkletclaude.api

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class Message(val role: String, val content: String)

class ClaudeApiClient(private val apiKey: String) {
    companion object {
        private const val TAG = "ClaudeApi"
        private const val API_URL = "https://api.anthropic.com/v1/messages"
        private const val MODEL = "claude-sonnet-4-5"
        private const val MAX_TOKENS = 1024
        private const val SYSTEM_PROMPT = """あなたはTHINKLET上で動作するAIアシスタントです。
ユーザーの質問や指示に日本語で簡潔に答えてください。
音声で読み上げられるため、箇条書きや特殊な記号は使わず、自然な話し言葉で回答してください。
回答は3文以内を目安にしてください。"""
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    // 会話履歴（最大10件保持）
    private val conversationHistory = mutableListOf<Message>()

    suspend fun sendMessage(userText: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            conversationHistory.add(Message("user", userText))

            val messagesArray = JSONArray()
            conversationHistory.forEach { msg ->
                messagesArray.put(JSONObject().apply {
                    put("role", msg.role)
                    put("content", msg.content)
                })
            }

            val requestBody = JSONObject().apply {
                put("model", MODEL)
                put("max_tokens", MAX_TOKENS)
                put("system", SYSTEM_PROMPT)
                put("messages", messagesArray)
            }.toString()

            Log.d(TAG, "API呼び出し: $userText")

            val request = Request.Builder()
                .url(API_URL)
                .addHeader("x-api-key", apiKey)
                .addHeader("anthropic-version", "2023-06-01")
                .addHeader("content-type", "application/json")
                .post(requestBody.toRequestBody("application/json".toMediaType()))
                .build()

            val response = client.newCall(request).execute()
            val responseBody = response.body?.string()

            if (!response.isSuccessful || responseBody == null) {
                Log.e(TAG, "APIエラー: ${response.code} $responseBody")
                conversationHistory.removeLastOrNull()
                return@withContext Result.failure(Exception("APIエラー: ${response.code}"))
            }

            val json = JSONObject(responseBody)
            val content = json
                .getJSONArray("content")
                .getJSONObject(0)
                .getString("text")

            Log.d(TAG, "API応答: $content")
            conversationHistory.add(Message("assistant", content))

            // 履歴が多くなりすぎたら古いものを削除（20件 = 10往復まで）
            while (conversationHistory.size > 20) {
                conversationHistory.removeAt(0)
            }

            Result.success(content)
        } catch (e: Exception) {
            Log.e(TAG, "API呼び出し失敗: ${e.message}")
            conversationHistory.removeLastOrNull()
            Result.failure(e)
        }
    }

    fun clearHistory() {
        conversationHistory.clear()
    }
}
