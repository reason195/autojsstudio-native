package autojs6.mobile.studio.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Brand palette. Property names are a public contract (StudioRoot uses them) — keep them stable.
 */
object StudioColors {
    val Bg = Color(0xFF09100E)
    val Panel = Color(0xFF111B18)
    val Panel2 = Color(0xFF17231F)
    val Panel3 = Color(0xFF1E2C27)
    val Line = Color(0xFF263630)
    val LineStrong = Color(0xFF34483F)
    val Lime = Color(0xFFC6F36A)
    val LimeDim = Color(0xFF2E3D17)
    val Text = Color(0xFFF2F5EF)
    val Muted = Color(0xFF96A69D)
    val Faint = Color(0xFF5E6E66)
    val Cyan = Color(0xFF79D6C8)
    val CyanDim = Color(0xFF173A35)
    val Orange = Color(0xFFF3B66D)
    val OrangeDim = Color(0xFF3F2E17)
    val Red = Color(0xFFFF8379)
    val RedDim = Color(0xFF45201D)
    val Violet = Color(0xFFB9A2FF)
}

/** 4dp-grid spacing tokens. */
@Immutable
object Spacing {
    val xxs: Dp = 2.dp
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val xl: Dp = 24.dp
    val xxl: Dp = 32.dp
    /** Minimum accessible touch target. */
    val touch: Dp = 48.dp
    val screenH: Dp = 16.dp
    val screenV: Dp = 14.dp
}

object StudioRadius {
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
}

private val Palette = darkColorScheme(
    primary = StudioColors.Lime,
    onPrimary = StudioColors.Bg,
    primaryContainer = StudioColors.LimeDim,
    onPrimaryContainer = StudioColors.Lime,
    secondary = StudioColors.Cyan,
    onSecondary = StudioColors.Bg,
    secondaryContainer = StudioColors.CyanDim,
    onSecondaryContainer = StudioColors.Cyan,
    tertiary = StudioColors.Orange,
    onTertiary = StudioColors.Bg,
    tertiaryContainer = StudioColors.OrangeDim,
    onTertiaryContainer = StudioColors.Orange,
    background = StudioColors.Bg,
    onBackground = StudioColors.Text,
    surface = StudioColors.Panel,
    onSurface = StudioColors.Text,
    surfaceVariant = StudioColors.Panel2,
    onSurfaceVariant = StudioColors.Muted,
    surfaceContainerLowest = StudioColors.Bg,
    surfaceContainerLow = StudioColors.Panel,
    surfaceContainer = StudioColors.Panel,
    surfaceContainerHigh = StudioColors.Panel2,
    surfaceContainerHighest = StudioColors.Panel3,
    inverseSurface = StudioColors.Text,
    inverseOnSurface = StudioColors.Bg,
    outline = StudioColors.LineStrong,
    outlineVariant = StudioColors.Line,
    error = StudioColors.Red,
    onError = StudioColors.Bg,
    errorContainer = StudioColors.RedDim,
    onErrorContainer = StudioColors.Red,
    scrim = Color(0xCC000000),
)

private val Sans = FontFamily.SansSerif

private val StudioTypography = Typography(
    displaySmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.2.sp),
    labelMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 15.sp, letterSpacing = 0.5.sp),
    labelSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 10.sp, lineHeight = 14.sp, letterSpacing = 1.sp),
)

/** Monospace styles for code, wire names and numbers. */
object StudioMono {
    val code = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp)
    val label = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 14.sp)
}

private val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(StudioRadius.sm),
    medium = RoundedCornerShape(StudioRadius.md),
    large = RoundedCornerShape(StudioRadius.lg),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun StudioTheme(content: @Composable () -> Unit) {
    // Intentionally a single dark precision-workbench theme: the brand palette is the identity
    // and StudioColors is consumed directly by the root layout.
    MaterialTheme(
        colorScheme = Palette,
        typography = StudioTypography,
        shapes = StudioShapes,
        content = content,
    )
}
