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

/** One game in progress (either mode). */
private class ChessGame(val online: Long?, val me: Int, val level: Int, val opp: String) {
    var pos = Chess.start()
    val moves = mutableListOf<Int>()
    val keys = mutableListOf(pos.key())
    var over: String? = null
    var thinking by mutableStateOf(false)

    val sans = mutableListOf<String>()
    var hint by mutableStateOf<Int?>(null)

    fun play(m: Int) {
        sans += Chess.san(pos, m, L("KDVSJ", "KQRBN", "KDTLS"))
        hint = null
        pos = Chess.make(pos, m); moves += m; keys += pos.key()
        over = when (Chess.end(pos, keys)) {
            Chess.End.MATE -> if (pos.side == me) "lost" else "won"
            Chess.End.STALEMATE -> "stalemate"; Chess.End.FIFTY -> "fifty"; Chess.End.MATERIAL -> "material"; Chess.End.REPEAT -> "repeat"
            Chess.End.NONE -> null
        }
    }

    fun undo(n: Int) {
        val keep = moves.dropLast(n)
        pos = Chess.start(); moves.clear(); sans.clear(); keys.clear(); keys += pos.key(); over = null
        keep.forEach { play(it) }
    }

    /** rebuild from the server's list of moves */
    fun sync(list: List<String>) {
        if (list.size == moves.size) return
        val keep = moves.size.coerceAtMost(list.size)
        if (moves.map { Chess.uci(it) }.take(keep) != list.take(keep)) { pos = Chess.start(); moves.clear(); sans.clear(); keys.clear(); keys += pos.key(); over = null }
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
    var three by remember { mutableStateOf(Game.getS("chess-3d") != "0") }
    val myTurn = g.over == null && g.pos.side == g.me && !g.thinking
    val legal = remember(tick, g, g.moves.size) { if (myTurn) Chess.legal(g.pos) else emptyList() }
    val last = g.moves.lastOrNull()
    val flip = g.me == -1
    // slide the last move
    val slide = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(g, g.moves.size) {
        if (g.moves.isEmpty()) return@LaunchedEffect
        slide.snapTo(0f)
        slide.animateTo(1f, androidx.compose.animation.core.tween(320, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var failed3d by remember { mutableStateOf(false) }
    // a tap on square s: pick a piece, or move the picked one there
    fun onSquare(s: Int) {
        if (!myTurn || promoFor != null) return
        val pc = g.pos.b[s]
        if (sel >= 0) {
            val ms = legal.filter { Chess.from(it) == sel && Chess.to(it) == s }
            if (ms.size > 1) { promoFor = ms; return }
            if (ms.size == 1) { sel = -1; onMove(ms[0]); return }
        }
        sel = if (pc != 0 && (pc > 0) == (g.me > 0) && legal.any { Chess.from(it) == s }) s else -1
    }
    // the last move slides (and the rook too when castling)
    val anims = remember(g, g.moves.size) {
        val m = g.moves.lastOrNull() ?: return@remember emptyList<Chess3DView.Anim>()
        val t0 = android.os.SystemClock.uptimeMillis()
        val pc = g.pos.b[Chess.to(m)]
        buildList {
            add(Chess3DView.Anim(pc, Chess.from(m), Chess.to(m), t0))
            if (Chess.flag(m) == Chess.F_CASTLE) {
                val home = Chess.rank(Chess.from(m)); val k = Chess.file(Chess.to(m)) == 6
                add(Chess3DView.Anim(g.pos.b[Chess.sq(if (k) 5 else 3, home)], Chess.sq(if (k) 7 else 0, home), Chess.sq(if (k) 5 else 3, home), t0))
            }
        }
    }

    Row(Modifier.fillMaxSize().padding(vertical = 6.dp, horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // left: the two players, status, buttons
        Column(Modifier.width(186.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            T("♞ " + L("ŠACHY", "CHESS", "SCHACH"), 18.sp, Color(0xFFF2DDB0), FontWeight.ExtraBold, letter = 2.sp)
            val mat = Chess.material(g.pos) * g.me
            PlayerTag(g.opp, -g.me, !myTurn && g.over == null, if (mat < 0) "+${-mat}" else null, g.pos, Chess.start())
            PlayerTag(L("Ty", "You", "Du"), g.me, myTurn, if (mat > 0) "+$mat" else null, g.pos, Chess.start())
            val st = when {
                g.over != null -> g.endText()
                g.thinking -> L("Počítač přemýšlí…", "The computer is thinking…", "Der Computer denkt…")
                myTurn -> if (Chess.inCheck(g.pos)) L("Šach! Jsi na tahu.", "Check! Your move.", "Schach! Du bist dran.") else L("Jsi na tahu.", "Your move.", "Du bist dran.")
                else -> if (Chess.inCheck(g.pos)) L("Šach! Hraje ${g.opp}…", "Check! ${g.opp} to move…", "Schach! ${g.opp} zieht…") else L("Hraje ${g.opp}…", "${g.opp} to move…", "${g.opp} zieht…")
            }
            T(st, 13.sp, if (g.over == "won" || g.over == "resign-opp") Color(0xFFFFE03A) else Color(0xFFF2DDB0), FontWeight.ExtraBold, maxLines = 3)
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill("3D", three) { three = true; Game.setS("chess-3d", null) }
                Pill("2D", !three) { three = false; Game.setS("chess-3d", "0") }
            }
            if (three && !failed3d) T(L("Tažením prstu desku otočíš.", "Drag to turn the board.", "Ziehen dreht das Brett."), 10.sp, GlassMuted)
            if (g.over == null) {
                if (g.online == null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Btn("↶", BK.GHOST, Modifier.width(56.dp), height = 34.dp) { if (g.moves.isNotEmpty() && !g.thinking) { sel = -1; onUndo() } }
                    Btn("💡 " + L("Rada", "Hint", "Tipp"), BK.GHOST, Modifier.width(110.dp), height = 34.dp) {
                        if (myTurn) scope.launch { g.hint = withContext(Dispatchers.Default) { Chess.best(g.pos.copy(), 4) } }
                    }
                }
                Btn("🏳 " + L("Vzdát", "Resign", "Aufgeben"), BK.GHOST, Modifier.width(172.dp), height = 34.dp) {
                    Ui.confirm(L("Vzdát partii?", "Resign the game?", "Partie aufgeben?"), "", L("Vzdát", "Resign", "Aufgeben")) { onResign() }
                }
            } else Btn(L("Nová partie", "New game", "Neue Partie"), BK.GOLD, Modifier.width(172.dp), height = 38.dp) { onNew() }
        }
        // the board
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
            val hint = g.hint
            if (three && !failed3d) androidx.compose.ui.viewinterop.AndroidView(
                factory = { c -> Chess3DView(c).apply { onFail = { failed3d = true; Game.toast(L("3D tu nejde, ukazuju 2D.", "3D doesn't work here, showing 2D.", "3D geht hier nicht, zeige 2D.")) } } },
                modifier = Modifier.fillMaxSize(),
                update = { v ->
                    @Suppress("UNUSED_EXPRESSION") tick
                    v.onTap = { sq -> onSquare(sq) }
                    v.scene = Chess3DView.Scene(
                        g.pos.b.copyOf(), g.me == -1, sel,
                        if (sel >= 0) legal.filter { Chess.from(it) == sel }.map { Chess.to(it) }.distinct() else emptyList(),
                        last, hint, if (Chess.inCheck(g.pos)) Chess.kingSq(g.pos, g.pos.side) else -1, anims,
                    )
                },
            ) else Canvas(Modifier.fillMaxSize().pointerInput(g, myTurn, tick, three) {
                detectTapGestures { o ->
                    if (!myTurn || promoFor != null) return@detectTapGestures
                    val bxbt: Pair<Float, Float>? = if (three) proj3d(size.width.toFloat(), size.height.toFloat()).back(o)
                        else { val cs = min2d(size.width.toFloat(), size.height.toFloat()); val ox = (size.width - cs * 8) / 2; val oy = (size.height - cs * 8) / 2
                            val bx = (o.x - ox) / cs; val bt = 8f - (o.y - oy) / cs; if (bx in 0f..8f && bt in 0f..8f) bx to bt else null }
                    val (bx, bt) = bxbt ?: run { sel = -1; return@detectTapGestures }
                    var c = bx.toInt().coerceIn(0, 7); var r = bt.toInt().coerceIn(0, 7)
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
                @Suppress("UNUSED_EXPRESSION") tick
                // board square → view coords (bx, bt)
                fun view(sq: Int): Pair<Float, Float> { var c = Chess.file(sq); var r = Chess.rank(sq); if (flip) { c = 7 - c; r = 7 - r }; return c.toFloat() to r.toFloat() }
                val pr = proj3d(size.width, size.height)
                val cs2 = min2d(size.width, size.height); val ox = (size.width - cs2 * 8) / 2; val oy = (size.height - cs2 * 8) / 2
                fun quad(bx: Float, bt: Float, w: Float = 1f, h: Float = 1f): androidx.compose.ui.graphics.Path =
                    if (three) pr.quad(bx, bt, w, h) else androidx.compose.ui.graphics.Path().apply { addRect(androidx.compose.ui.geometry.Rect(ox + bx * cs2, oy + (8 - bt - h) * cs2, ox + (bx + w) * cs2, oy + (8 - bt) * cs2)) }
                fun at(bx: Float, bt: Float): Offset = if (three) pr.pt(bx, bt) else Offset(ox + bx * cs2, oy + (8 - bt) * cs2)
                fun sc(bt: Float): Float = if (three) pr.scale(bt) else cs2

                // the wooden frame (and its front edge in 3D)
                if (three) {
                    val fr = .45f
                    val frame = pr.quad(-fr, -fr, 8 + 2 * fr, 8 + 2 * fr)
                    val a = pr.pt(-fr, -fr); val b = pr.pt(8 + fr, -fr)
                    val edge = androidx.compose.ui.graphics.Path().apply { moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(b.x, b.y + pr.cell * .32f); lineTo(a.x, a.y + pr.cell * .32f); close() }
                    drawPath(edge, Brush.verticalGradient(listOf(Color(0xFF4A2C14), Color(0xFF1E1008)), a.y, a.y + pr.cell * .32f))
                    drawPath(frame, Brush.verticalGradient(listOf(Color(0xFF3B2412), Color(0xFF6A4322)), pr.pt(0f, 8 + fr).y, a.y))
                } else drawRect(Color(0xFF5A3A1E), Offset(ox - cs2 * .3f, oy - cs2 * .3f), Size(cs2 * 8.6f, cs2 * 8.6f))
                // squares with a bit of wood grain
                for (r in 0..7) for (c in 0..7) {
                    val light = (c + r) % 2 == 1
                    val q = quad(c.toFloat(), r.toFloat())
                    val p0 = at(c.toFloat(), r.toFloat()); val p1 = at(c + 1f, r + 1f)
                    drawPath(q, Brush.linearGradient(
                        if (light) listOf(Color(0xFFF3DFBC), Color(0xFFE6CC9E), Color(0xFFF0D9B2)) else listOf(Color(0xFFB07A4E), Color(0xFF9C6640), Color(0xFFAE7849)),
                        p0, p1))
                }
                fun mark(sq: Int, col: Color) { val (bx, bt) = view(sq); drawPath(quad(bx, bt), col) }
                if (last != null) { mark(Chess.from(last), Color(0x66D8E05A)); mark(Chess.to(last), Color(0x77D8E05A)) }
                if (hint != null) { mark(Chess.from(hint), Color(0x6655B4FF)); mark(Chess.to(hint), Color(0x8855B4FF)) }
                if (sel >= 0) mark(sel, Color(0x8859A6F0))
                if (Chess.inCheck(g.pos)) {
                    val k = Chess.kingSq(g.pos, g.pos.side)
                    if (k >= 0) { val (bx, bt) = view(k); val c = at(bx + .5f, bt + .5f); drawCircle(Brush.radialGradient(listOf(Color(0xDDFF2020), Color.Transparent), c, sc(bt) * .7f), sc(bt) * .7f, c) }
                }
                // legal targets of the selected piece
                if (sel >= 0) legal.filter { Chess.from(it) == sel }.map { Chess.to(it) }.distinct().forEach { t ->
                    val (bx, bt) = view(t); val c = at(bx + .5f, bt + .5f); val k = sc(bt + .5f)
                    if (g.pos.b[t] != 0) drawPath(quad(bx + .06f, bt + .06f, .88f, .88f), Color(0x7020A040), style = Stroke(k * .08f))
                    else drawOval(Color(0x70205030), Offset(c.x - k * .15f, c.y - k * .15f * (if (three) .8f else 1f)), Size(k * .3f, k * .3f * (if (three) .8f else 1f)))
                }
                // coordinates along the near and left edge
                // pieces, far ones first; the piece that just moved slides
                val moving = last?.let { Chess.to(it) }
                val items = (0..63).filter { g.pos.b[it] != 0 }.map { sq ->
                    var (bx, bt) = view(sq)
                    if (sq == moving && slide.value < 1f && last != null) {
                        val (fx, ft) = view(Chess.from(last)); val t = slide.value
                        bx = fx + (bx - fx) * t; bt = ft + (bt - ft) * t
                    }
                    Triple(sq, bx, bt)
                }.sortedByDescending { it.third }
                for ((sq, bx, bt) in items) {
                    val pc = g.pos.b[sq]
                    val base = at(bx + .5f, bt + .5f)
                    val k = sc(bt + .5f)
                    with(ChessArt) {
                        if (three) piece(kotlin.math.abs(pc), pc > 0, base.x, base.y + k * .18f, k * 1.02f)
                        else piece(kotlin.math.abs(pc), pc > 0, base.x, base.y + k * .40f, k * .80f, shadow = false)
                    }
                }
            }
            promoFor?.let { ms ->
                Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xF0241A12)).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (t in intArrayOf(Chess.Q, Chess.R, Chess.B, Chess.N)) {
                        val m = ms.firstOrNull { Chess.promo(it) == t } ?: continue
                        Canvas(Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFF0D9B5)).pointerInput(m) { detectTapGestures { promoFor = null; sel = -1; onMove(m) } }) {
                            with(ChessArt) { piece(t, g.me > 0, size.width / 2, size.height * .9f, size.width * .72f, shadow = false) }
                        }
                    }
                }
            }
        }
        // right: the moves in notation
        Column(Modifier.width(150.dp).fillMaxHeight().padding(top = 40.dp)) {
            T(L("TAHY", "MOVES", "ZÜGE"), 10.sp, GlassMuted, FontWeight.ExtraBold, letter = 2.sp)
            val sv = rememberScrollState()
            LaunchedEffect(g.sans.size) { sv.animateScrollTo(sv.maxValue) }
            Column(Modifier.verticalScroll(sv), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                g.sans.chunked(2).forEachIndexed { i, pair ->
                    Row {
                        T("${i + 1}.", 12.sp, GlassMuted, num = true, modifier = Modifier.width(28.dp))
                        T(pair[0], 12.sp, Color(0xFFF2E6CF), FontWeight.Bold, modifier = Modifier.width(58.dp))
                        if (pair.size > 1) T(pair[1], 12.sp, Color(0xFFF2E6CF), FontWeight.Bold)
                    }
                }
            }
        }
    }
}

private fun proj3d(w: Float, h: Float): ChessArt.Proj {
    // fit the tilted board (plus room for the tallest pieces at the back) into the box
    val c = .055f; val k = .95f
    val cellByW = w / 8.9f
    val cellByH = h / ((8f * k) / (1 + 8 * c) + .45f + .55f + 1.25f / (1 + 8 * c))
    val cell = minOf(cellByW, cellByH)
    val yNear = h - cell * .55f
    return ChessArt.Proj(w / 2, yNear, cell, k, c)
}

private fun min2d(w: Float, h: Float) = minOf(w, h) / 8.6f

@Composable
private fun PlayerTag(name: String, side: Int, active: Boolean, plus: String?, pos: Chess.Pos, start: Chess.Pos) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (active) Color(0x33F2DDB0) else Color(0x14FFFFFF))
        .border(1.dp, if (active) Color(0xFFF2DDB0) else Color.Transparent, RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Canvas(Modifier.size(16.dp)) { drawCircle(if (side > 0) Color(0xFFF7EEDC) else Color(0xFF1A1410)); drawCircle(Color(0xFF8E7A5A), style = Stroke(2f)) }
            T(name, 13.sp, Color.White, FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f))
            if (plus != null) T(plus, 12.sp, Color(0xFFA8E07A), FontWeight.ExtraBold)
        }
        // pieces this player has taken
        val taken = (1..5).flatMap { t -> List((start.b.count { it == -side * t } - pos.b.count { it == -side * t }).coerceAtLeast(0)) { t } }
        if (taken.isNotEmpty()) Canvas(Modifier.fillMaxWidth().height(18.dp)) {
            val s = size.height * .95f
            taken.forEachIndexed { i, t -> with(ChessArt) { piece(t, side < 0, s * .45f + i * s * .5f, size.height, s, shadow = false) } }
        }
    }
}
