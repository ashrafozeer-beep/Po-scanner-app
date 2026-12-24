package com.poscanner

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class OverlayService : Service() {
    private lateinit var windowManager: WindowManager
    private var scanButton: Button? = null
    private var bannerView: LinearLayout? = null
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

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
            val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val intent = mgr.createScreenCaptureIntent()
            startActivity(intent) // Note: handled via broadcast below if needed
        }
        windowManager.addView(btn, lp)
        scanButton = btn
    }

    private fun showBanner(signal: String, confidence: String, reason: String) {
        Handler(Looper.getMainLooper()).post {
            bannerView?.let { windowManager.removeView(it) }
            val isBuy = signal == "BUY"
            val isSell = signal == "SELL"
            val bg = when {
                isBuy -> Color.parseColor("#10b981")
                isSell -> Color.parseColor("#ef4444")
                else -> Color.parseColor("#334155")
            }
            val layout = LinearLayout(this)
            layout.orientation = LinearLayout.VERTICAL
            layout.setBackgroundColor(bg)
            layout.setPadding(40, 30, 40, 30)

            val title = TextView(this)
            title.text = if (signal == "WAIT") "⏳ WAIT" else if (isBuy) "▲ BUY" else "▼ SELL"
            title.setTextColor(Color.WHITE)
            title.textSize = 28f
            title.gravity = Gravity.CENTER

            val sub = TextView(this)
            sub.text = "Confidence: $confidence\n$reason"
            sub.setTextColor(Color.WHITE)
            sub.textSize = 12f
            sub.gravity = Gravity.CENTER

            layout.addView(title)
            layout.addView(sub)

            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            )
            lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            lp.y = 80
            windowManager.addView(layout, lp)
            bannerView = layout

            Handler(Looper.getMainLooper()).postDelayed({
                bannerView?.let { windowManager.removeView(it) }
                bannerView = null
            }, 12000)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scanButton?.let { windowManager.removeView(it) }
        bannerView?.let { windowManager.removeView(it) }
        mediaProjection?.stop()
        virtualDisplay?.release()
        imageReader?.close()
    }
}
