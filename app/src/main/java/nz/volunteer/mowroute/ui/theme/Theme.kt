package nz.volunteer.mowroute.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import nz.volunteer.mowroute.data.ThemeMode

@Immutable
data class MowSemanticColors(
    val successBg: Color,
    val successFg: Color,
    val warningBg: Color,
    val warningFg: Color,
    val dangerBg: Color,
    val dangerFg: Color,
    val infoBg: Color,
    val infoFg: Color,
)

private val LightSemanticColors = MowSemanticColors(
    successBg = Color(0xFFDCFCE7),
    successFg = Color(0xFF14532D),
    warningBg = Color(0xFFFEF3C7),
    warningFg = Color(0xFF78350F),
    dangerBg = Color(0xFFFEE2E2),
    dangerFg = Color(0xFF7F1D1D),
    infoBg = Color(0xFFDBEAFE),
    infoFg = Color(0xFF1E3A8A),
)

private val DarkSemanticColors = MowSemanticColors(
    successBg = Color(0xFF14532D),
    successFg = Color(0xFFBBF7D0),
    warningBg = Color(0xFF451A03),
    warningFg = Color(0xFFFDE68A),
    dangerBg = Color(0xFF7F1D1D),
    dangerFg = Color(0xFFFECACA),
    infoBg = Color(0xFF1E3A8A),
    infoFg = Color(0xFFBFDBFE),
)

private val LocalMowColors = staticCompositionLocalOf { LightSemanticColors }

object MowTheme {
    val colors: MowSemanticColors
        @Composable get() = LocalMowColors.current
}

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFFB91C1C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFEE2E2),
    onPrimaryContainer = Color(0xFF7F1D1D),
    secondary = Color(0xFF334155),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = Color(0xFF0F172A),
    tertiary = Color(0xFF0F766E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCCFBF1),
    onTertiaryContainer = Color(0xFF134E4A),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFEFF4F8),
    onSurfaceVariant = Color(0xFF334155),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = Color(0xFFF1F5F9),
    surfaceContainerHigh = Color(0xFFE8EEF5),
    surfaceContainerHighest = Color(0xFFE2E8F0),
    outline = Color(0xFF64748B),
    outlineVariant = Color(0xFFCBD5E1),
    error = Color(0xFFB91C1C),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFF87171),
    onPrimary = Color(0xFF450A0A),
    primaryContainer = Color(0xFF991B1B),
    onPrimaryContainer = Color(0xFFFEE2E2),
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF1E293B),
    onSecondaryContainer = Color(0xFFE2E8F0),
    tertiary = Color(0xFF5EEAD4),
    onTertiary = Color(0xFF042F2E),
    tertiaryContainer = Color(0xFF115E59),
    onTertiaryContainer = Color(0xFFCCFBF1),
    background = Color(0xFF0B1117),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF0F172A),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFFCBD5E1),
    surfaceContainerLowest = Color(0xFF090D12),
    surfaceContainerLow = Color(0xFF162032),
    surfaceContainer = Color(0xFF1E293B),
    surfaceContainerHigh = Color(0xFF273549),
    surfaceContainerHighest = Color(0xFF334155),
    outline = Color(0xFF94A3B8),
    outlineVariant = Color(0xFF475569),
    error = Color(0xFFFCA5A5),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
)

// High-contrast daylight & dark palette; stop addresses >= 28 sp and meal badges >= 24 sp on Delivery.
@Composable
fun MOWRouteTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
    val colors = if (dark) DarkColorScheme else LightColorScheme
    val semantics = if (dark) DarkSemanticColors else LightSemanticColors
    CompositionLocalProvider(LocalMowColors provides semantics) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}
