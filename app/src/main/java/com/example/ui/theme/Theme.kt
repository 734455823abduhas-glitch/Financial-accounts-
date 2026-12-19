package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun MizanTheme(
    brandColorHex: Long = 0xFF0F5132L,
    isRtl: Boolean = true,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val brandPrimary = Color(brandColorHex)
    val lightPrimaryContainer = lerp(brandPrimary, Color.White, 0.86f)
    val lightOnPrimaryContainer = lerp(brandPrimary, Color.Black, 0.45f)
    val darkPrimaryTone = lerp(brandPrimary, Color.White, 0.36f)
    val darkContainerTone = lerp(brandPrimary, Color.Black, 0.25f)

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = darkPrimaryTone,
            onPrimary = DarkOnPrimary,
            primaryContainer = darkContainerTone,
            onPrimaryContainer = DarkOnPrimaryContainer,
            secondary = DarkSecondary,
            onSecondary = DarkOnSecondary,
            secondaryContainer = DarkSecondaryContainer,
            onSecondaryContainer = DarkOnSecondaryContainer,
            tertiary = Color(0xFF7AC6D4),
            onTertiary = Color(0xFF00363E),
            background = DarkBackground,
            onBackground = DarkOnSurface,
            surface = DarkSurface,
            onSurface = DarkOnSurface,
            surfaceVariant = DarkSurfaceVariant,
            onSurfaceVariant = DarkOnSurfaceVariant,
            surfaceContainerLowest = Color(0xFF09100D),
            surfaceContainerLow = DarkSurface,
            surfaceContainer = DarkSurfaceContainer,
            surfaceContainerHigh = DarkSurfaceContainerHigh,
            surfaceContainerHighest = Color(0xFF283A31),
            outline = DarkOutline,
            outlineVariant = DarkOutlineVariant,
            error = Color(0xFFFF897D),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF7E1D16),
            onErrorContainer = Color(0xFFFFDAD6)
        )
    } else {
        lightColorScheme(
            primary = brandPrimary,
            onPrimary = Color.White,
            primaryContainer = lightPrimaryContainer,
            onPrimaryContainer = lightOnPrimaryContainer,
            secondary = WarmGold,
            onSecondary = Color.White,
            secondaryContainer = WarmGoldSoft,
            onSecondaryContainer = WarmGoldDark,
            tertiary = SlateTeal,
            onTertiary = Color.White,
            tertiaryContainer = SlateTealSoft,
            onTertiaryContainer = Color(0xFF0F353C),
            background = LightBackground,
            onBackground = LightOnSurface,
            surface = LightSurface,
            onSurface = LightOnSurface,
            surfaceVariant = LightSurfaceVariant,
            onSurfaceVariant = LightOnSurfaceVariant,
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFFAFBF8),
            surfaceContainer = LightSurfaceContainer,
            surfaceContainerHigh = LightSurfaceContainerHigh,
            surfaceContainerHighest = Color(0xFFDFE4DB),
            outline = LightOutline,
            outlineVariant = LightOutlineVariant,
            error = StatusNegative,
            onError = Color.White,
            errorContainer = StatusNegativeSoft,
            onErrorContainer = Color(0xFF7A140C)
        )
    }

    val direction = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
