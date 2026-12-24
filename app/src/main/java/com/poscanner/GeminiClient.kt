package com.poscanner

import android.graphics.Bitmap
import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

class GeminiClient(private val apiKey: String) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    data class Result(val signal: String, val confidence: String, val reason: String)

    fun analyzeChart(bitmap: Bitmap): Result {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 80, baos)
        val base64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)

        val prompt = """
            You are a PocketOption candlestick chart scanner.
            Look at this chart screenshot and decide the most likely direction of the NEXT candle:
            BUY, SELL, or WAIT.
            Analyze visible candlesticks, trend direction, support/resistance, and momentum.
            Respond ONLY in strict JSON:
            {"signal":"BUY|SELL|WAIT","confidence":"HIGH|MEDIUM|LOW","reason":"short explanation"}
        """.trimIndent()

        val bodyJson = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().apply {
                put("parts", JSONArray().apply {
                    put(JSONObject().put("text", prompt))
                    put(JSONObject().put("inline_data", JSONObject().apply {
                        put("mime_type", "image/jpeg")
                        put("data", base64)
                    }))
                })
            }))
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-1.5-flash:generateContent?key=$apiKey"
        val request = Request.Builder()
            .url(url)
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        return try {
            client.newCall(request).execute().use { resp ->
                val text = resp.body?.string() ?: return Result("WAIT", "LOW", "Empty response")
                val json = JSONObject(text)
                val candidates = json.optJSONArray("candidates") ?: return Result("WAIT", "LOW", "No candidates")
                val first = candidates.getJSONObject(0)
                val content = first.optJSONObject("content") ?: return Result("WAIT", "LOW", "No content")
                val parts = content.optJSONArray("parts") ?: return Result("WAIT", "LOW", "No parts")
                val raw = parts.getJSONObject(0).optString("text", "")

                val start = raw.indexOf('{')
                val end = raw.lastIndexOf('}')
                if (start == -1 || end == -1) return Result("WAIT", "LOW", raw.take(80))
                val parsed = JSONObject(raw.substring(start, end + 1))
                Result(
                    parsed.optString("signal", "WAIT"),
                    parsed.optString("confidence", "LOW"),
                    parsed.optString("reason", "")
                )
            }
        } catch (e: Exception) {
            Result("WAIT", "LOW", "Error: ${e.message}")
        }
    }
}
