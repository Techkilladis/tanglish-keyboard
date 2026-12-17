package org.futo.inputmethod.latin.uix.theme.presets

import android.content.res.Configuration
import androidx.compose.ui.graphics.Color
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.uix.extendedDarkColorScheme
import org.futo.inputmethod.latin.uix.extendedLightColorScheme
import org.futo.inputmethod.latin.uix.theme.ThemeOption

private val neoTactileDarkScheme = extendedDarkColorScheme(
    primary = Color(0xFF587B7F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF1A2628),
    onPrimaryContainer = Color(0xFFD6E5E7),
    secondary = Color(0xFF7BA0A4),
    onSecondary = Color(0xFF0A1213),
    secondaryContainer = Color(0xFF1A2021),
    onSecondaryContainer = Color(0xFF98A6A8),
    tertiary = Color(0xFF7BA0A4),
    onTertiary = Color(0xFF0A1213),
    tertiaryContainer = Color(0xFF232B2D),
    onTertiaryContainer = Color(0xFFD6E5E7),
    error = Color(0xFFE06C6C),
    onError = Color(0xFF2C0B0B),
    errorContainer = Color(0xFF3E1616),
    onErrorContainer = Color(0xFFFFD6D6),
    outline = Color(0xFF384447),
    outlineVariant = Color(0xFF252D2F),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFF2F5F5),
    onSurfaceVariant = Color(0xFF98A6A8),
    surfaceContainerHighest = Color(0xFF1A2021),
    shadow = Color(0xFF000000).copy(alpha = 0.85f),
    keyboardSurface = Color(0xFF000000),
    keyboardSurfaceDim = Color(0xFF000000),
    keyboardContainer = Color(0xFF121516),
    keyboardContainerVariant = Color(0xFF1A2021),
    onKeyboardContainer = Color(0xFFF2F5F5),
    keyboardPress = Color(0xFF232B2D),
    keyboardFade0 = Color(0xFF000000),
    keyboardFade1 = Color(0xFF000000),
    primaryTransparent = Color(0xFF587B7F).copy(alpha = 0.24f),
    onSurfaceTransparent = Color(0xFFF2F5F5).copy(alpha = 0.10f),
    navigationBarColor = Color(0xFF000000),
    hintColor = Color(0xFF5E6C6E),
)

private val neoTactileLightScheme = extendedLightColorScheme(
    primary = Color(0xFF45666A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE7E8),
    onPrimaryContainer = Color(0xFF132224),
    secondary = Color(0xFF3B595D),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE6E9E6),
    onSecondaryContainer = Color(0xFF525E60),
    tertiary = Color(0xFF587B7F),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDCE7E8),
    onTertiaryContainer = Color(0xFF132224),
    error = Color(0xFFB33A3A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DADA),
    onErrorContainer = Color(0xFF4A1010),
    outline = Color(0xFFB5BEBA),
    outlineVariant = Color(0xFFDCE0DC),
    surface = Color(0xFFF4F5F3),
    onSurface = Color(0xFF141819),
    onSurfaceVariant = Color(0xFF525E60),
    surfaceContainerHighest = Color(0xFFE6E9E6),
    shadow = Color(0xFF000000).copy(alpha = 0.16f),
    keyboardSurface = Color(0xFFF4F5F3),
    keyboardSurfaceDim = Color(0xFFEAECE9),
    keyboardContainer = Color(0xFFFFFFFF),
    keyboardContainerVariant = Color(0xFFE6E9E6),
    onKeyboardContainer = Color(0xFF141819),
    keyboardPress = Color(0xFFD8DDD9),
    keyboardFade0 = Color(0xFFF4F5F3),
    keyboardFade1 = Color(0xFFF4F5F3),
    primaryTransparent = Color(0xFF45666A).copy(alpha = 0.18f),
    onSurfaceTransparent = Color(0xFF141819).copy(alpha = 0.08f),
    navigationBarColor = Color(0xFFF4F5F3),
    hintColor = Color(0xFF849092),
)

val NeoTactileInkDark = ThemeOption(
    dynamic = false,
    key = "NeoTactileInkDark",
    name = R.string.theme_neo_tactile_ink_dark,
    available = { true }
) {
    neoTactileDarkScheme
}

val NeoTactileInkLight = ThemeOption(
    dynamic = false,
    key = "NeoTactileInkLight",
    name = R.string.theme_neo_tactile_ink_light,
    available = { true }
) {
    neoTactileLightScheme
}

val NeoTactileInkSystem = ThemeOption(
    dynamic = true,
    key = "NeoTactileInkSystem",
    name = R.string.theme_neo_tactile_ink_system,
    available = { true },
    obtainColors = { context ->
        val nightMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (nightMode == Configuration.UI_MODE_NIGHT_NO) {
            neoTactileLightScheme
        } else {
            neoTactileDarkScheme
        }
    }
)
