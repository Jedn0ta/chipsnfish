@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.onoseto.chipsnfish.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.layout.fillMaxSize
import com.onoseto.chipsnfish.L
import com.onoseto.chipsnfish.game.Game
import com.onoseto.chipsnfish.online.Social
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Round button in the bottom-left corner of the table that opens emoji & drinks. */
@Composable
fun SocialBtn(modifier: Modifier) {
    watch()
    Box(
        modifier.size(40.dp).clip(RoundedCornerShape(10.dp))
            .background(if (Social.open) C.gold.copy(alpha = 0.3f) else C.panel.copy(alpha = 0.92f))
            .border(1.dp, if (Social.open) C.gold else C.line, RoundedCornerShape(10.dp))
            .tap { if (Social.open) Social.open = false else Social.openPanel("emoji") },
        contentAlignment = Alignment.Center,
    ) { T("😀", 20.sp) }
}

/** Drinks standing in front of a player (shown under the stack label). */
@Composable
fun SeatDrinks(pid: String, sc: Float) {
    watch()
    val ds = Social.drinksFor(pid)
    if (ds.isEmpty()) return
    // six quick taps knock the drink over
    val taps = androidx.compose.runtime.remember(pid) { ArrayList<Long>() }
    Row(Modifier.pointerInput(pid) {
        detectTapGestures {
            val now = System.currentTimeMillis()
            if (taps.isNotEmpty() && now - taps.last() > 900) taps.clear()
            taps += now
            if (taps.size >= 6) { taps.clear(); Social.spill(pid) }
        }
    }, horizontalArrangement = Arrangement.spacedBy((1 * sc).dp), verticalAlignment = Alignment.CenterVertically) {
        ds.take(3).forEach { d -> T(Social.drink(d.kind)?.icon ?: "", (13 * sc).sp, lineHeight = (16 * sc).sp) }
        if (ds.size > 3) T("+${ds.size - 3}", (10 * sc).sp, C.gold, num = true, lineHeight = (16 * sc).sp)
    }
}

private fun seatPoint(geo: Geo, pid: String, h: Float): Offset {
    val st = Game.st
    val k = st.seats.indexOfFirst { it.pid == pid }
    val pos = st.pos
    return if (k >= 0 && pos != null) geo.pt(pos[k]) else Offset(geo.cx, h)
}

/** Speech bubbles with emoji above the seats and drinks flying across the table. */
@Composable
fun SocialFx(geo: Geo, w: Float, h: Float) {
    watch()
    val st = Game.st
    val sc = geo.sc / 0.8f
    val pos = st.pos ?: return
    st.seats.forEachIndexed { k, s ->
        val b = Social.bubbles[s.pid] ?: return@forEachIndexed
        key(s.pid, b.id) {
            val p = geo.pt(pos[k])
            val pop = remember { Animatable(0.3f) }
            LaunchedEffect(Unit) {
                pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
                delay(4300)
                pop.animateTo(0f, tween(220))
                if (Social.bubbles[s.pid]?.id == b.id) Social.bubbles.remove(s.pid)
            }
            val bw = 170f
            val above = p.y - 25 * sc - 50 > -4
            val y = if (above) p.y - 25 * sc - 50 else p.y + 40 * sc
            val x = max(2f, min(w - bw - 2, p.x - bw / 2))
            Box(Modifier.offset(x.dp, y.dp).width(bw.dp).zIndex(18f), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.graphicsLayer(scaleX = pop.value, scaleY = pop.value, alpha = pop.value.coerceIn(0f, 1f),
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, if (above) 1f else 0f))
                        .shadow(8.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(Color.White)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    val isText = b.text.any { it.isLetterOrDigit() }
                    if (isText) T(b.text, 14.sp, Color.Black, FontWeight.Bold, lineHeight = 17.sp, maxLines = 2, align = TextAlign.Center)
                    else EmojiLine(b.text, 24.sp)
                }
            }
        }
    }
    // knocked-over drinks: the glass tips over and a puddle stays on the felt for 30 s
    st.seats.forEachIndexed { k, s ->
        val sp = Social.spills[s.pid] ?: return@forEachIndexed
        key("spill", s.pid, sp.t) {
            val t = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                t.animateTo(1f, tween(30000, easing = LinearEasing))
                if (Social.spills[s.pid]?.t == sp.t) Social.spills.remove(s.pid)
            }
            val p = geo.pt(pos[k])
            val dx = geo.cx - p.x; val dy = geo.cy - p.y
            val dd = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
            val c = Offset(p.x + dx / dd * 46 * sc, p.y + dy / dd * 46 * sc)
            val v = t.value
            val grow = (v * 30f / 1.2f).coerceIn(0f, 1f)
            val fade = if (v > 0.85f) (1f - v) / 0.15f else 1f
            Box(Modifier.offset((c.x - 45 * sc).dp, (c.y - 28 * sc).dp).size((90 * sc).dp, (56 * sc).dp).zIndex(1.5f).graphicsLayer(alpha = fade)) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    val w = size.width; val hh = size.height
                    val col = Color(0xFFB8741A)
                    fun blob(x: Float, y: Float, r: Float) = drawOval(col.copy(alpha = 0.55f), Offset(x - r * 1.3f, y - r * 0.8f), androidx.compose.ui.geometry.Size(r * 2.6f, r * 1.6f))
                    blob(w * 0.5f, hh * 0.55f, hh * 0.34f * grow)
                    blob(w * 0.28f, hh * 0.45f, hh * 0.18f * grow)
                    blob(w * 0.72f, hh * 0.62f, hh * 0.2f * grow)
                    blob(w * 0.62f, hh * 0.3f, hh * 0.12f * grow)
                    drawOval(Color.White.copy(alpha = 0.22f * grow), Offset(w * 0.38f, hh * 0.42f), androidx.compose.ui.geometry.Size(w * 0.16f, hh * 0.1f))
                }
                // the tipped-over glass
                T(sp.icon, (18 * sc).sp, modifier = Modifier.align(Alignment.CenterStart).graphicsLayer(rotationZ = -100f * min(1f, v * 30f / 0.6f), alpha = (1f - (v * 30f - 4f) / 2f).coerceIn(0f, 1f)))
            }
        }
    }
    // hats swiped off: they fly off and fall down
    st.seats.forEachIndexed { k, s ->
        val hf = Social.hatOff[s.pid] ?: return@forEachIndexed
        key("hat", s.pid, hf.t) {
            val t = remember { Animatable(0f) }
            LaunchedEffect(Unit) { t.animateTo(1f, tween(1400, easing = LinearEasing)) }
            if (t.value < 1f) {
                val p = geo.pt(pos[k])
                val v = t.value
                val x = p.x + 60 * sc * v
                val y = p.y - 30 * sc - 40 * sc * sin(v * PI).toFloat() + 90 * sc * v * v
                val ad = Xmas.item(hf.hat)
                Box(Modifier.offset((x - 18 * sc).dp, (y - 18 * sc).dp).size((36 * sc).dp).zIndex(20f).graphicsLayer(rotationZ = 540f * v, alpha = 1f - v * v), contentAlignment = Alignment.Center) {
                    if (ad != null) androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(ad.img), null, Modifier.fillMaxSize())
                    else T(Social.hatIcon(hf.hat), (22 * sc).sp)
                }
            }
        }
    }
    // drinks sliding over the felt
    Social.flies.toList().forEach { f ->
        key(f.id) {
            val t = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                t.animateTo(1f, tween(1300, easing = FastOutSlowInEasing))
                delay(250)
                Social.flies.removeAll { it.id == f.id }
            }
            val a = seatPoint(geo, f.from, h)
            val b = seatPoint(geo, f.to, h)
            val v = t.value
            val arc = sin(v * PI).toFloat()
            val x = a.x + (b.x - a.x) * v
            val y = a.y + (b.y - a.y) * v - arc * 50
            val s = 1f + arc * 0.9f
            Box(Modifier.offset((x - 20).dp, (y - 20).dp).size(40.dp).zIndex(19f).graphicsLayer(scaleX = s, scaleY = s, rotationZ = arc * 18f), contentAlignment = Alignment.Center) {
                T(f.icon, 26.sp)
            }
        }
    }
}

/** The emoji / drink panel. */
@Composable
fun SocialPop() {
    watch()
    if (!Social.open) return
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.width(470.dp).shadow(12.dp, shape).clip(shape).background(C.panel).border(1.dp, C.line, shape).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallPill("😀 Emoji", Social.tab == "emoji") { Social.tab = "emoji" }
            SmallPill("💬 Chat", Social.tab == "chat") { Social.tab = "chat" }
            SmallPill("🍹 Drink", Social.tab == "drink") { Social.openPanel("drink") }
            SmallPill("🍔 " + L("Jídlo", "Food", "Essen"), Social.tab == "food") { Social.openPanel("food") }
            SmallPill("🎩 " + L("Klobouk", "Hat", "Hut"), Social.tab == "hat") { Social.openPanel("hat") }
            Spacer(Modifier.weight(1f))
            if (Social.tab == "tip") SmallPill("💰 " + L("Dýško", "Tip", "Trinkgeld"), true) {}
            if (Social.tab == "drink" || Social.tab == "food" || Social.tab == "hat" || Social.tab == "tip") T("💰 " + (Social.bank?.let { Game.fm(it) } ?: "…"), 14.sp, C.gold, num = true)
            Box(Modifier.size(28.dp).clip(CircleShape).background(C.panel2).tap { Social.open = false }, contentAlignment = Alignment.Center) {
                T("✕", 14.sp, C.muted, FontWeight.Bold)
            }
        }
        Box(Modifier.fillMaxWidth().height(164.dp)) {
            when (Social.tab) { "emoji" -> EmojiTab(); "chat" -> ChatTab(); "hat" -> HatTab(); "tip" -> TipTab(); "food" -> DrinkTab(Social.FOOD); else -> DrinkTab(Social.DRINKS) }
        }
    }
}

@Composable
private fun EmojiTab() {
    watch()
    var msg by remember { mutableStateOf(listOf<Int>()) }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(10.dp)).background(C.panel2).padding(start = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (msg.isEmpty()) T(L("Vyber až 5 emoji…", "Pick up to 5 emoji…", "Bis zu 5 Emoji wählen…"), 12.5.sp, C.muted, modifier = Modifier.weight(1f), maxLines = 1)
            else Box(Modifier.weight(1f)) { EmojiLine(msg.joinToString("") { Social.EMOJI[it] }, 22.sp) }
            T("${msg.size}/${Social.MAX}", 11.sp, if (msg.size >= Social.MAX) C.gold else C.muted, num = true)
            Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).tap { msg = msg.dropLast(1) }, contentAlignment = Alignment.Center) { T("⌫", 17.sp, C.muted) }
            Btn(L("Poslat", "Send", "Senden"), BK.GOLD, Modifier.width(88.dp), enabled = msg.isNotEmpty(), height = 32.dp) {
                Social.send(msg); msg = emptyList(); Social.open = false
            }
        }
        Social.EMOJI.chunked(11).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                row.forEachIndexed { c, e ->
                    val i = r * 11 + c
                    Box(
                        Modifier.size(35.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.04f))
                            .tap { if (msg.size < Social.MAX) msg = msg + i else Game.toast(L("Nejvíc 5 emoji na zprávu", "Max 5 emoji per message", "Höchstens 5 Emoji pro Nachricht")) },
                        contentAlignment = Alignment.Center,
                    ) { EmojiLine(e, 21.sp) }
                }
            }
        }
    }
}

/** Row of avatars to pick who gets a drink or hat. */
@Composable
private fun WhoRow(target: String?, mine: Boolean = false) {
    watch()
    val seats = Game.st.seats.filter { !it.out }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        T(L("Komu:", "To:", "Für:"), 11.5.sp, C.muted, FontWeight.Bold)
        seats.take(10).forEach { s ->
            val p = Game.pl(s)
            val on = s.pid == target
            Box(Modifier.size(32.dp).tap { Social.target = s.pid }, contentAlignment = Alignment.Center) {
                Avatar(p, if (on) 32.dp else 27.dp, ring = if (on) C.gold else Color.White.copy(alpha = 0.25f), border = 2.dp, dim = !on)
            }
        }
        if (mine) T(L("(já = pro sebe)", "(me = for myself)", "(ich = für mich)"), 10.sp, C.muted)
    }
}

@Composable
private fun ChatTab() {
    watch()
    var txt by remember { mutableStateOf("") }
    // the chat is public: everyone at the table reads everything
    fun out(m: String) = m
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(10.dp)).background(C.panel2).padding(start = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.weight(1f)) {
                if (txt.isEmpty()) T(L("Krátká zpráva…", "Short message…", "Kurze Nachricht…"), 13.sp, C.muted, maxLines = 1)
                androidx.compose.foundation.text.BasicTextField(
                    txt, { txt = it.replace("\n", " ").take(Social.TEXT_MAX) }, singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = C.ink, fontSize = 15.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(C.gold), modifier = Modifier.fillMaxWidth(),
                )
            }
            T("${txt.length}/${Social.TEXT_MAX}", 10.5.sp, if (txt.length >= Social.TEXT_MAX) C.gold else C.muted, num = true)
            Btn(L("Poslat", "Send", "Senden"), BK.GOLD, Modifier.width(88.dp), enabled = txt.isNotBlank(), height = 32.dp) {
                Social.sendText(out(txt)); txt = ""; Social.open = false
            }
        }
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Social.phrases().forEach { ph -> SmallPill(ph.replace(Social.DEALER, Social.dealerName()).trim(), false) { Social.sendText(out(ph)); Social.open = false } }
        }
        T(L("Max 60 znaků, jedna zpráva za 3 s. Sprostá slova se nahradí hvězdičkami.", "Max 60 characters, one message every 3 s. Rude words are starred out.", "Max. 60 Zeichen, eine Nachricht alle 3 s. Schimpfwörter werden ersetzt."), 10.sp, C.muted, maxLines = 1)
    }
}

@Composable
private fun HatTab() {
    watch()
    val seats = Game.st.seats.filter { !it.out }
    val target = Social.target?.takeIf { t -> seats.any { it.pid == t } } ?: Social.myPid()
    var pick by remember { mutableStateOf("top") }
    val d = Social.hat(pick)!!
    val self = target == Social.myPid()
    val who = seats.firstOrNull { it.pid == target }?.let { Game.pl(it) }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        WhoRow(target, mine = true)
        // hats, then what to sit in
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            (Social.HATS + Social.MOUNTS).forEach { x ->
                if (x === Social.MOUNTS.first()) Box(Modifier.width(1.dp).height(44.dp).background(C.line))
                val on = x.id == pick
                Column(
                    Modifier.width(66.dp).clip(RoundedCornerShape(10.dp)).background(if (on) C.gold.copy(alpha = 0.22f) else C.panel2)
                        .border(1.dp, if (on) C.gold else Color.Transparent, RoundedCornerShape(10.dp)).tap { pick = x.id }.padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (Social.isMount(x.id)) MountIcon(x.id, Modifier.size(28.dp, 24.dp)) else T(x.icon, 20.sp, lineHeight = 24.sp)
                    T(x.name(), 9.5.sp, C.ink, FontWeight.Bold, maxLines = 1, lineHeight = 11.sp, fit = true, modifier = Modifier.padding(horizontal = 2.dp))
                    T(Game.fm(x.price), 11.sp, C.gold, num = true, lineHeight = 13.sp)
                }
            }
        }
        val bank = Social.bank
        val enough = bank == null || bank >= d.price
        Btn(
            "${d.icon} ${d.name()} " + L("pro", "for", "für") + " ${if (self) L("sebe", "me", "mich") else who?.name ?: "?"} · ${Game.fm(d.price)}",
            BK.GOLD, Modifier.fillMaxWidth(), enabled = who != null && enough, height = 32.dp,
        ) { Social.buyHat(target, pick) { Social.open = false } }
        // what I have: tap to put on / sit in
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            val worn = Game.P["hero"]?.hat ?: ""
            val mnt = Game.P["hero"]?.mount ?: ""
            T(L("Mám:", "Mine:", "Meins:"), 10.5.sp, C.muted, FontWeight.Bold)
            if (Social.myHats.isEmpty() && Social.myMounts.isEmpty()) T(L("zatím nic", "nothing yet", "noch nichts"), 10.5.sp, C.muted)
            Social.myHats.forEach { h ->
                Box(Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).background(if (h == worn) C.gold.copy(alpha = 0.3f) else C.panel2)
                    .tap { Social.wearHat(h) }, contentAlignment = Alignment.Center) { T(Social.hatIcon(h), 14.sp, lineHeight = 17.sp) }
            }
            if (worn.isNotEmpty()) SmallPill(L("Sundat", "Take off", "Absetzen"), false) { Social.wearHat("") }
            Social.myMounts.forEach { m ->
                Box(Modifier.size(30.dp, 24.dp).clip(RoundedCornerShape(6.dp)).background(if (m == mnt) C.gold.copy(alpha = 0.3f) else C.panel2)
                    .tap { Social.wearHat(m) }, contentAlignment = Alignment.Center) { MountIcon(m, Modifier.size(26.dp, 20.dp)) }
            }
            if (mnt.isNotEmpty()) SmallPill(L("Vystoupit", "Get off", "Absteigen"), false) { Social.wearHat("-mount") }
        }
    }
}

/** A tip for the dealer. */
@Composable
private fun TipTab() {
    watch()
    val seats = Game.st.seats.filter { !it.out }
    val target = Social.target?.takeIf { t -> seats.any { it.pid == t } && t != Social.myPid() } ?: seats.getOrNull(Game.st.dealer)?.pid
    val who = seats.firstOrNull { it.pid == target }?.let { Game.pl(it) }
    var amt by remember { mutableIntStateOf(25) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        T(L("Dýško pro dealera za hezké rozdání. Žetony jdou z tvé peněženky do jeho.", "A tip for the dealer for a nice deal. The chips go from your wallet to theirs.", "Trinkgeld für den Geber. Die Chips gehen aus deiner Geldbörse in seine."), 11.5.sp, C.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(10, 25, 50, 100).forEach { a -> SmallPill("💰 " + Game.fm(a), amt == a) { amt = a } }
        }
        val bank = Social.bank
        Btn(
            if (who == null) L("Dealer není u stolu", "No dealer at the table", "Kein Geber am Tisch")
            else "💰 " + L("Dát dýško", "Tip", "Trinkgeld geben") + " ${Game.fm(amt)} · ${who.name}",
            BK.GOLD, Modifier.fillMaxWidth(), enabled = who != null && (bank == null || bank >= amt), height = 36.dp,
        ) { Social.tip(target!!, amt) { Social.open = false } }
    }
}

/** An emoji line; our own red star is drawn, the rest is text. */
@Composable
fun EmojiLine(text: String, size: androidx.compose.ui.unit.TextUnit) {
    if (!text.contains(Social.STAR)) { T(text, size, Color.Black, lineHeight = (size.value * 1.3f).sp, maxLines = 1); return }
    Row(verticalAlignment = Alignment.CenterVertically) {
        text.split(Social.STAR).forEachIndexed { i, part ->
            if (i > 0) RedStar(Modifier.size((size.value * 1.15f).dp))
            if (part.isNotEmpty()) T(part, size, Color.Black, lineHeight = (size.value * 1.3f).sp, maxLines = 1)
        }
    }
}

@Composable
fun RedStar(modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val c = androidx.compose.ui.geometry.Offset(size.width / 2, size.height * 0.54f)
        val R = size.minDimension * 0.5f; val r = R * 0.42f
        val path = androidx.compose.ui.graphics.Path()
        for (k in 0 until 10) {
            val a = -Math.PI / 2 + k * Math.PI / 5
            val rr = if (k % 2 == 0) R else r
            val x = c.x + (rr * Math.cos(a)).toFloat(); val y = c.y + (rr * Math.sin(a)).toFloat()
            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFFF4B4B), Color(0xFFC8102E)), 0f, size.height))
        drawPath(path, Color.White, style = androidx.compose.ui.graphics.drawscope.Stroke(size.minDimension * 0.06f, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}

@Composable
private fun DrinkTab(list: List<Social.Drink>) {
    watch()
    val seats = Game.st.seats.filter { !it.out }
    val target = Social.target?.takeIf { t -> seats.any { it.pid == t } } ?: seats.getOrNull(1)?.pid ?: seats.firstOrNull()?.pid
    var pick by remember(list) { mutableStateOf(list[1].id) }
    val d = Social.drink(pick)!!
    val who = seats.firstOrNull { it.pid == target }?.let { Game.pl(it) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        WhoRow(target)
        // which drink
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            list.forEach { x ->
                val on = x.id == pick
                Column(
                    Modifier.width(60.dp).clip(RoundedCornerShape(10.dp)).background(if (on) C.gold.copy(alpha = 0.22f) else C.panel2)
                        .border(1.dp, if (on) C.gold else Color.Transparent, RoundedCornerShape(10.dp)).tap { pick = x.id }.padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    T(x.icon, 21.sp, lineHeight = 25.sp)
                    T(x.name(), 9.5.sp, C.ink, FontWeight.Bold, maxLines = 1, lineHeight = 11.sp, fit = true, modifier = Modifier.padding(horizontal = 2.dp))
                    T(Game.fm(x.price), 11.sp, C.gold, num = true, lineHeight = 13.sp)
                }
            }
        }
        val bank = Social.bank
        val enough = bank == null || bank >= d.price
        Btn(
            if (who == null) L("Vyber hráče", "Pick a player", "Spieler wählen")
            else "${d.icon} ${d.name()} " + L("pro", "for", "für") + " ${if (target == Social.myPid()) L("sebe", "me", "mich") else who.name} · ${Game.fm(d.price)}",
            BK.GOLD, Modifier.fillMaxWidth(), enabled = who != null && enough, height = 34.dp,
        ) { Social.buy(target!!, pick) { Social.open = false } }
        T(if (enough) L("Platí se z peněženky, ne ze žetonů ve hře. Každý den +200 🎁.", "Paid from your wallet, not from chips in play. +200 every day 🎁.", "Aus der Geldbörse, nicht aus den Spielchips. Täglich +200 🎁.")
          else L("Na tenhle drink v peněžence nestačí žetony. Zítra přibude +200 🎁.", "Not enough in your wallet for this one. +200 tomorrow 🎁.", "Dafür reicht die Geldbörse nicht. Morgen +200 🎁."),
            10.5.sp, C.muted, align = TextAlign.Center, modifier = Modifier.fillMaxWidth(), maxLines = 1)
    }
}
