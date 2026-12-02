package com.cue.pocketappbuilder.ui.theme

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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.cue.pocketappbuilder.core.settings.ThemeMode
import com.cue.pocketappbuilder.core.settings.UiStyle
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme as miuixDarkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLightColorScheme

val LocalUiStyle = staticCompositionLocalOf { UiStyle.MATERIAL_YOU }
val LocalIsDarkTheme = staticCompositionLocalOf { false }

private val StudioLightColors = lightColorScheme(
    primary = StudioLightPrimary,
    onPrimary = Color.White,
    primaryContainer = StudioLightPrimaryContainer,
    onPrimaryContainer = StudioLightOnPrimaryContainer,
    secondary = StudioLightSecondary,
    onSecondary = Color.White,
    secondaryContainer = StudioLightSecondaryContainer,
    onSecondaryContainer = StudioLightOnSecondaryContainer,
    tertiary = StudioLightTertiary,
    onTertiary = Color.White,
    background = StudioLightBg,
    onBackground = StudioLightOnSurface,
    surface = StudioLightSurface,
    onSurface = StudioLightOnSurface,
    surfaceVariant = StudioLightSurfaceVariant,
    onSurfaceVariant = StudioLightOnSurfaceVariant,
    surfaceContainerLowest = StudioLightSurface,
    surfaceContainerLow = StudioLightSurfaceLow,
    surfaceContainer = StudioLightSurfaceVariant,
    surfaceContainerHigh = Color(0xFFE2E8F0),
    outline = StudioLightOutline,
    outlineVariant = StudioLightOutlineVariant,
    error = StatusFailRed,
    onError = Color.White,
)

private val StudioDarkColors = darkColorScheme(
    primary = StudioDarkPrimary,
    onPrimary = StudioDarkOnPrimary,
    primaryContainer = StudioDarkPrimaryContainer,
    onPrimaryContainer = StudioDarkOnPrimaryContainer,
    secondary = StudioDarkSecondary,
    onSecondary = StudioDarkOnSecondary,
    secondaryContainer = StudioDarkSecondaryContainer,
    onSecondaryContainer = StudioDarkOnSecondaryContainer,
    tertiary = StudioDarkTertiary,
    onTertiary = Color(0xFF1E1B4B),
    background = StudioDarkBg,
    onBackground = StudioDarkOnSurface,
    surface = StudioDarkSurface,
    onSurface = StudioDarkOnSurface,
    surfaceVariant = StudioDarkSurfaceHigh,
    onSurfaceVariant = StudioDarkOnSurfaceVariant,
    surfaceContainerLowest = StudioObsidian,
    surfaceContainerLow = StudioDarkSurface,
    surfaceContainer = StudioDarkSurfaceHigh,
    surfaceContainerHigh = Color(0xFF283548),
    outline = StudioDarkOutline,
    outlineVariant = StudioDarkOutlineVariant,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
)

private val MiuixMaterialLightColors = StudioLightColors.copy(
    primary = MiuixLightAccent,
    background = MiuixLightBackground,
    surface = MiuixLightSurface,
    surfaceContainerLow = MiuixLightSurface,
    surfaceVariant = MiuixLightSecondarySurface,
    surfaceContainer = MiuixLightSecondarySurface,
    outlineVariant = Color(0xFFE5E7EB),
)

private val MiuixMaterialDarkColors = StudioDarkColors.copy(
    primary = MiuixDarkAccent,
    background = MiuixDarkBackground,
    surface = MiuixDarkSurface,
    surfaceContainerLow = MiuixDarkSurface,
    surfaceVariant = MiuixDarkSecondarySurface,
    surfaceContainer = MiuixDarkSecondarySurface,
    outlineVariant = Color(0xFF2C2C2E),
)

val StudioExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

val MiuixSquircleShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

@Composable
fun PocketAppStudioTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    uiStyle: UiStyle = UiStyle.MATERIAL_YOU,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val isDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val useDynamic = uiStyle == UiStyle.MATERIAL_YOU && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colorScheme = when {
        uiStyle == UiStyle.MIUIX && isDark -> MiuixMaterialDarkColors
        uiStyle == UiStyle.MIUIX && !isDark -> MiuixMaterialLightColors
        useDynamic && isDark -> dynamicDarkColorScheme(context)
        useDynamic && !isDark -> dynamicLightColorScheme(context)
        isDark -> StudioDarkColors
        else -> StudioLightColors
    }
    val shapes = if (uiStyle == UiStyle.MIUIX) MiuixSquircleShapes else StudioExpressiveShapes

    CompositionLocalProvider(
        LocalUiStyle provides uiStyle,
        LocalIsDarkTheme provides isDark,
    ) {
        if (uiStyle == UiStyle.MIUIX) {
            val miuixColors = if (isDark) {
                miuixDarkColorScheme(primary = MiuixDarkAccent)
            } else {
                miuixLightColorScheme(primary = MiuixLightAccent)
            }
            MiuixTheme(colors = miuixColors) {
                MaterialTheme(
                    colorScheme = colorScheme,
                    typography = Typography,
                    shapes = shapes,
                    content = content,
                )
            }
        } else {
            MaterialTheme(
                colorScheme = colorScheme,
                typography = Typography,
                shapes = shapes,
                content = content,
            )
        }
    }
}
