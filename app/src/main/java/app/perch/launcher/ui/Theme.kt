package app.perch.launcher.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import app.perch.launcher.apps.IconStyle
import app.perch.launcher.data.IconColor
import app.perch.launcher.data.LabelFont
import app.perch.launcher.data.Settings
import app.perch.launcher.data.ThemeMode

// Used where the wallpaper can't supply colours (before Android 12): the launcher icon's navy and gold.
private val Light = lightColorScheme(
    primary = Color(0xFF1F4E79),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3E4F6),
    onPrimaryContainer = Color(0xFF0B2A45),
    secondary = Color(0xFF7A5900),
    secondaryContainer = Color(0xFFFFE3A6),
    onSecondaryContainer = Color(0xFF2A1D00),
    surface = Color(0xFFF7F9FC),
    onSurface = Color(0xFF17212B),
    onSurfaceVariant = Color(0xFF4A5866),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFA3CBF2),
    onPrimary = Color(0xFF0B2A45),
    primaryContainer = Color(0xFF24486A),
    onPrimaryContainer = Color(0xFFD3E4F6),
    secondary = Color(0xFFF6C667),
    secondaryContainer = Color(0xFF5A4200),
    onSecondaryContainer = Color(0xFFFFE3A6),
    surface = Color(0xFF10171E),
    onSurface = Color(0xFFE2E9F0),
    onSurfaceVariant = Color(0xFFB0BDCA),
)

val LocalIconStyle = compositionLocalOf { IconStyle() }

/** The wallpaper's main colour when Match wallpaper is on, otherwise null. Glass panels and widgets take it on. */
val LocalWallTint = compositionLocalOf<Color?> { null }

/** How much plain icons take on the wallpaper colour, so they sit with it rather than against it. */
val LocalIconBlend = compositionLocalOf { 0f }

/** Glass widgets and the dock are drawn as liquid glass: a curved, bright rim and a soft sheen. */
val LocalLiquidGlass = compositionLocalOf { true }

/** Glass widgets take their colour from the phone's theme. */
val LocalWidgetsFollowTheme = compositionLocalOf { true }

/** How app names under icons look. */
data class LabelLook(val size: Float = 12f, val family: androidx.compose.ui.text.font.FontFamily = androidx.compose.ui.text.font.FontFamily.Default, val weight: androidx.compose.ui.text.font.FontWeight = androidx.compose.ui.text.font.FontWeight.Normal)
val LocalLabelLook = compositionLocalOf { LabelLook() }

private fun labelLook(settings: Settings): LabelLook {
    val (family, weight) = when (settings.labelFont) {
        LabelFont.DEFAULT -> androidx.compose.ui.text.font.FontFamily.Default to androidx.compose.ui.text.font.FontWeight.Normal
        LabelFont.CONDENSED -> androidx.compose.ui.text.font.FontFamily(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.NORMAL)) to androidx.compose.ui.text.font.FontWeight.Normal
        LabelFont.LIGHT -> androidx.compose.ui.text.font.FontFamily.SansSerif to androidx.compose.ui.text.font.FontWeight.Light
        LabelFont.MEDIUM -> androidx.compose.ui.text.font.FontFamily.SansSerif to androidx.compose.ui.text.font.FontWeight.Medium
        LabelFont.SERIF -> androidx.compose.ui.text.font.FontFamily.Serif to androidx.compose.ui.text.font.FontWeight.Normal
        LabelFont.MONO -> androidx.compose.ui.text.font.FontFamily.Monospace to androidx.compose.ui.text.font.FontWeight.Normal
    }
    return LabelLook(settings.labelSize, family, weight)
}

@Composable
fun isDark(mode: ThemeMode) = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun PerchTheme(settings: Settings, content: @Composable () -> Unit) {
    val dark = isDark(settings.theme)
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme) {
        androidx.compose.runtime.CompositionLocalProvider(
            LocalIconStyle provides IconStyle(
                settings.iconShape, settings.iconPack, settings.iconColor != IconColor.ORIGINAL, dark,
                tint = when (settings.iconColor) {
                    IconColor.WALLPAPER -> LocalWallTint.current?.toArgb()
                    IconColor.CUSTOM -> settings.iconPick.toInt()
                    else -> null // the phone's own theme colour
                },
                simple = settings.simpleIcons,
                hint = settings.iconOwnHint,
                symbol = settings.iconSymbol?.toInt(),
                border = settings.iconBorder / 60f,
                borderColor = settings.iconBorderColor?.toInt(),
                auto = settings.autoIcons,
                own = settings.ownIconsVersion,
                plate = when (settings.iconColor) {
                    IconColor.LIGHT -> 0xFFF1F3F4.toInt()
                    IconColor.DARK -> 0xFF2A2E35.toInt()
                    else -> null
                },
                glyph = when (settings.iconColor) {
                    IconColor.LIGHT -> 0xFF5F6368.toInt()
                    IconColor.DARK -> 0xFFE3E5E8.toInt()
                    else -> null
                },
            ),
            LocalLiquidGlass provides settings.liquidGlass,
            LocalWidgetsFollowTheme provides settings.widgetsFollowTheme,
            LocalLabelLook provides labelLook(settings),
            LocalIconBlend provides if (settings.iconColor != IconColor.ORIGINAL || !settings.matchWallpaper) 0f else settings.iconBlend,
            content = content,
        )
    }
}
