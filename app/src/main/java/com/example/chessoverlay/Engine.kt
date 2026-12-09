package com.example.chessoverlay

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.Locale

/** best == null && error == null — нет легальных ходов; error != null — сбой движка. */
class EngineResult(val best: String?, val score: String, val error: String?)

/** Stockfish как внешний процесс (бинарник лежит в nativeLibraryDir как libstockfish.so). */
class Engine(private val path: String) {
    private var proc: Process? = null
    private var out: BufferedWriter? = null
    private var inp: BufferedReader? = null

    fun start(): Boolean {
        return try {
            if (!File(path).exists()) return false
            val p = ProcessBuilder(path).redirectErrorStream(true).start()
            proc = p
            out = BufferedWriter(OutputStreamWriter(p.outputStream))
            inp = BufferedReader(InputStreamReader(p.inputStream))
            send("uci")
            if (!waitFor("uciok")) return false
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
            send("setoption name Threads value $threads")
            send("setoption name Hash value 64")
            send("isready")
            waitFor("readyok")
        } catch (e: Exception) {
            false
        }
    }

    private fun send(cmd: String) {
        out!!.write(cmd)
        out!!.write("\n")
        out!!.flush()
    }

    private fun waitFor(token: String): Boolean {
        while (true) {
            val line = inp!!.readLine() ?: return false
            if (line.startsWith(token)) return true
        }
    }

    private fun exitInfo(): String {
        return try {
            "движок завершился (код ${proc!!.exitValue()})"
        } catch (e: Exception) {
            "нет ответа от движка"
        }
    }

    /** elo == null — полная сила; иначе Stockfish играет как человек примерно такого рейтинга (минимум 1320). */
    @Synchronized
    fun setStrength(elo: Int?) {
        try {
            if (elo == null) {
                send("setoption name UCI_LimitStrength value false")
            } else {
                send("setoption name UCI_LimitStrength value true")
                send("setoption name UCI_Elo value ${elo.coerceIn(1320, 3190)}")
            }
            send("isready")
            waitFor("readyok")
        } catch (_: Exception) {
        }
    }

    fun analyze(fen: String, moveTimeMs: Int): EngineResult = analyzeRaw("position fen $fen", moveTimeMs)

    /** positionCmd — полная UCI-команда, например "position startpos moves e2e4 e7e5". */
    @Synchronized
    fun analyzeRaw(positionCmd: String, moveTimeMs: Int): EngineResult {
        try {
            send(positionCmd)
            send("go movetime $moveTimeMs")
            var score = ""
            while (true) {
                val line = inp!!.readLine() ?: return EngineResult(null, "", exitInfo())
                if (line.startsWith("info") && " score " in line) {
                    val t = line.split(" ")
                    val i = t.indexOf("score")
                    if (i >= 0 && i + 2 < t.size) {
                        val v = t[i + 2].toIntOrNull()
                        if (v != null) {
                            if (t[i + 1] == "cp") score = String.format(Locale.US, "%+.2f", v / 100.0)
                            else if (t[i + 1] == "mate") score = "#$v"
                        }
                    }
                } else if (line.startsWith("bestmove")) {
                    val mv = line.split(" ").getOrNull(1)
                    if (mv == null || mv.length < 4 || mv == "(none)" || mv == "0000") {
                        return EngineResult(null, score, null)
                    }
                    return EngineResult(mv, score, null)
                }
            }
        } catch (e: Exception) {
            return EngineResult(null, "", "${e.javaClass.simpleName}: ${e.message}")
        }
    }

    fun stop() {
        try {
            send("quit")
        } catch (_: Exception) {
        }
        proc?.destroy()
        proc = null
    }
}
