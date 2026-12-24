package com.poscanner

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.Toast
import androidx.core.app.NotificationCompat

class OverlayService : Service() {
    private lateinit var windowManager: WindowManager
    private var scanButton: Button? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(1, buildNotification())
        }

        showFloatingScanButton()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel("poscanner", "PO Scanner", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, "poscanner")
            .setContentTitle("PO Scanner running")
            .setContentText("Tap SCAN button on screen")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .build()
    }

    private fun showFloatingScanButton() {
        val btn = Button(this)
        btn.text = "SCAN"
        btn.setBackgroundColor(0xFF38bdf8.toInt())
        btn.setTextColor(0xFF0b1220.toInt())
        btn.textSize = 14f

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.BOTTOM or Gravity.END
        lp.x = 30
        lp.y = 200

        btn.setOnClickListener {
            Toast.makeText(this, "SCAN tapped — ready for capture", Toast.LENGTH_SHORT).show()
        }

        windowManager.addView(btn, lp)
        scanButton = btn
    }

    override fun onDestroy() {
        super.onDestroy()
        scanButton?.let { windowManager.removeView(it) }
    }
}
