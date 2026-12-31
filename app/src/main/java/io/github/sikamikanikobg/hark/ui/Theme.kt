package io.github.sikamikanikobg.hark.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.sikamikanikobg.hark.R
import io.github.sikamikanikobg.hark.audio.Loudness

/**
 * One look, dark: it is opened in a dark bedroom. Lamp light on near-black, and no blue, which is
 * the light that wakes people up.
 */
object H {
    val night = Color(0xFF0C0A08)
    val card = Color(0xFF17120E)
    val raised = Color(0xFF241C16)
    val line = Color(0xFF33291F)
    val ink = Color(0xFFF5EBDD)
    val ink2 = Color(0xFFBBAA97)
    val ink3 = Color(0xFF8D7E6E)
    val lamp = Color(0xFFFFB454)
    val onLamp = Color(0xFF2A1700)
    // Louder is lighter: one hue, readable without telling colours apart.
    val light = Color(0xFF9A5F1E)
    val loud = Color(0xFFD98A2B)
    val veryLoud = Color(0xFFFFD28F)
    val pause = Color(0xFFFF7A66)
    val talk = Color(0xFFB7C77A)
    val good = Color(0xFF8FBF7F)

    fun of(db: Float) = when (Loudness.of(db)) { Loudness.LIGHT -> light; Loudness.LOUD -> loud; Loudness.VERY_LOUD -> veryLoud }
}

@OptIn(ExperimentalTextApi::class)
private fun face(w: Int) = Font(R.font.geologica, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
val Geologica = FontFamily(face(200), face(400), face(500), face(600))

object T {
    private fun s(size: Int, line: Int, w: Int) = TextStyle(fontFamily = Geologica, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(w), fontFeatureSettings = "tnum", color = H.ink)
    val huge = s(76, 80, 200)
    val clock = s(92, 96, 200)
    val title = s(26, 32, 500)
    val head = s(18, 24, 600)
    val figure = s(24, 28, 400)
    val body = s(16, 23, 400)
    val label = s(14, 19, 400)
    val small = s(12, 16, 400)
}

@Composable
fun HarkTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = H.lamp, onPrimary = H.onLamp, background = H.night, onBackground = H.ink, surface = H.card, onSurface = H.ink,
        surfaceContainerHigh = H.raised, surfaceContainerHighest = H.raised, surfaceContainer = H.card, onSurfaceVariant = H.ink2, outline = H.ink3, outlineVariant = H.line,
        error = H.pause, primaryContainer = H.raised, onPrimaryContainer = H.ink, secondaryContainer = H.raised, onSecondaryContainer = H.ink, tertiaryContainer = H.raised, onTertiaryContainer = H.ink,
    ),
    content = content,
)
