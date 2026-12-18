package com.flightlog.aviation.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.flightlog.aviation.data.model.AppThemeMode
import com.flightlog.aviation.data.model.FlightPhase
import com.flightlog.aviation.data.model.GnssConstellation
import com.flightlog.aviation.data.model.TurbulenceLevel

object FlightColors {
    val Sky = Color(0xFF38BDF8)
    val Cyan = Color(0xFF00E5FF)
    val Emerald = Color(0xFF10B981)
    val Amber = Color(0xFFF59E0B)
    val Coral = Color(0xFFFF5252)
    val Violet = Color(0xFFA855F7)
    val Slate = Color(0xFF94A3B8)

    val OledSurface = Color(0xFF060D15)
    val OledCard = Color(0xFF0B1622)
    val OledBorder = Color(0xFF193047)

    fun forPhase(phase: FlightPhase): Color = when (phase) {
        FlightPhase.PARKED -> Slate
        FlightPhase.TAXI -> Amber
        FlightPhase.TAKEOFF -> Coral
        FlightPhase.CLIMB -> Emerald
        FlightPhase.CRUISE -> Cyan
        FlightPhase.DESCENT -> Sky
        FlightPhase.APPROACH -> Violet
        FlightPhase.LANDED -> Emerald
    }

    fun forTurbulence(level: TurbulenceLevel): Color = when (level) {
        TurbulenceLevel.SMOOTH -> Emerald
        TurbulenceLevel.LIGHT -> Sky
        TurbulenceLevel.MODERATE -> Amber
        TurbulenceLevel.SEVERE -> Coral
    }

    fun forConstellation(c: GnssConstellation): Color = when (c) {
        GnssConstellation.GPS -> Cyan
        GnssConstellation.GALILEO -> Emerald
        GnssConstellation.GLONASS -> Coral
        GnssConstellation.BEIDOU -> Amber
        GnssConstellation.QZSS -> Violet
        GnssConstellation.IRNSS -> Color(0xFFFB7185)
        GnssConstellation.SBAS -> Slate
        GnssConstellation.UNKNOWN -> Color(0xFF64748B)
    }

    fun altitudeColor(altM: Double): Color {
        val ft = altM * 3.28084
        return when {
            ft < 5_000 -> Emerald
            ft < 18_000 -> Sky
            ft < 30_000 -> Cyan
            ft < 38_000 -> Violet
            else -> Amber
        }
    }

    fun speedColor(speedMps: Float): Color {
        val kts = speedMps * 1.94384f
        return when {
            kts < 80f -> Emerald
            kts < 220f -> Sky
            kts < 380f -> Cyan
            kts < 480f -> Amber
            else -> Coral
        }
    }
}

private val OledColorScheme = darkColorScheme(
    primary = FlightColors.Sky,
    onPrimary = Color(0xFF001E2E),
    primaryContainer = Color(0xFF072B42),
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = FlightColors.Cyan,
    onSecondary = Color(0xFF00242A),
    secondaryContainer = Color(0xFF062C36),
    onSecondaryContainer = Color(0xFFA5F3FC),
    tertiary = FlightColors.Amber,
    onTertiary = Color(0xFF2B1900),
    background = Color.Black,
    onBackground = Color(0xFFEDF4FA),
    surface = Color.Black,
    onSurface = Color(0xFFEDF4FA),
    surfaceVariant = FlightColors.OledCard,
    onSurfaceVariant = Color(0xFF9CB3C7),
    outline = FlightColors.OledBorder,
    error = FlightColors.Coral
)

private val DarkColorScheme = darkColorScheme(
    primary = FlightColors.Sky,
    onPrimary = Color(0xFF001E2E),
    primaryContainer = Color(0xFF0C3550),
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = FlightColors.Cyan,
    onSecondary = Color(0xFF00242A),
    tertiary = FlightColors.Amber,
    background = Color(0xFF09111B),
    onBackground = Color(0xFFEDF4FA),
    surface = Color(0xFF0D1724),
    onSurface = Color(0xFFEDF4FA),
    surfaceVariant = Color(0xFF152436),
    onSurfaceVariant = Color(0xFFA2B9CC),
    outline = Color(0xFF263E55),
    error = FlightColors.Coral
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF0369A1),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = Color(0xFF0E7490),
    onSecondary = Color.White,
    tertiary = Color(0xFFD97706),
    background = Color(0xFFF5F9FD),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE6EFF7),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    error = Color(0xFFDC2626)
)

@Composable
fun FlightLogTheme(
    themeMode: AppThemeMode,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val colors = when (themeMode) {
        AppThemeMode.OLED_BLACK -> OledColorScheme
        AppThemeMode.DARK -> DarkColorScheme
        AppThemeMode.LIGHT -> LightColorScheme
        AppThemeMode.SYSTEM -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (systemDark) DarkColorScheme else LightColorScheme
            }
        }
    }
    MaterialTheme(colorScheme = colors, content = content)
}
