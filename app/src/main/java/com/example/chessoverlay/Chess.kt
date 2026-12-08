package com.example.chessoverlay

object Chess {
    /** Игрок — тот, чьих фигур больше в нижней половине экранной доски. */
    fun detectUserWhite(grid: Array<CharArray>): Boolean {
        var w = 0
        var b = 0
        for (r in 4..7) for (c in 0 until 8) {
            val ch = grid[r][c]
            if (ch.isUpperCase()) w++ else if (ch.isLowerCase()) b++
        }
        return w >= b
    }

    /** Экранная клетка (row, col) для поля file 0..7 (a..h), rank 1..8. Игрок всегда снизу. */
    fun cellOf(file: Int, rank: Int, userWhite: Boolean): IntArray =
        if (userWhite) intArrayOf(8 - rank, file) else intArrayOf(rank - 1, 7 - file)

    fun toFen(grid: Array<CharArray>, userWhite: Boolean): String? {
        fun at(file: Int, rank: Int): Char {
            val rc = cellOf(file, rank, userWhite)
            return grid[rc[0]][rc[1]]
        }
        var wk = 0
        var bk = 0
        val sb = StringBuilder()
        for (rank in 8 downTo 1) {
            var empty = 0
            for (file in 0..7) {
                val ch = at(file, rank)
                if (ch == ' ') {
                    empty++
                } else {
                    if (empty > 0) {
                        sb.append(empty)
                        empty = 0
                    }
                    sb.append(ch)
                    if (ch == 'K') wk++
                    if (ch == 'k') bk++
                    if ((ch == 'P' || ch == 'p') && (rank == 1 || rank == 8)) return null
                }
            }
            if (empty > 0) sb.append(empty)
            if (rank > 1) sb.append('/')
        }
        if (wk != 1 || bk != 1) return null
        val cs = StringBuilder()
        if (at(4, 1) == 'K' && at(7, 1) == 'R') cs.append('K')
        if (at(4, 1) == 'K' && at(0, 1) == 'R') cs.append('Q')
        if (at(4, 8) == 'k' && at(7, 8) == 'r') cs.append('k')
        if (at(4, 8) == 'k' && at(0, 8) == 'r') cs.append('q')
        val castle = if (cs.isEmpty()) "-" else cs.toString()
        return "$sb ${if (userWhite) 'w' else 'b'} $castle - 0 1"
    }

    private fun attacked(b: Array<CharArray>, f: Int, r: Int, byWhite: Boolean): Boolean {
        fun piece(c: Char) = if (byWhite) c.uppercaseChar() else c.lowercaseChar()
        fun at(ff: Int, rr: Int): Char = if (ff in 0..7 && rr in 0..7) b[rr][ff] else '?'
        val pr = if (byWhite) r - 1 else r + 1
        for (df in intArrayOf(-1, 1)) if (at(f + df, pr) == piece('p')) return true
        val kn = arrayOf(
            intArrayOf(1, 2), intArrayOf(2, 1), intArrayOf(-1, 2), intArrayOf(-2, 1),
            intArrayOf(1, -2), intArrayOf(2, -1), intArrayOf(-1, -2), intArrayOf(-2, -1)
        )
        for (o in kn) if (at(f + o[0], r + o[1]) == piece('n')) return true
        for (df in -1..1) for (dr in -1..1) {
            if ((df != 0 || dr != 0) && at(f + df, r + dr) == piece('k')) return true
        }
        for (df in -1..1) for (dr in -1..1) {
            if (df == 0 && dr == 0) continue
            val diag = df != 0 && dr != 0
            var x = f + df
            var y = r + dr
            while (x in 0..7 && y in 0..7) {
                val ch = b[y][x]
                if (ch != ' ') {
                    if (ch == piece('q') || ch == piece(if (diag) 'b' else 'r')) return true
                    break
                }
                x += df
                y += dr
            }
        }
        return false
    }

    /**
     * Позиция правдоподобна: сторона, которая НЕ ходит (соперник игрока), не находится под шахом,
     * и количество фигур разумное. Иначе Stockfish может упасть на такой позиции.
     */
    fun isPlausible(grid: Array<CharArray>, userWhite: Boolean): Boolean {
        val b = Array(8) { rank0 ->
            CharArray(8) { file ->
                val rc = cellOf(file, rank0 + 1, userWhite)
                grid[rc[0]][rc[1]]
            }
        }
        var wp = 0; var bp = 0; var wn = 0; var bn = 0
        var kf = -1; var kr = -1
        for (r in 0..7) for (f in 0..7) {
            val ch = b[r][f]
            if (ch == ' ') continue
            if (ch.isUpperCase()) wn++ else bn++
            if (ch == 'P') wp++
            if (ch == 'p') bp++
            val oppKing = if (userWhite) 'k' else 'K'
            if (ch == oppKing) { kf = f; kr = r }
        }
        if (wp > 8 || bp > 8 || wn > 16 || bn > 16 || kf < 0) return false
        return !attacked(b, kf, kr, userWhite)
    }
}
