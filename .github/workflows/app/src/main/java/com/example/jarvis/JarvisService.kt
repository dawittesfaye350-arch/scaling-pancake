package com.example.jarvis

import ai.picovoice.porcupine.PorcupineManager
import ai.picovoice.porcupine.PorcupineManagerCallback
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File
import java.util.Locale

class JarvisService : Service(), TextToSpeech.OnInitListener {
    private lateinit var brain: Brain
    private var wake: PorcupineManager? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null
    private val main = Handler(Looper.getMainLooper())
    private var busy = false
    private var afterSpeak: (() -> Unit)? = null
    private val imgRe = Regex("(draw|picture|image|ሥዕል|ምስል|ሳል)", RegexOption.IGNORE_CASE)
    private val screenRe = Regex("(screen|ስክሪን|ማያ)", RegexOption.IGNORE_CASE)

    override fun onCreate() {
        super.onCreate()
        brain = Brain(this)
        tts = TextToSpeech(this, this)
        val chan = "vision"
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(chan, "Vision", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, chan)
            .setContentTitle("VISION")
            .setContentText("Say 'Vision'")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(1, n)
        wake = buildWake()
        try { wake?.start() } catch (e: Exception) { }
    }

    // Needs assets/vision.ppn (trained "Vision" keyword from Picovoice Console).
    private fun buildWake(): PorcupineManager? {
        val key = prefs().getString("pico", "") ?: ""
        if (key.isEmpty()) return null
        val names = assets.list("") ?: emptyArray()
        if (!names.contains("vision.ppn")) return null
        val f = File(filesDir, "vision.ppn")
        assets.open("vision.ppn").use { i -> f.outputStream().use { i.copyTo(it) } }
        val b = PorcupineManager.Builder().setAccessKey(key).setKeywordPath(f.absolutePath).setSensitivity(0.7f)
        return try {
            b.build(this, PorcupineManagerCallback { _ -> main.post { onWake() } })
        } catch (e: Exception) { null }
    }

    private fun prefs() = getSharedPreferences("jarvis", MODE_PRIVATE)

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        ttsReady = true
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { main.post { runAfter() } }
            override fun onError(id: String?) { main.post { runAfter() } }
        })
    }

    private fun runAfter() {
        val a = afterSpeak
        afterSpeak = null
        a?.invoke()
    }

    private fun speak(text: String, after: (() -> Unit)? = null) {
        afterSpeak = after ?: { resumeWake() }
        if (!ttsReady) { runAfter(); return }
        val am = text.any { it in '\u1200'..'\u137F' }
        tts?.language = if (am) Locale("am", "ET") else Locale.UK
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "u" + System.nanoTime())
    }

    private fun resumeWake() {
        busy = false
        try { wake?.start() } catch (e: Exception) { }
    }

    private fun onWake() {
        if (busy) return
        busy = true
        wake?.stop()
        speak("Yes?") { listen() }
    }

    private fun listen() {
        wake?.stop()
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onResults(b: Bundle?) {
                val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                handle(t)
            }
            override fun onError(error: Int) { resumeWake() }
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rms: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partial: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, brain.lang())
        recognizer?.startListening(intent)
    }

    private fun handle(text: String) {
        if (text.isBlank()) { resumeWake(); return }
        when {
            imgRe.containsMatchIn(text) -> Thread {
                val bytes = try { brain.makeImage(text) } catch (e: Exception) { null }
                val msg = if (bytes == null) "I need the OpenAI key to draw." else {
                    File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "vision_${System.currentTimeMillis()}.png")
                        .writeBytes(bytes)
                    "Picture saved to your pictures folder."
                }
                main.post { speak(msg) }
            }.start()
            screenRe.containsMatchIn(text) && ScreenGrabber.data != null ->
                ScreenGrabber.capture(this) { jpg -> Thread { answer(text, jpg) }.start() }
            else -> Thread { answer(text, null) }.start()
        }
    }

    private fun answer(text: String, img: ByteArray?) {
        val reply = try { brain.ask(text, img) } catch (e: Exception) { "Sorry, error: " + e.message }
        main.post { speak(reply) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onDestroy() {
        wake?.delete()
        tts?.shutdown()
        recognizer?.destroy()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
