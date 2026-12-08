package com.example.chessoverlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class OverlayService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    private var held: Image? = null

    @Volatile
    private var heldStamp = 0L
    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var vdisplay: VirtualDisplay? = null
    private var readerThread: HandlerThread? = null
    private val worker = Executors.newSingleThreadExecutor()

    @Volatile
    private var engine: Engine? = null

    @Volatile
    private var recognizer: BoardRecognizer? = null
    private lateinit var wm: WindowManager
    private var arrow: ArrowView? = null
    private var panel: LinearLayout? = null
    private var statusView: TextView? = null
    private var autoChip: TextView? = null
    private var sideChip: TextView? = null
    private val busy = AtomicBoolean(false)

    @Volatile
    private var auto = false

    @Volatile
    private var sideMode = 0 // 0 авто, 1 белые, 2 чёрные

    @Volatile
    private var lastFen: String? = null
    private var started = false

    private val autoTick = object : Runnable {
        override fun run() {
            if (!auto) return
            analyze(true)
            main.postDelayed(this, 1500)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat()
        if (intent == null || started) return START_NOT_STICKY
        started = true
        wm = getSystemService(WINDOW_SERVICE) as WindowManager

        val code = intent.getIntExtra("code", 0)
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra("data", Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra("data")
        }
        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            setupCapture(code, data)
        } catch (e: Exception) {
            Toast.makeText(this, "Не удалось начать захват экрана: ${e.message}", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }
        setupOverlay()
        initEngine()
        return START_NOT_STICKY
    }

    private fun startForegroundCompat() {
        val channelId = "chess_overlay"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(channelId, "Chess Overlay", NotificationManager.IMPORTANCE_LOW)
        )
        val n = Notification.Builder(this, channelId)
            .setContentTitle("Chess Overlay")
            .setContentText("Помощник работает")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, n)
        }
    }

    private fun screenSize(): IntArray {
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.maximumWindowMetrics.bounds
            intArrayOf(b.width(), b.height())
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            intArrayOf(dm.widthPixels, dm.heightPixels)
        }
    }

    private fun setupCapture(code: Int, data: Intent) {
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val p = mpm.getMediaProjection(code, data)
        p.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                main.post { stopSelf() }
            }
        }, main)
        projection = p

        val size = screenSize()
        val w = size[0]
        val h = size[1]
        val ht = HandlerThread("capture").also { it.start() }
        readerThread = ht
        val ir = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3)
        ir.setOnImageAvailableListener({ r ->
            val img = try {
                r.acquireLatestImage()
            } catch (e: Exception) {
                null
            }
            if (img != null) {
                synchronized(lock) {
                    held?.close()
                    held = img
                    heldStamp = SystemClock.elapsedRealtime()
                }
            }
        }, Handler(ht.looper))
        reader = ir
        vdisplay = p.createVirtualDisplay(
            "chessCapture", w, h, resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, ir.surface, null, null
        )
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun chip(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 13f
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(6), dp(10), dp(6))
        background = GradientDrawable().apply {
            setColor(0xFF3D6B2E.toInt())
            cornerRadius = dp(14).toFloat()
        }
        setOnClickListener { onClick() }
    }

    private fun setupOverlay() {
        // 1) полноэкранный слой для стрелки (не принимает касания)
        val av = ArrowView(this)
        val ap = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        if (Build.VERSION.SDK_INT >= 28) {
            ap.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        wm.addView(av, ap)
        arrow = av

        // 2) маленькая панель управления
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun lp() = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { rightMargin = dp(6) }

        row.addView(chip("▶") { analyze(false) }, lp())
        autoChip = chip("Авто: выкл") {
            auto = !auto
            autoChip?.text = if (auto) "Авто: вкл" else "Авто: выкл"
            main.removeCallbacks(autoTick)
            if (auto) main.post(autoTick)
        }
        row.addView(autoChip, lp())
        sideChip = chip("Я: авто") {
            sideMode = (sideMode + 1) % 3
            sideChip?.text = when (sideMode) {
                1 -> "Я: белые"
                2 -> "Я: чёрные"
                else -> "Я: авто"
            }
            lastFen = null
        }
        row.addView(sideChip, lp())
        row.addView(chip("✕") { stopSelf() }, lp())

        val st = TextView(this).apply {
            text = "Загрузка…"
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(dp(4), dp(8), dp(4), dp(2))
        }
        statusView = st

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(6))
            background = GradientDrawable().apply {
                setColor(0xCC202020.toInt())
                cornerRadius = dp(14).toFloat()
            }
            addView(row)
            addView(st)
        }
        val bp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(8)
            y = dp(48)
        }
        var sx = 0f
        var sy = 0f
        var ox = 0
        var oy = 0
        st.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX; sy = e.rawY; ox = bp.x; oy = bp.y
                }
                MotionEvent.ACTION_MOVE -> {
                    bp.x = ox + (e.rawX - sx).toInt()
                    bp.y = oy + (e.rawY - sy).toInt()
                    wm.updateViewLayout(box, bp)
                }
            }
            true
        }
        wm.addView(box, bp)
        panel = box
    }

    private fun setStatus(t: String) {
        main.post { statusView?.text = t }
    }

    private fun initEngine() {
        worker.execute {
            try {
                val bmp = assets.open("ref_start.png").use { BitmapFactory.decodeStream(it) }
                recognizer = BoardRecognizer(bmp)
            } catch (e: Exception) {
                setStatus("Ошибка шаблонов: ${e.message}")
                return@execute
            }
            val e = Engine(applicationInfo.nativeLibraryDir + "/libstockfish.so")
            if (e.start()) {
                engine = e
                setStatus("Готов. Нажми ▶")
            } else {
                setStatus("Не удалось запустить Stockfish")
            }
        }
    }

    private fun grabFrame(): Triple<IntArray, Int, Int>? {
        synchronized(lock) {
            val img = held ?: return null
            val plane = img.planes[0]
            val buf = plane.buffer
            val bw = plane.rowStride / plane.pixelStride
            val w = img.width
            val h = img.height
            val bmp = Bitmap.createBitmap(bw, h, Bitmap.Config.ARGB_8888)
            buf.rewind()
            bmp.copyPixelsFromBuffer(buf)
            val full = IntArray(bw * h)
            bmp.getPixels(full, 0, bw, 0, 0, bw, h)
            bmp.recycle()
            if (bw == w) return Triple(full, w, h)
            val out = IntArray(w * h)
            for (y in 0 until h) System.arraycopy(full, y * bw, out, y * w, w)
            return Triple(out, w, h)
        }
    }

    /** Сохраняет кадр, который видит приложение, в Галерею — для отладки. */
    private fun saveDebug(frame: Triple<IntArray, Int, Int>) {
        try {
            val bmp = Bitmap.createBitmap(frame.second, frame.third, Bitmap.Config.ARGB_8888)
            bmp.setPixels(frame.first, 0, frame.second, 0, 0, frame.second, frame.third)
            val cv = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "chess_debug_${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ChessOverlay")
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: return
            contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
        } catch (_: Exception) {
        }
    }

    private fun analyze(fromAuto: Boolean) {
        if (engine == null || recognizer == null) {
            setStatus("Ещё загружается…")
            return
        }
        if (!busy.compareAndSet(false, true)) return
        val a = arrow!!
        val stamp = heldStamp
        val had = a.has
        // на время снимка прячем стрелку, чтобы она не попала в распознавание
        if (had) a.visibility = View.INVISIBLE
        worker.execute {
            try {
                if (had) {
                    val t0 = SystemClock.elapsedRealtime()
                    while (heldStamp == stamp && SystemClock.elapsedRealtime() - t0 < 400) Thread.sleep(20)
                    Thread.sleep(40)
                }
                val frame = grabFrame()
                main.post { a.visibility = View.VISIBLE }
                if (frame == null) {
                    setStatus("Нет кадра экрана")
                    return@execute
                }
                val res = recognizer!!.recognize(frame.first, frame.second, frame.third)
                if (res == null) {
                    main.post { a.clear() }
                    if (!fromAuto) {
                        saveDebug(frame)
                        setStatus("Доска не найдена (кадр ${frame.second}×${frame.third}). Снимок сохранён в Галерее: Pictures/ChessOverlay")
                    } else {
                        setStatus("Доска не найдена")
                    }
                    return@execute
                }
                val userWhite = when (sideMode) {
                    1 -> true
                    2 -> false
                    else -> Chess.detectUserWhite(res.grid)
                }
                val whiteToMove = when (res.moverBlack) {
                    1 -> true
                    0 -> false
                    else -> userWhite
                }
                if (whiteToMove != userWhite) {
                    lastFen = null
                    main.post { a.clear() }
                    setStatus("Ход соперника…")
                    return@execute
                }
                val fen = Chess.toFen(res.grid, userWhite)
                if (fen == null || !Chess.isPlausible(res.grid, userWhite)) {
                    main.post { a.clear() }
                    setStatus("Позиция не распознана, жду…")
                    return@execute
                }
                if (fromAuto && fen == lastFen) return@execute
                lastFen = fen
                main.post { a.clear() }
                setStatus("Думаю…")
                var r = engine!!.analyze(fen, 900)
                if (r.error != null) {
                    setStatus("Перезапуск движка…")
                    engine?.stop()
                    val e2 = Engine(applicationInfo.nativeLibraryDir + "/libstockfish.so")
                    if (e2.start()) {
                        engine = e2
                        r = e2.analyze(fen, 900)
                    }
                }
                if (r.error != null) {
                    lastFen = null
                    setStatus("Сбой Stockfish: ${r.error}")
                    return@execute
                }
                val mv = r.best
                if (mv == null) {
                    setStatus("Нет ходов (мат/пат)")
                    return@execute
                }
                val f1 = mv[0] - 'a'
                val r1 = mv[1] - '0'
                val f2 = mv[2] - 'a'
                val r2 = mv[3] - '0'
                val cs = res.side / 8f
                val c1 = Chess.cellOf(f1, r1, userWhite)
                val c2 = Chess.cellOf(f2, r2, userWhite)
                val ax = res.x0 + (c1[1] + 0.5f) * cs
                val ay = res.y0 + (c1[0] + 0.5f) * cs
                val bx = res.x0 + (c2[1] + 0.5f) * cs
                val by = res.y0 + (c2[0] + 0.5f) * cs
                main.post { a.setArrow(ax, ay, bx, by, cs) }
                val side = if (userWhite) "белые" else "чёрные"
                setStatus("${mv.substring(0, 2)} → ${mv.substring(2)}   ${r.score}  ($side)")
            } catch (e: Exception) {
                setStatus("Ошибка: ${e.message}")
            } finally {
                busy.set(false)
            }
        }
    }

    override fun onDestroy() {
        auto = false
        main.removeCallbacks(autoTick)
        try { arrow?.let { wm.removeView(it) } } catch (_: Exception) {}
        try { panel?.let { wm.removeView(it) } } catch (_: Exception) {}
        arrow = null
        panel = null
        try { vdisplay?.release() } catch (_: Exception) {}
        try { reader?.close() } catch (_: Exception) {}
        synchronized(lock) {
            try { held?.close() } catch (_: Exception) {}
            held = null
        }
        try { projection?.stop() } catch (_: Exception) {}
        readerThread?.quitSafely()
        engine?.stop()
        worker.shutdownNow()
        super.onDestroy()
    }
}
