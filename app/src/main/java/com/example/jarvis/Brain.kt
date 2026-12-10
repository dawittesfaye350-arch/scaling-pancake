package com.example.jarvis

import android.content.Context
import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class Brain(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("jarvis", Context.MODE_PRIVATE)
    private val http = OkHttpClient()
    private val json = "application/json".toMediaType()

    fun lang() = prefs.getString("lang", "am-ET") ?: "am-ET"

    private fun name() = prefs.getString("name", "sir").takeIf { !it.isNullOrBlank() } ?: "sir"

    fun ask(text: String, img: ByteArray?): String {
        val hist = JSONArray(prefs.getString("hist", "[]"))
        val mems = JSONArray(prefs.getString("mem", "[]"))

        val api = JSONArray(hist.toString())
        val content: Any = if (img == null) text else JSONArray()
            .put(JSONObject().put("type", "image").put("source", JSONObject()
                .put("type", "base64").put("media_type", "image/jpeg")
                .put("data", Base64.encodeToString(img, Base64.NO_WRAP))))
            .put(JSONObject().put("type", "text").put("text", text))
        api.put(JSONObject().put("role", "user").put("content", content))

        val memText = (0 until mems.length()).joinToString("\n") { "- " + mems.getString(it) }
        val system = "You are VISION, a calm, witty, loyal AI assistant. " +
            "Address the user as ${name()}. The user talks to you by voice and your reply is read aloud, " +
            "so reply in the same language the user spoke (Amharic or English), in 1-3 short sentences, " +
            "no markdown or emojis. If an image is attached, it is the user's screen or photo; describe what matters.\n" +
            "Things you remember about the user:\n$memText\n" +
            "If the user gives a lasting fact about themselves or asks you to remember something, " +
            "end your reply with [[REMEMBER: the fact]]."

        val body = JSONObject().put("model", "claude-sonnet-5-5").put("max_tokens", 500)
            .put("system", system).put("messages", api)
        val req = Request.Builder().url("https://api.anthropic.com/v1/messages")
            .header("x-api-key", prefs.getString("key", "") ?: "")
            .header("anthropic-version", "2023-06-01")
            .post(body.toString().toRequestBody(json)).build()

        http.newCall(req).execute().use { resp ->
            val j = JSONObject(resp.body!!.string())
            if (!resp.isSuccessful) throw RuntimeException(j.optJSONObject("error")?.optString("message") ?: "HTTP ${resp.code}")
            val arr = j.getJSONArray("content")
            val sb = StringBuilder()
            for (i in 0 until arr.length()) sb.append(arr.getJSONObject(i).optString("text"))

            val re = Regex("\\[\\[REMEMBER:\\s*([\\s\\S]+?)]]")
            re.findAll(sb).forEach { mems.put(it.groupValues[1].trim()) }
            val out = sb.toString().replace(re, "").trim()

            hist.put(JSONObject().put("role", "user").put("content", text))
            hist.put(JSONObject().put("role", "assistant").put("content", out))
            while (hist.length() > 20) hist.remove(0)
            prefs.edit().putString("hist", hist.toString()).putString("mem", mems.toString()).apply()
            return out
        }
    }

    fun makeImage(prompt: String): ByteArray? {
        val oai = prefs.getString("oai", "") ?: ""
        if (oai.isEmpty()) return null
        val body = JSONObject().put("model", "gpt-image-1").put("prompt", prompt)
            .put("size", "1024x1024").put("quality", "low")
        val req = Request.Builder().url("https://api.openai.com/v1/images/generations")
            .header("Authorization", "Bearer $oai")
            .post(body.toString().toRequestBody(json)).build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return null
            val j = JSONObject(r.body!!.string())
            return Base64.decode(j.getJSONArray("data").getJSONObject(0).getString("b64_json"), Base64.DEFAULT)
        }
    }

    fun clear() = prefs.edit().putString("hist", "[]").putString("mem", "[]").apply()
}
