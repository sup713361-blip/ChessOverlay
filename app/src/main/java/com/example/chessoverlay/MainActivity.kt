package com.example.chessoverlay

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 60, 40, 40)
        }

        layout.addView(TextView(this).apply {
            text = "Chess Overlay"
            textSize = 26f
        })
        layout.addView(TextView(this).apply {
            text = "Подсказки лучшего хода (Stockfish) поверх партии с ботом в Chess.com. " +
                "Использовать только против ботов."
            textSize = 14f
            setPadding(0, 16, 0, 24)
        })

        layout.addView(Button(this).apply {
            text = "1. Разрешить отображение поверх окон"
            setOnClickListener {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                )
            }
        })

        layout.addView(Button(this).apply {
            text = "2. Запустить помощник"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(this@MainActivity, "Сначала разреши показ поверх окон", Toast.LENGTH_LONG).show()
                } else {
                    if (Build.VERSION.SDK_INT >= 33 &&
                        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1002)
                    }
                    requestCapture()
                }
            }
        })

        layout.addView(Button(this).apply {
            text = "Остановить"
            setOnClickListener {
                stopService(Intent(this@MainActivity, OverlayService::class.java))
            }
        })

        layout.addView(Button(this).apply {
            text = "Ручной режим (без доступа к экрану)"
            setOnClickListener {
                startActivity(Intent(this@MainActivity, ManualActivity::class.java))
            }
        })

        layout.addView(TextView(this).apply {
            text = "В окне записи экрана выбери «Весь экран». Потом открой Chess.com, начни партию с ботом " +
                "и нажми ▶ на плавающей панели. Панель можно перетащить за строку статуса — " +
                "лучше убрать её с доски."
            textSize = 14f
            setPadding(0, 24, 0, 0)
        })

        setContentView(layout)
    }

    private fun requestCapture() {
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val intent = if (Build.VERSION.SDK_INT >= 34) {
            mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            mpm.createScreenCaptureIntent()
        }
        startActivityForResult(intent, 1001)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1001 && resultCode == RESULT_OK && data != null) {
            val svc = Intent(this, OverlayService::class.java)
                .putExtra("code", resultCode)
                .putExtra("data", data)
            startForegroundService(svc)
            moveTaskToBack(true)
        }
    }
}
