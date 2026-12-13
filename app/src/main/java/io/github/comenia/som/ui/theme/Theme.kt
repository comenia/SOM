package io.github.comenia.som.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** 품절매니저 색 (시안 기준) */
object SomColors {
    val Navy = Color(0xFF1E2A44)
    val Blue = Color(0xFF1E3A8A)
    val BlueSoft = Color(0xFFEEF2FF)
    val BlueTint = Color(0xFFE0E7FF)
    val Background = Color(0xFFF4F5F8)
    val Line = Color(0xFFE5E7EB)
    val Border = Color(0xFFD1D5DB)
    val Text = Color(0xFF111827)
    val TextSub = Color(0xFF4B5563)
    val TextWeak = Color(0xFF6B7280)

    val SoldOut = Color(0xFFDC2626)
    val SoldOutBg = Color(0xFFFDECEC)
    val SoldOutText = Color(0xFFB42318)
    val SoldOutBorder = Color(0xFFF7C1BD)
    val PartlyBg = Color(0xFFFFF1E0)
    val PartlyText = Color(0xFF9A4A00)
    val PartlyBorder = Color(0xFFF5C98F)
    val Hidden = Color(0xFF374151)
    val HiddenBg = Color(0xFFEEF0F3)
    val OnSaleBg = Color(0xFFE7F4EC)
    val OnSaleText = Color(0xFF1D6B43)
    val OnSaleBorder = Color(0xFFB7DEC6)
    val Ok = Color(0xFF16A34A)
    val Warn = Color(0xFFF59E0B)
    val NoticeBg = Color(0xFFFFF4E5)
    val NoticeText = Color(0xFF8A4B00)
}

private val Light = lightColorScheme(
    primary = SomColors.Navy,
    onPrimary = Color.White,
    primaryContainer = SomColors.BlueTint,
    onPrimaryContainer = SomColors.Blue,
    secondary = SomColors.Blue,
    onSecondary = Color.White,
    secondaryContainer = SomColors.BlueSoft,
    onSecondaryContainer = SomColors.Blue,
    background = SomColors.Background,
    onBackground = SomColors.Text,
    surface = Color.White,
    onSurface = SomColors.Text,
    surfaceVariant = SomColors.HiddenBg,
    onSurfaceVariant = SomColors.TextSub,
    surfaceContainerHighest = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerLow = Color.White,
    outline = SomColors.Border,
    outlineVariant = SomColors.Line,
    error = SomColors.SoldOutText,
    errorContainer = SomColors.SoldOutBg,
)

@Composable
fun SomTheme(content: @Composable () -> Unit) {
    // 시안의 색을 그대로 쓰기 위해 고정 색상(밝은 테마)을 쓴다
    MaterialTheme(colorScheme = Light, content = content)
}
