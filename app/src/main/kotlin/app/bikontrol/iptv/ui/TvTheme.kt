package app.bikontrol.iptv.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object BiColors {
    val Bg = Color(0xFF080C14)
    val Surface = Color(0xFF0F172A)
    val SurfaceRaised = Color(0xFF172033)
    val Border = Color(0xFF1E293B)
    val Cyan = Color(0xFF22D3EE)
    val Emerald = Color(0xFF10B981)
    val Amber = Color(0xFFF59E0B)
    val Rose = Color(0xFFF43F5E)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
}

private val BiDarkScheme = darkColorScheme(
    primary = BiColors.Cyan,
    secondary = BiColors.Emerald,
    background = BiColors.Bg,
    surface = BiColors.Surface,
    onPrimary = Color(0xFF020617),
    onSecondary = Color(0xFF020617),
    onBackground = BiColors.TextPrimary,
    onSurface = BiColors.TextPrimary,
)

@Composable
fun BiIptvTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BiDarkScheme,
        content = content,
    )
}
