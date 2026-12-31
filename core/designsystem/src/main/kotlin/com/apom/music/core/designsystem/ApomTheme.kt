package com.apom.music.core.designsystem

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.apom.music.core.model.ThemeMode

// Signature APOM palette: Midnight Ink + Warm Ivory + Burnished Copper accent
val ApomInk = Color(0xFF0D0F14)
val ApomSurfaceDark = Color(0xFF151821)
val ApomSurfaceContainerDark = Color(0xFF1C202B)
val ApomSurfaceHighDark = Color(0xFF252A38)
val ApomCopper = Color(0xFFE5955D)
val ApomCopperSoft = Color(0xFF422918)
val ApomIvory = Color(0xFFF3F1EC)
val ApomMutedDark = Color(0xFFA7ABB5)

val ApomAlabaster = Color(0xFFF7F5F0)
val ApomSurfaceLight = Color(0xFFFFFFFF)
val ApomSurfaceContainerLight = Color(0xFFECEAE3)
val ApomCopperDeep = Color(0xFF9F4C14)
val ApomCopperTintLight = Color(0xFFFBE7D8)
val ApomCharcoal = Color(0xFF14161C)
val ApomMutedLight = Color(0xFF5A5E68)

private val ApomDarkColors = darkColorScheme(
    primary = ApomCopper,
    onPrimary = Color(0xFF2B1404),
    primaryContainer = ApomCopperSoft,
    onPrimaryContainer = Color(0xFFFFDCC4),
    secondary = Color(0xFFC8B9AA),
    onSecondary = Color(0xFF2E261E),
    secondaryContainer = ApomSurfaceHighDark,
    onSecondaryContainer = ApomIvory,
    background = ApomInk,
    onBackground = ApomIvory,
    surface = ApomSurfaceDark,
    onSurface = ApomIvory,
    surfaceVariant = ApomSurfaceContainerDark,
    onSurfaceVariant = ApomMutedDark,
    surfaceContainerLowest = Color(0xFF090A0E),
    surfaceContainerLow = ApomSurfaceDark,
    surfaceContainer = ApomSurfaceContainerDark,
    surfaceContainerHigh = ApomSurfaceHighDark,
    surfaceContainerHighest = Color(0xFF2E3444),
    outline = Color(0xFF3E4454),
    outlineVariant = Color(0xFF272C38),
)

private val ApomLightColors = lightColorScheme(
    primary = ApomCopperDeep,
    onPrimary = Color.White,
    primaryContainer = ApomCopperTintLight,
    onPrimaryContainer = Color(0xFF3B1803),
    secondary = Color(0xFF6B5D50),
    onSecondary = Color.White,
    secondaryContainer = ApomSurfaceContainerLight,
    onSecondaryContainer = ApomCharcoal,
    background = ApomAlabaster,
    onBackground = ApomCharcoal,
    surface = ApomSurfaceLight,
    onSurface = ApomCharcoal,
    surfaceVariant = ApomSurfaceContainerLight,
    onSurfaceVariant = ApomMutedLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF2F0EA),
    surfaceContainer = ApomSurfaceContainerLight,
    surfaceContainerHigh = Color(0xFFE5E2DA),
    surfaceContainerHighest = Color(0xFFDCD8CE),
    outline = Color(0xFF8B8E98),
    outlineVariant = Color(0xFFD5D1C8),
)

val ApomTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp,
    ),
)

private fun songDarkColorScheme(seed: Color): ColorScheme {
    val brightPrimary = lerp(seed, Color.White, if (seed.luminance() < 0.25f) 0.58f else 0.36f)
    val onPrimary = if (brightPrimary.luminance() > 0.45f) Color(0xFF101218) else Color.White
    val container = lerp(seed, Color(0xFF12141A), 0.45f)
    val onContainer = lerp(seed, Color.White, 0.84f)
    val bg = lerp(seed, ApomInk, 0.90f)
    val surface = lerp(seed, ApomSurfaceDark, 0.86f)
    val sc = lerp(seed, ApomSurfaceContainerDark, 0.82f)
    val sch = lerp(seed, ApomSurfaceHighDark, 0.78f)
    val schi = lerp(seed, Color(0xFF2E3444), 0.74f)
    return darkColorScheme(
        primary = brightPrimary,
        onPrimary = onPrimary,
        primaryContainer = container,
        onPrimaryContainer = onContainer,
        secondary = lerp(brightPrimary, ApomIvory, 0.45f),
        onSecondary = Color(0xFF1A1C22),
        secondaryContainer = sch,
        onSecondaryContainer = ApomIvory,
        background = bg,
        onBackground = ApomIvory,
        surface = surface,
        onSurface = ApomIvory,
        surfaceVariant = sc,
        onSurfaceVariant = lerp(ApomMutedDark, brightPrimary, 0.14f),
        surfaceContainerLowest = lerp(seed, Color(0xFF090A0E), 0.92f),
        surfaceContainerLow = surface,
        surfaceContainer = sc,
        surfaceContainerHigh = sch,
        surfaceContainerHighest = schi,
        outline = lerp(seed, Color(0xFF3E4454), 0.72f),
        outlineVariant = lerp(seed, Color(0xFF272C38), 0.76f),
    )
}

private fun songLightColorScheme(seed: Color): ColorScheme {
    val deepPrimary = lerp(seed, Color(0xFF14161C), if (seed.luminance() > 0.55f) 0.45f else 0.18f)
    val container = lerp(seed, Color.White, 0.78f)
    val onContainer = lerp(seed, Color(0xFF101218), 0.65f)
    val bg = lerp(seed, ApomAlabaster, 0.92f)
    val sc = lerp(seed, ApomSurfaceContainerLight, 0.86f)
    val sch = lerp(seed, Color(0xFFE5E2DA), 0.82f)
    return lightColorScheme(
        primary = deepPrimary,
        onPrimary = Color.White,
        primaryContainer = container,
        onPrimaryContainer = onContainer,
        secondary = lerp(deepPrimary, Color(0xFF5A5E68), 0.42f),
        onSecondary = Color.White,
        secondaryContainer = sch,
        onSecondaryContainer = ApomCharcoal,
        background = bg,
        onBackground = ApomCharcoal,
        surface = Color.White,
        onSurface = ApomCharcoal,
        surfaceVariant = sc,
        onSurfaceVariant = ApomMutedLight,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = lerp(seed, Color(0xFFF2F0EA), 0.90f),
        surfaceContainer = sc,
        surfaceContainerHigh = sch,
        surfaceContainerHighest = lerp(seed, Color(0xFFDCD8CE), 0.80f),
        outline = Color(0xFF8B8E98),
        outlineVariant = lerp(seed, Color(0xFFD5D1C8), 0.80f),
    )
}

@Composable
fun ApomTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    useDynamicColor: Boolean = true,
    songSeedColor: Color? = null,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val context = LocalContext.current
    val baseScheme = when {
        useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        !useDynamicColor && songSeedColor != null -> {
            if (darkTheme) songDarkColorScheme(songSeedColor) else songLightColorScheme(songSeedColor)
        }
        darkTheme -> ApomDarkColors
        else -> ApomLightColors
    }

    // Smoothly morph theme colors when the playing song changes (only animates palette tokens, zero layout cost!)
    val animSpec = tween<Color>(durationMillis = 520)
    val animatedPrimary by animateColorAsState(baseScheme.primary, animSpec, label = "theme_primary")
    val animatedPrimaryContainer by animateColorAsState(baseScheme.primaryContainer, animSpec, label = "theme_primary_c")
    val animatedOnPrimaryContainer by animateColorAsState(baseScheme.onPrimaryContainer, animSpec, label = "theme_on_primary_c")
    val animatedBackground by animateColorAsState(baseScheme.background, animSpec, label = "theme_bg")
    val animatedSurfaceContainer by animateColorAsState(baseScheme.surfaceContainer, animSpec, label = "theme_sc")
    val animatedSurfaceHigh by animateColorAsState(baseScheme.surfaceContainerHigh, animSpec, label = "theme_sch")
    val colorScheme = baseScheme.copy(
        primary = animatedPrimary,
        primaryContainer = animatedPrimaryContainer,
        onPrimaryContainer = animatedOnPrimaryContainer,
        background = animatedBackground,
        surfaceContainer = animatedSurfaceContainer,
        surfaceContainerHigh = animatedSurfaceHigh,
    )

    MaterialTheme(
        colorScheme = colorScheme,
        typography = ApomTypography,
        content = content,
    )
}
