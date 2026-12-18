package com.flightlog.aviation.util

import com.flightlog.aviation.data.model.FlightUnitSystem
import com.flightlog.aviation.domain.AviationGeoMath
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

object FlightFormatUtils {

    fun formatAltitude(altitudeM: Double, units: FlightUnitSystem): String = when (units) {
        FlightUnitSystem.AVIATION, FlightUnitSystem.IMPERIAL -> {
            val ft = (altitudeM * AviationGeoMath.FEET_PER_METER).roundToInt()
            String.format(Locale.US, "%,d ft", ft)
        }
        FlightUnitSystem.METRIC -> String.format(Locale.US, "%,d m", altitudeM.roundToInt())
    }

    fun formatAltitudeWithFl(altitudeM: Double, units: FlightUnitSystem): String {
        val ft = (altitudeM * AviationGeoMath.FEET_PER_METER).roundToInt()
        val base = formatAltitude(altitudeM, units)
        return if (ft >= 18_000) {
            "$base · FL${ft / 100}"
        } else {
            base
        }
    }

    fun formatSpeed(speedMps: Float, units: FlightUnitSystem): String = when (units) {
        FlightUnitSystem.AVIATION -> String.format(Locale.US, "%d kt", (speedMps * AviationGeoMath.KTS_PER_MPS).roundToInt())
        FlightUnitSystem.METRIC -> String.format(Locale.US, "%d km/h", (speedMps * 3.6f).roundToInt())
        FlightUnitSystem.IMPERIAL -> String.format(Locale.US, "%d mph", (speedMps * 2.236936f).roundToInt())
    }

    fun formatDistance(distanceM: Double, units: FlightUnitSystem): String = when (units) {
        FlightUnitSystem.AVIATION -> {
            val nm = distanceM / AviationGeoMath.METERS_PER_NM
            if (nm >= 100.0) String.format(Locale.US, "%,.0f NM", nm)
            else String.format(Locale.US, "%.1f NM", nm)
        }
        FlightUnitSystem.METRIC -> {
            val km = distanceM / 1000.0
            if (km >= 100.0) String.format(Locale.US, "%,.0f km", km)
            else String.format(Locale.US, "%.1f km", km)
        }
        FlightUnitSystem.IMPERIAL -> {
            val mi = distanceM / AviationGeoMath.METERS_PER_MILE
            if (mi >= 100.0) String.format(Locale.US, "%,.0f mi", mi)
            else String.format(Locale.US, "%.1f mi", mi)
        }
    }

    fun formatVerticalSpeed(vsiMps: Float, units: FlightUnitSystem): String = when (units) {
        FlightUnitSystem.AVIATION, FlightUnitSystem.IMPERIAL -> {
            val fpm = (vsiMps * AviationGeoMath.FPM_PER_MPS).roundToInt()
            val sign = if (fpm > 0) "+" else ""
            "$sign$fpm fpm"
        }
        FlightUnitSystem.METRIC -> {
            val sign = if (vsiMps > 0.05f) "+" else ""
            String.format(Locale.US, "%s%.1f m/s", sign, vsiMps)
        }
    }

    fun formatDurationSeconds(totalSeconds: Long): String {
        val sec = totalSeconds.coerceAtLeast(0L)
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        return when {
            h > 0 -> String.format(Locale.US, "%dh %02dm", h, m)
            m > 0 -> String.format(Locale.US, "%dm %02ds", m, s)
            else -> String.format(Locale.US, "%ds", s)
        }
    }

    fun formatDurationMs(ms: Long): String = formatDurationSeconds(ms / 1000L)

    fun formatUtcClock(epochMs: Long): String {
        val sdf = SimpleDateFormat("HH:mm'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(epochMs))
    }

    fun formatOffsetClock(epochMs: Long, utcOffsetHours: Double): String {
        val offsetMs = (utcOffsetHours * 3_600_000.0).toLong()
        val sdf = SimpleDateFormat("HH:mm", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        val sign = if (utcOffsetHours >= 0) "+" else "-"
        val absH = abs(utcOffsetHours)
        val whole = absH.toInt()
        val mins = ((absH - whole) * 60).roundToInt()
        val tzTag = if (mins == 0) "UTC$sign$whole" else String.format(Locale.US, "UTC%s%d:%02d", sign, whole, mins)
        return "${sdf.format(Date(epochMs + offsetMs))} ($tzTag)"
    }

    fun formatDateShort(epochMs: Long): String {
        val sdf = SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.getDefault())
        return sdf.format(Date(epochMs))
    }

    fun formatSignedOffsetHours(deltaHours: Double): String {
        val sign = if (deltaHours >= 0) "+" else "-"
        val absVal = abs(deltaHours)
        return if (absVal == absVal.toInt().toDouble()) {
            "${sign}${absVal.toInt()}h"
        } else {
            String.format(Locale.US, "%s%.1fh", sign, absVal)
        }
    }
}
