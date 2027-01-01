package com.ericmschmidt.classicsreader.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** Shared Material 3 color palettes matching the Android Classics Reader flavors. */
object SharedThemes {
    val LatinLight: ColorScheme = lightColorScheme(
        primary = Color(0xFF804D78),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFD7FF),
        onPrimaryContainer = Color(0xFF66355F),
        secondary = Color(0xFF6E5868),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFF8DAFF),
        onSecondaryContainer = Color(0xFF554050),
        tertiary = Color(0xFF815344),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFDBD0),
        onTertiaryContainer = Color(0xFF663C2E),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF93000A),
        background = Color(0xFFFFF7F9),
        onBackground = Color(0xFF201A1E),
        surface = Color(0xFFFFF7F9),
        onSurface = Color(0xFF201A1E),
        surfaceVariant = Color(0xFFEEDEE7),
        onSurfaceVariant = Color(0xFF4E444B),
        outline = Color(0xFF80747B),
        outlineVariant = Color(0xFFD1C2CB),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFDF0F6),
        surfaceContainer = Color(0xFFF7EAF1),
        surfaceContainerHigh = Color(0xFFF2E5EB),
        surfaceContainerHighest = Color(0xFFECDFE5),
    )

    val LatinDark: ColorScheme = darkColorScheme(
        primary = Color(0xFFF2B3E5),
        onPrimary = Color(0xFF4C1F48),
        primaryContainer = Color(0xFF66357F),
        onPrimaryContainer = Color(0xFFFFD7F4),
        secondary = Color(0xFFDBBED2),
        onSecondary = Color(0xFF3D2A39),
        secondaryContainer = Color(0xFF554068),
        onSecondaryContainer = Color(0xFFF8DAEE),
        tertiary = Color(0xFFF5B8A6),
        onTertiary = Color(0xFF4C261A),
        tertiaryContainer = Color(0xFF663C2E),
        onTertiaryContainer = Color(0xFFFFDBD0),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        background = Color(0xFF171216),
        onBackground = Color(0xFFECDFE5),
        surface = Color(0xFF171216),
        onSurface = Color(0xFFECDFE5),
        surfaceVariant = Color(0xFF4E444B),
        onSurfaceVariant = Color(0xFFD1C2CB),
        outline = Color(0xFF9A8D95),
        outlineVariant = Color(0xFF4E444B),
        surfaceContainerLowest = Color(0xFF120C11),
        surfaceContainerLow = Color(0xFF201A1E),
        surfaceContainer = Color(0xFF241E22),
        surfaceContainerHigh = Color(0xFF2F282D),
        surfaceContainerHighest = Color(0xFF3A3337),
    )
}
