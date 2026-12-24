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
    private var resultCode: Int = 0
    private var resultData: Intent? = null
    private var screenWidth = 0
    private var screenHeight = 0
    private var screenDensity = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.let {
            if (it.hasExtra("resultCode")) resultCode = it.getIntExtra("resultCode", 0)
            if (it.hasExtra("resultData")) {
                resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    it.getParcelableExtra("resultData", Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    it.getParcelableExtra("resultData")
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        // dataSync keeps the floating button alive without crashing
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, buildNotification())
        }
        setupScreenMetrics()
        showFloatingScanButton()
    }

    private fun setupScreenMetrics() {
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(dm)
        screenWidth = dm.widthPixels
        screenHeight = dm.heightPixels
        screenDensity = dm.densityDpi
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
            captureAndAnalyze()
        }
        windowManager.addView(btn, lp)
        scanButton = btn
    }

    private fun captureAndAnalyze() {
        if (resultData == null) {
            Toast.makeText(this, "Restart from app + allow screen capture", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "Capturing chart...", Toast.LENGTH_SHORT).show()

        // On Android 14+, switch foreground service type to mediaProjection right before capture
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                startForeground(1, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } catch (e: Exception) {
                Toast.makeText(this, "Service type switch failed: ${e.message}", Toast.LENGTH_LONG).show()
                return
            }
        }

        startProjection()
    }

    private fun startProjection() {
        try {
            val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjection = mgr.getMediaProjection(resultCode, resultData!!)
            if (mediaProjection == null) {
                Toast.makeText(this, "Projection failed", Toast.LENGTH_SHORT).show()
                return
            }

            imageReader = ImageReader.newInstance(screenWidth, screenHeight, PixelFormat.RGBA_8888, 2)
            virtualDisplay = mediaProjection!!.createVirtualDisplay(
                "POScannerDisplay",
                screenWidth, screenHeight, screenDensity,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader!!.surface, null, null
            )

            Handler(Looper.getMainLooper()).postDelayed({
                grabAndSend()
            }, 300)
        } catch (e: Exception) {
            Toast.makeText(this, "Projection error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun grabAndSend() {
        try {
            val image = imageReader?.acquireLatestImage()
            if (image == null) {
                Toast.makeText(this, "No image captured", Toast.LENGTH_SHORT).show()
                stopProjection()
                return
            }
            val planes = image.planes
            val buffer = planes[0].buffer
            val pixelStride = planes[0].pixelStride
            val rowStride = planes[0].rowStride
            val rowPadding = rowStride - pixelStride * screenWidth

            val bmp = Bitmap.createBitmap(
                screenWidth + rowPadding / pixelStride,
                screenHeight, Bitmap.Config.ARGB_8888
            )
            bmp.copyPixelsFromBuffer(buffer)
            image.close()
            stopProjection()

            // Switch back to dataSync after capture
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    startForeground(1, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                } catch (_: Exception) {}
            }

            val prefs = getSharedPreferences("poscanner", MODE_PRIVATE)
            val apiKey = prefs.getString("apiKey", "") ?: ""
            if (apiKey.isBlank()) {
                Toast.makeText(this, "API key missing", Toast.LENGTH_SHORT).show()
                return
            }

            CoroutineScope(Dispatchers.IO).launch {
                val client = GeminiClient(apiKey)
                val res = client.analyzeChart(bmp)
                withContext(Dispatchers.Main) {
                    showBanner(res.signal, res.confidence, res.reason)
                }
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Capture error: ${e.message}", Toast.LENGTH_LONG).show()
            stopProjection()
        }
    }

    private fun stopProjection() {
        try {
            virtualDisplay?.release()
            imageReader?.close()
            mediaProjection?.stop()
        } catch (_: Exception) {}
        virtualDisplay = null
        imageReader = null
        mediaProjection = null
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
        stopProjection()
    }
}
