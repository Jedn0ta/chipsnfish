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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.onoseto.chipsnfish.L
import kotlinx.coroutines.delay
import kotlin.random.Random

/** Hidden battleships against the computer: drag the fish chip onto your own avatar in the lobby. */
object Lode {
    var on by mutableStateOf(false)
}

private const val N = 10
private val SIZES = listOf(5, 4, 3, 3, 2)

private class Ship(val len: Int, var x: Int, var y: Int, var hor: Boolean) {
    fun cells() = (0 until len).map { if (hor) (x + it) to y else x to (y + it) }
}

private fun fits(ships: List<Ship>, s: Ship, x: Int, y: Int, hor: Boolean): Boolean {
    val cells = (0 until s.len).map { if (hor) (x + it) to y else x to (y + it) }
    if (cells.any { it.first !in 0 until N || it.second !in 0 until N }) return false
    // ships may not touch, not even at the corners
    val busy = ships.filter { it !== s }.flatMap { o -> o.cells().flatMap { (cx, cy) -> (-1..1).flatMap { dx -> (-1..1).map { dy -> (cx + dx) to (cy + dy) } } } }.toSet()
    return cells.none { it in busy }
}

private fun randomFleet(): List<Ship> {
    while (true) {
        val ships = mutableListOf<Ship>()
        var ok = true
        for (l in SIZES) {
            val s = Ship(l, 0, 0, true)
            var placed = false
            repeat(300) {
                if (placed) return@repeat
                val hor = Random.nextBoolean(); val x = Random.nextInt(N); val y = Random.nextInt(N)
                if (fits(ships, s, x, y, hor)) { s.x = x; s.y = y; s.hor = hor; ships += s; placed = true }
            }
            if (!placed) { ok = false; break }
        }
        if (ok) return ships
    }
}

private class Board(val ships: List<Ship>) {
    val shots = HashMap<Pair<Int, Int>, Boolean>()     // cell → hit?
    fun shipAt(c: Pair<Int, Int>) = ships.firstOrNull { c in it.cells() }
    fun sunk(s: Ship) = s.cells().all { shots[it] == true }
    fun allSunk() = ships.all { sunk(it) }
    /** returns 0 miss, 1 hit, 2 sunk, -1 already shot */
    fun fire(c: Pair<Int, Int>): Int {
        if (shots.containsKey(c)) return -1
        val s = shipAt(c)
        shots[c] = s != null
        if (s == null) return 0
        if (sunk(s)) {
            // around a sunk ship there can't be anything: mark it as water
            s.cells().forEach { (cx, cy) -> for (dx in -1..1) for (dy in -1..1) { val q = (cx + dx) to (cy + dy); if (q.first in 0 until N && q.second in 0 until N && !shots.containsKey(q)) shots[q] = false } }
            return 2
        }
        return 1
    }
}

/** The computer: hunts on a checkerboard, then follows up hits along the line. */
private fun aiShot(b: Board): Pair<Int, Int> {
    val hits = b.shots.filter { it.value }.keys.filter { c -> b.shipAt(c)?.let { !b.sunk(it) } == true }
    fun free(c: Pair<Int, Int>) = c.first in 0 until N && c.second in 0 until N && !b.shots.containsKey(c)
    if (hits.isNotEmpty()) {
        if (hits.size >= 2) {
            val hor = hits.map { it.second }.distinct().size == 1
            val cand = if (hor) {
                val y = hits[0].second; listOf((hits.minOf { it.first } - 1) to y, (hits.maxOf { it.first } + 1) to y)
            } else {
                val x = hits[0].first; listOf(x to (hits.minOf { it.second } - 1), x to (hits.maxOf { it.second } + 1))
            }.filter { free(it) }
            if (cand.isNotEmpty()) return cand.random()
        }
        val around = hits.flatMap { (x, y) -> listOf((x + 1) to y, (x - 1) to y, x to (y + 1), x to (y - 1)) }.filter { free(it) }
        if (around.isNotEmpty()) return around.random()
    }
    val all = (0 until N).flatMap { x -> (0 until N).map { y -> x to y } }.filter { free(it) }
    val parity = all.filter { (it.first + it.second) % 2 == 0 }
    return (parity.ifEmpty { all }).random()
}

@Composable
fun LodeGame() {
    var phase by remember { mutableStateOf("build") }      // build · play · over
    var mine by remember { mutableStateOf(randomFleet()) }
    var me by remember { mutableStateOf(Board(mine)) }
    var pc by remember { mutableStateOf(Board(randomFleet())) }
    var myTurn by remember { mutableStateOf(true) }
    var tick by remember { mutableIntStateOf(0) }
    var msg by remember { mutableStateOf(L("Postav si lodě: táhni je, ťuknutím otočíš.", "Place your ships: drag them, tap to turn.", "Stelle deine Schiffe auf: ziehen, tippen zum Drehen.")) }
    var won by remember { mutableStateOf(false) }

    fun newGame() {
        mine = randomFleet(); me = Board(mine); pc = Board(randomFleet()); phase = "build"; myTurn = true; won = false
        msg = L("Postav si lodě: táhni je, ťuknutím otočíš.", "Place your ships: drag them, tap to turn.", "Stelle deine Schiffe auf: ziehen, tippen zum Drehen."); tick++
    }

    // the computer's turn (a hit means it shoots again)
    LaunchedEffect(myTurn, phase) {
        if (phase != "play" || myTurn) return@LaunchedEffect
        while (true) {
            delay(750)
            val c = aiShot(me)
            val r = me.fire(c); tick++
            if (me.allSunk()) { phase = "over"; won = false; msg = L("Počítač potopil celou tvou flotilu.", "The computer sank your whole fleet.", "Der Computer hat deine Flotte versenkt."); break }
            if (r == 0) { msg = L("Počítač minul. Střílíš ty.", "The computer missed. Your shot.", "Daneben. Du bist dran."); myTurn = true; break }
            msg = if (r == 2) L("Počítač ti potopil loď!", "The computer sank your ship!", "Schiff versenkt!") else L("Počítač zasáhl a střílí znovu…", "Hit! The computer fires again…", "Treffer! Der Computer schießt nochmal…")
        }
    }

    Box(Modifier.fillMaxSize().zIndex(80f).background(Brush.verticalGradient(listOf(Color(0xFF06223F), Color(0xFF020B18))))) {
        @Suppress("UNUSED_EXPRESSION") tick
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                T("⚓ " + L("LODĚ", "BATTLESHIPS", "SCHIFFE"), 20.sp, Color.White, FontWeight.ExtraBold, letter = 2.sp)
                T(msg, 13.sp, Color(0xFFBFE3FF), FontWeight.Bold, maxLines = 1, fit = true, modifier = Modifier.width(430.dp))
                Btn("✕", BK.GHOST, Modifier.width(48.dp), height = 32.dp) { Lode.on = false }
            }
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.Top) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    T(L("TVOJE MOŘE", "YOUR SEA", "DEIN MEER"), 10.sp, Color(0xFF7FB8E8), FontWeight.ExtraBold, letter = 2.sp)
                    Grid(me, showShips = true, build = phase == "build", onMove = { tick++ }, onShot = null)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    T(L("MOŘE POČÍTAČE", "COMPUTER'S SEA", "MEER DES COMPUTERS"), 10.sp, Color(0xFFFF9C9C), FontWeight.ExtraBold, letter = 2.sp)
                    if (phase == "build") {
                        Column(Modifier.size(260.dp), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                            T(L("Flotila: 5 · 4 · 3 · 3 · 2", "Fleet: 5 · 4 · 3 · 3 · 2", "Flotte: 5 · 4 · 3 · 3 · 2"), 13.sp, Color.White, FontWeight.Bold)
                            T(L("Lodě se nesmí dotýkat ani rohem.", "Ships may not touch, not even at a corner.", "Schiffe dürfen sich nicht berühren."), 11.sp, GlassMuted)
                            Btn("🎲 " + L("Náhodně", "Random", "Zufällig"), BK.GHOST, Modifier.width(180.dp), height = 38.dp) { mine = randomFleet(); me = Board(mine); tick++ }
                            Btn("⚓ " + L("Do boje!", "Battle!", "Los geht's!"), BK.GOLD, Modifier.width(180.dp), height = 42.dp) {
                                phase = "play"; myTurn = true; msg = L("Střílej do moře počítače. Zásah = střílíš znovu.", "Fire at the computer's sea. A hit = shoot again.", "Schieß aufs Meer. Treffer = nochmal.")
                            }
                        }
                    } else Grid(pc, showShips = phase == "over", build = false, onMove = {}, onShot = { c ->
                        if (phase != "play" || !myTurn) return@Grid
                        val r = pc.fire(c)
                        if (r < 0) return@Grid
                        tick++
                        if (pc.allSunk()) { phase = "over"; won = true; msg = L("Vyhrál jsi! Celá flotila počítače je na dně.", "You win! The whole computer fleet is sunk.", "Gewonnen!") }
                        else if (r == 0) { myTurn = false; msg = L("Voda. Střílí počítač…", "Miss. The computer fires…", "Wasser. Der Computer schießt…") }
                        else msg = if (r == 2) L("Potopeno! Střílej dál.", "Sunk! Fire again.", "Versenkt! Weiter.") else L("Zásah! Střílej znovu.", "Hit! Fire again.", "Treffer! Nochmal.")
                    })
                }
            }
        }
        if (phase == "over") {
            Column(Modifier.align(Alignment.Center).clip(RoundedCornerShape(16.dp)).background(Color(0xE0081830)).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                T(if (won) L("VÍTĚZSTVÍ!", "VICTORY!", "SIEG!") else L("PROHRA", "DEFEAT", "NIEDERLAGE"), 24.sp, if (won) Color(0xFFFFE03A) else Color(0xFFFF7A7A), FontWeight.ExtraBold)
                Btn(L("Hrát znovu", "Play again", "Nochmal"), BK.GOLD, Modifier.width(170.dp), height = 38.dp) { newGame() }
                Btn(L("Konec", "Quit", "Beenden"), BK.GHOST, Modifier.width(170.dp), height = 38.dp) { Lode.on = false }
            }
        }
    }
}

@Composable
private fun Grid(b: Board, showShips: Boolean, build: Boolean, onMove: () -> Unit, onShot: ((Pair<Int, Int>) -> Unit)?) {
    var drag by remember { mutableStateOf<Ship?>(null) }
    var dragAt by remember { mutableStateOf(Offset.Zero) }
    var grab by remember { mutableStateOf(0 to 0) }
    var frame by remember { mutableIntStateOf(0) }
    val shot by androidx.compose.runtime.rememberUpdatedState(onShot)
    val moveCb by androidx.compose.runtime.rememberUpdatedState(onMove)
    Canvas(
        Modifier.size(260.dp).pointerInput(b, build) {
            awaitEachGesture {
                val d = awaitFirstDown()
                val cs = size.width / N.toFloat()
                val c0 = (d.position.x / cs).toInt().coerceIn(0, N - 1) to (d.position.y / cs).toInt().coerceIn(0, N - 1)
                if (build) {
                    val s = b.shipAt(c0)
                    var moved = false
                    if (s != null) { drag = s; grab = (c0.first - s.x) to (c0.second - s.y); dragAt = d.position }
                    while (true) {
                        val e = awaitPointerEvent()
                        val ch = e.changes.firstOrNull() ?: break
                        if (!ch.pressed) break
                        if ((ch.position - d.position).getDistance() > cs * 0.4f) moved = true
                        dragAt = ch.position; frame++
                        ch.consume()
                    }
                    if (s != null) {
                        if (moved) {
                            val nx = (dragAt.x / cs).toInt() - grab.first; val ny = (dragAt.y / cs).toInt() - grab.second
                            if (fits(b.ships, s, nx, ny, s.hor)) { s.x = nx; s.y = ny }
                        } else {
                            // tap = turn around the grabbed cell
                            if (fits(b.ships, s, s.x, s.y, !s.hor)) s.hor = !s.hor
                            else if (fits(b.ships, s, c0.first, c0.second, !s.hor)) { s.x = c0.first; s.y = c0.second; s.hor = !s.hor }
                        }
                        drag = null; moveCb(); frame++
                    }
                } else {
                    val up = run {
                        while (true) { val e = awaitPointerEvent(); val ch = e.changes.firstOrNull() ?: break; if (!ch.pressed) return@run true }
                        false
                    }
                    if (up) shot?.invoke(c0)
                }
            }
        },
    ) {
        @Suppress("UNUSED_EXPRESSION") frame
        val cs = size.width / N
        // water
        drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF0E4C86), Color(0xFF072A52))), cornerRadius = CornerRadius(8f))
        for (i in 0..N) {
            drawLine(Color(0x33FFFFFF), Offset(i * cs, 0f), Offset(i * cs, size.height), 1f)
            drawLine(Color(0x33FFFFFF), Offset(0f, i * cs), Offset(size.width, i * cs), 1f)
        }
        // ships
        b.ships.forEach { s ->
            val sunk = b.sunk(s)
            if (!showShips && !sunk) return@forEach
            val dragging = drag === s
            val ox = if (dragging) dragAt.x - (grab.first + 0.5f) * cs - s.x * cs else 0f
            val oy = if (dragging) dragAt.y - (grab.second + 0.5f) * cs - s.y * cs else 0f
            val tl = Offset(s.x * cs + 3f + ox, s.y * cs + 3f + oy)
            val sz = if (s.hor) Size(s.len * cs - 6f, cs - 6f) else Size(cs - 6f, s.len * cs - 6f)
            val col = if (sunk) Color(0xFF5A2A2A) else Color(0xFF9AA6B5)
            drawRoundRect(Brush.linearGradient(listOf(col, Color(0xFF4A5566)), tl, tl + Offset(sz.width, sz.height)), tl, sz, CornerRadius(cs * 0.4f), alpha = if (dragging) 0.75f else 1f)
            // portholes / deck
            for (i in 0 until s.len) {
                val c = if (s.hor) Offset(tl.x + (i + 0.5f) * cs - 3f, tl.y + sz.height / 2) else Offset(tl.x + sz.width / 2, tl.y + (i + 0.5f) * cs - 3f)
                drawCircle(Color(0xFF26303D), cs * 0.12f, c)
            }
        }
        // shots
        b.shots.forEach { (c, hit) ->
            val ctr = Offset((c.first + 0.5f) * cs, (c.second + 0.5f) * cs)
            if (hit) {
                drawCircle(Color(0xFFFF8A1E), cs * 0.36f, ctr)
                drawCircle(Color(0xFFFFE03A), cs * 0.18f, ctr)
                drawLine(Color(0xFF3A0000), ctr - Offset(cs * 0.28f, cs * 0.28f), ctr + Offset(cs * 0.28f, cs * 0.28f), 3f)
                drawLine(Color(0xFF3A0000), ctr - Offset(cs * 0.28f, -cs * 0.28f), ctr + Offset(cs * 0.28f, -cs * 0.28f), 3f)
            } else {
                drawCircle(Color(0x88FFFFFF), cs * 0.1f, ctr)
                drawCircle(Color(0x44FFFFFF), cs * 0.22f, ctr, style = Stroke(1.5f))
            }
        }
    }
}
