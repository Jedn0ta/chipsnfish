package com.onoseto.chipsnfish.game

import kotlin.math.abs
import kotlin.random.Random

/**
 * A small, complete chess engine: legal moves (castling, en passant, promotion),
 * mate / stalemate / draws, and an alpha-beta search for the computer.
 * Squares 0..63 = a1..h8. Pieces: 1 P, 2 N, 3 B, 4 R, 5 Q, 6 K; white > 0, black < 0.
 */
object Chess {
    const val P = 1; const val N = 2; const val B = 3; const val R = 4; const val Q = 5; const val K = 6

    // a move packed into an Int: from | to << 6 | promo << 12 | flag << 16
    const val F_EP = 1; const val F_CASTLE = 2; const val F_DOUBLE = 4
    fun mv(f: Int, t: Int, promo: Int = 0, flag: Int = 0) = f or (t shl 6) or (promo shl 12) or (flag shl 16)
    fun from(m: Int) = m and 63
    fun to(m: Int) = (m shr 6) and 63
    fun promo(m: Int) = (m shr 12) and 7
    fun flag(m: Int) = (m shr 16) and 7

    fun file(s: Int) = s and 7
    fun rank(s: Int) = s shr 3
    fun sq(f: Int, r: Int) = r * 8 + f
    fun name(s: Int) = "" + ('a' + file(s)) + ('1' + rank(s))

    fun uci(m: Int): String = name(from(m)) + name(to(m)) + when (promo(m)) { N -> "n"; B -> "b"; R -> "r"; Q -> "q"; else -> "" }

    class Pos(
        val b: IntArray = IntArray(64),
        var side: Int = 1,
        var castle: Int = 15,          // 1 white O-O, 2 white O-O-O, 4 black O-O, 8 black O-O-O
        var ep: Int = -1,
        var half: Int = 0,
        var full: Int = 1,
    ) {
        fun copy() = Pos(b.copyOf(), side, castle, ep, half, full)
        /** for repetition: everything but the clocks */
        fun key(): String = b.joinToString(",") + "|" + side + "|" + castle + "|" + ep
    }

    fun start(): Pos {
        val p = Pos()
        val back = intArrayOf(R, N, B, Q, K, B, N, R)
        for (f in 0..7) {
            p.b[sq(f, 0)] = back[f]; p.b[sq(f, 1)] = P
            p.b[sq(f, 7)] = -back[f]; p.b[sq(f, 6)] = -P
        }
        return p
    }

    private val KN = arrayOf(intArrayOf(1, 2), intArrayOf(2, 1), intArrayOf(-1, 2), intArrayOf(-2, 1), intArrayOf(1, -2), intArrayOf(2, -1), intArrayOf(-1, -2), intArrayOf(-2, -1))
    private val KG = arrayOf(intArrayOf(1, 0), intArrayOf(-1, 0), intArrayOf(0, 1), intArrayOf(0, -1), intArrayOf(1, 1), intArrayOf(1, -1), intArrayOf(-1, 1), intArrayOf(-1, -1))
    private val DIAG = arrayOf(intArrayOf(1, 1), intArrayOf(1, -1), intArrayOf(-1, 1), intArrayOf(-1, -1))
    private val ORTH = arrayOf(intArrayOf(1, 0), intArrayOf(-1, 0), intArrayOf(0, 1), intArrayOf(0, -1))

    /** Is square s attacked by side `by`? */
    fun attacked(p: Pos, s: Int, by: Int): Boolean {
        val f = file(s); val r = rank(s)
        // pawns
        val pr = r - by
        if (pr in 0..7) {
            if (f > 0 && p.b[sq(f - 1, pr)] == by * P) return true
            if (f < 7 && p.b[sq(f + 1, pr)] == by * P) return true
        }
        for (d in KN) { val x = f + d[0]; val y = r + d[1]; if (x in 0..7 && y in 0..7 && p.b[sq(x, y)] == by * N) return true }
        for (d in KG) { val x = f + d[0]; val y = r + d[1]; if (x in 0..7 && y in 0..7 && p.b[sq(x, y)] == by * K) return true }
        for (d in DIAG) {
            var x = f + d[0]; var y = r + d[1]
            while (x in 0..7 && y in 0..7) {
                val q = p.b[sq(x, y)]
                if (q != 0) { if (q == by * B || q == by * Q) return true; break }
                x += d[0]; y += d[1]
            }
        }
        for (d in ORTH) {
            var x = f + d[0]; var y = r + d[1]
            while (x in 0..7 && y in 0..7) {
                val q = p.b[sq(x, y)]
                if (q != 0) { if (q == by * R || q == by * Q) return true; break }
                x += d[0]; y += d[1]
            }
        }
        return false
    }

    fun kingSq(p: Pos, side: Int): Int { for (i in 0..63) if (p.b[i] == side * K) return i; return -1 }
    fun inCheck(p: Pos, side: Int = p.side): Boolean { val k = kingSq(p, side); return k >= 0 && attacked(p, k, -side) }

    private fun pseudo(p: Pos, out: MutableList<Int>, capturesOnly: Boolean = false) {
        val s = p.side
        for (i in 0..63) {
            val pc = p.b[i]
            if (pc == 0 || (pc > 0) != (s > 0)) continue
            val t = abs(pc); val f = file(i); val r = rank(i)
            when (t) {
                P -> {
                    val r1 = r + s
                    val last = if (s > 0) 7 else 0
                    fun addP(to: Int, flag: Int = 0) {
                        if (rank(to) == last) for (pr in intArrayOf(Q, N, R, B)) out += mv(i, to, pr, flag) else out += mv(i, to, 0, flag)
                    }
                    if (r1 in 0..7) {
                        val fwd = sq(f, r1)
                        if (!capturesOnly || rank(fwd) == last) if (p.b[fwd] == 0) {
                            addP(fwd)
                            val startR = if (s > 0) 1 else 6
                            val two = sq(f, r + 2 * s)
                            if (!capturesOnly && r == startR && p.b[two] == 0) out += mv(i, two, 0, F_DOUBLE)
                        }
                        for (dx in intArrayOf(-1, 1)) {
                            val x = f + dx
                            if (x !in 0..7) continue
                            val c = sq(x, r1)
                            if (p.b[c] != 0 && (p.b[c] > 0) != (s > 0)) addP(c)
                            else if (c == p.ep) out += mv(i, c, 0, F_EP)
                        }
                    }
                }
                N, K -> {
                    for (d in if (t == N) KN else KG) {
                        val x = f + d[0]; val y = r + d[1]
                        if (x !in 0..7 || y !in 0..7) continue
                        val c = sq(x, y); val q = p.b[c]
                        if (q == 0) { if (!capturesOnly) out += mv(i, c) } else if ((q > 0) != (s > 0)) out += mv(i, c)
                    }
                    if (t == K && !capturesOnly) {
                        val home = if (s > 0) 0 else 7
                        if (i == sq(4, home)) {
                            val kBit = if (s > 0) 1 else 4; val qBit = if (s > 0) 2 else 8
                            if (p.castle and kBit != 0 && p.b[sq(5, home)] == 0 && p.b[sq(6, home)] == 0 && p.b[sq(7, home)] == s * R &&
                                !attacked(p, sq(4, home), -s) && !attacked(p, sq(5, home), -s) && !attacked(p, sq(6, home), -s))
                                out += mv(i, sq(6, home), 0, F_CASTLE)
                            if (p.castle and qBit != 0 && p.b[sq(3, home)] == 0 && p.b[sq(2, home)] == 0 && p.b[sq(1, home)] == 0 && p.b[sq(0, home)] == s * R &&
                                !attacked(p, sq(4, home), -s) && !attacked(p, sq(3, home), -s) && !attacked(p, sq(2, home), -s))
                                out += mv(i, sq(2, home), 0, F_CASTLE)
                        }
                    }
                }
                else -> {
                    val dirs = when (t) { B -> DIAG; R -> ORTH; else -> DIAG + ORTH }
                    for (d in dirs) {
                        var x = f + d[0]; var y = r + d[1]
                        while (x in 0..7 && y in 0..7) {
                            val c = sq(x, y); val q = p.b[c]
                            if (q == 0) { if (!capturesOnly) out += mv(i, c) }
                            else { if ((q > 0) != (s > 0)) out += mv(i, c); break }
                            x += d[0]; y += d[1]
                        }
                    }
                }
            }
        }
    }

    fun make(p: Pos, m: Int): Pos {
        val n = p.copy()
        val f = from(m); val t = to(m); val pc = n.b[f]; val s = p.side
        val cap = n.b[t]
        n.b[t] = if (promo(m) != 0) s * promo(m) else pc
        n.b[f] = 0
        if (flag(m) == F_EP) n.b[t - 8 * s] = 0
        if (flag(m) == F_CASTLE) {
            val home = rank(f)
            if (file(t) == 6) { n.b[sq(5, home)] = n.b[sq(7, home)]; n.b[sq(7, home)] = 0 }
            else { n.b[sq(3, home)] = n.b[sq(0, home)]; n.b[sq(0, home)] = 0 }
        }
        n.ep = if (flag(m) == F_DOUBLE) f + 8 * s else -1
        // castling rights go when the king or a rook moves, or a rook is taken
        fun clear(sqr: Int) { when (sqr) { 4 -> n.castle = n.castle and 3.inv(); 7 -> n.castle = n.castle and 1.inv(); 0 -> n.castle = n.castle and 2.inv()
            60 -> n.castle = n.castle and 12.inv(); 63 -> n.castle = n.castle and 4.inv(); 56 -> n.castle = n.castle and 8.inv() } }
        clear(f); clear(t)
        n.half = if (abs(pc) == P || cap != 0) 0 else p.half + 1
        if (s < 0) n.full = p.full + 1
        n.side = -s
        return n
    }

    fun legal(p: Pos): List<Int> {
        val ps = ArrayList<Int>(48); pseudo(p, ps)
        return ps.filter { !inCheck(make(p, it), p.side) }
    }

    fun parse(p: Pos, u: String): Int? = legal(p).firstOrNull { uci(it) == u }

    /** Standard notation (Nf3, exd5, O-O, e8=Q+, Qh7#); `letters` = K Q R B N in the reader's language. */
    fun san(p: Pos, m: Int, letters: String = "KQRBN"): String {
        val f = from(m); val t = to(m); val pc = abs(p.b[f])
        val L = { x: Int -> when (x) { K -> letters[0]; Q -> letters[1]; R -> letters[2]; B -> letters[3]; N -> letters[4]; else -> ' ' } }
        val sb = StringBuilder()
        if (flag(m) == F_CASTLE) sb.append(if (file(t) == 6) "O-O" else "O-O-O")
        else {
            val cap = p.b[t] != 0 || flag(m) == F_EP
            if (pc == P) {
                if (cap) sb.append('a' + file(f)).append('x')
                sb.append(name(t))
                if (promo(m) != 0) sb.append('=').append(L(promo(m)))
            } else {
                sb.append(L(pc))
                val others = legal(p).filter { it != m && to(it) == t && abs(p.b[from(it)]) == pc }
                if (others.isNotEmpty()) {
                    when {
                        others.none { file(from(it)) == file(f) } -> sb.append('a' + file(f))
                        others.none { rank(from(it)) == rank(f) } -> sb.append('1' + rank(f))
                        else -> sb.append(name(f))
                    }
                }
                if (cap) sb.append('x')
                sb.append(name(t))
            }
        }
        val n = make(p, m)
        if (inCheck(n)) sb.append(if (legal(n).isEmpty()) "#" else "+")
        return sb.toString()
    }

    /** material balance in pawns, white's view */
    fun material(p: Pos): Int = p.b.sumOf { if (it == 0 || abs(it) == K) 0 else (if (it > 0) 1 else -1) * intArrayOf(0, 1, 3, 3, 5, 9, 0)[abs(it)] }

    // ---- game state ----
    enum class End { NONE, MATE, STALEMATE, FIFTY, MATERIAL, REPEAT }

    fun insufficient(p: Pos): Boolean {
        val pcs = p.b.filter { it != 0 && abs(it) != K }
        if (pcs.isEmpty()) return true
        if (pcs.size == 1 && (abs(pcs[0]) == N || abs(pcs[0]) == B)) return true
        return false
    }

    fun end(p: Pos, history: List<String>): End {
        if (legal(p).isEmpty()) return if (inCheck(p)) End.MATE else End.STALEMATE
        if (p.half >= 100) return End.FIFTY
        if (insufficient(p)) return End.MATERIAL
        val k = p.key()
        if (history.count { it == k } >= 3) return End.REPEAT
        return End.NONE
    }

    // ---- the computer ----
    private val VAL = intArrayOf(0, 100, 320, 330, 500, 900, 0)
    // piece-square tables from white's view, a1 = index 0
    private val PST_P = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 5, 10, 10, -20, -20, 10, 10, 5, 5, -5, -10, 0, 0, -10, -5, 5, 0, 0, 0, 20, 20, 0, 0, 0,
        5, 5, 10, 25, 25, 10, 5, 5, 10, 10, 20, 30, 30, 20, 10, 10, 50, 50, 50, 50, 50, 50, 50, 50, 0, 0, 0, 0, 0, 0, 0, 0)
    private val PST_N = intArrayOf(-50, -40, -30, -30, -30, -30, -40, -50, -40, -20, 0, 5, 5, 0, -20, -40, -30, 5, 10, 15, 15, 10, 5, -30, -30, 0, 15, 20, 20, 15, 0, -30,
        -30, 5, 15, 20, 20, 15, 5, -30, -30, 0, 10, 15, 15, 10, 0, -30, -40, -20, 0, 0, 0, 0, -20, -40, -50, -40, -30, -30, -30, -30, -40, -50)
    private val PST_B = intArrayOf(-20, -10, -10, -10, -10, -10, -10, -20, -10, 5, 0, 0, 0, 0, 5, -10, -10, 10, 10, 10, 10, 10, 10, -10, -10, 0, 10, 10, 10, 10, 0, -10,
        -10, 5, 5, 10, 10, 5, 5, -10, -10, 0, 5, 10, 10, 5, 0, -10, -10, 0, 0, 0, 0, 0, 0, -10, -20, -10, -10, -10, -10, -10, -10, -20)
    private val PST_R = intArrayOf(0, 0, 0, 5, 5, 0, 0, 0, -5, 0, 0, 0, 0, 0, 0, -5, -5, 0, 0, 0, 0, 0, 0, -5, -5, 0, 0, 0, 0, 0, 0, -5,
        -5, 0, 0, 0, 0, 0, 0, -5, -5, 0, 0, 0, 0, 0, 0, -5, 5, 10, 10, 10, 10, 10, 10, 5, 0, 0, 0, 0, 0, 0, 0, 0)
    private val PST_Q = intArrayOf(-20, -10, -10, -5, -5, -10, -10, -20, -10, 0, 5, 0, 0, 0, 0, -10, -10, 5, 5, 5, 5, 5, 0, -10, 0, 0, 5, 5, 5, 5, 0, -5,
        -5, 0, 5, 5, 5, 5, 0, -5, -10, 0, 5, 5, 5, 5, 0, -10, -10, 0, 0, 0, 0, 0, 0, -10, -20, -10, -10, -5, -5, -10, -10, -20)
    private val PST_K = intArrayOf(20, 30, 10, 0, 0, 10, 30, 20, 20, 20, 0, 0, 0, 0, 20, 20, -10, -20, -20, -20, -20, -20, -20, -10, -20, -30, -30, -40, -40, -30, -30, -20,
        -30, -40, -40, -50, -50, -40, -40, -30, -30, -40, -40, -50, -50, -40, -40, -30, -30, -40, -40, -50, -50, -40, -40, -30, -30, -40, -40, -50, -50, -40, -40, -30)
    private val PST_KE = intArrayOf(-50, -30, -30, -30, -30, -30, -30, -50, -30, -30, 0, 0, 0, 0, -30, -30, -30, -10, 20, 30, 30, 20, -10, -30, -30, -10, 30, 40, 40, 30, -10, -30,
        -30, -10, 30, 40, 40, 30, -10, -30, -30, -10, 20, 30, 30, 20, -10, -30, -30, -20, -10, 0, 0, -10, -20, -30, -50, -40, -30, -20, -20, -30, -40, -50)

    /** score from the side to move's point of view */
    fun eval(p: Pos): Int {
        var sc = 0
        var heavy = 0
        for (i in 0..63) { val t = abs(p.b[i]); if (t == Q) heavy += 2; if (t == R || t == B || t == N) heavy += 1 }
        val endgame = heavy <= 4
        for (i in 0..63) {
            val pc = p.b[i]; if (pc == 0) continue
            val t = abs(pc)
            val idx = if (pc > 0) i else (7 - rank(i)) * 8 + file(i)
            val ps = when (t) { P -> PST_P; N -> PST_N; B -> PST_B; R -> PST_R; Q -> PST_Q; else -> if (endgame) PST_KE else PST_K }[idx]
            val v = VAL[t] + ps
            sc += if (pc > 0) v else -v
        }
        return sc * p.side
    }

    private const val MATE = 100000

    private fun order(p: Pos, ms: List<Int>): List<Int> = ms.sortedByDescending { m ->
        val cap = abs(p.b[to(m)]); val att = abs(p.b[from(m)])
        (if (cap != 0) 10 * VAL[cap] - VAL[att] + 10000 else 0) + (if (promo(m) == Q) 9000 else 0)
    }

    private class Search(val deadline: Long) { var nodes = 0; var stop = false }

    private fun quies(p: Pos, a0: Int, beta: Int, s: Search, depth: Int): Int {
        var alpha = a0
        val stand = eval(p)
        if (stand >= beta) return beta
        if (alpha < stand) alpha = stand
        if (depth <= 0) return alpha
        val ps = ArrayList<Int>(16); pseudo(p, ps, capturesOnly = true)
        for (m in order(p, ps)) {
            val n = make(p, m)
            if (inCheck(n, p.side)) continue
            val v = -quies(n, -beta, -alpha, s, depth - 1)
            if (v >= beta) return beta
            if (v > alpha) alpha = v
        }
        return alpha
    }

    private fun negamax(p: Pos, depth: Int, a0: Int, beta: Int, ply: Int, s: Search, q: Boolean): Int {
        s.nodes++
        if ((s.nodes and 1023) == 0 && System.currentTimeMillis() > s.deadline) s.stop = true
        if (s.stop) return 0
        val ms = legal(p)
        if (ms.isEmpty()) return if (inCheck(p)) -MATE + ply else 0
        if (p.half >= 100) return 0
        if (depth <= 0) return if (q) quies(p, a0, beta, s, 4) else eval(p)
        var alpha = a0
        for (m in order(p, ms)) {
            val v = -negamax(make(p, m), depth - 1, -beta, -alpha, ply + 1, s, q)
            if (s.stop) return 0
            if (v >= beta) return beta
            if (v > alpha) alpha = v
        }
        return alpha
    }

    /**
     * Level 1–5: 1 nearly random, 2 one move ahead with lots of noise, 3 two moves,
     * 4 three moves + captures to the end, 5 up to five moves with captures (time-limited).
     */
    fun best(p: Pos, level: Int): Int? {
        val ms = legal(p)
        if (ms.isEmpty()) return null
        if (level <= 1) {
            val caps = ms.filter { p.b[to(it)] != 0 }
            return if (caps.isNotEmpty() && Random.nextFloat() < 0.4f) caps.random() else ms.random()
        }
        val (maxDepth, noise, q, ms0) = when (level) {
            2 -> Quad(1, 120, false, 600L)
            3 -> Quad(2, 30, false, 1200L)
            4 -> Quad(3, 8, true, 2500L)
            else -> Quad(5, 0, true, 4000L)
        }
        val s = Search(System.currentTimeMillis() + ms0)
        var bestM = ms.first()
        var ordered = order(p, ms)
        for (d in 1..maxDepth) {
            var alpha = -MATE * 2
            var cand = bestM
            val scores = HashMap<Int, Int>()
            for (m in ordered) {
                val v = -negamax(make(p, m), d - 1, -MATE * 2, -alpha + noise, 1, s, q) + (if (noise > 0) Random.nextInt(-noise, noise + 1) else 0)
                if (s.stop) break
                scores[m] = v
                if (v > alpha) { alpha = v; cand = m }
            }
            if (s.stop && d > 1) break
            bestM = cand
            ordered = ordered.sortedByDescending { scores[it] ?: -MATE * 3 }
            if (alpha > MATE - 100) break
        }
        return bestM
    }

    private data class Quad(val a: Int, val b: Int, val c: Boolean, val d: Long)
}
