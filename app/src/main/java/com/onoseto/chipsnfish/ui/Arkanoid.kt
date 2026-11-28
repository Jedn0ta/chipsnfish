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
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.launch
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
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
        if (b.kind != 's' && caps.size < 2 && Random.nextFloat() < 0.24f) {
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

private class ArkTop(val name: String, val score: Int, val me: Boolean)

private val Mono = androidx.compose.ui.text.font.FontFamily.Monospace

@Composable
private fun ArcadeText(text: String, size: androidx.compose.ui.unit.TextUnit, color: Color, modifier: Modifier = Modifier) {
    androidx.compose.material3.Text(text, modifier, color = color, fontSize = size, fontFamily = Mono, fontWeight = FontWeight.Black, maxLines = 1, letterSpacing = 1.sp)
}

/** Our own title, drawn in candy-chrome block letters. */
@Composable
private fun ArkLogo() {
    androidx.compose.material3.Text(
        "FISHANOID", fontSize = 25.sp, fontWeight = FontWeight.Black, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, letterSpacing = 1.sp, maxLines = 1,
        style = TextStyle(
            brush = Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFF9FE8FF), Color(0xFF2F6BFF), Color(0xFFFF5FD2))),
            shadow = androidx.compose.ui.graphics.Shadow(Color(0xFF000000), Offset(3f, 3f), 0f),
        ),
    )
}

@Composable
fun Arkanoid() {
    val g = remember { ArkState().also { it.load(0) } }
    var frame by remember { mutableIntStateOf(0) }
    var best by remember { mutableIntStateOf(Game.getS("ark-best")?.toIntOrNull() ?: 0) }
    var restart by remember { mutableIntStateOf(0) }
    var top by remember { mutableStateOf<List<ArkTop>>(emptyList()) }
    var fieldW by remember { mutableStateOf(1f) }
    val tm = rememberTextMeasurer()

    fun loadTop() {
        if (!com.onoseto.chipsnfish.online.SupaCfg.configured) return
        Game.scope.launch {
            runCatching {
                val a = com.onoseto.chipsnfish.online.Supa.rpc("cf_ark_top") as kotlinx.serialization.json.JsonArray
                top = a.map { e ->
                    val o = e.jsonObject
                    ArkTop(o["name"]?.jsonPrimitive?.contentOrNull ?: "?", o["score"]?.jsonPrimitive?.intOrNull ?: 0, o["me"]?.jsonPrimitive?.booleanOrNull ?: false)
                }
            }
        }
    }
    fun save(score: Int) {
        if (score <= 0) return
        Game.setS("ark-best", max(best, score).toString())
        if (!com.onoseto.chipsnfish.online.SupaCfg.configured) return
        Game.scope.launch {
            runCatching { com.onoseto.chipsnfish.online.Supa.rpc("cf_ark_save", kotlinx.serialization.json.buildJsonObject { put("p_score", kotlinx.serialization.json.JsonPrimitive(score)) }) }
            loadTop()
        }
    }
    LaunchedEffect(Unit) { loadTop() }
    LaunchedEffect(restart) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else min(0.033f, (now - last) / 1e9f)
                last = now
                g.step(dt)
                if (g.score > best) best = g.score
                frame++
            }
            if (g.over) { save(g.score); break }
        }
    }
    // the paddle follows the finger anywhere on the screen (also the black side), relative to where you touched
    Box(
        Modifier.fillMaxSize().zIndex(80f).background(Color.Black).pointerInput(Unit) {
            awaitEachGesture {
                val d = awaitFirstDown()
                val startPx = g.px; val startX = d.position.x
                while (true) {
                    val e = awaitPointerEvent()
                    val ch = e.changes.firstOrNull { it.id == d.id } ?: break
                    if (!ch.pressed) break
                    val u = fieldW / FW
                    g.px = (startPx + (ch.position.x - startX) / u * 1.1f).coerceIn(g.pw / 2, FW - g.pw / 2)
                    ch.consume()
                }
            }
        },
    ) {
        @Suppress("UNUSED_EXPRESSION") frame
        Row(Modifier.fillMaxSize()) {
            // left: just black, a place for the thumb
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
                ArcadeText("◀  ▶", 14.sp, Color(0x33FFFFFF), Modifier.padding(bottom = 18.dp))
            }
            // the playfield, 13:17
            Box(Modifier.fillMaxHeight().padding(vertical = 4.dp).width(266.dp)) {
                Canvas(Modifier.fillMaxSize().onSizeChanged { fieldW = it.width.toFloat() }) {
                    @Suppress("UNUSED_EXPRESSION") frame
                    val u = size.width / FW
                    val oy = (size.height - FH * u) / 2f
                    fun X(x: Float) = x * u
                    fun Y(y: Float) = oy + y * u
                    // background: dark blue tiles
                    drawRect(Color(0xFF0A1A5C), Offset(0f, oy), Size(size.width, FH * u))
                    var ty = 0f; var row = 0
                    while (ty < FH) {
                        var tx = if (row % 2 == 0) 0f else -0.5f
                        while (tx < FW) {
                            val tl = Offset(X(tx) + 1f, Y(ty) + 1f); val sz = Size(u - 2f, u * 0.5f - 2f)
                            drawRect(Color(0xFF12267A), tl, sz)
                            drawRect(Color(0xFF1C3796), tl, Size(sz.width, 1.5f))
                            tx += 1f
                        }
                        ty += 0.5f; row++
                    }
                    // the ball's world has a metal pipe frame (top and sides)
                    val fr = u * 0.42f
                    fun pipe(tl: Offset, sz: Size, vert: Boolean) {
                        val br = if (vert) Brush.horizontalGradient(listOf(Color(0xFF5E6675), Color(0xFFE6EBF2), Color(0xFF7C8494), Color(0xFF3B414C)), tl.x, tl.x + sz.width)
                                 else Brush.verticalGradient(listOf(Color(0xFF5E6675), Color(0xFFE6EBF2), Color(0xFF7C8494), Color(0xFF3B414C)), tl.y, tl.y + sz.height)
                        drawRect(br, tl, sz)
                        // joints
                        val n = ((if (vert) sz.height else sz.width) / (u * 2.2f)).toInt()
                        for (k in 1..n) {
                            if (vert) drawRect(Color(0xFF2B3038), Offset(tl.x, tl.y + k * u * 2.2f), Size(sz.width, 2.5f))
                            else drawRect(Color(0xFF2B3038), Offset(tl.x + k * u * 2.2f, tl.y), Size(2.5f, sz.height))
                        }
                    }
                    pipe(Offset(0f, oy - fr), Size(size.width, fr), false)
                    pipe(Offset(-fr, oy - fr), Size(fr, FH * u + fr), true)
                    pipe(Offset(size.width, oy - fr), Size(fr, FH * u + fr), true)
                    // bricks: flat colour, light top-left edge, dark bottom-right edge and a shadow on the floor
                    g.bricks.forEach { b ->
                        val tl = Offset(X(b.c.toFloat()), Y(TOP + b.r * BH)); val sz = Size(u, BH * u)
                        drawRect(Color.Black.copy(alpha = 0.55f), tl + Offset(u * 0.18f, u * 0.18f), sz)
                    }
                    g.bricks.forEach { b ->
                        val col = BRICKCOL[b.kind] ?: Color.White
                        val tl = Offset(X(b.c.toFloat()), Y(TOP + b.r * BH)); val sz = Size(u, BH * u)
                        val e = max(1.5f, u * 0.07f)
                        drawRect(Color.Black, tl, sz)
                        drawRect(col, tl + Offset(e, e), Size(sz.width - 2 * e, sz.height - 2 * e))
                        drawRect(lerpC(col, Color.White, 0.55f), tl + Offset(e, e), Size(sz.width - 2 * e, e))
                        drawRect(lerpC(col, Color.White, 0.55f), tl + Offset(e, e), Size(e, sz.height - 2 * e))
                        drawRect(lerpC(col, Color.Black, 0.45f), Offset(tl.x + e, tl.y + sz.height - 2 * e), Size(sz.width - 2 * e, e))
                        drawRect(lerpC(col, Color.Black, 0.45f), Offset(tl.x + sz.width - 2 * e, tl.y + e), Size(e, sz.height - 2 * e))
                        if (b.kind == 's' || b.kind == 'G') drawLine(Color.White.copy(alpha = 0.8f), Offset(tl.x + sz.width * 0.2f, tl.y + sz.height * 0.7f), Offset(tl.x + sz.width * 0.4f, tl.y + sz.height * 0.3f), 2f)
                    }
                    // capsules: rounded, coloured, with the letter
                    g.caps.forEach { c ->
                        val col = CAPCOL[c.type] ?: Color.White
                        val tl = Offset(X(c.x - 0.45f), Y(c.y - 0.2f)); val sz = Size(0.9f * u, 0.42f * u)
                        drawRoundRect(Color.Black.copy(alpha = 0.5f), tl + Offset(u * 0.15f, u * 0.15f), sz, CornerRadius(sz.height / 2))
                        drawRoundRect(Brush.verticalGradient(listOf(lerpC(col, Color.White, 0.5f), col, lerpC(col, Color.Black, 0.45f)), tl.y, tl.y + sz.height), tl, sz, CornerRadius(sz.height / 2))
                        val tx = tm.measure(c.type.toString(), TextStyle(color = Color(0xFFFFF4C2), fontSize = (0.3f * u / density).sp, fontWeight = FontWeight.Black, fontFamily = Mono, textAlign = TextAlign.Center))
                        drawText(tx, topLeft = Offset(tl.x + (sz.width - tx.size.width) / 2, tl.y + (sz.height - tx.size.height) / 2))
                    }
                    g.shots.forEach { s -> drawRect(Color(0xFFFFE03A), Offset(X(s.x) - u * 0.04f, Y(s.y)), Size(u * 0.08f, u * 0.4f)) }
                    g.bits.forEach { p -> drawRect(p.col.copy(alpha = (p.life * 1.6f).coerceIn(0f, 1f)), Offset(X(p.x), Y(p.y)), Size(u * 0.1f, u * 0.1f)) }
                    // the paddle: silver body, red ends, a blue light in the middle; cannons for the laser
                    val pl = X(g.px - g.pw / 2); val pt = Y(PY); val pwPx = g.pw * u; val ph = PH * u
                    drawRoundRect(Color.Black.copy(alpha = 0.5f), Offset(pl + u * 0.15f, pt + u * 0.15f), Size(pwPx, ph), CornerRadius(ph / 2))
                    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFF2F5FA), Color(0xFF9AA4B4), Color(0xFF4C5566)), pt, pt + ph), Offset(pl, pt), Size(pwPx, ph), CornerRadius(ph / 2))
                    val endCol = when (g.power) { 'L' -> Color(0xFFFF3B3B); 'C' -> Color(0xFF34D058); else -> Color(0xFFD8262E) }
                    drawRoundRect(Brush.verticalGradient(listOf(lerpC(endCol, Color.White, 0.4f), endCol, lerpC(endCol, Color.Black, 0.4f)), pt, pt + ph), Offset(pl, pt), Size(ph * 1.2f, ph), CornerRadius(ph / 2))
                    drawRoundRect(Brush.verticalGradient(listOf(lerpC(endCol, Color.White, 0.4f), endCol, lerpC(endCol, Color.Black, 0.4f)), pt, pt + ph), Offset(pl + pwPx - ph * 1.2f, pt), Size(ph * 1.2f, ph), CornerRadius(ph / 2))
                    drawRect(Color(0xFF6FD3FF), Offset(pl + pwPx / 2 - u * 0.25f, pt + ph * 0.35f), Size(u * 0.5f, ph * 0.3f))
                    if (g.power == 'L') {
                        drawRect(Color(0xFFFF6A6A), Offset(pl + u * 0.12f, pt - ph * 0.5f), Size(u * 0.16f, ph * 0.6f))
                        drawRect(Color(0xFFFF6A6A), Offset(pl + pwPx - u * 0.28f, pt - ph * 0.5f), Size(u * 0.16f, ph * 0.6f))
                    }
                    g.balls.forEach { b ->
                        drawCircle(Color.Black.copy(alpha = 0.5f), R * u, Offset(X(b.x) + u * 0.12f, Y(b.y) + u * 0.12f))
                        drawCircle(Brush.radialGradient(listOf(Color.White, Color(0xFFB8C2CF)), Offset(X(b.x) - R * u * 0.3f, Y(b.y) - R * u * 0.3f), R * u * 1.3f), R * u, Offset(X(b.x), Y(b.y)))
                    }
                    if (g.msgT > 0f && !g.over) {
                        val tx = tm.measure(g.msg.uppercase(), TextStyle(color = Color.White.copy(alpha = min(1f, g.msgT * 2f)), fontSize = 16.sp, fontWeight = FontWeight.Black, fontFamily = Mono, textAlign = TextAlign.Center))
                        drawText(tx, topLeft = Offset((size.width - tx.size.width) / 2, Y(FH * 0.62f)))
                    }
                }
                if (g.over) {
                    Column(Modifier.align(Alignment.Center).background(Color(0xE0000000)).padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ArcadeText(if (g.won) "CONGRATULATIONS" else "GAME OVER", 18.sp, Color(0xFFFF3B3B))
                        ArcadeText(g.score.toString(), 16.sp, Color.White)
                        Btn(L("Znovu", "Again", "Nochmal"), BK.GOLD, Modifier.width(150.dp), height = 36.dp) {
                            g.lives = 3; g.score = 0; g.over = false; g.load(0); restart++
                        }
                        Btn(L("Konec", "Quit", "Beenden"), BK.GHOST, Modifier.width(150.dp), height = 36.dp) { Ark.on = false }
                    }
                }
            }
            // right: logo, scores, friends' best and the fire button
            Column(Modifier.width(236.dp).fillMaxHeight().padding(start = 18.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { ArkLogo() }
                    Box(Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x22FFFFFF)).pointerInput(Unit) {
                        awaitEachGesture { awaitFirstDown().consume(); val up = waitForUpOrCancellation(); if (up != null) { save(g.score); Ark.on = false } }
                    }, contentAlignment = Alignment.Center) { ArcadeText("✕", 13.sp, Color.White) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column { ArcadeText("1UP", 11.sp, Color(0xFFFF3B3B)); ArcadeText(g.score.toString(), 14.sp, Color.White) }
                    Column { ArcadeText("HIGH SCORE", 11.sp, Color(0xFFFF3B3B)); ArcadeText(best.toString(), 14.sp, Color.White) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ArcadeText("ROUND ${g.level + 1}", 11.sp, Color(0xFFFFE03A))
                    repeat(min(g.lives - 1, 6).coerceAtLeast(0)) {
                        Box(Modifier.size(16.dp, 5.dp).clip(RoundedCornerShape(3.dp)).background(Brush.horizontalGradient(listOf(Color(0xFFD8262E), Color(0xFFC9D1DB), Color(0xFFC9D1DB), Color(0xFFD8262E)))))
                    }
                }
                Spacer(Modifier.height(4.dp))
                ArcadeText(L("PŘÁTELÉ", "FRIENDS", "FREUNDE"), 10.sp, Color(0xFF6FD3FF))
                val rows = top.ifEmpty { if (best > 0) listOf(ArkTop(Game.P["hero"]?.name ?: "YOU", best, true)) else emptyList() }
                rows.take(6).forEachIndexed { i, r ->
                    Row(Modifier.fillMaxWidth()) {
                        ArcadeText("${i + 1}. " + r.name.uppercase().take(9), 11.sp, if (r.me) Color(0xFFFFE03A) else Color.White, Modifier.weight(1f))
                        ArcadeText(r.score.toString(), 11.sp, if (r.me) Color(0xFFFFE03A) else Color.White)
                    }
                }
                if (rows.isEmpty()) ArcadeText("—", 11.sp, Color(0x66FFFFFF))
                Spacer(Modifier.weight(1f))
                // fire: launch the ball, let go of a caught one, shoot the laser
                val stuck = g.balls.any { it.stuck }
                val label = when { stuck -> L("START", "START", "START"); g.power == 'L' -> L("PAL", "FIRE", "FEUER"); else -> L("PAL", "FIRE", "FEUER") }
                Box(
                    Modifier.fillMaxWidth().height(58.dp).clip(RoundedCornerShape(29.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFFFF6A6A), Color(0xFFD8262E), Color(0xFF8E1218))))
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown().consume()
                                g.launch(); g.fire()
                                waitForUpOrCancellation()
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) { ArcadeText(label, 20.sp, Color.White) }
            }
        }
    }
}

private fun lerpC(a: Color, b: Color, t: Float) = Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 1f)
