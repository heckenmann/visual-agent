/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.theme

import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.defaultScrollbarStyle
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import de.heckenmann.danny.protocol.ThemeMode
import de.heckenmann.danny.ui.agents.*
import de.heckenmann.danny.ui.application.*
import de.heckenmann.danny.ui.canvas.*
import de.heckenmann.danny.ui.components.*
import de.heckenmann.danny.ui.conversation.*
import de.heckenmann.danny.ui.files.*
import de.heckenmann.danny.ui.modal.*
import de.heckenmann.danny.ui.settings.*
import de.heckenmann.danny.ui.status.*
import de.heckenmann.danny.ui.todo.*
import de.heckenmann.danny.ui.workspace.*

/**
 * Light Material3 color scheme for Danny.
 *
 * Uses the baseline Material3 light color scheme without custom colors.
 */
fun dannyLightColorScheme(): ColorScheme = lightColorScheme()

/**
 * Dark Material3 color scheme for Danny.
 *
 * Uses the baseline Material3 dark color scheme without custom colors.
 */
fun dannyDarkColorScheme(): ColorScheme = darkColorScheme()

/** Applies the application palette, typography, and visible desktop scrollbar colors. */
@Composable
fun DannyTheme(
    darkTheme: Boolean,
    fontSize: Int,
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) dannyDarkColorScheme() else dannyLightColorScheme()
    val scrollbarStyle =
        defaultScrollbarStyle().copy(
            unhoverColor = colors.onSurface.copy(alpha = 0.6f),
            hoverColor = colors.onSurface.copy(alpha = 0.85f),
        )
    CompositionLocalProvider(LocalScrollbarStyle provides scrollbarStyle) {
        MaterialTheme(colorScheme = colors, typography = dannyTypography(fontSize), content = content)
    }
}

/** Theme-provided colors for semantic save and reset actions. */
internal data class SemanticActionColors(
    /** Background color for a save action. */
    val saveContainer: Color,
    /** Foreground color for content placed on [saveContainer]. */
    val onSaveContainer: Color,
    /** Background color for a reset action. */
    val resetContainer: Color,
    /** Foreground color for content placed on [resetContainer]. */
    val onResetContainer: Color,
)

/** Supplies the semantic action colors selected by the active application theme. */
internal val LocalSemanticActionColors = staticCompositionLocalOf { semanticActionColors(darkTheme = false) }

/** Returns semantic save and reset colors for the selected application theme. */
internal fun semanticActionColors(darkTheme: Boolean): SemanticActionColors =
    if (darkTheme) {
        SemanticActionColors(
            saveContainer = Color(0xFF69B96E),
            onSaveContainer = Color(0xFF06210A),
            resetContainer = Color(0xFFFFB74D),
            onResetContainer = Color(0xFF2A1600),
        )
    } else {
        SemanticActionColors(
            saveContainer = Color(0xFF2E7D32),
            onSaveContainer = Color.White,
            resetContainer = Color(0xFFB26A00),
            onResetContainer = Color.White,
        )
    }

/**
 * Resolves the effective dark-mode flag for the current platform.
 *
 * [ThemeMode.LIGHT] always returns false, [ThemeMode.DARK] always returns true,
 * and [ThemeMode.SYSTEM] uses Compose's platform appearance without launching
 * blocking OS commands. Unknown system appearance follows Compose's light fallback.
 *
 * @param mode Theme mode selected by the user
 * @return True when the effective UI should render in dark colors
 */
@Composable
fun isSystemInDarkTheme(mode: ThemeMode): Boolean = resolveDarkTheme(mode, androidx.compose.foundation.isSystemInDarkTheme())

/** Applies explicit overrides consistently to the platform's effective appearance. */
internal fun resolveDarkTheme(
    mode: ThemeMode,
    systemDark: Boolean,
): Boolean =
    when (mode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> systemDark
    }

/**
 * Scales the Material3 baseline typography by the user-selected font size.
 *
 * @param fontSize User-selected font size in pixels, coerced to the supported range
 * @return A [Typography] instance with all text styles scaled proportionally
 */
fun dannyTypography(fontSize: Int): Typography {
    val scale = fontSize.coerceIn(10, 24) / DEFAULT_FONT_SIZE.toFloat()
    val defaults = Typography()
    return defaults.copy(
        displayLarge = defaults.displayLarge.scaled(scale),
        displayMedium = defaults.displayMedium.scaled(scale),
        displaySmall = defaults.displaySmall.scaled(scale),
        headlineLarge = defaults.headlineLarge.scaled(scale),
        headlineMedium = defaults.headlineMedium.scaled(scale),
        headlineSmall = defaults.headlineSmall.scaled(scale),
        titleLarge = defaults.titleLarge.scaled(scale),
        titleMedium = defaults.titleMedium.scaled(scale),
        titleSmall = defaults.titleSmall.scaled(scale),
        bodyLarge = defaults.bodyLarge.scaled(scale),
        bodyMedium = defaults.bodyMedium.scaled(scale),
        bodySmall = defaults.bodySmall.scaled(scale),
        labelLarge = defaults.labelLarge.scaled(scale),
        labelMedium = defaults.labelMedium.scaled(scale),
        labelSmall = defaults.labelSmall.scaled(scale),
    )
}

/**
 * Applies an optional user-selected UI scale on top of the current platform density.
 *
 * An absent value keeps Compose Desktop's automatic operating-system and monitor density.
 * A manual value changes all Compose dimensions, including text, icons, spacing, and controls.
 */
@Composable
fun ApplyDannyUiScale(
    scalePercent: Int?,
    content: @Composable () -> Unit,
) {
    val platformDensity = LocalDensity.current
    val scale = (scalePercent ?: 100).coerceIn(50, 200) / 100f
    if (scale == 1f) {
        content()
        return
    }
    val scaledDensity =
        remember(platformDensity.density, platformDensity.fontScale, scale) {
            Density(platformDensity.density * scale, platformDensity.fontScale)
        }
    CompositionLocalProvider(LocalDensity provides scaledDensity, content = content)
}

private fun TextStyle.scaled(scale: Float): TextStyle =
    copy(
        fontSize = fontSize.scaled(scale),
        lineHeight = lineHeight.scaled(scale),
        letterSpacing = letterSpacing.scaled(scale),
    )

private fun TextUnit.scaled(scale: Float): TextUnit =
    if (isSp) {
        value.times(scale).sp
    } else {
        this
    }

private const val DEFAULT_FONT_SIZE = 14

/**
 * Converts a Compose [Color] to a `#RRGGBB` hex string.
 *
 * Alpha is ignored because the canvas persistence format stores opaque colors.
 *
 * @return Uppercase hex string including the leading hash
 */
internal fun Color.toHexString(): String {
    val rgb = toArgb() and 0xFFFFFF
    return "#%06X".format(rgb)
}
