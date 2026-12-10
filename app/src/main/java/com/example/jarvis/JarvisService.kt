package com.example.jarvis

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("jarvis", MODE_PRIVATE) }
    private val fields = mutableMapOf<String, EditText>()
    private val reqScreen = 7
    private val cyan = Color.parseColor("#4FD8FF")
    private val bg = Color.parseColor("#02080D")
    private lateinit var root: LinearLayout
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(40, 60, 40, 40)
        }

        root.addView(TextView(this).apply {
            text = "V I S I O N"; setTextColor(cyan); textSize = 24f; gravity = Gravity.CENTER
        })
        status = TextView(this).apply {
            text = "Tap the orb or say 'Vision'"; setTextColor(cyan); textSize = 13f
            gravity = Gravity.CENTER; alpha = 0.8f
        }
        root.addView(status)

        val orb = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#0A3A52"))
                setStroke(6, cyan)
            }
            setOnClickListener { startVision() }
        }
        root.addView(orb, LinearLayout.LayoutParams(360, 360).apply { topMargin = 40; bottomMargin = 40 })

        field("Your name", "name")
        field("Anthropic API key (required)", "key", true)
        field("OpenAI API key (pictures, optional)", "oai", true)
        field("Picovoice AccessKey (wake word)", "pico", true)
        field("ElevenLabs API key (voice)", "eleven", true)
        field("ElevenLabs voice ID", "voice")
        field("Speech language: am-ET or en-US", "lang")

        root.addView(button("SAVE") { save() })
        root.addView(button("ALLOW SCREEN VIEWING") {
            startActivityForResult(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent(), reqScreen)
        })
        root.addView(button("UNRESTRICTED BATTERY (IMPORTANT)") {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        })
        root.addView(button("START VISION") { startVision() })

        setContentView(ScrollView(this).apply { setBackgroundColor(bg); addView(root) })
    }

    private fun field(label: String, key: String, secret: Boolean = false) {
        root.addView(TextView(this).apply { text = label; setTextColor(cyan); textSize = 12f })
        val e = EditText(this).apply {
            setText(prefs.getString(key, ""))
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#06202C"))
            if (secret) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        root.addView(e)
        fields[key] = e
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        setTextColor(cyan)
        textSize = 12f
        background = GradientDrawable().apply { setStroke(2, cyan); cornerRadius = 24f; setColor(Color.TRANSPARENT) }
        setOnClickListener { action() }
    }

    private fun startVision() {
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    private fun save() {
        prefs.edit().apply { fields.forEach { (k, v) -> putString(k, v.text.toString().trim()) } }.apply()
        status.text = "Saved"
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            save()
            startForegroundService(Intent(this, JarvisService::class.java))
            status.text = "Vision is online. Say 'Vision'"
        } else {
            status.text = "Microphone permission is required"
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == reqScreen && resultCode == RESULT_OK && data != null) {
            ScreenGrabber.resultCode = resultCode
            ScreenGrabber.data = data
            status.text = "Screen viewing allowed"
        }
    }
}
