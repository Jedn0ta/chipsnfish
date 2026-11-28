package com.onoseto.chipsnfish.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.onoseto.chipsnfish.L
import com.onoseto.chipsnfish.game.Game
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Hidden Arkanoid: hold the fish chip in the lobby for 7 seconds. */
object Ark {
    var on by mutableStateOf(false)
}

// field in its own units: 13 bricks across, 1 unit = one brick width
private const val FW = 13f
private const val FH = 17f
private const val BH = 0.5f          // brick height
private const val TOP = 1.6f         // first brick row
private const val PY = FH - 1.2f     // paddle top
private const val PH = 0.34f
private const val R = 0.17f          // ball radius

private class Ball(var x: Float, var y: Float, var vx: Float, var vy: Float, var stuck: Boolean = false, var off: Float = 0f)
private class Brick(val c: Int, val r: Int, val kind: Char, var hits: Int)
private class Cap(val type: Char, var x: Float, var y: Float)
private class Shot(var x: Float, var y: Float)
private class Bit(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float, val col: Color)

// capsules as in the arcade: S slow, C catch, L laser, E enlarge, D disruption (3 balls), B break (next level), P extra life
private val CAPCOL = mapOf(
    'S' to Color(0xFFFF9A2E), 'C' to Color(0xFF34D058), 'L' to Color(0xFFFF3B3B), 'E' to Color(0xFF2F6BFF),
    'D' to Color(0xFF2EE6F0), 'B' to Color(0xFFFF5FD2), 'P' to Color(0xFFB5BDC9),
)
private val BRICKCOL = mapOf(
    'w' to Color(0xFFF4F4F4), 'o' to Color(0xFFFF9A2E), 'c' to Color(0xFF2EE6F0), 'g' to Color(0xFF34D058),
    'r' to Color(0xFFFF3B3B), 'b' to Color(0xFF2F6BFF), 'p' to Color(0xFFFF5FD2), 'y' to Color(0xFFFFE03A),
    's' to Color(0xFFC9D1DB), 'G' to Color(0xFFE0B23A),
)
private val PTS = mapOf('w' to 50, 'o' to 60, 'c' to 70, 'g' to 80, 'r' to 90, 'b' to 100, 'p' to 110, 'y' to 120)

// 13 columns per row; '.' = empty, s = silver (several hits), G = gold (indestructible)
private val LEVELS = listOf(
    listOf("sssssssssssss", "rrrrrrrrrrrrr", "yyyyyyyyyyyyy", "bbbbbbbbbbbbb", "ppppppppppppp", "ggggggggggggg"),
    listOf("w............", "wo...........", "woc..........", "wocg.........", "wocgr........", "wocgrb.......", "wocgrbp......", "wocgrbpy.....", "wocgrbpyw....", "wocgrbpywo...", "wocgrbpywoc..", "wocgrbpywocg.", "ssssssssssssr"),
    listOf("ggggggggggggg", ".............", "wwwGGGGGGGGGG", ".............", "rrrrrrrrrrrrr", ".............", "GGGGGGGGGGwww", ".............", "bbbbbbbbbbbbb", ".............", "ppppppppppppp"),
    listOf(".oc.gr.bp.yw.", ".cg.rb.py.wo.", ".gr.bp.yw.oc.", ".rb.py.wo.cg.", ".bp.yw.oc.gr.", ".py.wo.cg.rb.", ".yw.oc.gr.bp.", ".wo.cg.rb.py.", ".oc.gr.bp.yw.", ".cg.rb.py.wo.", ".gr.bp.yw.oc."),
    listOf("...y.....y...", "...y.....y...", "....y...y....", "....y...y....", "...sssssss...", "...sssssss...", "..ssrsssrss..", "..ssrsssrss..", ".sssssssssss.", ".sssssssssss.", ".s.sssssss.s.", ".s.s.....s.s.", "....ss.ss...."),
    listOf("..y..b..y..b.", ".ryr.....ryr.", "..y..b..y..b.", "GGGGG...GGGGG", "ccccccccccccc", "..p..p..p..p.", "GG.GGGGGGG.GG", "wwwwwwwwwwwww", "oooooooooooo."),
)

private class ArkState {
    var level = 0
    var lives = 3
    var score = 0
    var bricks = mutableListOf<Brick>()
    var balls = mutableListOf<Ball>()
    var caps = mutableListOf<Cap>()
    var shots = mutableListOf<Shot>()
    var bits = mutableListOf<Bit>()
    var px = FW / 2          // paddle centre
    var pw = 2.0f            // paddle width
    var power = ' '          // C catch / L laser / E enlarge
    var slowT = 0f
    var speed = 9f
    var over = false
    var won = false
    var msg = ""
    var msgT = 0f
    var shotCd = 0f

    fun load(l: Int) {
        level = l
        bricks.clear(); caps.clear(); shots.clear(); bits.clear()
        val rows = LEVELS[l % LEVELS.size]
        rows.forEachIndexed { r, row -> row.forEachIndexed { c, k ->
            if (k != '.') bricks += Brick(c, r, k, when (k) { 's' -> 2 + l / 3; 'G' -> -1; else -> 1 })
        } }
        power = ' '; pw = 2f; slowT = 0f
        speed = 8.5f + 0.6f * min(l, 8)
        newBall()
        msg = L("Kolo ${l + 1}", "Round ${l + 1}", "Runde ${l + 1}"); msgT = 1.6f
    }

    fun newBall() {
        balls.clear()
        balls += Ball(px, PY - R, 0f, 0f, stuck = true, off = 0.3f)
    }

    fun launch() {
        balls.filter { it.stuck }.forEach { b ->
            b.stuck = false
            val a = (-0.35f + 0.7f * ((b.off / (pw / 2) + 1f) / 2f)).coerceIn(-0.9f, 0.9f)
            b.vx = speed * sin(a); b.vy = -speed * cos(a)
        }
    }

    fun fire() {
        if (power != 'L' || shotCd > 0f) return
        shots += Shot(px - pw / 2 + 0.2f, PY); shots += Shot(px + pw / 2 - 0.2f, PY)
        shotCd = 0.28f
    }

    private fun hitBrick(b: Brick) {
        if (b.hits < 0) { burst(b, 4, Color(0xFFFFE9A6)); return }
        b.hits--
        if (b.hits > 0) { burst(b, 3, Color.White); return }
        bricks.remove(b)
        score += if (b.kind == 's') 50 * (level + 1) else PTS[b.kind] ?: 50
        burst(b, 10, BRICKCOL[b.kind] ?: Color.White)
        // a capsule now and then (never while three balls are in play)
        if (b.kind != 's' && caps.size < 2 && balls.size == 1 && Random.nextFloat() < 0.2f) {
            val pool = "SSCCLLEEDDDBP"
            caps += Cap(pool[Random.nextInt(pool.length)], b.c + 0.5f, TOP + b.r * BH + BH / 2)
        }
    }

    private fun burst(b: Brick, n: Int, col: Color) {
        repeat(n) {
            bits += Bit(b.c + Random.nextFloat(), TOP + b.r * BH + Random.nextFloat() * BH,
                (Random.nextFloat() - 0.5f) * 6f, (Random.nextFloat() - 0.3f) * 5f, 0.5f + Random.nextFloat() * 0.4f, col)
        }
    }

    private fun take(c: Cap) {
        score += 1000
        when (c.type) {
            'S' -> { slowT = 12f; balls.forEach { b -> val v = sqrt(b.vx * b.vx + b.vy * b.vy); if (v > 0f) { val k = speed * 0.6f / v; b.vx *= k; b.vy *= k } } }
            'C' -> { power = 'C'; pw = 2f }
            'L' -> { power = 'L'; pw = 2f }
            'E' -> { power = 'E'; pw = 3f }
            'D' -> {
                val b = balls.firstOrNull { !it.stuck } ?: (balls.firstOrNull() ?: return).also { it.stuck = false; it.vx = speed * 0.3f; it.vy = -speed }
                val v = max(sqrt(b.vx * b.vx + b.vy * b.vy), speed * 0.6f)
                val a = kotlin.math.atan2(b.vx, -b.vy)
                balls += Ball(b.x, b.y, v * sin(a - 0.45f), -v * cos(a - 0.45f))
                balls += Ball(b.x, b.y, v * sin(a + 0.45f), -v * cos(a + 0.45f))
                if (power == 'C') power = ' '
            }
            'B' -> { score += 10000; msg = L("Zkratka do dalšího kola!", "Warp to the next round!", "Abkürzung!"); msgT = 1.2f; load(level + 1) }
            'P' -> { lives++; msg = L("+1 život", "+1 life", "+1 Leben"); msgT = 1.2f }
        }
    }

    fun step(dtAll: Float) {
        if (over) return
        msgT = max(0f, msgT - dtAll)
        shotCd = max(0f, shotCd - dtAll)
        if (slowT > 0f) slowT -= dtAll
        // speed slowly creeps up again after "slow"
        val target = if (slowT > 0f) speed * 0.6f else speed
        balls.forEach { b ->
            if (!b.stuck) {
                val v = sqrt(b.vx * b.vx + b.vy * b.vy)
                if (v > 0f) { val nv = v + (target - v) * min(1f, dtAll * 0.4f); b.vx *= nv / v; b.vy *= nv / v }
            }
        }
        val n = max(1, (dtAll * 60f * 2f).toInt())
        val dt = dtAll / n
        repeat(n) { sub(dt) }
        // capsules
        val got = mutableListOf<Cap>()
        val ci = caps.iterator()
        while (ci.hasNext()) {
            val c = ci.next(); c.y += 3.2f * dtAll
            if (c.y + 0.22f >= PY && c.y - 0.22f <= PY + PH && abs(c.x - px) <= pw / 2 + 0.45f) { ci.remove(); got += c }
            else if (c.y > FH + 1f) ci.remove()
        }
        got.forEach { take(it) }
        // laser shots
        val si = shots.iterator()
        while (si.hasNext()) {
            val s = si.next(); s.y -= 18f * dtAll
            val hit = bricks.firstOrNull { s.x >= it.c && s.x <= it.c + 1 && s.y >= TOP + it.r * BH && s.y <= TOP + (it.r + 1) * BH }
            if (hit != null) { hitBrick(hit); si.remove() } else if (s.y < 0f) si.remove()
        }
        val bi = bits.iterator()
        while (bi.hasNext()) { val p = bi.next(); p.x += p.vx * dtAll; p.y += p.vy * dtAll; p.vy += 12f * dtAll; p.life -= dtAll; if (p.life <= 0f) bi.remove() }
        // all balls lost
        if (balls.isEmpty()) {
            lives--
            if (lives <= 0) { over = true; won = false } else { power = ' '; pw = 2f; caps.clear(); shots.clear(); newBall(); msg = L("Ještě ${lives}×", "$lives left", "Noch $lives"); msgT = 1.2f }
        }
        // round cleared (gold bricks don't count)
        if (bricks.none { it.hits >= 0 }) {
            score += 1000
            if (level + 1 >= 99) { over = true; won = true } else load(level + 1)
        }
    }

    private fun sub(dt: Float) {
        val it = balls.iterator()
        while (it.hasNext()) {
            val b = it.next()
            if (b.stuck) { b.x = (px + b.off).coerceIn(R, FW - R); b.y = PY - R; continue }
            b.x += b.vx * dt; b.y += b.vy * dt
            if (b.x < R) { b.x = R; b.vx = abs(b.vx) }
            if (b.x > FW - R) { b.x = FW - R; b.vx = -abs(b.vx) }
            if (b.y < R) { b.y = R; b.vy = abs(b.vy) }
            // paddle
            if (b.vy > 0 && b.y + R >= PY && b.y - R <= PY + PH && b.x >= px - pw / 2 - R && b.x <= px + pw / 2 + R) {
                val rel = ((b.x - px) / (pw / 2)).coerceIn(-1f, 1f)
                val a = rel * 1.05f
                val v = sqrt(b.vx * b.vx + b.vy * b.vy)
                b.vx = v * sin(a); b.vy = -v * cos(a); b.y = PY - R
                if (power == 'C') { b.stuck = true; b.off = b.x - px }
            }
            if (b.y > FH + 1f) { it.remove(); continue }
            // bricks: the one we overlap most; bounce off the side we came through
            var best: Brick? = null; var bestPen = 0f; var bx = false
            for (k in bricks) {
                val l = k.c.toFloat(); val r = l + 1f; val t = TOP + k.r * BH; val bt = t + BH
                val cx = b.x.coerceIn(l, r); val cy = b.y.coerceIn(t, bt)
                val dx = b.x - cx; val dy = b.y - cy
                if (dx * dx + dy * dy < R * R) {
                    val penX = min(b.x + R - l, r - (b.x - R)); val penY = min(b.y + R - t, bt - (b.y - R))
                    val pen = min(penX, penY)
                    if (best == null || pen > bestPen) { best = k; bestPen = pen; bx = penX < penY }
                }
            }
            best?.let { k ->
                if (bx) { b.vx = if (b.x < k.c + 0.5f) -abs(b.vx) else abs(b.vx) }
                else { val mid = TOP + k.r * BH + BH / 2; b.vy = if (b.y < mid) -abs(b.vy) else abs(b.vy) }
                hitBrick(k)
                // never let it get stuck going nearly sideways
                if (abs(b.vy) < speed * 0.25f) b.vy = if (b.vy < 0) -speed * 0.25f else speed * 0.25f
            }
        }
    }
}

@Composable
fun Arkanoid() {
    val g = remember { ArkState().also { it.load(0) } }
    var frame by remember { mutableIntStateOf(0) }
    var best by remember { mutableIntStateOf(Game.getS("ark-best")?.toIntOrNull() ?: 0) }
    var restart by remember { mutableIntStateOf(0) }
    val tm = rememberTextMeasurer()
    LaunchedEffect(restart) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else min(0.033f, (now - last) / 1e9f)
                last = now
                g.step(dt)
                if (g.score > best) { best = g.score }
                frame++
            }
            if (g.over) { Game.setS("ark-best", best.toString()); break }
        }
    }
    Box(Modifier.fillMaxSize().zIndex(80f).background(Color(0xFF02040C))) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center) {
            // left panel
            Column(Modifier.width(150.dp).fillMaxHeight().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                @Suppress("UNUSED_EXPRESSION") frame
                T("ARKANOID", 20.sp, Color(0xFFFF5FD2), FontWeight.ExtraBold, letter = 2.sp)
                T(L("SKÓRE", "SCORE", "PUNKTE"), 10.sp, Color(0xFF7FA6D8), FontWeight.Bold, letter = 2.sp)
                T(g.score.toString(), 22.sp, Color.White, num = true)
                T(L("REKORD", "HIGH", "REKORD"), 10.sp, Color(0xFF7FA6D8), FontWeight.Bold, letter = 2.sp)
                T(best.toString(), 16.sp, Color(0xFFFFE03A), num = true)
                T(L("KOLO", "ROUND", "RUNDE") + " ${g.level + 1}", 12.sp, Color.White, FontWeight.Bold)
                T("♥ ".repeat(g.lives.coerceAtMost(8)).trim(), 16.sp, Color(0xFFFF3B3B))
            }
            // the playfield, as large as fits, 13:17
            Box(Modifier.fillMaxHeight().padding(vertical = 6.dp).width(260.dp).clip(RoundedCornerShape(4.dp))) {
                Canvas(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        awaitEachGesture {
                            val d = awaitFirstDown()
                            val u = size.width / FW
                            var moved = 0f
                            val startPx = g.px; val startX = d.position.x
                            while (true) {
                                val e = awaitPointerEvent()
                                val ch = e.changes.firstOrNull() ?: break
                                if (!ch.pressed) break
                                moved += abs(ch.positionChange().x)
                                // the paddle follows the finger (relative, so the finger doesn't hide it)
                                g.px = (startPx + (ch.position.x - startX) / u).coerceIn(g.pw / 2, FW - g.pw / 2)
                                ch.consume()
                            }
                            if (moved < 12f) { g.launch(); g.fire() }
                            else if (g.balls.any { it.stuck } && g.power != 'C') g.launch()
                        }
                    },
                ) {
                    @Suppress("UNUSED_EXPRESSION") frame
                    val u = size.width / FW
                    val oy = (size.height - FH * u) / 2f
                    fun X(x: Float) = x * u
                    fun Y(y: Float) = oy + y * u
                    // background: dark blue with a hex-ish pattern
                    drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1A44), Color(0xFF060B22))), Offset(0f, oy), Size(size.width, FH * u))
                    var yy = 0f
                    while (yy < FH) {
                        var xx = if (((yy / 0.8f).toInt() % 2) == 0) 0f else 0.5f
                        while (xx < FW) { drawCircle(Color(0x16FFFFFF), u * 0.32f, Offset(X(xx), Y(yy)), style = Stroke(1f)); xx += 1f }
                        yy += 0.8f
                    }
                    // metal frame
                    drawRect(Color(0xFF8C97A8), Offset(0f, oy), Size(size.width, FH * u), style = Stroke(u * 0.12f))
                    // bricks
                    g.bricks.forEach { b ->
                        val col = BRICKCOL[b.kind] ?: Color.White
                        val tl = Offset(X(b.c.toFloat()) + 1f, Y(TOP + b.r * BH) + 1f)
                        val sz = Size(u - 2f, BH * u - 2f)
                        drawRoundRect(Brush.verticalGradient(listOf(col.copy(alpha = 1f), lerpC(col, Color.Black, 0.35f)), tl.y, tl.y + sz.height), tl, sz, CornerRadius(u * 0.06f))
                        drawRect(Color.White.copy(alpha = if (b.kind == 's' || b.kind == 'G') 0.65f else 0.4f), tl, Size(sz.width, sz.height * 0.18f))
                        drawRect(Color.Black.copy(alpha = 0.35f), Offset(tl.x, tl.y + sz.height * 0.82f), Size(sz.width, sz.height * 0.18f))
                        if (b.kind == 'G' || b.kind == 's') drawLine(Color.White.copy(alpha = 0.7f), Offset(tl.x + sz.width * 0.15f, tl.y + sz.height * 0.75f), Offset(tl.x + sz.width * 0.35f, tl.y + sz.height * 0.25f), 2f)
                    }
                    // capsules
                    g.caps.forEach { c ->
                        val col = CAPCOL[c.type] ?: Color.White
                        val tl = Offset(X(c.x - 0.45f), Y(c.y - 0.2f)); val sz = Size(0.9f * u, 0.4f * u)
                        drawRoundRect(Brush.verticalGradient(listOf(lerpC(col, Color.White, 0.45f), col, lerpC(col, Color.Black, 0.4f)), tl.y, tl.y + sz.height), tl, sz, CornerRadius(sz.height / 2))
                        val tx = tm.measure(c.type.toString(), TextStyle(color = Color.White, fontSize = (0.3f * u / density).sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center))
                        drawText(tx, topLeft = Offset(tl.x + (sz.width - tx.size.width) / 2, tl.y + (sz.height - tx.size.height) / 2))
                    }
                    // laser shots
                    g.shots.forEach { s -> drawLine(Color(0xFFFF6A6A), Offset(X(s.x), Y(s.y)), Offset(X(s.x), Y(s.y + 0.4f)), u * 0.08f) }
                    // particles
                    g.bits.forEach { p -> drawCircle(p.col.copy(alpha = (p.life * 1.6f).coerceIn(0f, 1f)), u * 0.06f, Offset(X(p.x), Y(p.y))) }
                    // paddle (Vaus): silver body, red ends; red cannons when the laser is on
                    val pl = X(g.px - g.pw / 2); val pt = Y(PY); val pwPx = g.pw * u; val ph = PH * u
                    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFF2F5FA), Color(0xFF8A95A6), Color(0xFF4C5566)), pt, pt + ph), Offset(pl, pt), Size(pwPx, ph), CornerRadius(ph / 2))
                    val endCol = if (g.power == 'L') Color(0xFFFF3B3B) else if (g.power == 'C') Color(0xFF34D058) else Color(0xFFE53935)
                    drawRoundRect(endCol, Offset(pl, pt), Size(ph * 1.1f, ph), CornerRadius(ph / 2))
                    drawRoundRect(endCol, Offset(pl + pwPx - ph * 1.1f, pt), Size(ph * 1.1f, ph), CornerRadius(ph / 2))
                    if (g.power == 'L') {
                        drawRect(Color(0xFFFF6A6A), Offset(pl + u * 0.12f, pt - ph * 0.5f), Size(u * 0.16f, ph * 0.6f))
                        drawRect(Color(0xFFFF6A6A), Offset(pl + pwPx - u * 0.28f, pt - ph * 0.5f), Size(u * 0.16f, ph * 0.6f))
                    }
                    // balls
                    g.balls.forEach { b ->
                        drawCircle(Color(0x55AEE3FF), R * u * 2.2f, Offset(X(b.x), Y(b.y)))
                        drawCircle(Brush.radialGradient(listOf(Color.White, Color(0xFFBFD2E6)), Offset(X(b.x) - R * u * 0.3f, Y(b.y) - R * u * 0.3f), R * u * 1.3f), R * u, Offset(X(b.x), Y(b.y)))
                    }
                    if (g.msgT > 0f && !g.over) {
                        val tx = tm.measure(g.msg, TextStyle(color = Color.White.copy(alpha = min(1f, g.msgT * 2f)), fontSize = 22.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center))
                        drawText(tx, topLeft = Offset((size.width - tx.size.width) / 2, Y(FH * 0.62f)))
                    }
                    if (g.balls.any { it.stuck } && g.msgT <= 0f && !g.over) {
                        val tx = tm.measure(L("Ťukni = odpal", "Tap to launch", "Tippen = Start"), TextStyle(color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.Bold))
                        drawText(tx, topLeft = Offset((size.width - tx.size.width) / 2, Y(FH * 0.7f)))
                    }
                }
                if (g.over) {
                    Column(Modifier.align(Alignment.Center).clip(RoundedCornerShape(14.dp)).background(Color(0xE0101830)).padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        T(if (g.won) L("VYHRÁL JSI!", "YOU WIN!", "GEWONNEN!") else "GAME OVER", 22.sp, Color(0xFFFF5FD2), FontWeight.ExtraBold)
                        T(L("Skóre ", "Score ", "Punkte ") + g.score, 15.sp, Color.White, FontWeight.Bold)
                        Btn(L("Znovu", "Again", "Nochmal"), BK.GOLD, Modifier.width(150.dp), height = 38.dp) {
                            g.lives = 3; g.score = 0; g.over = false; g.load(0); restart++
                        }
                        Btn(L("Konec", "Quit", "Beenden"), BK.GHOST, Modifier.width(150.dp), height = 38.dp) { Ark.on = false }
                    }
                }
            }
            // right panel: what the capsules do
            Column(Modifier.width(170.dp).fillMaxHeight().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(
                    'D' to L("3 míčky", "3 balls", "3 Bälle"), 'E' to L("delší pálka", "longer paddle", "längerer Schläger"),
                    'L' to L("laser – ťukej", "laser – tap", "Laser – tippen"), 'C' to L("chytání", "catch", "fangen"),
                    'S' to L("zpomalení", "slow", "langsam"), 'P' to L("život navíc", "extra life", "Extraleben"),
                    'B' to L("další kolo", "next round", "nächste Runde"),
                ).forEach { (k, t) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(30.dp, 14.dp).clip(RoundedCornerShape(7.dp)).background(CAPCOL.getValue(k)), contentAlignment = Alignment.Center) {
                            T(k.toString(), 9.sp, Color.White, FontWeight.Black)
                        }
                        T(t, 11.sp, Color.White.copy(alpha = 0.85f))
                    }
                }
                Box(Modifier.weight(1f)) {}
                Btn("✕ " + L("Konec", "Quit", "Beenden"), BK.GHOST, Modifier.width(130.dp), height = 34.dp) {
                    if (g.score > 0) Game.setS("ark-best", max(best, g.score).toString())
                    Ark.on = false
                }
            }
        }
    }
}

private fun lerpC(a: Color, b: Color, t: Float) = Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 1f)
