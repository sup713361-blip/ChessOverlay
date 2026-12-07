package com.example.chessoverlay

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView

class OverlayService : Service() {
    private lateinit var windowManager: WindowManager
    private var overlay: TextView? = null

    override fun onCreate() {
        super.onCreate()

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val notification = android.app.Notification.Builder(this, "chess_overlay")
            .setContentTitle("Chess Overlay")
            .setContentText("Плавающая стрелка активна")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .build()

        val channel = android.app.NotificationChannel(
            "chess_overlay",
            "Chess Overlay",
            android.app.NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(android.app.NotificationManager::class.java)
            .createNotificationChannel(channel)

        startForeground(1, notification)

        overlay = TextView(this).apply {
            text = "♟  →"
            textSize = 32f
            setTextColor(Color.YELLOW)
            setBackgroundColor(0x99000000.toInt())
            setPadding(24, 16, 24, 16)
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 200
        }

        windowManager.addView(overlay, params)
    }

    override fun onDestroy() {
        overlay?.let { windowManager.removeView(it) }
        overlay = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
