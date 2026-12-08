package com.example.chessoverlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

/** Простая шахматная доска для ручного режима. */
class BoardView(ctx: Context) : View(ctx) {
    var pos: Position = Position.start()
    var flipped = false
    var selected = -1
    var targets: List<Int> = emptyList()
    var lastFrom = -1
    var lastTo = -1
    var hintFrom = -1
    var hintTo = -1
    var onTap: ((Int) -> Unit)? = null

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val light = 0xFFEEEED2.toInt()
    private val dark = 0xFF769656.toInt()

    override fun onMeasure(w: Int, h: Int) {
        val s = MeasureSpec.getSize(w)
        setMeasuredDimension(s, s)
    }

    private fun col(sq: Int) = if (flipped) 7 - sq % 8 else sq % 8
    private fun row(sq: Int) = if (flipped) sq / 8 else 7 - sq / 8

    private fun glyph(c: Char): String = when (c.lowercaseChar()) {
        'k' -> "\u265A"
        'q' -> "\u265B"
        'r' -> "\u265C"
        'b' -> "\u265D"
        'n' -> "\u265E"
        else -> "\u265F"
    } + "\uFE0E"

    override fun onDraw(c: Canvas) {
        val cell = width / 8f
        p.style = Paint.Style.FILL
        for (sq in 0..63) {
            val x = col(sq) * cell
            val y = row(sq) * cell
            val isLight = (sq % 8 + sq / 8) % 2 == 1
            p.color = if (isLight) light else dark
            c.drawRect(x, y, x + cell, y + cell, p)
            if (sq == lastFrom || sq == lastTo) {
                p.color = 0x88F5F532.toInt()
                c.drawRect(x, y, x + cell, y + cell, p)
            }
            if (sq == selected) {
                p.color = 0xAAF5F532.toInt()
                c.drawRect(x, y, x + cell, y + cell, p)
            }
        }
        // подписи
        tp.textSize = cell * 0.18f
        tp.style = Paint.Style.FILL
        for (i in 0..7) {
            val fileSq = if (flipped) 7 - i else i
            val rankSq = if (flipped) i else 7 - i
            val bottomLight = (fileSq + (if (flipped) 7 else 0)) % 2 == 1
            tp.color = if (bottomLight) dark else light
            c.drawText("${'a' + fileSq}", i * cell + cell * 0.88f, 8 * cell - cell * 0.06f, tp)
            val leftLight = (rankSq + (if (flipped) 7 else 0)) % 2 == 1
            tp.color = if (leftLight) dark else light
            c.drawText("${'1' + rankSq}", cell * 0.10f, i * cell + cell * 0.22f, tp)
        }
        // фигуры
        tp.textSize = cell * 0.82f
        val fm = tp.fontMetrics
        for (sq in 0..63) {
            val ch = pos.b[sq]
            if (ch == ' ') continue
            val cx = col(sq) * cell + cell / 2
            val cy = row(sq) * cell + cell / 2 - (fm.ascent + fm.descent) / 2
            val g = glyph(ch)
            if (ch.isUpperCase()) {
                tp.style = Paint.Style.STROKE
                tp.strokeWidth = cell * 0.05f
                tp.color = 0xFF000000.toInt()
                c.drawText(g, cx, cy, tp)
                tp.style = Paint.Style.FILL
                tp.color = 0xFFFFFFFF.toInt()
                c.drawText(g, cx, cy, tp)
            } else {
                tp.style = Paint.Style.FILL
                tp.color = 0xFF111111.toInt()
                c.drawText(g, cx, cy, tp)
            }
        }
        // допустимые ходы
        for (t in targets) {
            val cx = col(t) * cell + cell / 2
            val cy = row(t) * cell + cell / 2
            if (pos.b[t] == ' ') {
                p.style = Paint.Style.FILL
                p.color = 0x55000000
                c.drawCircle(cx, cy, cell * 0.16f, p)
            } else {
                p.style = Paint.Style.STROKE
                p.strokeWidth = cell * 0.07f
                p.color = 0x55000000
                c.drawCircle(cx, cy, cell * 0.44f, p)
            }
        }
        // стрелка подсказки
        if (hintFrom >= 0 && hintTo >= 0) drawArrow(c, cell)
    }

    private fun drawArrow(c: Canvas, cell: Float) {
        val x1 = col(hintFrom) * cell + cell / 2
        val y1 = row(hintFrom) * cell + cell / 2
        val x2 = col(hintTo) * cell + cell / 2
        val y2 = row(hintTo) * cell + cell / 2
        p.color = 0xE6FF5A00.toInt()
        p.style = Paint.Style.STROKE
        p.strokeWidth = cell * 0.08f
        c.drawCircle(x1, y1, cell * 0.40f, p)
        val dx = x2 - x1
        val dy = y2 - y1
        val len = hypot(dx, dy)
        if (len < 1f) return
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
        p.style = Paint.Style.FILL
        c.drawPath(path, p)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_UP) {
            val cell = width / 8f
            val colI = (e.x / cell).toInt().coerceIn(0, 7)
            val rowI = (e.y / cell).toInt().coerceIn(0, 7)
            val f = if (flipped) 7 - colI else colI
            val r = if (flipped) rowI else 7 - rowI
            onTap?.invoke(r * 8 + f)
        }
        return true
    }
}
