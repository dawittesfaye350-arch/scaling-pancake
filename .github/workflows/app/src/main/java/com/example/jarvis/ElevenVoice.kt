package com.example.jarvis

import android.content.Context
import android.media.MediaPlayer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File

object ElevenVoice {
    private val http = OkHttpClient()
    private val json = "application/json".toMediaType()

    // Downloads the speech as mp3 and plays it. Call from a background thread.
    fun say(ctx: Context, text: String, onDone: () -> Unit) {
        val prefs = ctx.getSharedPreferences("jarvis", Context.MODE_PRIVATE)
        val key = prefs.getString("eleven", "") ?: ""
        val voice = prefs.getString("voice", "") ?: ""
        if (key.isEmpty() || voice.isEmpty()) { onDone(); return }
        try {
            val body = JSONObject().put("text", text).put("model_id", "eleven_multilingual_v2")
            val req = Request.Builder()
                .url("https://api.elevenlabs.io/v1/text-to-speech/$voice")
                .header("xi-api-key", key)
                .header("Accept", "audio/mpeg")
                .post(body.toString().toRequestBody(json)).build()
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) { onDone(); return }
                val f = File(ctx.cacheDir, "reply.mp3")
                f.outputStream().use { o -> r.body!!.byteStream().copyTo(o) }
                val mp = MediaPlayer()
                mp.setDataSource(f.absolutePath)
                mp.prepare()
                mp.setOnCompletionListener { it.release(); onDone() }
                mp.start()
            }
        } catch (e: Exception) { onDone() }
    }
}
