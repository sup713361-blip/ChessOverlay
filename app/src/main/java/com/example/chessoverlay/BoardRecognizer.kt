package com.example.chessoverlay

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max

/** grid[row][col] — экранные клетки: заглавная = белая фигура, строчная = чёрная, ' ' = пусто. */
/** moverBlack: 1 — последним ходил чёрный, 0 — белый, -1 — неизвестно (по подсветке последнего хода). */
class BoardResult(val x0: Float, val y0: Float, val side: Float, val grid: Array<CharArray>, val moverBlack: Int)

private class CellInfo(val darkFrac: Float, val silCount: Int, val blackRatio: Float, val vec: FloatArray)

/**
 * Распознавание доски Chess.com (зелёная тема, стандартные фигуры).
 * Шаблоны силуэтов берутся из эталонного скриншота начальной позиции (assets/ref_start.png).
 */
class BoardRecognizer(ref: Bitmap) {
    private val tpl = HashMap<Char, FloatArray>()

    init {
        val w = ref.width
        val h = ref.height
        val px = IntArray(w * h)
        ref.getPixels(px, 0, w, 0, 0, w, h)
        val rect = findBoard(px, w, h) ?: throw IllegalStateException("Эталонная доска не найдена")
        val back = "rnbqkbnr"
        val sums = HashMap<Char, FloatArray>()
        val counts = HashMap<Char, Int>()
        for (r in intArrayOf(0, 1, 6, 7)) {
            for (c in 0 until 8) {
                val cell = analyzeCell(px, w, h, rect, r, c)
                val t = when (r) {
                    1, 6 -> 'p'
                    else -> back[c]
                }
                val s = sums.getOrPut(t) { FloatArray(M * M) }
                for (i in 0 until M * M) s[i] += cell.vec[i]
                counts[t] = (counts[t] ?: 0) + 1
            }
        }
        for ((k, s) in sums) {
            val n = counts[k]!!
            for (i in s.indices) s[i] /= n
            tpl[k] = s
        }
    }

    fun recognize(px: IntArray, w: Int, h: Int): BoardResult? {
        val rect = findBoard(px, w, h) ?: return null
        if (rect[2] < 200f) return null
        val grid = Array(8) { CharArray(8) { ' ' } }
        for (r in 0 until 8) {
            for (c in 0 until 8) {
                val cell = analyzeCell(px, w, h, rect, r, c)
                if (cell.darkFrac > 0.012f && cell.silCount > 100) {
                    val type = classify(cell.vec)
                    grid[r][c] = if (cell.blackRatio > 0.65f) type else type.uppercaseChar()
                }
            }
        }
        var hlTotal = 0
        var whiteOcc = 0
        var blackOcc = 0
        for (r in 0 until 8) {
            for (c in 0 until 8) {
                if (isHighlight(px, w, h, rect, r, c)) {
                    hlTotal++
                    val ch = grid[r][c]
                    if (ch.isUpperCase()) whiteOcc++ else if (ch.isLowerCase()) blackOcc++
                }
            }
        }
        val mover = if (hlTotal >= 2) {
            if (blackOcc > 0 && whiteOcc == 0) 1 else if (whiteOcc > 0 && blackOcc == 0) 0 else -1
        } else -1
        return BoardResult(rect[0], rect[1], rect[2], grid, mover)
    }

    /** Подсветка последнего хода: цвет фона в углах клетки (там фигур и подписей нет). */
    private fun isHighlight(px: IntArray, w: Int, h: Int, rect: FloatArray, r: Int, c: Int): Boolean {
        val s = rect[2] / 8f
        val xs = Math.round(rect[0] + c * s)
        val xe = Math.round(rect[0] + (c + 1) * s)
        val ys = Math.round(rect[1] + r * s)
        val ye = Math.round(rect[1] + (r + 1) * s)
        val p = max(3, (s * 0.06f).toInt())
        val off = max(3, (s * 0.03f).toInt())
        var sr = 0
        var sg = 0
        var sb = 0
        var n = 0
        fun acc(x0: Int, y0: Int) {
            for (y in y0 until y0 + p) {
                for (x in x0 until x0 + p) {
                    if (x in 0 until w && y in 0 until h) {
                        val q = px[y * w + x]
                        sr += (q shr 16) and 255
                        sg += (q shr 8) and 255
                        sb += q and 255
                        n++
                    }
                }
            }
        }
        acc(xe - off - p, ys + off)
        acc(xs + off, ye - off - p)
        if (n == 0) return false
        val ar = sr / n
        val ag = sg / n
        val ab = sb / n
        return (abs(ar - 246) < 22 && abs(ag - 246) < 22 && abs(ab - 131) < 22) ||
            (abs(ar - 187) < 22 && abs(ag - 203) < 22 && abs(ab - 69) < 22)
    }

    private fun classify(v: FloatArray): Char {
        var best = 'p'
        var bestD = Float.MAX_VALUE
        for ((k, t) in tpl) {
            var dMin = Float.MAX_VALUE
            for (di in -1..1) {
                for (dj in -1..1) {
                    var d = 0f
                    for (y in 0 until M) {
                        for (x in 0 until M) {
                            val ty = y + di
                            val tx = x + dj
                            val tv = if (ty in 0 until M && tx in 0 until M) t[ty * M + tx] else 0f
                            val diff = v[y * M + x] - tv
                            d += diff * diff
                        }
                    }
                    if (d < dMin) dMin = d
                }
            }
            if (dMin < bestD) {
                bestD = dMin
                best = k
            }
        }
        return best
    }

    private fun near(p: Int): Boolean {
        val r = (p shr 16) and 255
        val g = (p shr 8) and 255
        val b = p and 255
        return (abs(r - 238) < 14 && abs(g - 238) < 14 && abs(b - 210) < 14) ||
            (abs(r - 118) < 14 && abs(g - 150) < 14 && abs(b - 86) < 14)
    }

    private fun longestRun(cnt: IntArray, thr: Float): IntArray? {
        var bs = -1
        var be = -1
        var s = -1
        var p = -1
        for (i in cnt.indices) {
            if (cnt[i] > thr) {
                if (s < 0) {
                    s = i
                } else if (i - p > 8) {
                    if (bs < 0 || p - s > be - bs) {
                        bs = s
                        be = p
                    }
                    s = i
                }
                p = i
            }
        }
        if (s >= 0 && (bs < 0 || p - s > be - bs)) {
            bs = s
            be = p
        }
        return if (bs < 0) null else intArrayOf(bs, be)
    }

    /** Возвращает [x0, y0, side] или null. */
    private fun findBoard(px: IntArray, w: Int, h: Int): FloatArray? {
        val rows = IntArray(h)
        for (y in 0 until h) {
            var n = 0
            val o = y * w
            for (x in 0 until w) if (near(px[o + x])) n++
            rows[y] = n
        }
        val rMax = rows.maxOrNull() ?: 0
        if (rMax == 0) return null
        val yr = longestRun(rows, 0.12f * rMax) ?: return null
        val cols = IntArray(w)
        for (y in yr[0]..yr[1]) {
            val o = y * w
            for (x in 0 until w) if (near(px[o + x])) cols[x]++
        }
        val cMax = cols.maxOrNull() ?: 0
        if (cMax == 0) return null
        val xr = longestRun(cols, 0.12f * cMax) ?: return null
        val side = ((xr[1] - xr[0] + 1) + (yr[1] - yr[0] + 1)) / 2f
        return floatArrayOf(xr[0].toFloat(), yr[0].toFloat(), side)
    }

    private fun analyzeCell(px: IntArray, w: Int, h: Int, rect: FloatArray, r: Int, c: Int): CellInfo {
        val s = rect[2] / 8f
        val xs = Math.round(rect[0] + c * s)
        val xe = Math.round(rect[0] + (c + 1) * s)
        val ys = Math.round(rect[1] + r * s)
        val ye = Math.round(rect[1] + (r + 1) * s)
        val cw = max(1, xe - xs)
        val ch = max(1, ye - ys)
        val cnt = IntArray(N * N)
        val tot = IntArray(N * N)
        var darkAll = 0
        for (y in ys until ye) {
            if (y < 0 || y >= h) continue
            val sy = (y - ys) * N / ch
            for (x in xs until xe) {
                if (x < 0 || x >= w) continue
                val p = px[y * w + x]
                val mx = max(max((p shr 16) and 255, (p shr 8) and 255), p and 255)
                val idx = sy * N + (x - xs) * N / cw
                tot[idx]++
                if (mx < 125) {
                    cnt[idx]++
                    darkAll++
                }
            }
        }
        val d = BooleanArray(N * N) { tot[it] > 0 && cnt[it] * 4 > tot[it] }
        // заливка фона от границ; всё, что не достигнуто — силуэт фигуры
        val reach = BooleanArray(N * N)
        val stack = IntArray(N * N)
        var sp = 0
        fun seed(i: Int) {
            if (!d[i] && !reach[i]) {
                reach[i] = true
                stack[sp++] = i
            }
        }
        for (k in 0 until N) {
            seed(k)
            seed((N - 1) * N + k)
            seed(k * N)
            seed(k * N + N - 1)
        }
        while (sp > 0) {
            val i = stack[--sp]
            val y = i / N
            val x = i % N
            if (y > 0) seed(i - N)
            if (y < N - 1) seed(i + N)
            if (x > 0) seed(i - 1)
            if (x < N - 1) seed(i + 1)
        }
        var silCount = 0
        var darkInSil = 0
        for (i in 0 until N * N) {
            if (!reach[i]) {
                silCount++
                if (d[i]) darkInSil++
            }
        }
        val vec = FloatArray(M * M)
        for (my in 0 until M) {
            for (mx in 0 until M) {
                var sum = 0
                for (dy in 0..1) for (dx in 0..1) if (!reach[(2 * my + dy) * N + 2 * mx + dx]) sum++
                vec[my * M + mx] = sum / 4f
            }
        }
        val frac = darkAll.toFloat() / (cw * ch)
        val ratio = if (silCount > 0) darkInSil.toFloat() / silCount else 0f
        return CellInfo(frac, silCount, ratio, vec)
    }

    companion object {
        private const val N = 48
        private const val M = 24
    }
}
