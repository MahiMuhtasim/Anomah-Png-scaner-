package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val PageLensDarkColorScheme = darkColorScheme(
    primary = TealIce,
    onPrimary = OnTealIce,
    primaryContainer = InkContainerDark,
    onPrimaryContainer = OnInkContainerDark,
    secondary = AmberSoft,
    onSecondary = OnAmberDark,
    secondaryContainer = AmberContainerDark,
    onSecondaryContainer = OnAmberContainerDark,
    tertiary = SageSoft,
    onTertiary = OnSageContainerLight,
    tertiaryContainer = SageContainerDark,
    onTertiaryContainer = OnSageContainerDark,
    background = SlateNight,
    onBackground = TextIvory,
    surface = SlateSurface,
    onSurface = TextIvory,
    surfaceVariant = SlateCard,
    onSurfaceVariant = TextMutedIce,
    surfaceContainerLow = SlateSurface,
    surfaceContainer = SlateCard,
    surfaceContainerHigh = SlateCardHigh,
    outline = SlateOutline,
    outlineVariant = SlateCardHigh
)

private val PageLensLightColorScheme = lightColorScheme(
    primary = InkNavy,
    onPrimary = OnInkWhite,
    primaryContainer = InkContainerLight,
    onPrimaryContainer = OnInkContainerLight,
    secondary = AmberLens,
    onSecondary = OnInkWhite,
    secondaryContainer = AmberContainerLight,
    onSecondaryContainer = OnAmberContainerLight,
    tertiary = SageOffline,
    onTertiary = OnInkWhite,
    tertiaryContainer = SageContainerLight,
    onTertiaryContainer = OnSageContainerLight,
    background = PaperIvory,
    onBackground = TextCharcoal,
    surface = PaperIvory,
    onSurface = TextCharcoal,
    surfaceVariant = PaperCream,
    onSurfaceVariant = TextSlate,
    surfaceContainerLow = PaperIvory,
    surfaceContainer = PaperCream,
    surfaceContainerHigh = PaperWarmHigh,
    surfaceContainerHighest = PaperWarmHighest,
    outline = PaperOutline,
    outlineVariant = PaperOutlineVariant,
    error = ErrorCrimson,
    errorContainer = ErrorContainerLight
)

val PageLensShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun PageLensTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> PageLensDarkColorScheme
        else -> PageLensLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = PageLensTypography,
        shapes = PageLensShapes,
        content = content
    )
}
