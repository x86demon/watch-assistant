package dev.watchvoice.assistant

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin

/** The watch, with what its screen shows now. The text beside it says the same, so readers of the screen skip it. small: without words, to stand in a row. */
@Composable
fun WatchPicture(state: State, small: Boolean = false) {
    val h = hues
    // Everything in it shrinks together, and no text size of the phone changes it.
    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density * if (small) 0.36f else 1f, 1f)) {
        Box(Modifier.clearAndSetSemantics {}.size(212.dp, 262.dp), Alignment.Center) {
            // Strap, crown, case, glass. The light comes from the upper left.
            Box(Modifier.size(116.dp, 262.dp).clip(RoundedCornerShape(26.dp)).background(Brush.horizontalGradient(listOf(Color(0xFF2A2A2A), Color(0xFF454543), Color(0xFF232323)))))
            Box(Modifier.offset(97.dp, (-30).dp).size(12.dp, 40.dp).clip(RoundedCornerShape(4.dp)).background(Brush.verticalGradient(listOf(Color(0xFF8F8F8B), Color(0xFFC9C9C4), Color(0xFF80807C)))))
            Box(Modifier.size(188.dp, 214.dp).clip(RoundedCornerShape(50.dp)).background(Brush.linearGradient(listOf(Color(0xFFF3F3F0), Color(0xFFA9A9A4), Color(0xFF8B8B86)))))
            Box(Modifier.size(172.dp, 198.dp).clip(RoundedCornerShape(43.dp)).background(h.glass).padding(16.dp), Alignment.Center) { Glass(state, small) }
        }
    }
}

@Composable
private fun Glass(s: State, small: Boolean) {
    if (small) return when {
        s.link == Link.CONNECTING -> Bars(hues.onGlassMuted, true, 0.35f)
        s.link != Link.ON -> Bars(Color(0xFF5A5A57), false, 0f)
        else -> Bars(hues.voice, s.stage == Stage.LISTENING || s.stage == Stage.THINKING, if (s.stage == Stage.LISTENING) 1f else if (s.stage == Stage.THINKING) 0.35f else 0.5f)
    }
    val h = hues
    val answer = s.turns.lastOrNull()?.answer
    when {
        s.link == Link.CONNECTING -> Said("Connecting", h.onGlassMuted) { Bars(h.onGlassMuted, true, 0.35f) }
        s.link != Link.ON -> Said(if (s.on) "No connection" else "Off", h.onGlassMuted) { Bars(Color(0xFF5A5A57), false, 0f) }
        s.stage == Stage.LISTENING -> Said("Listening", h.onGlass) { Bars(h.voice, true, 1f) }
        s.stage == Stage.THINKING -> Said("Getting the answer", h.onGlass) { Bars(h.voice, true, 0.35f) }
        s.stage == Stage.ANSWERED && answer != null -> Text(answer, color = h.onGlass, style = Type.small.copy(fontSize = 15.sp, lineHeight = 20.sp), maxLines = 8, overflow = TextOverflow.Ellipsis)
        else -> Said("Ready", h.onGlass) { Bars(h.voice, false, 0.5f) }
    }
}

@Composable
private fun Said(text: String, colour: Color, picture: @Composable () -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
    picture()
    Text(text, color = colour, style = Type.smallStrong.copy(fontSize = 15.sp), textAlign = TextAlign.Center)
}

private val SHAPE = floatArrayOf(0.35f, 0.7f, 1f, 0.55f, 0.85f, 0.45f, 0.25f)

/** Seven bars of a voice. swing: how high they go. Only a moving picture costs battery. */
@Composable
private fun Bars(colour: Color, moving: Boolean, swing: Float) {
    if (moving) {
        val turn by rememberInfiniteTransition(label = "voice").animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "turn")
        Draw(colour, swing) { turn }
    } else Draw(colour, swing) { null }
}

@Composable
private fun Draw(colour: Color, swing: Float, turn: () -> Float?) = Canvas(Modifier.size(112.dp, 64.dp)) {
    val t = turn()
    val step = size.width / SHAPE.size
    for ((i, high) in SHAPE.withIndex()) {
        val wave = if (t == null) 1f else 0.55f + 0.45f * sin(2 * PI * (t - i * 0.17)).toFloat()
        val half = maxOf(size.height / 2 * high * swing * wave - 4.dp.toPx(), 0.5f)
        val x = step * (i + 0.5f)
        drawLine(colour, Offset(x, size.height / 2 - half), Offset(x, size.height / 2 + half), 7.dp.toPx(), StrokeCap.Round)
    }
}
