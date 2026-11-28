package com.onoseto.chipsnfish.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.onoseto.chipsnfish.game.Chess
import kotlin.math.PI
import kotlin.math.sin

/**
 * Hand-made Staunton-style chessmen, drawn as turned wood with light from the left,
 * and the projection of the board for the 3D view.
 */
object ChessArt {
    // outline of a lathe-turned piece: (height, half width) from the bottom up; unit = one square
    private val PAWN = listOf(0f to .40f, -.08f to .40f, -.11f to .34f, -.16f to .30f, -.30f to .17f, -.44f to .12f, -.47f to .20f, -.51f to .20f, -.54f to .11f)
    private val ROOK = listOf(0f to .42f, -.08f to .42f, -.12f to .35f, -.18f to .30f, -.40f to .25f, -.62f to .26f, -.67f to .32f, -.80f to .32f)
    private val BISHOP = listOf(0f to .40f, -.08f to .40f, -.11f to .33f, -.16f to .28f, -.36f to .17f, -.50f to .13f, -.54f to .21f, -.58f to .21f, -.61f to .12f)
    private val QUEEN = listOf(0f to .42f, -.08f to .42f, -.12f to .34f, -.17f to .29f, -.40f to .18f, -.62f to .14f, -.66f to .23f, -.70f to .23f, -.73f to .15f, -.86f to .27f)
    private val KING = listOf(0f to .42f, -.08f to .42f, -.12f to .35f, -.17f to .30f, -.40f to .19f, -.66f to .15f, -.70f to .24f, -.74f to .24f, -.77f to .15f, -.90f to .25f, -.94f to .25f)
    private val KNIGHT_BASE = listOf(0f to .41f, -.08f to .41f, -.12f to .34f, -.18f to .31f)
    // the horse's head, left to right over the top
    private val HORSE = listOf(
        -.31f to -.18f, -.30f to -.30f, -.22f to -.44f, -.27f to -.54f, -.38f to -.62f, -.44f to -.70f, -.42f to -.78f,
        -.33f to -.84f, -.20f to -.92f, -.12f to -.99f, -.06f to -1.06f, .00f to -.97f, .10f to -.95f, .22f to -.84f,
        .30f to -.66f, .33f to -.46f, .33f to -.30f, .31f to -.18f,
    )

    private fun lathe(prof: List<Pair<Float, Float>>, top: List<Pair<Float, Float>>): Path {
        val p = Path()
        p.moveTo(-prof[0].second, prof[0].first)
        // left side up, smoothly
        for (i in 1 until prof.size) {
            val (y0, w0) = prof[i - 1]; val (y1, w1) = prof[i]
            p.quadraticTo(-w0, (y0 + y1) / 2, -(w0 + w1) / 2, (y0 + y1) / 2)
            if (i == prof.size - 1) p.lineTo(-w1, y1)
        }
        top.forEach { (x, y) -> p.lineTo(x, y) }
        p.lineTo(prof.last().second, prof.last().first)
        for (i in prof.size - 1 downTo 1) {
            val (y0, w0) = prof[i]; val (y1, w1) = prof[i - 1]
            p.quadraticTo(w0, (y0 + y1) / 2, (w0 + w1) / 2, (y0 + y1) / 2)
        }
        p.lineTo(prof[0].second, prof[0].first)
        p.close()
        return p
    }

    private fun smooth(pts: List<Pair<Float, Float>>, p: Path) {
        for (i in 1 until pts.size) {
            val (x0, y0) = pts[i - 1]; val (x1, y1) = pts[i]
            p.quadraticTo(x0, y0, (x0 + x1) / 2, (y0 + y1) / 2)
        }
        p.lineTo(pts.last().first, pts.last().second)
    }

    private val crownQ = buildList {
        val n = 5
        add(-.27f to -.86f)
        for (k in 0 until n) {
            val x0 = -.27f + .54f * k / n; val x1 = -.27f + .54f * (k + .5f) / n
            add(x0 to -.86f); add(x1 to -1.0f)
        }
        add(.27f to -.86f)
    }

    private val paths: Map<Int, Path> by lazy {
        mapOf(
            Chess.P to lathe(PAWN, emptyList()),
            Chess.R to lathe(ROOK, listOf(-.32f to -.93f, -.20f to -.93f, -.20f to -.86f, -.07f to -.86f, -.07f to -.93f, .07f to -.93f, .07f to -.86f, .20f to -.86f, .20f to -.93f, .32f to -.93f)),
            Chess.B to lathe(BISHOP, emptyList()),
            Chess.Q to lathe(QUEEN, crownQ),
            Chess.K to lathe(KING, listOf(-.20f to -.99f, -.08f to -1.03f, .08f to -1.03f, .20f to -.99f)),
            Chess.N to Path().apply {
                moveTo(-KNIGHT_BASE[0].second, 0f)
                KNIGHT_BASE.drop(1).forEach { (y, w) -> lineTo(-w, y) }
                smooth(HORSE, this)
                KNIGHT_BASE.reversed().forEach { (y, w) -> lineTo(w, y) }
                close()
            },
        )
    }

    /** height of each piece in squares (for depth sorting and the shadow) */
    fun height(t: Int) = when (t) { Chess.P -> .84f; Chess.N -> 1.06f; Chess.B -> 1.06f; Chess.R -> .93f; Chess.Q -> 1.05f; else -> 1.2f }

    private val WHITE = listOf(0f to Color(0xFF8E7A5A), .28f to Color(0xFFEFE3CB), .40f to Color(0xFFFFFCF4), .62f to Color(0xFFE2D4B6), 1f to Color(0xFF7A6646))
    private val BLACK = listOf(0f to Color(0xFF070504), .28f to Color(0xFF3B3029), .38f to Color(0xFF6B5B4E), .58f to Color(0xFF2A211B), 1f to Color(0xFF050302))

    /**
     * Draws a chessman standing at (x, y) = middle of its base on the screen; `s` = size of one square.
     */
    fun DrawScope.piece(type: Int, white: Boolean, x: Float, y: Float, s: Float, alpha: Float = 1f, shadow: Boolean = true) {
        val path = paths[type] ?: return
        if (shadow) drawOval(Color.Black.copy(alpha = .38f * alpha), Offset(x - s * .40f + s * .06f, y - s * .10f), Size(s * .86f, s * .20f))
        val stops = (if (white) WHITE else BLACK).map { it.first to it.second.copy(alpha = alpha) }.toTypedArray()
        val outline = (if (white) Color(0xFF4A3A26) else Color(0xFF000000)).copy(alpha = alpha)
        val sc = s * .92f
        val lw = .024f
        // everything below in piece units: one square ≈ 1, base at (0, 0), up is negative
        withTransform({ translate(x, y); scale(sc * .9f, sc * 1.1f, Offset.Zero) }) {
            val sheen = Brush.horizontalGradient(*stops, startX = -.48f, endX = .48f)
            drawPath(path, sheen)
            drawPath(path, outline, style = Stroke(width = lw, join = StrokeJoin.Round))
            when (type) {
                Chess.P -> ball(Offset(0f, -.70f), .17f, white, alpha, outline, lw)
                Chess.B -> {
                    // the mitre: a teardrop with a cut
                    val m = Path()
                    val n = 18
                    for (i in 0..n) { val t = i / n.toFloat(); val yy = -.60f - .38f * t; val w = .19f * sin(PI.toFloat() * (.22f + .78f * t)); if (i == 0) m.moveTo(-w, yy) else m.lineTo(-w, yy) }
                    for (i in n downTo 0) { val t = i / n.toFloat(); val yy = -.60f - .38f * t; val w = .19f * sin(PI.toFloat() * (.22f + .78f * t)); m.lineTo(w, yy) }
                    m.close()
                    drawPath(m, sheen); drawPath(m, outline, style = Stroke(width = lw))
                    drawLine(outline, Offset(-.06f, -.86f), Offset(.09f, -.72f), .03f, StrokeCap.Round)
                    ball(Offset(0f, -1.02f), .055f, white, alpha, outline, lw)
                }
                Chess.Q -> for (k in 0 until 5) { val xx = -.27f + .54f * (k + .5f) / 5; ball(Offset(xx, -1.02f), .045f, white, alpha, outline, lw) }
                Chess.K -> {
                    val c = (if (white) Color(0xFFE9DCC0) else Color(0xFF3A2F27)).copy(alpha = alpha)
                    drawRect(c, Offset(-.045f, -1.24f), Size(.09f, .22f)); drawRect(outline, Offset(-.045f, -1.24f), Size(.09f, .22f), style = Stroke(lw * .8f))
                    drawRect(c, Offset(-.12f, -1.17f), Size(.24f, .07f)); drawRect(outline, Offset(-.12f, -1.17f), Size(.24f, .07f), style = Stroke(lw * .8f))
                }
                Chess.N -> {
                    drawCircle(outline, .035f, Offset(-.20f, -.82f))
                    drawLine(outline.copy(alpha = .6f * alpha), Offset(.02f, -.95f), Offset(.26f, -.62f), .02f, StrokeCap.Round)
                    drawLine(outline.copy(alpha = .5f * alpha), Offset(-.38f, -.70f), Offset(-.30f, -.72f), .02f, StrokeCap.Round)
                }
            }
        }
    }

    private fun DrawScope.ball(c: Offset, r: Float, white: Boolean, alpha: Float, outline: Color, lw: Float) {
        val br = Brush.radialGradient(
            if (white) listOf(Color(0xFFFFFDF7), Color(0xFFE6D8BA), Color(0xFF8E7A5A)) else listOf(Color(0xFF7A695B), Color(0xFF2E251F), Color(0xFF050302)),
            center = c + Offset(-r * .35f, -r * .35f), radius = r * 1.4f,
        )
        drawCircle(br, r, c, alpha = alpha)
        drawCircle(outline, r, c, style = Stroke(lw))
    }

    // ---- 3D view: a projective mapping of the board plane ----
    /**
     * Board coordinates: bx 0..8 left→right, bt 0..8 from the near edge to the far one.
     * Screen: x = cx + (bx − 4)·cell / w, y = yNear − bt·cell·k / w, with w = 1 + c·bt.
     */
    class Proj(val cx: Float, val yNear: Float, val cell: Float, val k: Float = .95f, val c: Float = .055f) {
        fun w(bt: Float) = 1f + c * bt
        fun pt(bx: Float, bt: Float) = Offset(cx + (bx - 4f) * cell / w(bt), yNear - bt * cell * k / w(bt))
        fun scale(bt: Float) = cell / w(bt)
        /** screen → board, null when outside */
        fun back(o: Offset): Pair<Float, Float>? {
            val d = yNear - o.y
            val den = cell * k - c * d
            if (den <= 0f) return null
            val bt = d / den
            val bx = 4f + (o.x - cx) * w(bt) / cell
            return if (bx in 0f..8f && bt in 0f..8f) bx to bt else null
        }
        fun quad(bx: Float, bt: Float, sw: Float = 1f, sh: Float = 1f): Path = Path().apply {
            val a = pt(bx, bt); val b = pt(bx + sw, bt); val c2 = pt(bx + sw, bt + sh); val d = pt(bx, bt + sh)
            moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c2.x, c2.y); lineTo(d.x, d.y); close()
        }
    }
}
