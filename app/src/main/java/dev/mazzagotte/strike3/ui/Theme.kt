package dev.mazzagotte.strike3.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import dev.mazzagotte.strike3.R

val Gold = Color(0xFFD4A531)
val GoldLight = Color(0xFFE2C477)
val Silver = Color(0xFFD3D8DE)
val Ink = Color(0xFF0B0C0E)
val Panel = Color(0xFF15171A)
val Line = Color(0xFF2A2D32)
val Muted = Color(0xFFA3A8B0)

private val scheme = darkColorScheme(
    primary = Gold,
    onPrimary = Color(0xFF1B1304),
    primaryContainer = Color(0xFF2A2210),
    onPrimaryContainer = GoldLight,
    secondary = Silver,
    onSecondary = Ink,
    background = Ink,
    onBackground = Color(0xFFE9ECEF),
    surface = Ink,
    onSurface = Color(0xFFE9ECEF),
    surfaceVariant = Panel,
    onSurfaceVariant = Muted,
    surfaceContainer = Panel,
    surfaceContainerHigh = Color(0xFF1C1F23),
    surfaceContainerHighest = Color(0xFF23262B),
    outline = Line,
    outlineVariant = Line,
)

/** The post template's fonts, now used through the app too. */
val Bebas = FontFamily(Font(R.font.bebas_neue))
val Oswald = FontFamily(Font(R.font.oswald_medium))

private val type = Typography().let { t ->
    t.copy(
        displaySmall = t.displaySmall.copy(fontFamily = Bebas, fontSize = 64.sp, lineHeight = 64.sp, letterSpacing = 1.sp),
        headlineLarge = t.headlineLarge.copy(fontFamily = Bebas, fontSize = 44.sp, lineHeight = 44.sp, letterSpacing = 1.sp),
        headlineSmall = t.headlineSmall.copy(fontFamily = Oswald),
        titleLarge = t.titleLarge.copy(fontFamily = Bebas, fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = 1.2.sp),
        titleMedium = t.titleMedium.copy(fontFamily = Bebas, fontSize = 23.sp, lineHeight = 26.sp, letterSpacing = .8.sp),
        titleSmall = t.titleSmall.copy(fontFamily = Oswald, fontSize = 17.sp, lineHeight = 22.sp),
    )
}

@Composable
fun Strike3Theme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}
