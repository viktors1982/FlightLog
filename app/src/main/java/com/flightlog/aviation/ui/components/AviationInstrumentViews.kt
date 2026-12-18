package com.flightlog.aviation.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import com.flightlog.aviation.data.local.FlightPointEntity
import com.flightlog.aviation.data.model.FlightUnitSystem
import com.flightlog.aviation.data.model.SatelliteInfo
import com.flightlog.aviation.domain.AviationGeoMath
import com.flightlog.aviation.ui.theme.FlightColors
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Glass-Cockpit Primary Flight Display (PFD) showing:
 * - Artificial Horizon (Pitch & Roll)
 * - Left Ground Speed & Mach Tape
 * - Right Altitude / Flight Level & VSI Tape
 * - Bottom Compass Heading Bug
 */
@Composable
fun PrimaryFlightDisplayCanvas(
    modifier: Modifier = Modifier,
    pitchDeg: Float,
    rollDeg: Float,
    altitudeM: Double,
    speedMps: Float,
    mach: Double,
    verticalSpeedMps: Float,
    headingDeg: Float,
    units: FlightUnitSystem
) {
    val density = LocalDensity.current.density
    val monoBold = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 13.5f * density
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }
    val monoSmall = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#7DD3FC")
            textSize = 9.5f * density
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f

        // Background card
        drawRoundRect(
            color = Color(0xFF040B14),
            cornerRadius = CornerRadius(24f, 24f)
        )

        // Central Artificial Horizon viewport
        val ahLeft = w * 0.24f
        val ahRight = w * 0.76f
        val ahTop = h * 0.10f
        val ahBottom = h * 0.80f
        val ahCx = (ahLeft + ahRight) / 2f
        val ahCy = (ahTop + ahBottom) / 2f

        clipRect(left = ahLeft, top = ahTop, right = ahRight, bottom = ahBottom) {
            val pitchPx = (pitchDeg.coerceIn(-25f, 25f) / 25f) * (ahBottom - ahTop) * 0.42f
            rotate(degrees = -rollDeg.coerceIn(-45f, 45f), pivot = Offset(ahCx, ahCy)) {
                // Sky half
                drawRect(
                    color = Color(0xFF0B355B),
                    topLeft = Offset(ahLeft - 140f, ahTop - 220f),
                    size = Size((ahRight - ahLeft) + 280f, (ahCy - ahTop) + 220f + pitchPx)
                )
                // Ground half
                drawRect(
                    color = Color(0xFF3A2413),
                    topLeft = Offset(ahLeft - 140f, ahCy + pitchPx),
                    size = Size((ahRight - ahLeft) + 280f, (ahBottom - ahCy) + 240f - pitchPx)
                )
                // Horizon line
                drawLine(
                    color = Color.White,
                    start = Offset(ahLeft - 120f, ahCy + pitchPx),
                    end = Offset(ahRight + 120f, ahCy + pitchPx),
                    strokeWidth = 3f
                )
                // Pitch ladder ticks (+/- 10 deg)
                val step10 = (ahBottom - ahTop) * 0.17f
                for (m in listOf(-2, -1, 1, 2)) {
                    val y = ahCy + pitchPx - m * step10
                    val halfW = if (m % 2 == 0) 42f else 24f
                    drawLine(
                        color = Color.White.copy(alpha = 0.75f),
                        start = Offset(ahCx - halfW, y),
                        end = Offset(ahCx + halfW, y),
                        strokeWidth = 2f
                    )
                }
            }

            // Fixed Aircraft Watermark (yellow wings + center dot)
            val wingY = ahCy
            drawLine(FlightColors.Amber, Offset(ahCx - 48f, wingY), Offset(ahCx - 14f, wingY), 5f, StrokeCap.Round)
            drawLine(FlightColors.Amber, Offset(ahCx + 14f, wingY), Offset(ahCx + 48f, wingY), 5f, StrokeCap.Round)
            drawCircle(FlightColors.Amber, radius = 5f, center = Offset(ahCx, wingY))
        }

        // Artificial Horizon border
        drawRect(
            color = Color(0xFF234461),
            topLeft = Offset(ahLeft, ahTop),
            size = Size(ahRight - ahLeft, ahBottom - ahTop),
            style = Stroke(2f)
        )

        // Left Speed Tape
        val spdTapeRect = Size(w * 0.21f, ahBottom - ahTop)
        drawRoundRect(
            color = Color(0xFF0A1726),
            topLeft = Offset(8f, ahTop),
            size = spdTapeRect,
            cornerRadius = CornerRadius(12f, 12f)
        )
        val spdNum = when (units) {
            FlightUnitSystem.AVIATION -> "${(speedMps * AviationGeoMath.KTS_PER_MPS).roundToInt()}"
            FlightUnitSystem.METRIC -> "${(speedMps * 3.6f).roundToInt()}"
            FlightUnitSystem.IMPERIAL -> "${(speedMps * 2.23694f).roundToInt()}"
        }
        val spdUnit = when (units) {
            FlightUnitSystem.AVIATION -> "GS KT"
            FlightUnitSystem.METRIC -> "GS KM/H"
            FlightUnitSystem.IMPERIAL -> "GS MPH"
        }
        drawContext.canvas.nativeCanvas.drawText(spdUnit, 18f, ahTop + 30f, monoSmall)
        drawContext.canvas.nativeCanvas.drawText(spdNum, 18f, ahCy + 10f, monoBold)
        if (mach >= 0.25) {
            drawContext.canvas.nativeCanvas.drawText(
                String.format(Locale.US, "M %.2f", mach),
                18f,
                ahBottom - 16f,
                monoSmall
            )
        }

        // Right Altitude & VSI Tape
        val altLeft = w * 0.78f
        drawRoundRect(
            color = Color(0xFF0A1726),
            topLeft = Offset(altLeft, ahTop),
            size = Size(w - altLeft - 8f, ahBottom - ahTop),
            cornerRadius = CornerRadius(12f, 12f)
        )
        val altFt = (altitudeM * AviationGeoMath.FEET_PER_METER).roundToInt()
        val altTxt = when (units) {
            FlightUnitSystem.AVIATION, FlightUnitSystem.IMPERIAL -> if (altFt >= 18_000) "FL${altFt / 100}" else "$altFt"
            FlightUnitSystem.METRIC -> "${altitudeM.roundToInt()}"
        }
        val altUnit = when (units) {
            FlightUnitSystem.AVIATION, FlightUnitSystem.IMPERIAL -> if (altFt >= 18_000) "FLIGHT LVL" else "ALT FT"
            FlightUnitSystem.METRIC -> "ALT M"
        }
        drawContext.canvas.nativeCanvas.drawText(altUnit, altLeft + 10f, ahTop + 30f, monoSmall)
        drawContext.canvas.nativeCanvas.drawText(altTxt, altLeft + 10f, ahCy + 10f, monoBold)

        val vsiFpm = (verticalSpeedMps * AviationGeoMath.FPM_PER_MPS).roundToInt()
        val vsiStr = if (vsiFpm >= 0) "+$vsiFpm" else "$vsiFpm"
        drawContext.canvas.nativeCanvas.drawText(vsiStr, altLeft + 10f, ahBottom - 16f, monoSmall)

        // Vertical VSI Bar along right edge
        val vsiNorm = (vsiFpm / 3000f).coerceIn(-1f, 1f)
        val barH = ((ahBottom - ahTop) * 0.36f) * vsiNorm
        drawLine(
            color = if (vsiFpm >= 0) FlightColors.Emerald else FlightColors.Sky,
            start = Offset(w - 14f, ahCy),
            end = Offset(w - 14f, ahCy - barH),
            strokeWidth = 6f,
            cap = StrokeCap.Round
        )

        // Bottom Heading Tape
        val hdgTop = ahBottom + 10f
        drawRoundRect(
            color = Color(0xFF0A1726),
            topLeft = Offset(ahLeft, hdgTop),
            size = Size(ahRight - ahLeft, h - hdgTop - 8f),
            cornerRadius = CornerRadius(10f, 10f)
        )
        val normHdg = ((headingDeg.roundToInt() % 360) + 360) % 360
        val hdgText = String.format(Locale.US, "TRK %03d°", normHdg)
        val textW = monoSmall.measureText(hdgText)
        drawContext.canvas.nativeCanvas.drawText(hdgText, cx - textW / 2f, h - 14f, monoSmall)
    }
}

/** Rolling Turbulence G-Force Seismograph (vertical load factor nz) */
@Composable
fun TurbulenceSeismographCanvas(
    modifier: Modifier = Modifier,
    historyG: List<Float>
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val midY = h / 2f

        drawRoundRect(color = Color(0xFF06101B), cornerRadius = CornerRadius(14f, 14f))

        // Reference bands: 1.0g center, +/- 0.25g dashed bounds
        drawLine(Color(0xFF1F3B54), Offset(8f, midY), Offset(w - 8f, midY), 1.5f)
        drawLine(Color(0x33F59E0B), Offset(8f, midY - h * 0.25f), Offset(w - 8f, midY - h * 0.25f), 1.2f)
        drawLine(Color(0x33F59E0B), Offset(8f, midY + h * 0.25f), Offset(w - 8f, midY + h * 0.25f), 1.2f)

        if (historyG.size < 2) return@Canvas
        val path = Path()
        val dx = (w - 16f) / (historyG.size - 1).coerceAtLeast(1)
        for (i in historyG.indices) {
            val delta = (historyG[i] - 1.0f).coerceIn(-0.8f, 0.8f)
            val x = 8f + i * dx
            val y = midY - (delta / 0.8f) * (h * 0.44f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = FlightColors.Cyan, style = Stroke(width = 3.2f, cap = StrokeCap.Round))
    }
}

/** Polar GNSS Satellite Skyplot for Cabin Window Signal Diagnostics */
@Composable
fun GnssSkyplotCanvas(
    modifier: Modifier = Modifier,
    satellites: List<SatelliteInfo>
) {
    val density = LocalDensity.current.density
    val textPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#94A3B8")
            textSize = 9.5f * density
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = minOf(size.width, size.height) * 0.44f

        // Concentric elevation rings (0, 30, 60 deg)
        drawCircle(Color(0xFF061321), radius = r, center = Offset(cx, cy))
        for (frac in listOf(1f, 0.66f, 0.33f)) {
            drawCircle(Color(0xFF1D3B56), radius = r * frac, center = Offset(cx, cy), style = Stroke(1.6f))
        }
        drawLine(Color(0xFF173148), Offset(cx - r, cy), Offset(cx + r, cy), 1.2f)
        drawLine(Color(0xFF173148), Offset(cx, cy - r), Offset(cx, cy + r), 1.2f)

        drawContext.canvas.nativeCanvas.drawText("N", cx - 7f, cy - r - 6f, textPaint)
        drawContext.canvas.nativeCanvas.drawText("S", cx - 7f, cy + r + 20f, textPaint)
        drawContext.canvas.nativeCanvas.drawText("E", cx + r + 6f, cy + 7f, textPaint)
        drawContext.canvas.nativeCanvas.drawText("W", cx - r - 22f, cy + 7f, textPaint)

        for (sat in satellites) {
            val dist = r * (1f - (sat.elevationDeg.coerceIn(0f, 90f) / 90f))
            val azRad = AviationGeoMath.toRad(sat.azimuthDeg.toDouble())
            val sx = cx + (dist * sin(azRad)).toFloat()
            val sy = cy - (dist * cos(azRad)).toFloat()
            val col = FlightColors.forConstellation(sat.constellation)
            if (sat.usedInFix) {
                drawCircle(col.copy(alpha = 0.25f), radius = 13f, center = Offset(sx, sy))
                drawCircle(col, radius = 6.5f, center = Offset(sx, sy))
            } else {
                drawCircle(col.copy(alpha = 0.55f), radius = 5f, center = Offset(sx, sy), style = Stroke(2f))
            }
            if (sat.hasDualFreqL5) {
                drawCircle(Color.White, radius = 2.5f, center = Offset(sx, sy))
            }
        }
    }
}

/** Flight Altitude, Cabin Altitude & Speed Profile Chart with Interactive Playback Marker */
@Composable
fun FlightProfileChartCanvas(
    modifier: Modifier = Modifier,
    points: List<FlightPointEntity>,
    playbackFraction: Float? = null
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRoundRect(color = Color(0xFF06111D), cornerRadius = CornerRadius(16f, 16f))
        if (points.size < 2) return@Canvas

        val pad = 16f
        val plotW = w - pad * 2f
        val plotH = h - pad * 2f
        val maxAlt = points.maxOf { it.altitudeM }.coerceAtLeast(1000.0)
        val maxSpd = points.maxOf { it.speedMps }.coerceAtLeast(50f)

        val altPath = Path()
        val cabinPath = Path()
        val spdPath = Path()
        var hasCabin = false

        for (i in points.indices) {
            val pt = points[i]
            val x = pad + (i.toFloat() / (points.size - 1)) * plotW
            val altY = pad + plotH * (1f - (pt.altitudeM / maxAlt).toFloat().coerceIn(0f, 1f))
            val spdY = pad + plotH * (1f - (pt.speedMps / maxSpd).coerceIn(0f, 1f))
            if (i == 0) {
                altPath.moveTo(x, altY)
                spdPath.moveTo(x, spdY)
            } else {
                altPath.lineTo(x, altY)
                spdPath.lineTo(x, spdY)
            }
            pt.cabinAltitudeM?.let { cabM ->
                val cabY = pad + plotH * (1f - (cabM / maxAlt).toFloat().coerceIn(0f, 1f))
                if (!hasCabin) {
                    cabinPath.moveTo(x, cabY)
                    hasCabin = true
                } else {
                    cabinPath.lineTo(x, cabY)
                }
            }
        }

        drawPath(spdPath, color = FlightColors.Amber.copy(alpha = 0.7f), style = Stroke(2.4f, cap = StrokeCap.Round))
        if (hasCabin) {
            drawPath(cabinPath, color = FlightColors.Emerald.copy(alpha = 0.85f), style = Stroke(2.6f, cap = StrokeCap.Round))
        }
        drawPath(altPath, color = FlightColors.Cyan, style = Stroke(3.6f, cap = StrokeCap.Round))

        playbackFraction?.let { frac ->
            val cx = pad + frac.coerceIn(0f, 1f) * plotW
            drawLine(Color.White, Offset(cx, pad), Offset(cx, h - pad), 2.5f)
            val idx = (frac.coerceIn(0f, 1f) * (points.size - 1)).roundToInt()
            val cy = pad + plotH * (1f - (points[idx].altitudeM / maxAlt).toFloat().coerceIn(0f, 1f))
            drawCircle(FlightColors.Cyan, radius = 8f, center = Offset(cx, cy))
            drawCircle(Color.White, radius = 3.5f, center = Offset(cx, cy))
        }
    }
}
