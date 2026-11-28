package com.onoseto.chipsnfish.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.onoseto.chipsnfish.L
import com.onoseto.chipsnfish.game.Chess
import com.onoseto.chipsnfish.game.Game
import com.onoseto.chipsnfish.online.Online
import com.onoseto.chipsnfish.online.Supa
import com.onoseto.chipsnfish.online.SupaCfg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.math.abs

/** Hidden chess: hold the fish chip in the lobby for 7 seconds. Against the computer (5 levels) or an online friend. */
object Sach {
    var on by mutableStateOf(false)
    /** an online game to open right away (accepted from the lobby) */
    var openId by mutableStateOf<Long?>(null)
    /** invites waiting for me, for the lobby banner */
    var invites by mutableStateOf<List<ChessInfo>>(emptyList())

    fun ready() = SupaCfg.configured && Supa.uid.isNotEmpty()

    suspend fun my(): List<ChessInfo> = (Supa.rpc("cf_chess_my") as JsonArray).map { ChessInfo.of(it.jsonObject) }

    fun pollInvites() {
        if (!ready()) return
        Game.scope.launch { runCatching { invites = my().filter { it.status == "invite" && it.black == Supa.uid } } }
    }

    fun answer(c: ChessInfo, yes: Boolean) {
        invites = invites.filter { it.id != c.id }
        Game.scope.launch {
            runCatching { Supa.rpc("cf_chess_answer", buildJsonObject { put("p_id", JsonPrimitive(c.id)); put("p_yes", JsonPrimitive(yes)) }) }
                .onSuccess { if (yes) { openId = c.id; on = true } }
                .onFailure { Game.toast(L("Pozvánka už neplatí.", "The invite is gone.", "Die Einladung ist weg.")) }
        }
    }
}

class ChessInfo(val id: Long, val white: String, val black: String, val wname: String, val bname: String, val moves: List<String>, val status: String, val result: String?) {
    companion object {
        fun of(o: JsonObject) = ChessInfo(
            o["id"]?.jsonPrimitive?.longOrNull ?: 0, o["white"]?.jsonPrimitive?.contentOrNull ?: "", o["black"]?.jsonPrimitive?.contentOrNull ?: "",
            o["wname"]?.jsonPrimitive?.contentOrNull ?: "?", o["bname"]?.jsonPrimitive?.contentOrNull ?: "?",
            o["moves"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(), o["status"]?.jsonPrimitive?.contentOrNull ?: "", o["result"]?.jsonPrimitive?.contentOrNull,
        )
    }
}

private val LEVELS = listOf(
    L("Začátečník", "Beginner", "Anfänger"), L("Hobby", "Casual", "Hobby"), L("Klubový", "Club", "Verein"),
    L("Pokročilý", "Advanced", "Fortgeschritten"), L("Mistr", "Master", "Meister"),
)
private val GLYPH = mapOf(Chess.K to "♚", Chess.Q to "♛", Chess.R to "♜", Chess.B to "♝", Chess.N to "♞", Chess.P to "♟︎")

/** One game in progress (either mode). */
private class ChessGame(val online: Long?, val me: Int, val level: Int, val opp: String) {
    var pos = Chess.start()
    val moves = mutableListOf<Int>()
    val keys = mutableListOf(pos.key())
    var over: String? = null
    var thinking by mutableStateOf(false)

    fun play(m: Int) {
        pos = Chess.make(pos, m); moves += m; keys += pos.key()
        over = when (Chess.end(pos, keys)) {
            Chess.End.MATE -> if (pos.side == me) "lost" else "won"
            Chess.End.STALEMATE -> "stalemate"; Chess.End.FIFTY -> "fifty"; Chess.End.MATERIAL -> "material"; Chess.End.REPEAT -> "repeat"
            Chess.End.NONE -> null
        }
    }

    fun undo(n: Int) {
        val keep = moves.dropLast(n)
        pos = Chess.start(); moves.clear(); keys.clear(); keys += pos.key(); over = null
        keep.forEach { play(it) }
    }

    /** rebuild from the server's list of moves */
    fun sync(list: List<String>) {
        if (list.size == moves.size) return
        val keep = moves.size.coerceAtMost(list.size)
        if (moves.map { Chess.uci(it) }.take(keep) != list.take(keep)) { pos = Chess.start(); moves.clear(); keys.clear(); keys += pos.key(); over = null }
        for (u in list.drop(moves.size)) { val m = Chess.parse(pos, u) ?: break; play(m) }
    }

    fun endText(): String = when (over) {
        "won" -> L("Mat! Vyhrál jsi 🏆", "Checkmate! You win 🏆", "Schachmatt! Gewonnen 🏆")
        "lost" -> L("Mat. Vyhrál $opp.", "Checkmate. $opp wins.", "Schachmatt. $opp gewinnt.")
        "stalemate" -> L("Pat – remíza", "Stalemate – draw", "Patt – Remis")
        "fifty" -> L("Remíza (50 tahů)", "Draw (50 moves)", "Remis (50 Züge)")
        "material" -> L("Remíza – málo materiálu", "Draw – not enough material", "Remis – zu wenig Material")
        "repeat" -> L("Remíza – opakování", "Draw – repetition", "Remis – Wiederholung")
        "resign-me" -> L("Vzdal jsi.", "You resigned.", "Aufgegeben.")
        "resign-opp" -> L("$opp to vzdal. Vyhrál jsi 🏆", "$opp resigned. You win 🏆", "$opp gibt auf. Gewonnen 🏆")
        "abandoned" -> L("Partie byla opuštěna.", "The game was abandoned.", "Partie verlassen.")
        else -> ""
    }
}

@Composable
fun ChessScreen() {
    var game by remember { mutableStateOf<ChessGame?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var level by remember { mutableIntStateOf(Game.getS("chess-level")?.toIntOrNull() ?: 3) }
    var color by remember { mutableIntStateOf(0) }            // 1 white, -1 black, 0 random
    var waiting by remember { mutableStateOf<ChessInfo?>(null) }
    var mine by remember { mutableStateOf<List<ChessInfo>>(emptyList()) }
    val g = game

    fun openOnline(c: ChessInfo) {
        val meW = c.white == Supa.uid
        game = ChessGame(c.id, if (meW) 1 else -1, 0, if (meW) c.bname else c.wname).also { it.sync(c.moves) }
        waiting = null; tick++
    }

    // opened from the lobby invite
    LaunchedEffect(Sach.openId) {
        val id = Sach.openId ?: return@LaunchedEffect
        Sach.openId = null
        runCatching { ChessInfo.of(Supa.rpc("cf_chess_get", buildJsonObject { put("p_id", JsonPrimitive(id)) }).jsonObject) }.onSuccess { openOnline(it) }
    }
    // setup screen: friends' invites, my running games, and whether my invite was accepted
    LaunchedEffect(g == null, waiting) {
        if (g != null || !Sach.ready()) return@LaunchedEffect
        Online.loadFriends()
        while (true) {
            runCatching { Sach.my() }.onSuccess { l -> mine = l }
            waiting?.let { w ->
                runCatching { ChessInfo.of(Supa.rpc("cf_chess_get", buildJsonObject { put("p_id", JsonPrimitive(w.id)) }).jsonObject) }.onSuccess { c ->
                    if (c.status == "play") { openOnline(c); return@LaunchedEffect }
                    if (c.status == "no") { waiting = null; Game.toast(L("${w.bname} teď hrát nechce.", "${w.bname} doesn't want to play now.", "${w.bname} will gerade nicht.")) }
                }
            }
            delay(if (waiting != null) 1500 else 5000)
        }
    }
    // online: fetch the opponent's moves
    LaunchedEffect(g) {
        val gg = g ?: return@LaunchedEffect
        val id = gg.online ?: return@LaunchedEffect
        while (true) {
            runCatching { ChessInfo.of(Supa.rpc("cf_chess_get", buildJsonObject { put("p_id", JsonPrimitive(id)) }).jsonObject) }.onSuccess { c ->
                val before = gg.moves.size
                gg.sync(c.moves)
                if (c.status == "over" && gg.over == null) {
                    gg.over = when {
                        c.result == "resign:white" -> if (gg.me == 1) "resign-me" else "resign-opp"
                        c.result == "resign:black" -> if (gg.me == -1) "resign-me" else "resign-opp"
                        c.result == "abandoned" -> "abandoned"
                        else -> gg.over
                    }
                }
                if (gg.moves.size != before || gg.over != null) tick++
            }
            if (gg.over != null) break
            delay(1500)
        }
    }
    // the computer's move
    LaunchedEffect(g, g?.moves?.size, g?.over) {
        val gg = g ?: return@LaunchedEffect
        if (gg.online != null || gg.over != null || gg.pos.side == gg.me) return@LaunchedEffect
        val ply = gg.moves.size
        gg.thinking = true
        try {
            val t0 = System.currentTimeMillis()
            val m = withContext(Dispatchers.Default) { Chess.best(gg.pos.copy(), gg.level) }
            val wait = 450 - (System.currentTimeMillis() - t0)
            if (wait > 0) delay(wait)
            if (m != null && game === gg && gg.moves.size == ply && gg.over == null) gg.play(m)
        } finally { gg.thinking = false }
        tick++
    }

    fun myMove(m: Int) {
        val gg = game ?: return
        val ply = gg.moves.size
        gg.play(m); tick++
        val id = gg.online ?: return
        val end = when (gg.over) { null -> null; "won" -> if (gg.me == 1) "mate:white" else "mate:black"; else -> gg.over }
        Game.scope.launch {
            runCatching {
                Supa.rpc("cf_chess_move", buildJsonObject {
                    put("p_id", JsonPrimitive(id)); put("p_ply", JsonPrimitive(ply)); put("p_move", JsonPrimitive(Chess.uci(m)))
                    if (end != null) put("p_end", JsonPrimitive(end))
                })
            }.onFailure { Game.toast(L("Tah se nepodařilo poslat.", "Couldn't send the move.", "Zug nicht gesendet.")); gg.undo(1); tick++ }
        }
    }

    Box(Modifier.fillMaxSize().zIndex(80f).background(Brush.radialGradient(listOf(Color(0xFF2A2018), Color(0xFF0C0906))))) {
        @Suppress("UNUSED_EXPRESSION") tick
        Box(Modifier.align(Alignment.TopEnd).padding(8.dp).zIndex(5f)) { Btn("✕", BK.GHOST, Modifier.width(48.dp), height = 32.dp) { Sach.on = false } }
        if (g == null) {
            Setup(level, { level = it; Game.setS("chess-level", it.toString()) }, color, { color = it }, waiting, mine,
                onAi = {
                    val me = if (color == 0) (if (kotlin.random.Random.nextBoolean()) 1 else -1) else color
                    game = ChessGame(null, me, level, L("Počítač", "Computer", "Computer") + " · " + LEVELS[level - 1]); tick++
                },
                onInvite = { f ->
                    Game.scope.launch {
                        runCatching { Supa.rpc("cf_chess_invite", buildJsonObject { put("p_to", JsonPrimitive(f.uid)) }).jsonPrimitive.content.toLong() }
                            .onSuccess { id -> waiting = ChessInfo(id, Supa.uid, f.uid, "", f.name, emptyList(), "invite", null) }
                            .onFailure { Game.toast(L("Výzvu se nepodařilo poslat.", "Couldn't send the challenge.", "Herausforderung fehlgeschlagen.")) }
                    }
                },
                onCancel = {
                    val w = waiting; waiting = null
                    if (w != null) Game.scope.launch { runCatching { Supa.rpc("cf_chess_resign", buildJsonObject { put("p_id", JsonPrimitive(w.id)) }) } }
                },
                onOpen = { openOnline(it) },
                onAnswer = { c, yes -> if (yes) Sach.answer(c, true) else Sach.answer(c, false); mine = mine.filter { it.id != c.id } },
            )
        } else Board(g, tick, onMove = { myMove(it) },
            onUndo = { g.undo(if (g.pos.side == g.me) 2 else 1); tick++ },
            onResign = {
                if (g.online != null) Game.scope.launch { runCatching { Supa.rpc("cf_chess_resign", buildJsonObject { put("p_id", JsonPrimitive(g.online)) }) } }
                g.over = "resign-me"; tick++
            },
            onNew = { game = null; tick++ })
    }
}

@Composable
private fun Setup(
    level: Int, setLevel: (Int) -> Unit, color: Int, setColor: (Int) -> Unit, waiting: ChessInfo?, mine: List<ChessInfo>,
    onAi: () -> Unit, onInvite: (com.onoseto.chipsnfish.online.OFriend) -> Unit, onCancel: () -> Unit, onOpen: (ChessInfo) -> Unit, onAnswer: (ChessInfo, Boolean) -> Unit,
) {
    Row(Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(30.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            T("♞ " + L("ŠACHY", "CHESS", "SCHACH"), 28.sp, Color(0xFFF2DDB0), FontWeight.ExtraBold, letter = 3.sp)
            T(L("Proti počítači", "Against the computer", "Gegen den Computer"), 14.sp, Color.White, FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { (1..5).forEach { n -> Pill("$n", level == n) { setLevel(n) } } }
            T(LEVELS[level - 1], 12.sp, Color(0xFFF2DDB0))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill("♔ " + L("Bílé", "White", "Weiß"), color == 1) { setColor(1) }
                Pill("♚ " + L("Černé", "Black", "Schwarz"), color == -1) { setColor(-1) }
                Pill("🎲 " + L("Náhodně", "Random", "Zufall"), color == 0) { setColor(0) }
            }
            Btn(L("Hrát", "Play", "Spielen"), BK.GOLD, Modifier.width(200.dp), height = 42.dp) { onAi() }
        }
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Spacer(Modifier.height(44.dp))
            T(L("Online s přítelem", "Online with a friend", "Online mit einem Freund"), 14.sp, Color.White, FontWeight.Bold)
            if (!Sach.ready()) { T(L("Pro online hru se přihlas.", "Sign in to play online.", "Für Online anmelden."), 12.sp, GlassMuted); return@Column }
            // invites for me and games in progress
            mine.forEach { c ->
                val invite = c.status == "invite" && c.black == Supa.uid
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x22FFFFFF)).padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val opp = if (c.white == Supa.uid) c.bname else c.wname
                    T(if (invite) L("$opp tě vyzývá", "$opp challenges you", "$opp fordert dich") else L("Partie s $opp", "Game with $opp", "Partie mit $opp"), 13.sp, Color.White, FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (invite) {
                        Btn(L("Hrát", "Play", "Spielen"), BK.GOLD, Modifier.width(80.dp), height = 32.dp) { onAnswer(c, true) }
                        Btn(L("Ne", "No", "Nein"), BK.GHOST, Modifier.width(56.dp), height = 32.dp) { onAnswer(c, false) }
                    } else Btn(L("Pokračovat", "Continue", "Weiter"), BK.GOLD, Modifier.width(110.dp), height = 32.dp) { onOpen(c) }
                }
            }
            if (waiting != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    T(L("Čekám, až ${waiting.bname} přijme…", "Waiting for ${waiting.bname}…", "Warte auf ${waiting.bname}…"), 13.sp, Color(0xFFF2DDB0), FontWeight.Bold, modifier = Modifier.weight(1f))
                    Btn(L("Zrušit", "Cancel", "Abbrechen"), BK.GHOST, Modifier.width(90.dp), height = 32.dp) { onCancel() }
                }
            } else {
                val on = Online.friends?.filter { it.online } ?: emptyList()
                if (on.isEmpty()) T(L("Nikdo z přátel teď není online.", "None of your friends is online right now.", "Kein Freund ist gerade online."), 12.sp, GlassMuted)
                on.forEach { f ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(C.win))
                        T(f.name, 13.sp, Color.White, FontWeight.Bold, modifier = Modifier.weight(1f))
                        Btn(L("Vyzvat", "Challenge", "Herausfordern"), BK.GOLD, Modifier.width(100.dp), height = 32.dp) { onInvite(f) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Board(g: ChessGame, tick: Int, onMove: (Int) -> Unit, onUndo: () -> Unit, onResign: () -> Unit, onNew: () -> Unit) {
    var sel by remember(g) { mutableIntStateOf(-1) }
    var promoFor by remember(g) { mutableStateOf<List<Int>?>(null) }
    val tm = rememberTextMeasurer()
    val myTurn = g.over == null && g.pos.side == g.me && !g.thinking
    val legal = remember(tick, g) { if (myTurn) Chess.legal(g.pos) else emptyList() }
    val last = g.moves.lastOrNull()
    val flip = g.me == -1
    Row(Modifier.fillMaxSize().padding(vertical = 8.dp, horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        // left: who plays, what happened
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            T("♞ " + L("ŠACHY", "CHESS", "SCHACH"), 20.sp, Color(0xFFF2DDB0), FontWeight.ExtraBold, letter = 2.sp)
            T((if (g.me == 1) "♚ " else "♔ ") + g.opp, 13.sp, Color.White, FontWeight.Bold)
            T((if (g.me == 1) "♔ " else "♚ ") + L("Ty", "You", "Du"), 13.sp, Color.White, FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            val st = when {
                g.over != null -> g.endText()
                g.thinking -> L("Počítač přemýšlí…", "The computer is thinking…", "Der Computer denkt…")
                myTurn -> if (Chess.inCheck(g.pos)) L("Šach! Jsi na tahu.", "Check! Your move.", "Schach! Du bist dran.") else L("Jsi na tahu.", "Your move.", "Du bist dran.")
                else -> if (Chess.inCheck(g.pos)) L("Šach! Hraje ${g.opp}…", "Check! ${g.opp} to move…", "Schach! ${g.opp} zieht…") else L("Hraje ${g.opp}…", "${g.opp} to move…", "${g.opp} zieht…")
            }
            T(st, 14.sp, if (g.over == "won" || g.over == "resign-opp") Color(0xFFFFE03A) else Color(0xFFF2DDB0), FontWeight.ExtraBold, maxLines = 3)
            // captured pieces
            val start = Chess.start().b
            for (side in intArrayOf(-g.me, g.me)) {
                val lost = (1..5).flatMap { t -> List((start.count { it == side * t } - g.pos.b.count { it == side * t }).coerceAtLeast(0)) { t } }
                if (lost.isNotEmpty()) T(lost.joinToString("") { (if (side > 0) "♙♘♗♖♕" else "♟♞♝♜♛")[it - 1].toString() }, 16.sp, Color(0xFFD8C8A8))
            }
            Spacer(Modifier.weight(1f))
            if (g.over == null) {
                if (g.online == null && g.moves.isNotEmpty() && !g.thinking) Btn("↶ " + L("Zpět", "Undo", "Zurück"), BK.GHOST, Modifier.width(150.dp), height = 34.dp) { sel = -1; onUndo() }
                Btn("🏳 " + L("Vzdát", "Resign", "Aufgeben"), BK.GHOST, Modifier.width(150.dp), height = 34.dp) {
                    Ui.confirm(L("Vzdát partii?", "Resign the game?", "Partie aufgeben?"), "", L("Vzdát", "Resign", "Aufgeben")) { onResign() }
                }
            } else Btn(L("Nová partie", "New game", "Neue Partie"), BK.GOLD, Modifier.width(150.dp), height = 38.dp) { onNew() }
        }
        // the board
        Box(Modifier.fillMaxHeight().width(340.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(340.dp).border(3.dp, Color(0xFF5A3A1E)).pointerInput(g, myTurn, tick) {
                detectTapGestures { o ->
                    if (!myTurn || promoFor != null) return@detectTapGestures
                    val cs = size.width / 8f
                    var c = (o.x / cs).toInt().coerceIn(0, 7); var r = 7 - (o.y / cs).toInt().coerceIn(0, 7)
                    if (flip) { c = 7 - c; r = 7 - r }
                    val s = Chess.sq(c, r)
                    val pc = g.pos.b[s]
                    if (sel >= 0) {
                        val ms = legal.filter { Chess.from(it) == sel && Chess.to(it) == s }
                        if (ms.size > 1) { promoFor = ms; return@detectTapGestures }
                        if (ms.size == 1) { sel = -1; onMove(ms[0]); return@detectTapGestures }
                    }
                    sel = if (pc != 0 && (pc > 0) == (g.me > 0) && legal.any { Chess.from(it) == s }) s else -1
                }
            }) {
                val cs = size.width / 8f
                fun xy(s: Int): Offset { var c = Chess.file(s); var r = Chess.rank(s); if (flip) { c = 7 - c; r = 7 - r }; return Offset(c * cs, (7 - r) * cs) }
                for (s in 0..63) {
                    val light = (Chess.file(s) + Chess.rank(s)) % 2 == 1
                    drawRect(if (light) Color(0xFFF0D9B5) else Color(0xFFB58863), xy(s), Size(cs, cs))
                }
                if (last != null) for (s in intArrayOf(Chess.from(last), Chess.to(last))) drawRect(Color(0x66CDD26A), xy(s), Size(cs, cs))
                if (sel >= 0) drawRect(Color(0x8879B4F0), xy(sel), Size(cs, cs))
                if (Chess.inCheck(g.pos)) { val k = Chess.kingSq(g.pos, g.pos.side); if (k >= 0) drawCircle(Brush.radialGradient(listOf(Color(0xCCFF2020), Color.Transparent), xy(k) + Offset(cs / 2, cs / 2), cs * 0.6f), cs * 0.6f, xy(k) + Offset(cs / 2, cs / 2)) }
                // coordinates
                for (i in 0..7) {
                    val fl = if (flip) 7 - i else i
                    val tx = tm.measure(('a' + fl).toString(), TextStyle(fontSize = 8.sp, color = Color(0xAA5A3A1E), fontWeight = FontWeight.Bold))
                    drawText(tx, topLeft = Offset(i * cs + cs - tx.size.width - 2f, size.height - tx.size.height))
                    val rk = if (flip) i + 1 else 8 - i
                    val ty = tm.measure(rk.toString(), TextStyle(fontSize = 8.sp, color = Color(0xAA5A3A1E), fontWeight = FontWeight.Bold))
                    drawText(ty, topLeft = Offset(2f, i * cs + 1f))
                }
                // pieces: the same filled shapes, white ones light with a dark outline
                for (s in 0..63) {
                    val pc = g.pos.b[s]; if (pc == 0) continue
                    val gl = GLYPH[abs(pc)] ?: continue
                    val fs = (cs * 0.78f / density).sp
                    val fill = tm.measure(gl, TextStyle(fontSize = fs, color = if (pc > 0) Color(0xFFFFFBF0) else Color(0xFF1A1410)))
                    val line = tm.measure(gl, TextStyle(fontSize = fs, color = if (pc > 0) Color(0xFF1A1410) else Color(0xFFE8DCC8), drawStyle = Stroke(width = cs * 0.035f)))
                    val o = xy(s) + Offset((cs - fill.size.width) / 2, (cs - fill.size.height) / 2)
                    drawText(fill, topLeft = o); drawText(line, topLeft = o)
                }
                // where the selected piece can go
                if (sel >= 0) legal.filter { Chess.from(it) == sel }.map { Chess.to(it) }.distinct().forEach { t ->
                    val c = xy(t) + Offset(cs / 2, cs / 2)
                    if (g.pos.b[t] != 0) drawCircle(Color(0x66203020), cs * 0.46f, c, style = Stroke(cs * 0.08f)) else drawCircle(Color(0x55203020), cs * 0.15f, c)
                }
            }
            promoFor?.let { ms ->
                Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xF0241A12)).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (t in intArrayOf(Chess.Q, Chess.R, Chess.B, Chess.N)) {
                        val m = ms.firstOrNull { Chess.promo(it) == t } ?: continue
                        Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFF0D9B5)).pointerInput(m) { detectTapGestures { promoFor = null; sel = -1; onMove(m) } },
                            contentAlignment = Alignment.Center) { T(GLYPH[t] ?: "?", 34.sp, if (g.me > 0) Color(0xFF6B5A40) else Color(0xFF1A1410)) }
                    }
                }
            }
        }
        // right: the moves
        Column(Modifier.weight(1f).fillMaxHeight().padding(top = 40.dp)) {
            T(L("TAHY", "MOVES", "ZÜGE"), 10.sp, GlassMuted, FontWeight.ExtraBold, letter = 2.sp)
            Column(Modifier.verticalScroll(rememberScrollState(Int.MAX_VALUE))) {
                g.moves.chunked(2).forEachIndexed { i, pair ->
                    T("${i + 1}. " + pair.joinToString("   ") { m -> Chess.name(Chess.from(m)) + "-" + Chess.name(Chess.to(m)) + (if (Chess.promo(m) != 0) "=" + "?NBRQ"[Chess.promo(m) - 1] else "") }, 12.sp, Color(0xFFD8C8A8), num = true)
                }
            }
        }
    }
}
