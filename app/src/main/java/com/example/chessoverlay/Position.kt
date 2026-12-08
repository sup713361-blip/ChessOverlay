package com.example.chessoverlay

class Move(val from: Int, val to: Int, val promo: Char = ' ') {
    fun uci(): String = sq(from) + sq(to) + (if (promo != ' ') promo.toString() else "")

    companion object {
        fun sq(i: Int): String = "${'a' + i % 8}${'1' + i / 8}"
    }
}

/** Правила шахмат: индекс клетки = rank*8 + file (a1 = 0, h8 = 63). Заглавные — белые. */
class Position(
    val b: CharArray,
    val whiteToMove: Boolean,
    val castle: Int, // 1 = K, 2 = Q, 4 = k, 8 = q
    val ep: Int
) {
    companion object {
        fun start(): Position {
            val b = CharArray(64) { ' ' }
            val back = "RNBQKBNR"
            for (f in 0..7) {
                b[f] = back[f]
                b[8 + f] = 'P'
                b[48 + f] = 'p'
                b[56 + f] = back[f].lowercaseChar()
            }
            return Position(b, true, 15, -1)
        }

        fun fromFen(fen: String): Position {
            val parts = fen.trim().split(" ")
            val b = CharArray(64) { ' ' }
            var rank = 7
            var file = 0
            for (ch in parts[0]) {
                when {
                    ch == '/' -> { rank--; file = 0 }
                    ch.isDigit() -> file += ch - '0'
                    else -> { b[rank * 8 + file] = ch; file++ }
                }
            }
            val white = parts.getOrElse(1) { "w" } == "w"
            var c = 0
            val cs = parts.getOrElse(2) { "-" }
            if ('K' in cs) c = c or 1
            if ('Q' in cs) c = c or 2
            if ('k' in cs) c = c or 4
            if ('q' in cs) c = c or 8
            val eps = parts.getOrElse(3) { "-" }
            val ep = if (eps.length == 2) (eps[0] - 'a') + (eps[1] - '1') * 8 else -1
            return Position(b, white, c, ep)
        }
    }

    fun attacked(sq: Int, byWhite: Boolean): Boolean {
        val f = sq % 8
        val r = sq / 8
        fun piece(c: Char) = if (byWhite) c.uppercaseChar() else c.lowercaseChar()
        fun at(ff: Int, rr: Int): Char = if (ff in 0..7 && rr in 0..7) b[rr * 8 + ff] else '?'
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
                val ch = b[y * 8 + x]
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

    fun inCheck(white: Boolean): Boolean {
        val i = b.indexOf(if (white) 'K' else 'k')
        return i >= 0 && attacked(i, !white)
    }

    private fun pseudo(): List<Move> {
        val out = ArrayList<Move>()
        val white = whiteToMove
        for (sq in 0..63) {
            val c = b[sq]
            if (c == ' ' || c.isUpperCase() != white) continue
            val f = sq % 8
            val r = sq / 8
            when (c.lowercaseChar()) {
                'p' -> {
                    val dir = if (white) 1 else -1
                    val startRank = if (white) 1 else 6
                    val lastRank = if (white) 7 else 0
                    fun add(to: Int) {
                        if (to / 8 == lastRank) for (p in "qrbn") out.add(Move(sq, to, p)) else out.add(Move(sq, to))
                    }
                    val r1 = r + dir
                    if (r1 in 0..7) {
                        if (b[r1 * 8 + f] == ' ') {
                            add(r1 * 8 + f)
                            if (r == startRank && b[(r + 2 * dir) * 8 + f] == ' ') out.add(Move(sq, (r + 2 * dir) * 8 + f))
                        }
                        for (df in intArrayOf(-1, 1)) {
                            val nf = f + df
                            if (nf !in 0..7) continue
                            val t = r1 * 8 + nf
                            val tc = b[t]
                            if ((tc != ' ' && tc.isUpperCase() != white) || (tc == ' ' && t == ep)) add(t)
                        }
                    }
                }
                'n', 'k' -> {
                    val offs = if (c.lowercaseChar() == 'n') arrayOf(
                        intArrayOf(1, 2), intArrayOf(2, 1), intArrayOf(-1, 2), intArrayOf(-2, 1),
                        intArrayOf(1, -2), intArrayOf(2, -1), intArrayOf(-1, -2), intArrayOf(-2, -1)
                    ) else arrayOf(
                        intArrayOf(1, 0), intArrayOf(-1, 0), intArrayOf(0, 1), intArrayOf(0, -1),
                        intArrayOf(1, 1), intArrayOf(1, -1), intArrayOf(-1, 1), intArrayOf(-1, -1)
                    )
                    for (o in offs) {
                        val nf = f + o[0]
                        val nr = r + o[1]
                        if (nf !in 0..7 || nr !in 0..7) continue
                        val t = nr * 8 + nf
                        val tc = b[t]
                        if (tc == ' ' || tc.isUpperCase() != white) out.add(Move(sq, t))
                    }
                    if (c == 'K' && sq == 4) {
                        if (castle and 1 != 0 && b[5] == ' ' && b[6] == ' ' && b[7] == 'R' &&
                            !attacked(4, false) && !attacked(5, false) && !attacked(6, false)
                        ) out.add(Move(4, 6))
                        if (castle and 2 != 0 && b[3] == ' ' && b[2] == ' ' && b[1] == ' ' && b[0] == 'R' &&
                            !attacked(4, false) && !attacked(3, false) && !attacked(2, false)
                        ) out.add(Move(4, 2))
                    }
                    if (c == 'k' && sq == 60) {
                        if (castle and 4 != 0 && b[61] == ' ' && b[62] == ' ' && b[63] == 'r' &&
                            !attacked(60, true) && !attacked(61, true) && !attacked(62, true)
                        ) out.add(Move(60, 62))
                        if (castle and 8 != 0 && b[59] == ' ' && b[58] == ' ' && b[57] == ' ' && b[56] == 'r' &&
                            !attacked(60, true) && !attacked(59, true) && !attacked(58, true)
                        ) out.add(Move(60, 58))
                    }
                }
                else -> {
                    val lc = c.lowercaseChar()
                    for (df in -1..1) for (dr in -1..1) {
                        if (df == 0 && dr == 0) continue
                        val diag = df != 0 && dr != 0
                        if (lc == 'b' && !diag) continue
                        if (lc == 'r' && diag) continue
                        var x = f + df
                        var y = r + dr
                        while (x in 0..7 && y in 0..7) {
                            val t = y * 8 + x
                            val tc = b[t]
                            if (tc == ' ') {
                                out.add(Move(sq, t))
                            } else {
                                if (tc.isUpperCase() != white) out.add(Move(sq, t))
                                break
                            }
                            x += df
                            y += dr
                        }
                    }
                }
            }
        }
        return out
    }

    fun legalMoves(): List<Move> = pseudo().filter { !make(it).inCheck(whiteToMove) }

    fun make(m: Move): Position {
        val nb = b.copyOf()
        val piece = nb[m.from]
        val white = piece.isUpperCase()
        val captured = nb[m.to]
        var nep = -1
        var nc = castle
        nb[m.to] = piece
        nb[m.from] = ' '
        when (piece.lowercaseChar()) {
            'p' -> {
                if (m.to == ep && captured == ' ' && m.from % 8 != m.to % 8) {
                    nb[if (white) m.to - 8 else m.to + 8] = ' '
                }
                if (Math.abs(m.to - m.from) == 16) nep = (m.from + m.to) / 2
                if (m.promo != ' ') nb[m.to] = if (white) m.promo.uppercaseChar() else m.promo.lowercaseChar()
            }
            'k' -> {
                nc = nc and (if (white) 3 else 12).inv()
                if (Math.abs(m.to - m.from) == 2) {
                    if (m.to > m.from) {
                        nb[m.to - 1] = nb[m.to + 1]
                        nb[m.to + 1] = ' '
                    } else {
                        nb[m.to + 1] = nb[m.to - 2]
                        nb[m.to - 2] = ' '
                    }
                }
            }
        }
        for (s in intArrayOf(m.from, m.to)) {
            when (s) {
                0 -> nc = nc and 2.inv()
                7 -> nc = nc and 1.inv()
                56 -> nc = nc and 8.inv()
                63 -> nc = nc and 4.inv()
            }
        }
        return Position(nb, !whiteToMove, nc, nep)
    }
}
