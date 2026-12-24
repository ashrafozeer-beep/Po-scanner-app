package com.poscanner

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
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
            val i = Intent(this, OverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i) else startService(i)
            statusText.text = "Scan button active"
        }
        stopBtn.setOnClickListener {
            stopService(Intent(this, OverlayService::class.java))
            statusText.text = "Stopped"
        }
    }
}
