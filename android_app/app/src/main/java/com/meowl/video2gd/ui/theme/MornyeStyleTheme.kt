package com.meowl.video2gd.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.meowl.video2gd.core.AppThemeMode
import com.meowl.video2gd.core.MornyeAccentColor

data class MornyePalette(
    val isDark: Boolean,
    val isAmoled: Boolean,
    val background: Color,
    val groupCard: Color,
    val elevatedCard: Color,
    val divider: Color,
    val accent: Color,
    val onAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
)

val LocalMornyePalette = staticCompositionLocalOf {
    MornyePalette(
        isDark = true,
        isAmoled = false,
        background = Color(0xFF0E0F12),
        groupCard = Color(0xFF1C1C1E),
        elevatedCard = Color(0xFF262629),
        divider = Color.White.copy(alpha = 0.10f),
        accent = Color(0xFF0A84FF),
        onAccent = Color.White,
        textPrimary = Color(0xFFF5F5F7),
        textSecondary = Color(0xFF9E9EA8),
        success = Color(0xFF30D158),
        warning = Color(0xFFFF9F0A),
        danger = Color(0xFFFF453A),
    )
}

@Composable
fun Video2GDTheme(
    themeMode: AppThemeMode,
    accentChoice: MornyeAccentColor,
    content: @Composable () -> Unit,
) {
    val isDark = themeMode != AppThemeMode.LIGHT
    val isAmoled = themeMode == AppThemeMode.AMOLED
    val accent = Color(if (isDark) accentChoice.argbDark else accentChoice.argbLight)

    val palette = if (isDark) {
        MornyePalette(
            isDark = true,
            isAmoled = isAmoled,
            background = if (isAmoled) Color(0xFF000000) else Color(0xFF0E0F12),
            groupCard = if (isAmoled) Color(0xFF141416) else Color(0xFF1C1C1E),
            elevatedCard = if (isAmoled) Color(0xFF1E1E22) else Color(0xFF28282C),
            divider = Color.White.copy(alpha = 0.11f),
            accent = accent,
            onAccent = Color.White,
            textPrimary = Color(0xFFF5F5F7),
            textSecondary = Color(0xFF9E9EA8),
            success = Color(0xFF30D158),
            warning = Color(0xFFFF9F0A),
            danger = Color(0xFFFF453A),
        )
    } else {
        MornyePalette(
            isDark = false,
            isAmoled = false,
            background = Color(0xFFF2F2F7),
            groupCard = Color(0xFFFFFFFF),
            elevatedCard = Color(0xFFE5E5EA),
            divider = Color.Black.copy(alpha = 0.10f),
            accent = accent,
            onAccent = Color.White,
            textPrimary = Color(0xFF111827),
            textSecondary = Color(0xFF6B7280),
            success = Color(0xFF24863D),
            warning = Color(0xFFD97706),
            danger = Color(0xFFCC2E33),
        )
    }

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.groupCard,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.elevatedCard,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.divider,
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.groupCard,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.elevatedCard,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.divider,
        )
    }

    CompositionLocalProvider(LocalMornyePalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}
