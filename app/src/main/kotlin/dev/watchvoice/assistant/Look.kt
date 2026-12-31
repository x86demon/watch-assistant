package dev.watchvoice.assistant

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** White, concrete and black glass. Coral means voice: the switch that is on, and listening. */
class Hues(val ground: Color, val field: Color, val card: Color, val ink: Color, val muted: Color, val line: Color, val alert: Color) {
    val voice = Color(0xFFFF5A36)
    val onVoice = Color(0xFF2A0D05)
    val glass = Color(0xFF050505)
    val onGlass = Color(0xFFF4F4F2)
    val onGlassMuted = Color(0xFFA9A9A4)
}

private val Light = Hues(Color.White, Color(0xFFD8D8D4), Color(0xFFEEEEEB), Color(0xFF161616), Color(0xFF50504C), Color(0xFFD8D8D4), Color(0xFFA32A0E))
private val Dark = Hues(Color(0xFF1A1A19), Color(0xFF30302E), Color(0xFF272725), Color(0xFFF2F2EF), Color(0xFFB4B4AE), Color(0xFF42423F), Color(0xFFFFA08A))

private val LocalHues = staticCompositionLocalOf { Light }
val hues: Hues @Composable get() = LocalHues.current

@OptIn(ExperimentalTextApi::class)
private val Onest = FontFamily(listOf(400, 500, 600, 700).map { Font(R.font.onest, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) })

object Type {
    private fun of(weight: Int, size: Int, line: Int, tight: Double = 0.0) = TextStyle(fontFamily = Onest, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp, letterSpacing = tight.sp)
    val title = of(700, 28, 34, -0.5)
    val heading = of(600, 20, 26, -0.2)
    val body = of(400, 16, 24)
    val strong = of(600, 16, 24)
    val small = of(400, 14, 20)
    val smallStrong = of(600, 14, 20)
    val answer = of(400, 18, 27)
    val latest = of(500, 22, 31, -0.2)
}

@Composable
fun Look(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val h = if (dark) Dark else Light
    val colours = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = h.ink, onPrimary = h.ground, secondaryContainer = h.ink, onSecondaryContainer = h.ground, background = h.ground, onBackground = h.ink, surface = h.card, onSurface = h.ink,
        surfaceVariant = h.line, onSurfaceVariant = h.muted, outline = h.muted, outlineVariant = h.line, error = h.alert, surfaceContainerHighest = h.line,
    )
    MaterialTheme(colours, typography = Typography(bodyLarge = Type.body, bodyMedium = Type.body, bodySmall = Type.small, labelLarge = Type.strong)) {
        CompositionLocalProvider(LocalHues provides h) { Surface(Modifier.fillMaxSize(), color = h.ground, contentColor = h.ink) { content() } }
    }
}

// Parts

@Composable fun Heading(text: String, modifier: Modifier = Modifier) = Text(text, modifier.semantics { heading() }, style = Type.heading)
@Composable fun Fine(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = hues.muted, style = Type.small)
@Composable fun Sign(id: Int, tint: Color = hues.ink, modifier: Modifier = Modifier, what: String? = null) = Icon(painterResource(id), what, modifier.size(24.dp), tint)

@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, click: () -> Unit) =
    Button(click, modifier.heightIn(min = 52.dp), enabled, RoundedCornerShape(16.dp), ButtonDefaults.buttonColors(hues.ink, hues.ground)) { Text(text, style = Type.strong, textAlign = TextAlign.Center) }

@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, click: () -> Unit) =
    OutlinedButton(click, modifier.heightIn(min = 48.dp), enabled, RoundedCornerShape(16.dp), ButtonDefaults.outlinedButtonColors(contentColor = hues.ink), border = BorderStroke(1.dp, hues.muted)) { Text(text, style = Type.strong, textAlign = TextAlign.Center) }

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Surface(modifier.fillMaxWidth(), RoundedCornerShape(22.dp), hues.card, hues.ink) { Column(Modifier.padding(18.dp), Arrangement.spacedBy(12.dp), content = content) }

@Composable
fun TopBar(title: String, back: (() -> Unit)?, end: @Composable () -> Unit = {}) = Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    if (back != null) IconButton(back) { Sign(R.drawable.back, what = "Back") }
    Text(title, Modifier.weight(1f).padding(horizontal = if (back == null) 12.dp else 4.dp).semantics { heading() }, style = Type.heading)
    end()
}
