package com.lucaisgrowing.museswitcher.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.lucaisgrowing.museswitcher.model.ThemeMode

data class MuseColors(
    val chromeBg: Color,
    val chromeBorder: Color,
    val sidebarBg: Color,
    val panelBg: Color,
    val panelSubtle: Color,
    val stageBg: Color,
    val cardBg: Color,
    val cardActiveBg: Color,
    val border: Color,
    val borderStrong: Color,
    val textMain: Color,
    val textSub: Color,
    val textMuted: Color,
    val primary: Color,
    val primarySoft: Color,
    val online: Color,
    val onlineSoft: Color,
    val warn: Color,
    val warnSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val inputBg: Color,
    val segTrack: Color,
    val isDark: Boolean
)

val WarmIvoryColors = MuseColors(
    chromeBg = Color(0xFFF9F8F5),
    chromeBorder = Color(0xFFE6E2D8),
    sidebarBg = Color(0xFFF4F2EC),
    panelBg = Color(0xFFFFFFFF),
    panelSubtle = Color(0xFFF3F1EA),
    stageBg = Color(0xFFFBFAF7),
    cardBg = Color(0xFFFFFFFF),
    cardActiveBg = Color(0xFFF0F6FF),
    border = Color(0xFFE6E2D8),
    borderStrong = Color(0xFFD0C9B8),
    textMain = Color(0xFF1A1916),
    textSub = Color(0xFF57534E),
    textMuted = Color(0xFF8C857B),
    primary = Color(0xFF0064E0),
    primarySoft = Color(0xFFE8F1FD),
    online = Color(0xFF15803D),
    onlineSoft = Color(0xFFE6F4EA),
    warn = Color(0xFFB45309),
    warnSoft = Color(0xFFFEF3C7),
    danger = Color(0xFFDC2626),
    dangerSoft = Color(0xFFFEE2E2),
    inputBg = Color(0xFFF5F3EE),
    segTrack = Color(0xFFEDEAE1),
    isDark = false
)

val ObsidianSlateColors = MuseColors(
    chromeBg = Color(0xFF161921),
    chromeBorder = Color(0xFF252A38),
    sidebarBg = Color(0xFF13161E),
    panelBg = Color(0xFF1B1F29),
    panelSubtle = Color(0xFF202532),
    stageBg = Color(0xFF101218),
    cardBg = Color(0xFF1B1F29),
    cardActiveBg = Color(0xFF1E2B45),
    border = Color(0xFF252A38),
    borderStrong = Color(0xFF343B4F),
    textMain = Color(0xFFF3F4F6),
    textSub = Color(0xFFA6ADBB),
    textMuted = Color(0xFF6B7280),
    primary = Color(0xFF3B82F6),
    primarySoft = Color(0xFF1E3254),
    online = Color(0xFF22C55E),
    onlineSoft = Color(0xFF143322),
    warn = Color(0xFFF59E0B),
    warnSoft = Color(0xFF3B2A12),
    danger = Color(0xFFEF4444),
    dangerSoft = Color(0xFF3F1A1D),
    inputBg = Color(0xFF13161E),
    segTrack = Color(0xFF232836),
    isDark = true
)

val LocalMuseColors = staticCompositionLocalOf { WarmIvoryColors }

private val MuseTypography = Typography(
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium
    )
)

@Composable
fun MuseTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val museColors = if (useDark) ObsidianSlateColors else WarmIvoryColors

    val materialScheme = if (useDark) {
        darkColorScheme(
            primary = museColors.primary,
            onPrimary = Color.White,
            primaryContainer = museColors.primarySoft,
            onPrimaryContainer = museColors.textMain,
            background = museColors.stageBg,
            onBackground = museColors.textMain,
            surface = museColors.cardBg,
            onSurface = museColors.textMain,
            surfaceVariant = museColors.panelSubtle,
            onSurfaceVariant = museColors.textSub,
            surfaceContainerLowest = museColors.panelBg,
            surfaceContainerLow = museColors.chromeBg,
            surfaceContainer = museColors.sidebarBg,
            surfaceContainerHigh = museColors.panelSubtle,
            surfaceContainerHighest = museColors.segTrack,
            outline = museColors.textMuted,
            outlineVariant = museColors.border,
            error = museColors.danger,
            onError = Color.White
        )
    } else {
        lightColorScheme(
            primary = museColors.primary,
            onPrimary = Color.White,
            primaryContainer = museColors.primarySoft,
            onPrimaryContainer = museColors.textMain,
            background = museColors.stageBg,
            onBackground = museColors.textMain,
            surface = museColors.cardBg,
            onSurface = museColors.textMain,
            surfaceVariant = museColors.panelSubtle,
            onSurfaceVariant = museColors.textSub,
            surfaceContainerLowest = museColors.panelBg,
            surfaceContainerLow = museColors.chromeBg,
            surfaceContainer = museColors.sidebarBg,
            surfaceContainerHigh = museColors.panelSubtle,
            surfaceContainerHighest = museColors.segTrack,
            outline = museColors.textMuted,
            outlineVariant = museColors.border,
            error = museColors.danger,
            onError = Color.White
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        DisposableEffect(view, useDark) {
            val activity = view.context.findActivity()
            if (activity is ComponentActivity) {
                activity.applyEdgeToEdgeSystemBars(isDark = useDark)
            }
            val window = activity?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDark
                controller.isAppearanceLightNavigationBars = !useDark
            }
            onDispose {}
        }
    }

    CompositionLocalProvider(LocalMuseColors provides museColors) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = MuseTypography,
            content = content
        )
    }
}

private val DefaultLightNavigationScrim = AndroidColor.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DefaultDarkNavigationScrim = AndroidColor.argb(0x80, 0x1b, 0x1b, 0x1b)

fun ComponentActivity.applyEdgeToEdgeSystemBars(isDark: Boolean) {
    val statusBarStyle = if (isDark) {
        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
    } else {
        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
    }
    val navigationBarStyle = if (isDark) {
        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
    } else {
        SystemBarStyle.light(DefaultLightNavigationScrim, DefaultDarkNavigationScrim)
    }
    enableEdgeToEdge(
        statusBarStyle = statusBarStyle,
        navigationBarStyle = navigationBarStyle
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        window.isNavigationBarContrastEnforced = false
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
