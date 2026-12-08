package com.example.chessoverlay

import org.junit.Assert.assertEquals
import org.junit.Test

class PositionTest {
    private fun perft(p: Position, d: Int): Long {
        if (d == 0) return 1
        var n = 0L
        for (m in p.legalMoves()) n += perft(p.make(m), d - 1)
        return n
    }

    @Test fun startpos() {
        assertEquals(20L, perft(Position.start(), 1))
        assertEquals(400L, perft(Position.start(), 2))
        assertEquals(8902L, perft(Position.start(), 3))
    }

    @Test fun kiwipete() {
        val p = Position.fromFen("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq -")
        assertEquals(48L, perft(p, 1))
        assertEquals(2039L, perft(p, 2))
    }

    @Test fun position3() {
        val p = Position.fromFen("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - -")
        assertEquals(14L, perft(p, 1))
        assertEquals(2812L, perft(p, 3))
    }

    @Test fun position4() {
        val p = Position.fromFen("r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq -")
        assertEquals(6L, perft(p, 1))
        assertEquals(264L, perft(p, 2))
    }
}
