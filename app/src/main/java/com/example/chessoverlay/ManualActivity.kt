package com.example.chessoverlay

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.Executors

/** Ручной режим: ходы вводятся тапами по доске, Stockfish подсказывает ход за игрока. */
class ManualActivity : Activity() {
    private lateinit var board: BoardView
    private lateinit var status: TextView
    private lateinit var movesText: TextView
    private lateinit var sideBtn: Button
    private lateinit var strengthBtn: Button

    // Сила подсказок: null = максимум (как бот), иначе рейтинг «человека»
    private val levels = listOf<Int?>(1320, 1500, 1700, 1900, 2200, null)
    private var levelIdx = 1
    private fun levelLabel() = levels[levelIdx]?.let { "Сила: $it" } ?: "Сила: макс"

    private var pos = Position.start()
    private val history = ArrayList<Position>()
    private val moves = ArrayList<Move>()
    private var userWhite = true
    private var analysisId = 0

    @Volatile
    private var engine: Engine? = null
    private val exec = Executors.newSingleThreadExecutor()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF262421.toInt())
            setPadding(dp(8), dp(36), dp(8), dp(8))
        }
        status = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 17f
            setPadding(dp(4), dp(4), dp(4), dp(8))
            minLines = 2
        }
        board = BoardView(this)
        board.onTap = { sq -> onSquare(sq) }

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun btn(label: String, click: () -> Unit) = Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 13f
            setOnClickListener { click() }
        }
        val lp = { LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        buttons.addView(btn("Отменить ход") { undo() }, lp())
        buttons.addView(btn("Новая партия") { newGame() }, lp())
        sideBtn = btn("Я: белые") {
            userWhite = !userWhite
            sideBtn.text = if (userWhite) "Я: белые" else "Я: чёрные"
            newGame()
        }
        buttons.addView(sideBtn, lp())
        strengthBtn = btn(levelLabel()) {
            levelIdx = (levelIdx + 1) % levels.size
            strengthBtn.text = levelLabel()
            analysisId++
            refresh()
        }
        buttons.addView(strengthBtn, lp())

        movesText = TextView(this).apply {
            setTextColor(0xFFBBBBBB.toInt())
            textSize = 13f
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.START
            gravity = Gravity.START
            setPadding(dp(4), dp(8), dp(4), 0)
        }

        root.addView(status)
        root.addView(board, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(buttons)
        root.addView(movesText)
        setContentView(root)

        exec.execute {
            val e = Engine(applicationInfo.nativeLibraryDir + "/libstockfish.so")
            if (e.start()) engine = e
        }
        newGame()
    }

    private fun newGame() {
        history.clear()
        moves.clear()
        pos = Position.start()
        board.lastFrom = -1
        board.lastTo = -1
        refresh()
    }

    private fun undo() {
        if (moves.isEmpty()) return
        moves.removeAt(moves.size - 1)
        pos = if (history.isEmpty()) Position.start() else history.removeAt(history.size - 1)
        val lm = moves.lastOrNull()
        board.lastFrom = lm?.from ?: -1
        board.lastTo = lm?.to ?: -1
        refresh()
    }

    private fun onSquare(sq: Int) {
        val ch = pos.b[sq]
        val legal = pos.legalMoves()
        if (board.selected >= 0) {
            val cand = legal.filter { it.from == board.selected && it.to == sq }
            if (cand.size == 1) {
                play(cand[0])
                return
            } else if (cand.size > 1) {
                val names = arrayOf("Ферзь", "Ладья", "Слон", "Конь")
                AlertDialog.Builder(this).setTitle("Превращение пешки")
                    .setItems(names) { _, i ->
                        val pc = "qrbn"[i]
                        cand.firstOrNull { it.promo == pc }?.let { play(it) }
                    }.show()
                return
            }
        }
        if (ch != ' ' && ch.isUpperCase() == pos.whiteToMove) {
            board.selected = sq
            board.targets = legal.filter { it.from == sq }.map { it.to }.distinct()
        } else {
            board.selected = -1
            board.targets = emptyList()
        }
        board.invalidate()
    }

    private fun play(m: Move) {
        history.add(pos)
        moves.add(m)
        pos = pos.make(m)
        board.lastFrom = m.from
        board.lastTo = m.to
        refresh()
    }

    private fun refresh() {
        board.pos = pos
        board.flipped = !userWhite
        board.selected = -1
        board.targets = emptyList()
        board.hintFrom = -1
        board.hintTo = -1
        board.invalidate()

        val sb = StringBuilder()
        moves.forEachIndexed { i, m ->
            if (i % 2 == 0) sb.append("${i / 2 + 1}. ")
            sb.append(m.uci()).append(' ')
        }
        movesText.text = sb.toString()

        analysisId++
        val legal = pos.legalMoves()
        val check = pos.inCheck(pos.whiteToMove)
        if (legal.isEmpty()) {
            status.text = if (check) {
                "Мат. Победили " + (if (pos.whiteToMove) "чёрные" else "белые")
            } else "Пат. Ничья"
            return
        }
        if (pos.whiteToMove != userWhite) {
            status.text = (if (check) "Шах сопернику... " else "") + "Ход соперника: введи его ход на доске"
            return
        }
        status.text = (if (check) "Тебе шах! " else "Твой ход. ") + "Думаю…"
        requestHint(analysisId)
    }

    private fun requestHint(id: Int) {
        val cmd = if (moves.isEmpty()) "position startpos"
        else "position startpos moves " + moves.joinToString(" ") { it.uci() }
        exec.execute {
            var e = engine
            if (e == null) {
                runOnUiThread { if (id == analysisId) status.text = "Движок не запущен" }
                return@execute
            }
            val elo = levels[levelIdx]
            e.setStrength(elo)
            val time = if (elo == null) 1200 else 400
            var r = e.analyzeRaw(cmd, time)
            if (r.error != null) {
                e.stop()
                val e2 = Engine(applicationInfo.nativeLibraryDir + "/libstockfish.so")
                if (e2.start()) {
                    engine = e2
                    e2.setStrength(elo)
                    r = e2.analyzeRaw(cmd, time)
                }
            }
            val res = r
            runOnUiThread {
                if (id != analysisId) return@runOnUiThread
                val mv = res.best
                if (res.error != null) {
                    status.text = "Сбой Stockfish: ${res.error}"
                } else if (mv == null) {
                    status.text = "Нет ходов"
                } else {
                    board.hintFrom = (mv[0] - 'a') + (mv[1] - '1') * 8
                    board.hintTo = (mv[2] - 'a') + (mv[3] - '1') * 8
                    board.invalidate()
                    val promo = if (mv.length > 4) "=" + mv[4].uppercaseChar() else ""
                    status.text = (if (elo == null) "Лучший ход: " else "Ход: ") + "${mv.substring(0, 2)} → ${mv.substring(2, 4)}$promo" + (if (elo == null) "   ${res.score}" else "")
                }
            }
        }
    }

    override fun onDestroy() {
        analysisId++
        engine?.stop()
        exec.shutdownNow()
        super.onDestroy()
    }
}
