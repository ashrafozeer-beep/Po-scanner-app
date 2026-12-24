package com.poscanner

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    private val REQUEST_MEDIA_PROJECTION = 1001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val apiKeyInput = findViewById<EditText>(R.id.apiKeyInput)
        val saveKeyBtn = findViewById<Button>(R.id.saveKeyBtn)
        val overlayBtn = findViewById<Button>(R.id.overlayBtn)
        val startBtn = findViewById<Button>(R.id.startBtn)
        val stopBtn = findViewById<Button>(R.id.stopBtn)
        val statusText = findViewById<TextView>(R.id.statusText)

        val prefs = getSharedPreferences("poscanner", MODE_PRIVATE)
        apiKeyInput.setText(prefs.getString("apiKey", "") ?: "")

        saveKeyBtn.setOnClickListener {
            prefs.edit().putString("apiKey", apiKeyInput.text.toString().trim()).apply()
            statusText.text = "API key saved"
        }

        overlayBtn.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else statusText.text = "Overlay already allowed"
        }

        startBtn.setOnClickListener {
            val key = prefs.getString("apiKey", "") ?: ""
            if (key.isBlank()) { statusText.text = "Save API key first"; return@setOnClickListener }
            if (!Settings.canDrawOverlays(this)) { statusText.text = "Enable overlay permission first"; return@setOnClickListener }

            // Ask for screen capture permission first
            val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(mgr.createScreenCaptureIntent(), REQUEST_MEDIA_PROJECTION)
            statusText.text = "Accept screen capture prompt..."
        }

        stopBtn.setOnClickListener {
            stopService(Intent(this, OverlayService::class.java))
            statusText.text = "Stopped"
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_MEDIA_PROJECTION) {
            val statusText = findViewById<TextView>(R.id.statusText)
            if (resultCode == Activity.RESULT_OK && data != null) {
                val svcIntent = Intent(this, OverlayService::class.java).apply {
                    putExtra("resultCode", resultCode)
                    putExtra("resultData", data)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(svcIntent) else startService(svcIntent)
                statusText.text = "Scan button active — capture ready"
            } else {
                statusText.text = "Screen capture denied"
            }
        }
    }
}
