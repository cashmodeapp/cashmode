package com.invisia.financeiro.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.invisia.financeiro.R

/*
 * Cash Mode: preto, branco e amarelo, sempre chapados, mais cinzas neutros. Ver docs/IDENTIDADE.md.
 * Amarelo é luz: a tela de Hoje acesa, o botão de lançar e o que está marcado. Texto amarelo só sobre preto; sobre amarelo, só preto.
 */
val INK = Color(0xFF0D0D0D)
val PAPER = Color(0xFFFFFFFF)
val YELLOW = Color(0xFFFFC400)

/** Cores que o Material não tem nome para. */
@Immutable
data class LedgerColors(
    /** Valores em reais. */
    val money: Color,
    /** Bloco comum, sem luz nem degradê. */
    val card: Color,
    /** Contorno do bloco de aviso. */
    val alert: Color,
)

private val DarkLedger = LedgerColors(money = PAPER, card = Color(0xFF1B1B1B), alert = YELLOW)
private val LightLedger = LedgerColors(money = INK, card = Color(0xFFF3F3F3), alert = INK)

private val NightScheme = darkColorScheme(
    primary = PAPER,
    onPrimary = INK,
    primaryContainer = Color(0xFF303030),
    onPrimaryContainer = PAPER,
    secondary = Color(0xFF8F8F8F),
    onSecondary = INK,
    secondaryContainer = Color(0xFF303030),
    onSecondaryContainer = PAPER,
    tertiary = YELLOW,
    onTertiary = INK,
    background = INK,
    onBackground = PAPER,
    surface = INK,
    onSurface = PAPER,
    surfaceVariant = Color(0xFF262626),
    onSurfaceVariant = Color(0xFFB2B2B2),
    surfaceTint = PAPER,
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF141414),
    surfaceContainer = Color(0xFF1B1B1B),
    surfaceContainerHigh = Color(0xFF262626),
    surfaceContainerHighest = Color(0xFF303030),
    outline = Color(0xFF8A8A8A),
    outlineVariant = Color(0xFF3A3A3A),
    inverseSurface = Color(0xFF303030),
    inverseOnSurface = PAPER,
    inversePrimary = YELLOW,
    error = PAPER,
    onError = INK,
    scrim = Color(0xFF000000),
)

private val DayScheme = lightColorScheme(
    primary = INK,
    onPrimary = PAPER,
    primaryContainer = Color(0xFFE0E0E0),
    onPrimaryContainer = INK,
    secondary = Color(0xFF8A8A8A),
    onSecondary = INK,
    secondaryContainer = Color(0xFFE0E0E0),
    onSecondaryContainer = INK,
    tertiary = YELLOW,
    onTertiary = INK,
    background = PAPER,
    onBackground = INK,
    surface = PAPER,
    onSurface = INK,
    surfaceVariant = Color(0xFFE8E8E8),
    onSurfaceVariant = Color(0xFF5E5E5E),
    surfaceTint = INK,
    surfaceContainerLowest = PAPER,
    surfaceContainerLow = PAPER,
    surfaceContainer = Color(0xFFF3F3F3),
    surfaceContainerHigh = Color(0xFFEBEBEB),
    surfaceContainerHighest = Color(0xFFE0E0E0),
    outline = Color(0xFF767676),
    outlineVariant = Color(0xFFDCDCDC),
    inverseSurface = INK,
    inverseOnSurface = PAPER,
    inversePrimary = YELLOW,
    // Sem vermelho na marca: erro se distingue pela frase, pelo peso e pelo fundo amarelo de ErrorText.
    error = INK,
    onError = PAPER,
)

val Archivo = FontFamily(
    Font(R.font.archivo_400, FontWeight.Normal),
    Font(R.font.archivo_500, FontWeight.Medium),
    Font(R.font.archivo_600, FontWeight.SemiBold),
    Font(R.font.archivo_700, FontWeight.Bold),
    Font(R.font.archivo_800, FontWeight.ExtraBold),
)

/** O corte largo (112%, peso 850), só para o número do dia. */
val ArchivoWide = FontFamily(Font(R.font.archivo_larga_850, FontWeight.ExtraBold))

/** Números alinhados em coluna, para valor e horário não dançarem. */
private const val TABULAR = "tnum"

private fun style(size: Int, weight: FontWeight, line: Int, tracking: Double = 0.0) = TextStyle(
    fontFamily = Archivo,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.em,
    fontFeatureSettings = TABULAR,
)

private fun poster(size: Int, line: Int, tracking: Double) = style(size, FontWeight.ExtraBold, line, tracking)

private val LedgerTypography = Typography(
    displayLarge = poster(84, 92, -0.022).copy(fontFamily = ArchivoWide),
    displayMedium = poster(52, 56, -0.035),
    displaySmall = poster(38, 42, -0.025),
    headlineLarge = poster(32, 36, -0.025),
    headlineMedium = poster(28, 32, -0.025),
    headlineSmall = poster(24, 29, -0.02),
    titleLarge = style(20, FontWeight.Bold, 26, -0.01),
    titleMedium = style(16, FontWeight.Bold, 22),
    titleSmall = style(15, FontWeight.Bold, 20),
    bodyLarge = style(16, FontWeight.Medium, 24),
    bodyMedium = style(14, FontWeight.Medium, 20),
    bodySmall = style(12, FontWeight.Medium, 17),
    labelLarge = style(14, FontWeight.Bold, 18, 0.005),
    labelMedium = style(12, FontWeight.Bold, 16, 0.01),
    labelSmall = style(11, FontWeight.ExtraBold, 14, 0.09),
)

private val LedgerShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

val LocalLedgerColors = staticCompositionLocalOf { DarkLedger }

object Ledger {
    val colors: LedgerColors @Composable get() = LocalLedgerColors.current
}

@Composable
fun FinanceiroTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val scheme: ColorScheme = if (dark) NightScheme else DayScheme
    CompositionLocalProvider(LocalLedgerColors provides if (dark) DarkLedger else LightLedger) {
        MaterialTheme(colorScheme = scheme, typography = LedgerTypography, shapes = LedgerShapes, content = content)
    }
}
