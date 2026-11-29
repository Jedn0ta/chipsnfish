package com.onoseto.chipsnfish.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate

/**
 * What the avatar sits in: a go-kart, a horse, a throne or a pirate ship.
 * Drawn in two layers around the round picture (s = its diameter, c = its centre):
 * the back layer under the picture, the front layer over it.
 */
object Mounts {
    private val GOLD = listOf(Color(0xFFFFF1A8), Color(0xFFE0B23A), Color(0xFF9A6A12))
    private val WOOD = listOf(Color(0xFF9B6A3C), Color(0xFF6E4423), Color(0xFF4A2A12))

    fun DrawScope.back(kind: String, c: Offset, s: Float) {
        when (kind) {
            "horse" -> {
                // tail, legs and the body behind the rider
                drawPath(Path().apply {
                    moveTo(c.x - .70f * s, c.y + .45f * s)
                    quadraticTo(c.x - 1.05f * s, c.y + .55f * s, c.x - .95f * s, c.y + .95f * s)
                    quadraticTo(c.x - .85f * s, c.y + .70f * s, c.x - .62f * s, c.y + .62f * s)
                    close()
                }, Color(0xFF2B1A0E))
                for (x in floatArrayOf(-.55f, -.35f, .25f, .45f)) {
                    drawRoundRect(Color(0xFF6B3F1E), Offset(c.x + x * s, c.y + .62f * s), Size(.13f * s, .40f * s), CornerRadius(.05f * s))
                    drawRoundRect(Color(0xFF2B1A0E), Offset(c.x + x * s - .01f * s, c.y + .94f * s), Size(.15f * s, .08f * s), CornerRadius(.03f * s))
                }
                drawOval(Brush.verticalGradient(listOf(Color(0xFFB0703A), Color(0xFF7A4520)), c.y + .35f * s, c.y + .85f * s), Offset(c.x - .78f * s, c.y + .35f * s), Size(1.45f * s, .52f * s))
            }
            "throne" -> {
                // tall back with finials
                val back = Path().apply {
                    moveTo(c.x - .70f * s, c.y + .55f * s)
                    lineTo(c.x - .70f * s, c.y - .55f * s)
                    quadraticTo(c.x - .70f * s, c.y - .95f * s, c.x - .30f * s, c.y - .98f * s)
                    quadraticTo(c.x, c.y - 1.25f * s, c.x + .30f * s, c.y - .98f * s)
                    quadraticTo(c.x + .70f * s, c.y - .95f * s, c.x + .70f * s, c.y - .55f * s)
                    lineTo(c.x + .70f * s, c.y + .55f * s)
                    close()
                }
                drawPath(back, Brush.horizontalGradient(GOLD + GOLD.reversed(), c.x - .7f * s, c.x + .7f * s))
                val inner = Path().apply {
                    moveTo(c.x - .55f * s, c.y + .50f * s)
                    lineTo(c.x - .55f * s, c.y - .50f * s)
                    quadraticTo(c.x - .55f * s, c.y - .82f * s, c.x - .24f * s, c.y - .85f * s)
                    quadraticTo(c.x, c.y - 1.06f * s, c.x + .24f * s, c.y - .85f * s)
                    quadraticTo(c.x + .55f * s, c.y - .82f * s, c.x + .55f * s, c.y - .50f * s)
                    lineTo(c.x + .55f * s, c.y + .50f * s)
                    close()
                }
                drawPath(inner, Brush.verticalGradient(listOf(Color(0xFFB0122A), Color(0xFF5C0614)), c.y - s, c.y + .5f * s))
                for (x in floatArrayOf(-.70f, .70f)) drawCircle(Brush.radialGradient(GOLD, Offset(c.x + x * s - .03f * s, c.y - .66f * s), .12f * s), .1f * s, Offset(c.x + x * s, c.y - .62f * s))
                drawCircle(Brush.radialGradient(listOf(Color(0xFFB8F0FF), Color(0xFF2F6BFF)), Offset(c.x - .02f * s, c.y - 1.16f * s), .1f * s), .08f * s, Offset(c.x, c.y - 1.13f * s))
            }
            "ship" -> {
                // mast, sail and a little pirate flag
                drawRect(Brush.horizontalGradient(WOOD, c.x + .22f * s, c.x + .32f * s), Offset(c.x + .22f * s, c.y - 1.20f * s), Size(.10f * s, 1.6f * s))
                val sail = Path().apply {
                    moveTo(c.x - .62f * s, c.y - 1.00f * s)
                    quadraticTo(c.x - .05f * s, c.y - .90f * s, c.x + .22f * s, c.y - 1.02f * s)
                    lineTo(c.x + .22f * s, c.y - .02f * s)
                    quadraticTo(c.x - .20f * s, c.y - .12f * s, c.x - .80f * s, c.y - .05f * s)
                    quadraticTo(c.x - 1.0f * s, c.y - .55f * s, c.x - .62f * s, c.y - 1.00f * s)
                    close()
                }
                drawPath(sail, Brush.horizontalGradient(listOf(Color(0xFFD9CFB8), Color(0xFFFFFBF0), Color(0xFFE6DCC4)), c.x - .9f * s, c.x + .22f * s))
                drawPath(sail, Color(0xFF8A7A5A), style = Stroke(.02f * s))
                val fl = Offset(c.x + .32f * s, c.y - 1.20f * s)
                drawRect(Color(0xFF141414), fl, Size(.36f * s, .24f * s))
                drawCircle(Color.White, .05f * s, fl + Offset(.18f * s, .09f * s))
                drawLine(Color.White, fl + Offset(.09f * s, .16f * s), fl + Offset(.27f * s, .21f * s), .025f * s, StrokeCap.Round)
                drawLine(Color.White, fl + Offset(.09f * s, .21f * s), fl + Offset(.27f * s, .16f * s), .025f * s, StrokeCap.Round)
            }
        }
    }

    fun DrawScope.front(kind: String, c: Offset, s: Float) {
        when (kind) {
            "kart" -> {
                // low racing body, wheels, a number
                for (x in floatArrayOf(-.62f, .62f)) {
                    drawCircle(Color(0xFF111111), .21f * s, Offset(c.x + x * s, c.y + .62f * s))
                    drawCircle(Color(0xFF9AA4B4), .09f * s, Offset(c.x + x * s, c.y + .62f * s))
                }
                val body = Path().apply {
                    moveTo(c.x - .80f * s, c.y + .30f * s)
                    quadraticTo(c.x - .80f * s, c.y + .22f * s, c.x - .60f * s, c.y + .22f * s)
                    lineTo(c.x + .55f * s, c.y + .22f * s)
                    quadraticTo(c.x + .95f * s, c.y + .25f * s, c.x + .98f * s, c.y + .48f * s)
                    lineTo(c.x + .90f * s, c.y + .58f * s)
                    lineTo(c.x - .80f * s, c.y + .58f * s)
                    close()
                }
                drawPath(body, Brush.verticalGradient(listOf(Color(0xFFFF5A4E), Color(0xFFD8262E), Color(0xFF7E0E14)), c.y + .22f * s, c.y + .58f * s))
                drawRect(Color.White, Offset(c.x - .78f * s, c.y + .36f * s), Size(1.6f * s, .06f * s))
                drawCircle(Color.White, .12f * s, Offset(c.x + .55f * s, c.y + .40f * s))
                drawLine(Color(0xFF111111), Offset(c.x + .51f * s, c.y + .34f * s), Offset(c.x + .59f * s, c.y + .34f * s), .03f * s)
                drawLine(Color(0xFF111111), Offset(c.x + .59f * s, c.y + .34f * s), Offset(c.x + .53f * s, c.y + .47f * s), .03f * s)
                drawPath(body, Color(0xFF4A060A), style = Stroke(.025f * s))
                // steering wheel
                drawArc(Color(0xFF222222), 200f, 140f, false, Offset(c.x - .20f * s, c.y + .12f * s), Size(.40f * s, .22f * s), style = Stroke(.05f * s, cap = StrokeCap.Round))
            }
            "horse" -> {
                // neck and head on the right, mane, saddle
                val neck = Path().apply {
                    moveTo(c.x + .30f * s, c.y + .62f * s)
                    quadraticTo(c.x + .40f * s, c.y + .15f * s, c.x + .62f * s, c.y - .12f * s)
                    lineTo(c.x + .86f * s, c.y + .00f * s)
                    quadraticTo(c.x + .70f * s, c.y + .30f * s, c.x + .62f * s, c.y + .70f * s)
                    close()
                }
                drawPath(neck, Brush.horizontalGradient(listOf(Color(0xFF8A5028), Color(0xFFB0703A)), c.x + .3f * s, c.x + .86f * s))
                rotate(32f, Offset(c.x + .86f * s, c.y - .02f * s)) {
                    drawOval(Brush.verticalGradient(listOf(Color(0xFFB87A42), Color(0xFF7A4520)), c.y - .16f * s, c.y + .14f * s), Offset(c.x + .64f * s, c.y - .16f * s), Size(.50f * s, .28f * s))
                }
                drawPath(Path().apply { moveTo(c.x + .62f * s, c.y - .14f * s); lineTo(c.x + .66f * s, c.y - .34f * s); lineTo(c.x + .74f * s, c.y - .12f * s); close() }, Color(0xFF7A4520))
                drawCircle(Color(0xFF111111), .035f * s, Offset(c.x + .80f * s, c.y - .04f * s))
                drawPath(Path().apply {
                    moveTo(c.x + .58f * s, c.y - .14f * s)
                    quadraticTo(c.x + .30f * s, c.y + .10f * s, c.x + .30f * s, c.y + .55f * s)
                    lineTo(c.x + .38f * s, c.y + .55f * s)
                    quadraticTo(c.x + .42f * s, c.y + .12f * s, c.x + .66f * s, c.y - .10f * s)
                    close()
                }, Color(0xFF2B1A0E))
                drawOval(Brush.verticalGradient(listOf(Color(0xFFC8102E), Color(0xFF7A0A1A)), c.y + .40f * s, c.y + .62f * s), Offset(c.x - .42f * s, c.y + .40f * s), Size(.80f * s, .22f * s))
            }
            "throne" -> {
                // armrests and the seat cushion
                for (x in floatArrayOf(-.86f, .54f)) {
                    drawRoundRect(Brush.verticalGradient(GOLD, c.y + .18f * s, c.y + .70f * s), Offset(c.x + x * s, c.y + .22f * s), Size(.32f * s, .48f * s), CornerRadius(.08f * s))
                    drawCircle(Brush.radialGradient(GOLD, Offset(c.x + (x + .14f) * s, c.y + .20f * s), .12f * s), .1f * s, Offset(c.x + (x + .16f) * s, c.y + .22f * s))
                }
                drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFD01834), Color(0xFF7A0A1A)), c.y + .46f * s, c.y + .72f * s), Offset(c.x - .58f * s, c.y + .46f * s), Size(1.16f * s, .26f * s), CornerRadius(.08f * s))
                drawRect(Brush.horizontalGradient(GOLD + GOLD.reversed(), c.x - .6f * s, c.x + .6f * s), Offset(c.x - .58f * s, c.y + .68f * s), Size(1.16f * s, .06f * s))
            }
            "ship" -> {
                // the hull with planks and portholes, and the sea
                val hull = Path().apply {
                    moveTo(c.x - 1.00f * s, c.y + .22f * s)
                    lineTo(c.x + 1.00f * s, c.y + .18f * s)
                    quadraticTo(c.x + .85f * s, c.y + .74f * s, c.x + .55f * s, c.y + .78f * s)
                    lineTo(c.x - .55f * s, c.y + .78f * s)
                    quadraticTo(c.x - .88f * s, c.y + .72f * s, c.x - 1.00f * s, c.y + .22f * s)
                    close()
                }
                drawPath(hull, Brush.verticalGradient(WOOD, c.y + .2f * s, c.y + .8f * s))
                for (y in floatArrayOf(.36f, .50f, .64f)) drawLine(Color(0xFF3A2010), Offset(c.x - .9f * s, c.y + y * s), Offset(c.x + .88f * s, c.y + y * s), .015f * s)
                for (x in floatArrayOf(-.45f, 0f, .45f)) {
                    drawCircle(Color(0xFFE0B23A), .075f * s, Offset(c.x + x * s, c.y + .43f * s))
                    drawCircle(Color(0xFF1B2A44), .05f * s, Offset(c.x + x * s, c.y + .43f * s))
                }
                drawRect(Color(0xFF3A2010), Offset(c.x - 1.0f * s, c.y + .18f * s), Size(2.0f * s, .06f * s))
                val sea = Path().apply {
                    moveTo(c.x - 1.1f * s, c.y + .74f * s)
                    var x = -1.1f
                    while (x < 1.1f) { quadraticTo(c.x + (x + .1f) * s, c.y + .66f * s, c.x + (x + .2f) * s, c.y + .74f * s); x += .2f }
                    lineTo(c.x + 1.1f * s, c.y + .90f * s); lineTo(c.x - 1.1f * s, c.y + .90f * s); close()
                }
                drawPath(sea, Brush.verticalGradient(listOf(Color(0xFF6FD3FF), Color(0xFF1E6FD9)), c.y + .66f * s, c.y + .9f * s))
            }
        }
    }
}

/** Small picture of a mount for the shop. */
@Composable
fun MountIcon(kind: String, modifier: Modifier) {
    Canvas(modifier) {
        val s = size.height * .42f
        val c = Offset(size.width / 2, size.height * .5f)
        with(Mounts) {
            back(kind, c, s)
            drawCircle(Color(0xFF8FA3B8), s / 2, c)
            front(kind, c, s)
        }
    }
}
