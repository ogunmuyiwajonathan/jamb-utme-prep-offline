package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class NaijaPrepSemanticColors(
    val isDark: Boolean,
    val headerContainer: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val answeredContainer: Color,
    val answeredContent: Color,
    val flaggedContainer: Color,
    val flaggedContent: Color,
    val wrongContainer: Color,
    val wrongContent: Color,
    val selectedOptionContainer: Color,
    val selectedOptionBorder: Color
)

private val LightSemanticColors = NaijaPrepSemanticColors(
    isDark = false,
    headerContainer = ExamGreenPrimary,
    heroStart = ExamGreenPrimary,
    heroEnd = ExamGreenSecondary,
    answeredContainer = AnsweredGreenLight,
    answeredContent = ExamGreenSecondary,
    flaggedContainer = FlaggedAmberLight,
    flaggedContent = FlaggedAmberInk,
    wrongContainer = WrongCrimsonLight,
    wrongContent = WrongCrimson,
    selectedOptionContainer = SelectedOptionBlueLight,
    selectedOptionBorder = SelectedOptionBlue
)

private val DarkSemanticColors = NaijaPrepSemanticColors(
    isDark = true,
    headerContainer = DarkHeaderBg,
    heroStart = Color(0xFF0E3920),
    heroEnd = Color(0xFF14532D),
    answeredContainer = DarkAnsweredGreenSurface,
    answeredContent = DarkAnsweredGreen,
    flaggedContainer = DarkFlaggedAmberSurface,
    flaggedContent = DarkFlaggedAmber,
    wrongContainer = DarkWrongCrimsonSurface,
    wrongContent = DarkWrongCrimson,
    selectedOptionContainer = DarkSelectedOptionSurface,
    selectedOptionBorder = DarkSelectedOptionBlue
)

val LocalNaijaPrepSemanticColors = staticCompositionLocalOf { LightSemanticColors }

private val LightColorScheme = lightColorScheme(
    primary = ExamGreenPrimary,
    onPrimary = ExamGreenOnPrimary,
    primaryContainer = ExamGreenContainer,
    onPrimaryContainer = ExamGreenOnContainer,
    secondary = ExamGreenSecondary,
    onSecondary = ExamGreenOnSecondary,
    secondaryContainer = ExamGreenSecondaryContainer,
    onSecondaryContainer = ExamGreenOnSecondaryContainer,
    tertiary = TutorTeal,
    onTertiary = ExamGreenOnPrimary,
    tertiaryContainer = TutorTealContainer,
    onTertiaryContainer = TutorTealOnContainer,
    background = AcademicPaper,
    onBackground = SlateInk,
    surface = CrispCardSurface,
    onSurface = SlateInk,
    surfaceVariant = SurfaceMuted,
    onSurfaceVariant = MutedSlateInk,
    outline = CardHairlineBorder,
    error = WrongCrimson,
    onError = ExamGreenOnPrimary,
    errorContainer = WrongCrimsonLight,
    onErrorContainer = WrongCrimson
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkGreenPrimary,
    onPrimary = DarkGreenOnPrimary,
    primaryContainer = DarkGreenContainer,
    onPrimaryContainer = DarkGreenOnContainer,
    secondary = DarkGreenPrimary,
    onSecondary = DarkGreenOnPrimary,
    secondaryContainer = DarkCardElevated,
    onSecondaryContainer = DarkTextPrimary,
    tertiary = TutorTealContainer,
    onTertiary = TutorTealOnContainer,
    tertiaryContainer = Color(0xFF134E4A),
    onTertiaryContainer = TutorTealContainer,
    background = DarkPaper,
    onBackground = DarkTextPrimary,
    surface = DarkCard,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkCardElevated,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkBorder,
    error = DarkWrongCrimson,
    onError = Color(0xFF450A0A),
    errorContainer = DarkWrongCrimsonSurface,
    onErrorContainer = DarkWrongCrimson
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

object NaijaPrepThemeTokens {
    val semantic: NaijaPrepSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalNaijaPrepSemanticColors.current
}

@Composable
fun NaijaPrepTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalNaijaPrepSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content
        )
    }
}
