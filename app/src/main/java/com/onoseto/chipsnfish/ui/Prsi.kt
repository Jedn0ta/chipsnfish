package com.onoseto.chipsnfish.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.onoseto.chipsnfish.L
import com.onoseto.chipsnfish.game.Game
import kotlinx.coroutines.delay

/** Hidden Prší mode: switched on in Settings → App (tap the fish 7×); then the lobby offers Prší instead of poker practice. */
object Prsi {
    var on by mutableStateOf(false)
    var mode by mutableStateOf(false)
    fun load() { mode = Game.getS("prsi-mode") == "1" }
    fun toggle() {
        mode = !mode
        Game.setS("prsi-mode", if (mode) "1" else null)
        Game.toast(if (mode) L("Prší je zapnuté 🌧", "Prší mode on 🌧", "Prší-Modus an 🌧") else L("Zpátky k pokeru", "Back to poker", "Zurück zum Poker"))
    }
}

// cards: rank * 4 + suit (♠ ♥ ♦ ♣), ranks 7..A = 5..12 — the same codes the poker cards use
private fun rk(c: Int) = c / 4
private fun su(c: Int) = c % 4
private const val R7 = 5
private const val RQ = 10
private const val RA = 12
private const val RED7 = R7 * 4 + 1
private val SUITS = listOf("♠", "♥", "♦", "♣")
private val SUITCOL = listOf(Color.White, Color(0xFFFF4D4D), Color(0xFFFF4D4D), Color.White)
private val BOTS = listOf("Bobo", "Pepa", "Jarka", "Vašek", "Ryba")

private class PP(val name: String, val bot: Boolean) {
    val hand = mutableListOf<Int>()
    val table = mutableListOf<Int>()
    var out = false
    fun empty() = hand.isEmpty() && table.isEmpty()
    fun all() = hand + table
}

private class PrsiGame(nBots: Int) {
    val ps = mutableListOf(PP(Game.P["hero"]?.name?.ifBlank { null } ?: L("Ty", "You", "Du"), false)).also { l -> BOTS.take(nBots).forEach { l += PP(it, true) } }
    val deck = ArrayDeque<Int>()
    val pile = mutableListOf<Int>()
    var suit = 0
    var pend = 0
    var ace = false
    var turn = 0
    var justOut: Int? = null
    val places = mutableListOf<Int>()
    var over = false
    var msg = ""

    init {
        val cards = (1..5).flatMap { (R7 * 4 until 13 * 4).toList() }.shuffled()
        deck.addAll(cards)
        repeat(4) { ps.forEach { p -> p.hand += deck.removeFirst() } }
        repeat(4) { ps.forEach { p -> p.table += deck.removeFirst() } }
        // the first card face up: a plain one
        var top = deck.removeFirst()
        while (rk(top) == R7 || rk(top) == RA || rk(top) == RQ) { deck.addLast(top); top = deck.removeFirst() }
        pile += top; suit = su(top)
        msg = L("Začínáš ty.", "You start.", "Du fängst an.")
    }

    fun top() = pile.last()

    fun canPlay(c: Int): Boolean = when {
        ace -> rk(c) == RA
        pend > 0 -> rk(c) == R7
        rk(c) == RQ -> true
        else -> su(c) == suit || rk(c) == rk(top())
    }

    private fun draw(p: PP, n: Int) {
        repeat(n) {
            if (deck.isEmpty()) {
                if (pile.size <= 1) return
                val t = pile.removeAt(pile.size - 1)
                deck.addAll(pile.shuffled()); pile.clear(); pile += t
            }
            p.hand += deck.removeFirst()
        }
    }

    private fun nextFrom(i: Int): Int {
        var k = i
        repeat(ps.size) { k = (k + 1) % ps.size; if (!ps[k].out) return k }
        return i
    }

    /** A player who went out stays out unless the very next card is the red seven. */
    private fun settleOut() {
        val j = justOut ?: return
        justOut = null
        if (ps.count { !it.out } <= 1) finish()
        else msg = L("${ps[j].name} je venku!", "${ps[j].name} is out!", "${ps[j].name} ist raus!")
    }

    private fun finish() {
        ps.indices.filter { !ps[it].out }.forEach { ps[it].out = true; places += it }
        over = true
    }

    fun play(i: Int, c: Int, newSuit: Int? = null) {
        val p = ps[i]
        if (!p.hand.remove(c)) p.table.remove(c)
        pile += c
        suit = if (rk(c) == RQ) (newSuit ?: su(c)) else su(c)
        if (rk(c) == R7) pend += 2
        if (rk(c) == RA) ace = true
        val back = justOut
        if (back != null && c == RED7 && back != i) {
            // the red seven brings the last player back: he takes the sevens
            justOut = null
            ps[back].out = false; places.remove(back)
            draw(ps[back], pend); pend = 0
            msg = L("Červená sedma! ${ps[back].name} je zpátky ve hře.", "Red seven! ${ps[back].name} is back in.", "Rote Sieben! ${ps[back].name} ist zurück.")
        } else {
            settleOut()
            if (over) return
            msg = "${p.name}: " + when (rk(c)) {
                R7 -> L("sedma, bere se $pend", "seven, draw $pend", "Sieben, $pend ziehen")
                RA -> L("eso – přiznej eso, nebo stojíš", "ace – answer with an ace or stand", "Ass – Ass oder aussetzen")
                RQ -> L("dáma, mění na ${SUITS[suit]}", "queen, changes to ${SUITS[suit]}", "Dame, wechselt auf ${SUITS[suit]}")
                else -> L("hraje", "plays", "spielt")
            }
        }
        if (p.empty()) {
            p.out = true; places += i; justOut = i
            msg = L("${p.name} odhodil poslední kartu!", "${p.name} played the last card!", "${p.name} hat die letzte Karte gelegt!")
            if (ps.count { !it.out } == 0) { over = true; return }
        }
        turn = nextFrom(i)
    }

    /** Can't or won't play: stand on an ace, take the sevens, or draw one card. */
    fun pass(i: Int) {
        val p = ps[i]
        settleOut()
        if (over) return
        when {
            ace -> { ace = false; msg = L("${p.name} stojí", "${p.name} stands", "${p.name} setzt aus") }
            pend > 0 -> { draw(p, pend); msg = L("${p.name} bere $pend", "${p.name} draws $pend", "${p.name} zieht $pend"); pend = 0 }
            else -> { draw(p, 1); msg = L("${p.name} líže", "${p.name} draws", "${p.name} zieht") }
        }
        turn = nextFrom(i)
    }

    // the computer
    fun botMove() {
        val i = turn
        val p = ps[i]
        val can = p.all().filter { canPlay(it) }
        if (can.isEmpty()) { pass(i); return }
        val nxt = ps[nextFrom(i)]
        val nextFew = nxt.hand.size + nxt.table.size <= 2
        // the red seven right after someone went out: always
        val red = can.firstOrNull { it == RED7 && justOut != null && justOut != i }
        val pick = red ?: run {
            val plain = can.filter { rk(it) != RQ }
            val specials = plain.filter { rk(it) == R7 || rk(it) == RA }
            val counts = IntArray(4).also { a -> p.all().forEach { a[su(it)]++ } }
            when {
                nextFew && specials.isNotEmpty() -> specials.first()
                plain.isNotEmpty() -> plain.maxByOrNull { counts[su(it)] * 2 + (if (it in p.table) 1 else 0) }!!
                else -> can.first()
            }
        }
        val ns = if (rk(pick) == RQ) {
            val counts = IntArray(4).also { a -> p.all().filter { it != pick }.forEach { a[su(it)]++ } }
            counts.indices.maxByOrNull { counts[it] } ?: 0
        } else null
        play(i, pick, ns)
        // answering an ace with an ace keeps it alive; when the next one stands it's over
    }
}

@Composable
fun PrsiGameUi() {
    var bots by remember { mutableIntStateOf(Game.getS("prsi-bots")?.toIntOrNull() ?: 3) }
    var g by remember { mutableStateOf<PrsiGame?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var chooseFor by remember { mutableStateOf<Int?>(null) }
    val game = g

    // computer players move on their own
    LaunchedEffect(tick, game) {
        val gg = game ?: return@LaunchedEffect
        if (gg.over || !gg.ps[gg.turn].bot) return@LaunchedEffect
        delay(900)
        gg.botMove(); tick++
    }

    Box(Modifier.fillMaxSize().zIndex(80f).background(Brush.radialGradient(listOf(Color(0xFF1E6B45), Color(0xFF0B2E1E))))) {
        @Suppress("UNUSED_EXPRESSION") tick
        Row(Modifier.align(Alignment.TopEnd).padding(8.dp)) { Btn("✕", BK.GHOST, Modifier.width(48.dp), height = 32.dp) { Prsi.on = false } }
        if (game == null) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                T("🌧 PRŠÍ", 30.sp, Color.White, FontWeight.ExtraBold, letter = 3.sp)
                T(L("5 balíků · 4 karty v ruce a 4 otevřené na stole", "5 decks · 4 cards in hand and 4 face up on the table", "5 Decks · 4 Karten auf der Hand, 4 offen"), 13.sp, Color.White.copy(alpha = 0.8f))
                T(L("Sedma bere 2 · eso se musí přiznat · dáma mění · červená sedma vrací do hry", "Seven: draw 2 · answer an ace with an ace · queen changes suit · red seven brings a player back", "Sieben: 2 ziehen · Ass beantworten · Dame wechselt · rote Sieben holt zurück"), 11.sp, GlassMuted)
                T(L("Soupeři", "Opponents", "Gegner"), 12.sp, Color.White, FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..5).forEach { n -> Pill("$n", bots == n) { bots = n } }
                }
                Btn(L("Rozdat", "Deal", "Geben"), BK.GOLD, Modifier.width(180.dp), height = 42.dp) {
                    Game.setS("prsi-bots", bots.toString()); g = PrsiGame(bots); tick++
                }
            }
            return@Box
        }
        val me = game.ps[0]
        val myTurn = !game.over && game.turn == 0 && !me.out
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // opponents: cards in hand only as a number, their table cards face up
            Row(Modifier.fillMaxWidth().padding(end = 56.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                game.ps.drop(1).forEachIndexed { j, p ->
                    val i = j + 1
                    val turn = !game.over && game.turn == i
                    Column(
                        Modifier.clip(RoundedCornerShape(12.dp)).background(if (turn) Color(0x44FFE03A) else Color(0x22000000))
                            .border(1.dp, if (turn) Color(0xFFFFE03A) else Color(0x33FFFFFF), RoundedCornerShape(12.dp)).padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            T(p.name, 12.sp, Color.White, FontWeight.ExtraBold)
                            if (p.out) T(L("venku ${game.places.indexOf(i) + 1}.", "out ${game.places.indexOf(i) + 1}.", "raus ${game.places.indexOf(i) + 1}."), 10.sp, Color(0xFFFFE03A), FontWeight.Bold)
                            else Row(verticalAlignment = Alignment.CenterVertically) { CardBack(13.dp); T(" ${p.hand.size}", 11.sp, Color.White, num = true) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            p.table.forEach { CardView(it, 24.dp, "casino") }
                            if (p.table.isEmpty()) T("–", 11.sp, GlassMuted)
                        }
                    }
                }
            }
            // middle: draw pile, discard pile and what's going on
            Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.clickable(MutableInteractionSource(), null, enabled = myTurn) { game.pass(0); tick++ }) { CardBack(50.dp) }
                    T("${game.deck.size}", 10.sp, GlassMuted, num = true)
                }
                CardView(game.top(), 58.dp, "casino", glow = true)
                Column(Modifier.width(230.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        T(SUITS[game.suit], 26.sp, SUITCOL[game.suit], FontWeight.Bold)
                        if (game.pend > 0) T("+${game.pend}", 22.sp, Color(0xFFFF7A7A), FontWeight.ExtraBold)
                        if (game.ace) T(L("ESO!", "ACE!", "ASS!"), 18.sp, Color(0xFFFFE03A), FontWeight.ExtraBold)
                    }
                    T(game.msg, 12.sp, Color.White, FontWeight.Bold, maxLines = 2)
                    if (!game.over) T(if (myTurn) L("Jsi na tahu", "Your turn", "Du bist dran") else L("Hraje ${game.ps[game.turn].name}…", "${game.ps[game.turn].name} is playing…", "${game.ps[game.turn].name} spielt…"), 11.sp, if (myTurn) Color(0xFFFFE03A) else GlassMuted, FontWeight.Bold)
                }
            }
            // me: table cards (everyone sees them) and the hand
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    T(L("NA STOLE", "ON THE TABLE", "AUF DEM TISCH"), 9.sp, GlassMuted, FontWeight.ExtraBold, letter = 1.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        me.table.toList().forEach { c -> MyCard(c, myTurn && game.canPlay(c)) { if (rk(c) == RQ) chooseFor = c else { game.play(0, c); tick++ } } }
                    }
                }
                Box(Modifier.width(1.dp).size(1.dp, 60.dp).background(Color(0x33FFFFFF)))
                Column(Modifier.weight(1f)) {
                    T(L("V RUCE", "IN HAND", "AUF DER HAND"), 9.sp, GlassMuted, FontWeight.ExtraBold, letter = 1.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        me.hand.sortedWith(compareBy({ su(it) }, { rk(it) })).forEach { c ->
                            MyCard(c, myTurn && game.canPlay(c)) { if (rk(c) == RQ) chooseFor = c else { game.play(0, c); tick++ } }
                        }
                    }
                }
                if (myTurn) Btn(when { game.ace -> L("Stojím", "Stand", "Aussetzen"); game.pend > 0 -> L("Beru ${game.pend}", "Draw ${game.pend}", "${game.pend} ziehen"); else -> L("Líznout", "Draw", "Ziehen") },
                    BK.GOLD, Modifier.width(110.dp), height = 40.dp) { game.pass(0); tick++ }
            }
        }
        // queen: pick the suit
        chooseFor?.let { q ->
            Column(Modifier.align(Alignment.Center).clip(RoundedCornerShape(16.dp)).background(Color(0xF0102418)).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                T(L("Na jakou barvu měníš?", "Change to which suit?", "Welche Farbe?"), 14.sp, Color.White, FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SUITS.forEachIndexed { k, sym ->
                        Box(Modifier.size(54.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.1f)).clickable { chooseFor = null; game.play(0, q, k); tick++ },
                            contentAlignment = Alignment.Center) { T(sym, 30.sp, SUITCOL[k], FontWeight.Bold) }
                    }
                }
                Btn(L("Zpět", "Back", "Zurück"), BK.GHOST, Modifier.width(120.dp), height = 34.dp) { chooseFor = null }
            }
        }
        if (game.over) {
            Column(Modifier.align(Alignment.Center).clip(RoundedCornerShape(16.dp)).background(Color(0xF0102418)).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val mine = game.places.indexOf(0) + 1
                T(if (mine == 1) L("VYHRÁL JSI!", "YOU WIN!", "GEWONNEN!") else L("$mine. místo", "Place $mine", "Platz $mine"), 24.sp, if (mine == 1) Color(0xFFFFE03A) else Color.White, FontWeight.ExtraBold)
                game.places.forEachIndexed { k, i -> T("${k + 1}. ${game.ps[i].name}", 13.sp, Color.White.copy(alpha = 0.85f)) }
                Spacer(Modifier.size(4.dp))
                Btn(L("Znovu", "Again", "Nochmal"), BK.GOLD, Modifier.width(160.dp), height = 38.dp) { g = PrsiGame(bots); tick++ }
                Btn(L("Konec", "Quit", "Beenden"), BK.GHOST, Modifier.width(160.dp), height = 38.dp) { Prsi.on = false }
            }
        }
    }
}

@Composable
private fun MyCard(c: Int, ok: Boolean, onPlay: () -> Unit) {
    Box(Modifier.offset(y = if (ok) (-6).dp else 0.dp).alpha(if (ok) 1f else 0.55f).clickable(MutableInteractionSource(), null, enabled = ok) { onPlay() }) {
        CardView(c, 44.dp, "casino", glow = ok)
    }
}
