package com.example.chessoverlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.hypot

/** Полноэкранный прозрачный слой, рисует стрелку хода в экранных координатах. */
class ArrowView(ctx: Context) : View(ctx) {
    var has = false
        private set
    private var x1 = 0f
    private var y1 = 0f
    private var x2 = 0f
    private var y2 = 0f
    private var cell = 0f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xE6FF5A00.toInt()
        style = Paint.Style.FILL
    }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xE6FF5A00.toInt()
        style = Paint.Style.STROKE
    }

    fun setArrow(ax: Float, ay: Float, bx: Float, by: Float, cellSize: Float) {
        x1 = ax; y1 = ay; x2 = bx; y2 = by; cell = cellSize
        has = true
        invalidate()
    }

    fun clear() {
        has = false
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        if (!has) return
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        c.save()
        c.translate(-loc[0].toFloat(), -loc[1].toFloat())

        ring.strokeWidth = cell * 0.08f
        c.drawCircle(x1, y1, cell * 0.40f, ring)

        val dx = x2 - x1
        val dy = y2 - y1
        val len = hypot(dx, dy)
        if (len > 1f) {
            val ux = dx / len
            val uy = dy / len
            val nx = -uy
            val ny = ux
            val sx = x1 + ux * cell * 0.40f
            val sy = y1 + uy * cell * 0.40f
            val headLen = cell * 0.42f
            val hx = x2 - ux * headLen
            val hy = y2 - uy * headLen
            val w = cell * 0.07f
            val hw = cell * 0.24f
            val path = Path().apply {
                moveTo(sx + nx * w, sy + ny * w)
                lineTo(hx + nx * w, hy + ny * w)
                lineTo(hx + nx * hw, hy + ny * hw)
                lineTo(x2, y2)
                lineTo(hx - nx * hw, hy - ny * hw)
                lineTo(hx - nx * w, hy - ny * w)
                lineTo(sx - nx * w, sy - ny * w)
                close()
            }
            c.drawPath(path, fill)
        }
        c.restore()
    }
}
