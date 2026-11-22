package com.zhixing.timetable.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** 是否处于深色主题（供卡片配色使用） */
val LocalIsDarkTheme = staticCompositionLocalOf { false }

private val LightColors = lightColorScheme(
    primary = Color(0xFF3D6FE0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE1EBFF),
    onPrimaryContainer = Color(0xFF12346E),
    secondary = Color(0xFF5B6B85),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8EDF6),
    onSecondaryContainer = Color(0xFF283246),
    background = Color(0xFFF6F8FC),
    onBackground = Color(0xFF1B2433),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1B2433),
    surfaceVariant = Color(0xFFEDF1F8),
    onSurfaceVariant = Color(0xFF67728A),
    outline = Color(0xFFD7DEEC),
    outlineVariant = Color(0xFFE7ECF5),
    error = Color(0xFFD9534F),
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF86A9FF),
    onPrimary = Color(0xFF10244F),
    primaryContainer = Color(0xFF223B66),
    onPrimaryContainer = Color(0xFFDCE7FF),
    secondary = Color(0xFFA9B6CC),
    onSecondary = Color(0xFF202836),
    secondaryContainer = Color(0xFF2A3342),
    onSecondaryContainer = Color(0xFFDCE2EE),
    background = Color(0xFF0F1115),
    onBackground = Color(0xFFE8EBF2),
    surface = Color(0xFF181B22),
    onSurface = Color(0xFFE8EBF2),
    surfaceVariant = Color(0xFF23272F),
    onSurfaceVariant = Color(0xFF9AA3B5),
    outline = Color(0xFF343B49),
    outlineVariant = Color(0xFF262B35),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3B0A08)
)

private val ZhiXingTypography = Typography(
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelSmall = TextStyle(fontSize = 11.sp)
)

/** 课程卡片浅色配色 */
private val courseLightPalette = listOf(
    Color(0xFFE2ECFF),
    Color(0xFFDFF3E7),
    Color(0xFFFFEEDC),
    Color(0xFFEBE4FF),
    Color(0xFFFFE1E7),
    Color(0xFFDDF2F6),
    Color(0xFFFBF2CE),
    Color(0xFFE6EEFA)
)

/** 课程卡片深色配色 */
private val courseDarkPalette = listOf(
    Color(0xFF1E2E4D),
    Color(0xFF17362B),
    Color(0xFF3B2A1B),
    Color(0xFF2C2444),
    Color(0xFF3B2029),
    Color(0xFF13323B),
    Color(0xFF34301A),
    Color(0xFF1D2A3C)
)

/** 按课程名取一个稳定的颜色 */
fun courseColor(key: String, dark: Boolean): Color {
    val palette = if (dark) courseDarkPalette else courseLightPalette
    val index = ((key.hashCode() % palette.size) + palette.size) % palette.size
    return palette[index]
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ZhiXingTheme(themeMode: Int, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = ZhiXingTypography
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalIsDarkTheme provides dark, LocalOverscrollConfiguration provides null) {
            content()
        }
    }
}
