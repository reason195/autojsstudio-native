package autojs6.mobile.studio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object StudioColors {
    val Bg = Color(0xFF09100E)
    val Panel = Color(0xFF111B18)
    val Panel2 = Color(0xFF17231F)
    val Line = Color(0xFF263630)
    val Lime = Color(0xFFC6F36A)
    val Text = Color(0xFFF2F5EF)
    val Muted = Color(0xFF96A69D)
    val Cyan = Color(0xFF79D6C8)
    val Orange = Color(0xFFF3B66D)
    val Red = Color(0xFFFF8379)
}

private val Palette = darkColorScheme(
    primary = StudioColors.Lime,
    onPrimary = StudioColors.Bg,
    secondary = StudioColors.Cyan,
    onSecondary = StudioColors.Bg,
    tertiary = StudioColors.Orange,
    background = StudioColors.Bg,
    onBackground = StudioColors.Text,
    surface = StudioColors.Panel,
    onSurface = StudioColors.Text,
    surfaceVariant = StudioColors.Panel2,
    onSurfaceVariant = StudioColors.Muted,
    outline = StudioColors.Line,
    outlineVariant = StudioColors.Line,
    error = StudioColors.Red,
    onError = StudioColors.Bg,
)

private val StudioTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.sp,
    ),
)

@Composable
fun StudioTheme(content: @Composable () -> Unit) {
    // The product is intentionally a single dark precision-workbench theme.
    MaterialTheme(
        colorScheme = Palette,
        typography = StudioTypography,
        content = content,
    )
}
