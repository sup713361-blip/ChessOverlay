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
}
