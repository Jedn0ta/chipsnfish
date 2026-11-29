package com.onoseto.chipsnfish.online

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.onoseto.chipsnfish.L
import com.onoseto.chipsnfish.game.Cards
import com.onoseto.chipsnfish.game.Done
import com.onoseto.chipsnfish.game.GState
import com.onoseto.chipsnfish.game.Game
import com.onoseto.chipsnfish.game.HandRec
import com.onoseto.chipsnfish.game.Player
import com.onoseto.chipsnfish.game.Reads
import com.onoseto.chipsnfish.game.RecSeat
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlin.math.max

class OPlayer(val uid: String, val name: String, val img: String?, val on: Boolean, val pending: Boolean, val left: Boolean, val hat: String? = null, val mount: String? = null)
class OTable(val code: String, val name: String, val status: String, val players: Int, val host: Boolean = false)
class OFriend(val uid: String, val name: String, val img: String, val online: Boolean, val table: String?, val email: String = "", val hat: String = "", val mount: String = "")
class OInvite(val id: Long, val code: String, val from: String, val name: String, val at: Long? = null, val duel: Boolean = false, val ans: String? = null)
class OGroup(val id: String, val name: String, val owner: String, val members: List<OPlayer>, val tables: List<OTable>)

/** The online table session: polls the server about once a second and turns its state into the local view. */
object Online {
    var code by mutableStateOf<String?>(null)
    var host by mutableStateOf("")
    var name by mutableStateOf("")
    var gid by mutableStateOf<String?>(null)
    var advisor by mutableStateOf(true)
    var status by mutableStateOf("lobby")
    var players by mutableStateOf<List<OPlayer>>(emptyList())
    var connected by mutableStateOf(true)
    var busy by mutableStateOf(false)
    var rev by mutableIntStateOf(0)
    var cfg: JsonObject = JsonObject(emptyMap())
    /** cup tournament (a special event voted at the table) */
    var cup by mutableStateOf(false)
    var cupName by mutableStateOf("")
    var cupVote by mutableStateOf<Pair<String, String>?>(null)   // name, proposed by uid
    var cupVotes by mutableStateOf<Map<String, Boolean>>(emptyMap())

    private var ver = 0
    private var raw: GState? = null
    private var hole: List<Int>? = null
    private var peeks: Map<String, List<Int>> = emptyMap()
    private var ones: Map<String, Int> = emptyMap()
    private val noSeen = HashSet<String>()
    /** Players asking me to show one card this hand: uid to name. */
    var asksIn by mutableStateOf<List<Pair<String, String>>>(emptyList())
    private var holeHand = 0
    private var shows: Map<String, List<Int>> = emptyMap()
    private var timeOffset = 0L
    private var pollJob: Job? = null
    private var lastTimeoutCall = 0L
    private var lastNextCall = 0L
    private val learned = HashSet<Int>()
    private val learnedShows = HashSet<String>()
    var shownHand by mutableIntStateOf(0)
    private var overSeen = false
    private var myPlace = 0
    private var startStack = 0
    private var recorded: String? = null

    /** Saves this online game into my personal records (and counts games together with each friend). */
    private fun recordGame(s: GState, finished: Boolean) {
        val c = code ?: return
        val key = "$c:${s.handNo}:${s.seats.size}"
        if (recorded == key || s.handNo <= 0) return
        recorded = key
        val myIdx = s.seats.indexOfFirst { it.pid == me }
        if (myIdx < 0) return
        val mine = s.seats[myIdx]
        val place = if (!finished) 0 else if (mine.stack > 0) 1 else if (myPlace > 0) myPlace else s.seats.count { it.stack > 0 } + 1
        val others = s.seats.filter { it.pid != me }
        others.forEach { o -> Game.P[o.pid]?.let { it.games++ } }
        Game.G.add(0, com.onoseto.chipsnfish.game.GameRec(
            id = Game.uid("g"), t = System.currentTimeMillis(), code = c, name = name, n = s.seats.size,
            players = s.seats.map { RecSeat(it.pid, Game.P[it.pid]?.name ?: "?", null, false, emptyList(), "none", null) },
            place = place, net = mine.stack - (if (startStack > 0) startStack else s.startStack), hands = s.handNo, cup = cup,
        ))
        Game.saveLocal()
    }

    val me get() = Supa.uid
    val isHost get() = host == me && me.isNotEmpty()
    fun serverNow() = System.currentTimeMillis() + timeOffset
    fun inTable() = code != null

    fun err(e: Throwable): String {
        com.onoseto.chipsnfish.ErrorLog.add("online error", e)
        val m = e.message ?: ""
        return when {
            m.contains("not found", true) || m.contains("notfound") -> L("Stůl s tímhle kódem neexistuje.", "There's no table with this code.", "Kein Tisch mit diesem Code.")
            m.contains("full") -> L("Stůl je plný (max. 10 hráčů).", "The table is full (max 10 players).", "Der Tisch ist voll (max. 10 Spieler).")
            m.contains("game over") -> L("Tahle hra už skončila.", "This game is already over.", "Dieses Spiel ist schon vorbei.")
            m.contains("need three") -> L("Turnaj o pohár potřebuje aspoň 3 hráče u stolu.", "A cup tournament needs at least 3 players.", "Ein Pokalturnier braucht mindestens 3 Spieler.")
            m.contains("already started") -> L("Hra už běží – o turnaji se hlasuje před startem.", "The game is running – vote for a cup before the start.", "Das Spiel läuft – über ein Turnier wird vor dem Start abgestimmt.")
            m.contains("need two") -> L("Ke hře jsou potřeba aspoň dva hráči.", "At least two players are needed.", "Es braucht mindestens zwei Spieler.")
            e is java.io.IOException -> L("Nejde se připojit k internetu.", "Can't connect to the internet.", "Keine Internetverbindung.")
            m.contains("anonymous", true) || m.contains("signup", true) -> L("Na serveru není zapnuté anonymní přihlášení.", "Anonymous sign-in is not enabled on the server.", "Anonyme Anmeldung ist auf dem Server nicht aktiviert.")
            else -> L("Chyba serveru: ", "Server error: ", "Serverfehler: ") + m.take(120)
        }
    }

    private fun args(vararg p: Pair<String, Any?>) = buildJsonObject {
        for ((k, v) in p) when (v) {
            null -> put(k, JsonNull)
            is String -> put(k, v)
            is Int -> put(k, v)
            is Boolean -> put(k, v)
            is JsonElement -> put(k, v)
            else -> put(k, v.toString())
        }
    }

    /** Runs a server call with a toast on failure. */
    fun call(fn: String, vararg p: Pair<String, Any?>, then: (JsonElement) -> Unit = {}) {
        Game.scope.launch {
            busy = true
            try { val r = Supa.rpc(fn, args(*p)); then(r); poll() }
            catch (e: Exception) { Game.toast(err(e)) }
            finally { busy = false }
        }
    }

    suspend fun syncProfile() {
        val h = Game.P.getValue("hero")
        Supa.rpc("cf_profile", args("p_name" to h.name, "p_img" to h.img))
        runCatching { Supa.rpc("cf_set_peek", buildJsonObject { put("p", Game.gameCfg.peek) }) }
    }

    /** Let (or stop letting) players who folded see my cards. */
    fun setPeek(on: Boolean) {
        Game.gameCfg.peek = on; Game.saveCfg()
        if (!SupaCfg.configured) return
        Game.scope.launch { runCatching { Supa.rpc("cf_set_peek", buildJsonObject { put("p", on) }) } }
    }

    // ---------------- session ----------------

    fun myName() = Game.P["hero"]?.name ?: ""

    fun open(c: String) {
        leaveLocal()
        code = c.uppercase()
        Nearby.advertise(c.uppercase(), myName())
        ver = 0; raw = null; hole = null; shows = emptyMap(); learned.clear(); learnedShows.clear()
        Game.enterOnline()
        startPolling()
    }

    /** Back to the table after visiting the menu or the game vs computer. */
    fun resume() {
        if (code == null) return
        Game.enterOnline()
        ver = 0
        startPolling()
    }

    fun leaveLocal() {
        myPlace = 0; startStack = 0
        Social.resetTable()
        Nearby.unadvertise()
        pollJob?.cancel(); pollJob = null
        code = null
        players = emptyList()
    }

    fun startPolling() {
        if (code == null) return
        pollJob?.cancel()
        pollJob = Game.scope.launch {
            while (isActive && code != null) {
                try { poll(); connected = true } catch (e: Exception) { connected = false }
                val myTurn = Game.mode == "online" && Game.st.turn == 0 && Game.playing()
                delay(if (myTurn) 1500 else 900)
            }
        }
    }

    fun stopPolling() { pollJob?.cancel(); pollJob = null }

    suspend fun poll() {
        val c = code ?: return
        val r = Supa.rpc("cf_view", args("p_code" to c, "p_ver" to ver)).jsonObject
        if (r["ok"]?.jsonPrimitive?.booleanOrNull != true) {
            Game.toast(L("Stůl už neexistuje.", "The table no longer exists.", "Der Tisch existiert nicht mehr."))
            leaveLocal(); Game.leaveOnline(); return
        }
        if (code != c) return
        timeOffset = r["now"]!!.jsonPrimitive.long - System.currentTimeMillis()
        host = r["host"]?.jsonPrimitive?.contentOrNull ?: ""
        name = r["name"]?.jsonPrimitive?.contentOrNull ?: ""
        gid = r["gid"]?.jsonPrimitive?.contentOrNull
        status = r["status"]?.jsonPrimitive?.contentOrNull ?: "lobby"
        cfg = r["cfg"] as? JsonObject ?: JsonObject(emptyMap())
        advisor = cfg["advisor"]?.jsonPrimitive?.booleanOrNull ?: true
        cup = cfg["cup"]?.jsonPrimitive?.booleanOrNull ?: false
        cupName = cfg["cupName"]?.jsonPrimitive?.contentOrNull ?: ""
        cupVote = (cfg["cupVote"] as? JsonObject)?.let { (it["name"]?.jsonPrimitive?.contentOrNull ?: "") to (it["by"]?.jsonPrimitive?.contentOrNull ?: "") }
        cupVotes = (r["cupv"] as? JsonArray)?.associate { e -> val o = e.jsonObject; o["uid"]!!.jsonPrimitive.content to (o["yes"]?.jsonPrimitive?.booleanOrNull ?: false) } ?: emptyMap()
        val oldImgs = players.associate { it.uid to it.img }
        players = r["players"]!!.jsonArray.map { e ->
            val o = e.jsonObject
            val uid = o["uid"]!!.jsonPrimitive.content
            OPlayer(uid, o["name"]?.jsonPrimitive?.contentOrNull ?: "?", o["img"]?.jsonPrimitive?.contentOrNull ?: oldImgs[uid],
                o["on"]?.jsonPrimitive?.booleanOrNull ?: false, o["pending"]?.jsonPrimitive?.booleanOrNull ?: false, o["left"]?.jsonPrimitive?.booleanOrNull ?: false,
                o["hat"]?.jsonPrimitive?.contentOrNull, o["mount"]?.jsonPrimitive?.contentOrNull)
        }
        val h = r["hole"]?.jsonObject
        holeHand = h?.get("hand")?.jsonPrimitive?.intOrNull ?: 0
        hole = (h?.get("cards") as? JsonArray)?.map { it.jsonPrimitive.int }
        Social.ingest(r["chat"], r["drinks"])
        shows = r["shows"]!!.jsonArray.associate { e -> val o = e.jsonObject; o["uid"]!!.jsonPrimitive.content to o["cards"]!!.jsonArray.map { it.jsonPrimitive.int } }
        peeks = (r["peek"] as? JsonArray)?.mapNotNull { e ->
            val o = e.jsonObject
            val cs = (o["cards"] as? JsonArray)?.map { it.jsonPrimitive.int } ?: return@mapNotNull null
            o["uid"]!!.jsonPrimitive.content to cs
        }?.toMap() ?: emptyMap()
        ones = (r["ones"] as? JsonArray)?.mapNotNull { e -> val o = e.jsonObject; val c = o["card"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null; o["uid"]!!.jsonPrimitive.content to c }?.toMap() ?: emptyMap()
        asksIn = (r["asks"] as? JsonArray)?.map { e -> val o = e.jsonObject; o["from"]!!.jsonPrimitive.content to (o["name"]?.jsonPrimitive?.contentOrNull ?: "?") } ?: emptyList()
        (r["asknos"] as? JsonArray)?.forEach { e ->
            val uid = e.jsonPrimitive.content
            val key = "${raw?.handNo ?: 0}:$uid"
            if (noSeen.add(key)) Game.toast((players.firstOrNull { it.uid == uid }?.name ?: "?") + L(" kartu ukázat nechce", " won't show a card", " will keine Karte zeigen"))
        }
        val stEl = r["state"]
        if (stEl != null && stEl !is JsonNull) raw = Game.json.decodeFromJsonElement(GState.serializer(), stEl)
        ver = r["ver"]!!.jsonPrimitive.int
        rebuild()
        autoActions()
    }

    /** Rotates the server state so that I sit at index 0, like the single-player view expects. */
    private fun rebuild() {
        val s = raw ?: return
        val n = s.seats.size
        val my = s.seats.indexOfFirst { it.pid == me }
        val rot = if (my < 0) 0 else my
        fun m(k: Int) = if (k < 0) k else (k - rot + n) % n
        val v = Game.json.decodeFromString(GState.serializer(), Game.json.encodeToString(GState.serializer(), s))
        v.mode = "online"
        v.n = n
        v.seats = MutableList(n) { s.seats[(it + rot) % n] }
        v.dealer = m(s.dealer)
        v.turn = m(s.turn)
        v.hero = if (my >= 0 && hole != null && holeHand == s.handNo) mutableListOf(hole!![0], hole!![1]) else mutableListOf(null, null)
        s.done?.let { d -> v.done = Done(d.w.map { m(it) }, List(n) { d.amt.getOrElse((it + rot) % n) { 0 } }, d.sd, d.cat.mapKeys { m(it.key) }, 0) }
        val rv = HashMap<Int, List<Int>>()
        for ((uid, cs) in shows) { val k = s.seats.indexOfFirst { it.pid == uid }; if (k >= 0 && uid != me) rv[m(k)] = cs }
        v.reveal = if (rv.isEmpty()) null else rv.toMutableMap()
        val pk = HashMap<Int, List<Int>>()
        for ((uid, cs) in peeks) { val k = s.seats.indexOfFirst { it.pid == uid }; if (k >= 0 && uid != me) pk[m(k)] = cs }
        v.peek = if (pk.isEmpty()) null else pk.toMutableMap()
        val one = HashMap<Int, Int>()
        for ((uid, c) in ones) { val k = s.seats.indexOfFirst { it.pid == uid }; if (k >= 0) one[m(k)] = c }
        v.one = if (one.isEmpty()) null else one.toMutableMap()
        v.pos = null
        // player profiles
        for (op in players) {
            val p = Game.P.getOrPut(op.uid) { Player(op.uid, op.name, stored = op.uid != me) }
            p.name = if (op.uid == me) Game.P.getValue("hero").name else op.name
            if (op.img != null) p.img = op.img
            if (op.hat != null) { p.hat = op.hat; if (op.uid == me) Game.P.getValue("hero").hat = op.hat }
            if (op.mount != null) { p.mount = op.mount; if (op.uid == me) Game.P.getValue("hero").mount = op.mount }
            if (op.uid != me) p.stored = true
        }
        for (st in v.seats) if (Game.P[st.pid] == null) Game.P[st.pid] = Player(st.pid, "?", stored = st.pid != me)
        Game.setOnlineView(v)
        if (s.over != null && !overSeen) { overSeen = true; Social.loadBank(); recordGame(s, true) } else if (s.over == null) overSeen = false
        if (s.phase == "play" && s.handNo == 1 && startStack == 0) startStack = s.startStack
        s.seats.firstOrNull { it.pid == me }?.let { mineS -> if (mineS.stack <= 0 && myPlace == 0 && s.done != null) myPlace = s.seats.count { it.stack > 0 } + 1 }
        learn(v, s)
        rev++
    }

    /** Opponent statistics and my hand history, from what is public. */
    private fun learn(v: GState, s: GState) {
        val d = v.done ?: return
        if (s.handNo !in learned) {
            learned.add(s.handNo)
            v.seats.forEachIndexed { k, seat ->
                if (k == 0 || seat.out) return@forEachIndexed
                val p = Game.P[seat.pid] ?: return@forEachIndexed
                val pre = seat.actions.filter { it.st == 0 }; val post = seat.actions.filter { it.st > 0 }
                p.hands++
                if (pre.any { it.a == "call" || Reads.agg(it.a) }) p.vp++
                if (pre.any { Reads.agg(it.a) }) p.pfr++
                p.agg += post.count { Reads.agg(it.a) }
                p.calls += post.count { it.a == "call" }
                p.t = System.currentTimeMillis()
            }
            if (v.seats.isNotEmpty() && v.seats[0].pid == me && !v.hero.contains(null)) {
                val myWin = d.amt.getOrElse(0) { 0 }
                // a real split only when shares are about equal; a small side pot / refund next to a big win is a loss
                val top = d.w.maxOf { d.amt[it] }
                val res = when {
                    myWin <= 0 || myWin * 10 < top * 9 -> "lose"
                    d.w.count { d.amt[it] * 10 >= top * 9 } > 1 -> "split"
                    else -> "win"
                }
                Game.H.add(0, HandRec(
                    id = Game.uid("h"), no = v.handNo, t = System.currentTimeMillis(), n = v.n, blinds = Cards.lvlStr(v.curLevel),
                    street = v.betStreet, hero = v.hero.toList(), board = v.board.toList(), result = res,
                    winner = d.w.firstOrNull { it != 0 }?.let { v.seats[it].pid }, eq = null, pot = v.seats.sumOf { it.total },
                    net = myWin - v.seats[0].total,
                    seats = v.seats.map { RecSeat(it.pid, Game.P[it.pid]?.name ?: "?", null, it.folded, it.actions.toList(), "none", null) },
                ))
            }
            Game.saveLocal()
        }
        val bd = v.board.filterNotNull()
        for ((uid, cs) in shows) {
            val key = "${s.handNo}:$uid"
            if (uid == me || key in learnedShows || bd.size < 3) continue
            learnedShows.add(key)
            val k = v.seats.indexOfFirst { it.pid == uid }
            val p = Game.P[uid] ?: continue
            val c = Cards.cat(Cards.ev(cs + bd))
            val ag = k >= 0 && v.seats[k].actions.any { it.st > 0 && Reads.agg(it.a) }
            var rk = "none"
            if (ag && c <= 1 && k !in d.w) { p.caught++; rk = "bluff" } else if (c >= 2) { p.showed++; rk = "strong" }
            val rec = Game.H.firstOrNull { it.no == s.handNo }
            if (rec != null) {
                val i = Game.H.indexOf(rec)
                Game.H[i] = rec.copy(seats = rec.seats.map { if (it.pid == uid) it.copy(cards = cs, reveal = rk) else it })
            }
            Game.saveLocal()
        }
    }

    /** Keeps the game moving: idle players time out after 60 s, next hand starts by itself. */
    private fun autoActions() {
        val s = raw ?: return
        if (s.phase != "play" || s.over != null) return
        val now = serverNow()
        if (s.done == null && s.turn >= 0 && now > s.turnAt + 61000 && System.currentTimeMillis() - lastTimeoutCall > 5000) {
            lastTimeoutCall = System.currentTimeMillis()
            call("cf_timeout", "p_code" to code)
        }
        val doneAt = s.doneAt
        if (s.done != null && now > doneAt + (if (isHost) 8000 else 11000) && System.currentTimeMillis() - lastNextCall > 4000) {
            lastNextCall = System.currentTimeMillis()
            call("cf_next", "p_code" to code)
        }
    }

    // ---------------- actions ----------------

    fun move(type: String, to: Int = 0) {
        val s = raw ?: return
        call("cf_move", "p_code" to code, "p_hand" to s.handNo, "p_type" to type, "p_to" to to)
    }

    fun start() = call("cf_start", "p_code" to code)
    fun askCard(uid: String) = call("cf_ask_card", "p_code" to code, "p_to" to uid) {
        Game.toast(L("Požádal jsi o ukázání karty", "You asked to see a card", "Du hast um eine Karte gebeten"))
    }
    fun answerAsk(from: String, idx: Int) {
        asksIn = asksIn.filter { it.first != from }
        call("cf_ask_answer", "p_code" to code, "p_from" to from, "p_idx" to idx)
    }
    fun proposeCup(n: String) {
        if (players.count { !it.left } < 3) { Game.toast(L("Turnaj o pohár potřebuje aspoň 3 hráče u stolu.", "A cup tournament needs at least 3 players.", "Ein Pokalturnier braucht mindestens 3 Spieler.")); return }
        call("cf_cup_propose", "p_code" to code, "p_name" to n)
    }
    fun voteCup(yes: Boolean) = call("cf_cup_vote", "p_code" to code, "p_yes" to yes)
    fun next() = call("cf_next", "p_code" to code)
    fun restart() = call("cf_restart", "p_code" to code)
    fun changeAdvisor(on: Boolean) = call("cf_set_advisor", "p_code" to code, "p_on" to on)
    fun show() {
        val s = raw ?: return
        shownHand = s.handNo
        call("cf_show", "p_code" to code, "p_hand" to s.handNo)
    }
    fun muck() { raw?.let { shownHand = it.handNo }; rev++ }
    fun didShow(): Boolean = raw?.let { s -> shows.containsKey(me) || shownHand == s.handNo } ?: false

    fun leave(after: () -> Unit = {}) {
        val c = code ?: return
        raw?.let { r -> if (r.phase == "play" && r.over == null) recordGame(r, false) }
        Game.scope.launch {
            runCatching { Supa.rpc("cf_leave", args("p_code" to c)) }
            leaveLocal(); Game.leaveOnline(); after()
        }
    }

    // ---------------- lobby / groups ----------------

    fun create(tname: String, stack: Int, level: Int, every: Int, adv: Boolean, group: String?, onOk: (String) -> Unit) {
        Game.scope.launch {
            busy = true
            try {
                syncProfile()
                val cfgJ = buildJsonObject { put("stack", stack); put("level", level); put("every", every); put("advisor", adv) }
                val c = Supa.rpc("cf_create", args("p_name" to tname, "p_cfg" to cfgJ, "p_gid" to group)).jsonPrimitive.content
                onOk(c); open(c)
            } catch (e: Exception) { Game.toast(err(e)) } finally { busy = false }
        }
    }

    fun join(c0: String, onOk: () -> Unit = {}) {
        val c = c0.trim().uppercase().filter { it.isLetterOrDigit() }
        if (c.length < 4) { Game.toast(L("Zadej kód stolu.", "Enter the table code.", "Gib den Tischcode ein.")); return }
        Game.scope.launch {
            busy = true
            try {
                syncProfile()
                val r = Supa.rpc("cf_join", args("p_code" to c)).jsonObject
                onOk(); open(r["code"]!!.jsonPrimitive.content)
            } catch (e: Exception) { Game.toast(err(e)) } finally { busy = false }
        }
    }

    /** Deletes my online profile, honor points, cups, friends and groups on the server. */
    fun deleteMe(onDone: () -> Unit) {
        Game.scope.launch {
            try {
                Supa.rpc("cf_delete_me")
                leaveLocal(); if (Game.online()) Game.leaveOnline()
                Supa.forget()
                friends = null; groups = null; myTables = emptyList(); inbox = emptyList()
                Social.bank = null; Fame.honor = null; Fame.cups = null; Fame.top = null
                Game.toast(L("Online profil smazán", "Online profile deleted", "Online-Profil gelöscht"))
                onDone()
            } catch (e: Exception) { Game.toast(err(e)) }
        }
    }

    var groups by mutableStateOf<List<OGroup>?>(null)
    var myTables by mutableStateOf<List<OTable>>(emptyList())

    private fun parsePlayers(a: JsonElement?): List<OPlayer> = (a as? JsonArray)?.map { e ->
        val o = e.jsonObject
        OPlayer(o["uid"]!!.jsonPrimitive.content, o["name"]?.jsonPrimitive?.contentOrNull ?: "?", o["img"]?.jsonPrimitive?.contentOrNull, true, false, false)
    } ?: emptyList()

    private fun parseTables(a: JsonElement?): List<OTable> = (a as? JsonArray)?.map { e ->
        val o = e.jsonObject
        OTable(o["code"]!!.jsonPrimitive.content, o["name"]?.jsonPrimitive?.contentOrNull ?: "", o["status"]?.jsonPrimitive?.contentOrNull ?: "",
            o["players"]?.jsonPrimitive?.intOrNull ?: 0, o["host"]?.jsonPrimitive?.booleanOrNull ?: false)
    } ?: emptyList()

    fun loadLists() {
        if (!SupaCfg.configured) return
        Game.scope.launch {
            try {
                val g = Supa.rpc("cf_groups") as JsonArray
                groups = g.map { e ->
                    val o = e.jsonObject
                    OGroup(o["id"]!!.jsonPrimitive.content, o["name"]!!.jsonPrimitive.content, o["owner"]!!.jsonPrimitive.content,
                        parsePlayers(o["members"]), parseTables(o["tables"]))
                }
                myTables = parseTables(Supa.rpc("cf_my_tables"))
            } catch (e: Exception) { if (groups == null) groups = emptyList(); Game.toast(err(e)) }
        }
    }

    fun createGroup(n: String, onOk: (String) -> Unit) {
        Game.scope.launch {
            try { syncProfile(); val id = Supa.rpc("cf_group_create", args("p_name" to n)).jsonPrimitive.content; loadLists(); onOk(id) }
            catch (e: Exception) { Game.toast(err(e)) }
        }
    }

    fun joinGroup(id: String, onOk: (String) -> Unit) {
        Game.scope.launch {
            try { syncProfile(); val n = Supa.rpc("cf_group_join", args("p_gid" to id)).jsonPrimitive.content; loadLists(); onOk(n) }
            catch (e: Exception) { Game.toast(L("Pozvánka do skupiny už neplatí.", "The group invite is no longer valid.", "Die Gruppeneinladung ist nicht mehr gültig.")) }
        }
    }

    fun leaveGroup(id: String) = Game.scope.launch { runCatching { Supa.rpc("cf_group_leave", args("p_gid" to id)) }; loadLists() }

    // ---------------- friends & invites ----------------

    var friends by mutableStateOf<List<OFriend>?>(null)
    var inbox by mutableStateOf<List<OInvite>>(emptyList())
    private var inboxJob: Job? = null
    private val dismissed = HashSet<Long>()

    fun isFriend(uid: String) = friends?.any { it.uid == uid } == true

    fun loadFriends() {
        if (!SupaCfg.configured) return
        Game.scope.launch {
            try {
                friends = (Supa.rpc("cf_friends") as JsonArray).map { e ->
                    val o = e.jsonObject
                    OFriend(o["uid"]!!.jsonPrimitive.content, o["name"]?.jsonPrimitive?.contentOrNull ?: "?", o["img"]?.jsonPrimitive?.contentOrNull ?: "",
                        o["online"]?.jsonPrimitive?.booleanOrNull ?: false, o["table"]?.jsonPrimitive?.contentOrNull, o["email"]?.jsonPrimitive?.contentOrNull ?: "", o["hat"]?.jsonPrimitive?.contentOrNull ?: "", o["mount"]?.jsonPrimitive?.contentOrNull ?: "")
                }
                // friends always show up in the statistics
                var added = false
                friends?.forEach { f ->
                    val p = Game.P[f.uid]
                    if (p == null) { Game.P[f.uid] = Player(f.uid, f.name, img = f.img, stored = true); added = true }
                    else { if (!p.stored) { p.stored = true; added = true }; if (f.name.isNotBlank() && f.name != "?") p.name = f.name; if (f.img.isNotEmpty()) p.img = f.img }
                }
                if (added) Game.saveLocal()
            } catch (e: Exception) { if (friends == null) friends = emptyList() }
        }
    }

    fun addFriend(uid: String, name: String) {
        Game.scope.launch {
            try {
                syncProfile()
                Supa.rpc("cf_friend_add", args("p_uid" to uid))
                Game.toast(L("$name je v přátelích", "$name added to friends", "$name ist jetzt dein Freund"))
                loadFriends()
            } catch (e: Exception) { Game.toast(err(e)) }
        }
    }

    var myFriendCode by mutableStateOf<String?>(null)

    fun loadFriendCode() {
        if (!SupaCfg.configured || myFriendCode != null) return
        Game.scope.launch {
            try { syncProfile(); myFriendCode = Supa.rpc("cf_friend_code").jsonPrimitive.contentOrNull } catch (_: Exception) { }
        }
    }

    /** Adds a friend by the 6-letter code (both of you become friends). */
    fun addFriendByCode(c: String, onOk: () -> Unit = {}) {
        val code = c.trim().uppercase().filter { it.isLetterOrDigit() }
        if (code.length != 6) { Game.toast(L("Kód přítele má 6 znaků.", "A friend code has 6 characters.", "Ein Freundescode hat 6 Zeichen.")); return }
        Game.scope.launch {
            try {
                syncProfile()
                val o = Supa.rpc("cf_friend_add_code", args("p_code" to code)).jsonObject
                val n = o["name"]?.jsonPrimitive?.contentOrNull ?: "?"
                Game.toast(L("$n je teď tvůj přítel ★", "$n is now your friend ★", "$n ist jetzt dein Freund ★"))
                loadFriends(); onOk()
            } catch (e: Exception) {
                val m = e.message ?: ""
                Game.toast(when {
                    m.contains("own friend code") -> L("To je tvůj vlastní kód 🙂", "That's your own code 🙂", "Das ist dein eigener Code 🙂")
                    m.contains("no such friend code") -> L("Takový kód přítele neexistuje.", "No such friend code.", "Diesen Freundescode gibt es nicht.")
                    else -> err(e)
                })
            }
        }
    }

    fun friendInviteText(c: String) = L(
        "Přidej si mě do přátel v Hold'em Chips&Fish ♠ Můj kód: $c\n${WEB}?f=$c",
        "Add me as a friend in Hold'em Chips&Fish ♠ My code: $c\n${WEB}?f=$c",
        "Füg mich als Freund in Hold'em Chips&Fish hinzu ♠ Mein Code: $c\n${WEB}?f=$c")

    fun removeFriend(uid: String) = Game.scope.launch { runCatching { Supa.rpc("cf_friend_remove", args("p_uid" to uid)) }; loadFriends() }

    fun inviteFriend(f: OFriend) {
        val c = code ?: run { Game.toast(L("Nejdřív si sedni ke stolu.", "Sit at a table first.", "Setz dich zuerst an einen Tisch.")); return }
        Game.scope.launch {
            try {
                Supa.rpc("cf_invite", args("p_uid" to f.uid, "p_code" to c))
                Game.toast(L("Pozvánka pro ${f.name} odeslána", "Invite sent to ${f.name}", "Einladung an ${f.name} gesendet"))
            } catch (e: Exception) { Game.toast(err(e)) }
        }
    }

    /** Challenge a friend: a fresh heads-up table and an invite for them. */
    /** Duel: now (at = null) or at a set time, at least 15 minutes ahead. */
    fun challenge(f: OFriend, at: Long? = null, onOk: () -> Unit) {
        val me = myName()
        create("⚔ $me vs ${f.name}".take(40), 100, 0, 5, advisor, null) { c ->
            Game.scope.launch {
                try {
                    if (at == null) {
                        Supa.rpc("cf_invite_at", args("p_uid" to f.uid, "p_code" to c, "p_at" to null, "p_kind" to "duel"))
                        Game.toast(L("Výzva pro ${f.name} odeslána ⚔", "Challenge sent to ${f.name} ⚔", "Herausforderung an ${f.name} gesendet ⚔"))
                    } else {
                        Supa.rpc("cf_invite_at", args("p_uid" to f.uid, "p_code" to c, "p_at" to isoAt(at), "p_kind" to "duel"))
                        Game.toast(L("Duel s ${f.name} naplánován na ${hhmm(at)} ⚔", "Duel with ${f.name} set for ${hhmm(at)} ⚔", "Duell mit ${f.name} um ${hhmm(at)} ⚔"))
                    }
                } catch (e: Exception) { Game.toast(err(e)) }
            }
            if (at == null) onOk()
        }
    }

    fun answerInvite(i: OInvite, yes: Boolean) {
        if (!yes) dismissed.add(i.id)
        inbox = if (yes) inbox.map { if (it.id == i.id) OInvite(it.id, it.code, it.from, it.name, it.at, it.duel, "yes") else it } else inbox.filter { it.id != i.id }
        Game.scope.launch { runCatching { Supa.rpc("cf_invite_answer", buildJsonObject { put("p_id", i.id); put("p_yes", yes) }) } }
    }

    fun dismissInvite(i: OInvite) {
        dismissed.add(i.id)
        inbox = inbox.filter { it.id != i.id }
        Game.scope.launch { runCatching { Supa.rpc("cf_inbox_dismiss", buildJsonObject { put("p_id", i.id) }) } }
    }

    /** Checks for table invites from friends every 15 s while the app is open. */
    fun startInbox() {
        if (!SupaCfg.configured || inboxJob?.isActive == true) return
        inboxJob = Game.scope.launch {
            while (isActive) {
                try {
                    inbox = (Supa.rpc("cf_inbox") as JsonArray).map { e ->
                        val o = e.jsonObject
                        OInvite(o["id"]!!.jsonPrimitive.long, o["code"]!!.jsonPrimitive.content, o["from"]?.jsonPrimitive?.contentOrNull ?: "?", o["name"]?.jsonPrimitive?.contentOrNull ?: "",
                            parseAt(o["at"]?.jsonPrimitive?.contentOrNull), o["kind"]?.jsonPrimitive?.contentOrNull == "duel", o["ans"]?.jsonPrimitive?.contentOrNull)
                    }.filter { it.id !in dismissed && it.code != code }
                } catch (_: Exception) { }
                delay(15000)
            }
        }
    }

    fun stopInbox() { inboxJob?.cancel(); inboxJob = null }

    // ---------------- invites ----------------

    const val WEB = "https://jedn0ta.github.io/chipsnfish/cf/"
    fun tableLink(c: String) = "${WEB}?t=$c"
    fun groupLink(id: String) = "${WEB}?g=$id"

    fun inviteText(): String {
        val c = code ?: return ""
        return L("Pojď hrát poker! Stůl ${if (name.isNotBlank()) "„$name“ " else ""}v Chips&Fish: ${tableLink(c)}  (kód stolu: $c)",
            "Let's play poker! Table ${if (name.isNotBlank()) "\"$name\" " else ""}in Chips&Fish: ${tableLink(c)}  (table code: $c)",
            "Lass uns Poker spielen! Tisch ${if (name.isNotBlank()) "„$name“ " else ""}in Chips&Fish: ${tableLink(c)}  (Tischcode: $c)")
    }

    fun groupInviteText(g: OGroup) = L("Přidej se do pokerové skupiny „${g.name}“ v Chips&Fish: ${groupLink(g.id)}",
        "Join the poker group \"${g.name}\" in Chips&Fish: ${groupLink(g.id)}",
        "Tritt der Pokergruppe „${g.name}“ in Chips&Fish bei: ${groupLink(g.id)}")

    @Suppress("unused") private fun unused() = max(0, 0)
}

