package com.flightlog.aviation.domain

import com.flightlog.aviation.data.model.SeatSide
import com.flightlog.aviation.data.model.SunWindowInfo
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

data class SubsolarPoint(
    val latDeg: Double,
    val lonDeg: Double,
    val declinationDeg: Double,
    val eqTimeMin: Double = 0.0
)

/**
 * Offline NOAA astronomical solar engine providing:
 * 1. Subsolar point & Day/Night Terminator curve across the entire planet (2D Map & 3D Globe)
 * 2. High-altitude geometric horizon dip correction: theta_dip = acos(R / (R + h))
 *    (~3.4 deg dip at FL380 -> sun rises ~15 min earlier and sets ~15 min later!)
 * 3. Window-Seat Sun, Glare & Sunrise/Sunset Side Advisor (Left Window vs Right Window)
 */
object SolarTerminatorEngine {

    /** Computes Earth's subsolar point (where the Sun is directly overhead) for any UTC epoch ms */
    fun computeSubsolarPoint(epochMs: Long): SubsolarPoint {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = epochMs }
        val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
        val utcHours = cal.get(Calendar.HOUR_OF_DAY) +
            cal.get(Calendar.MINUTE) / 60.0 +
            cal.get(Calendar.SECOND) / 3600.0

        val gamma = 2.0 * PI / 365.0 * (dayOfYear - 1 + (utcHours - 12.0) / 24.0)

        // NOAA solar declination (radians)
        val declRad = 0.006918 -
            0.399912 * cos(gamma) + 0.070257 * sin(gamma) -
            0.006758 * cos(2 * gamma) + 0.000907 * sin(2 * gamma) -
            0.002697 * cos(3 * gamma) + 0.00148 * sin(3 * gamma)

        // Equation of Time (minutes)
        val eqTimeMin = 229.18 * (
            0.000075 +
                0.001868 * cos(gamma) - 0.032077 * sin(gamma) -
                0.014615 * cos(2 * gamma) - 0.040849 * sin(2 * gamma)
            )

        val declDeg = AviationGeoMath.toDeg(declRad)
        // Subsolar longitude: solar noon occurs at 12:00 UTC on 0 deg lon
        val subsolarLon = AviationGeoMath.normalizeLongitude((12.0 - utcHours) * 15.0 - eqTimeMin / 4.0)

        return SubsolarPoint(
            latDeg = declDeg,
            lonDeg = subsolarLon,
            declinationDeg = declDeg,
            eqTimeMin = eqTimeMin
        )
    }

    /**
     * Generates the Day/Night Terminator curve as (lat, lon) points for lon in -180..+180 deg.
     * Used directly by WorldFlightMapCanvas to render Earth's night hemisphere cleanly offline.
     */
    fun terminatorCurve(epochMs: Long, stepDeg: Int = 4): List<GeoPoint> {
        val sub = computeSubsolarPoint(epochMs)
        val declRad = AviationGeoMath.toRad(sub.declinationDeg)
        val tanDecl = tan(declRad).let {
            if (kotlin.math.abs(it) < 1e-4) {
                if (it < 0.0) -1e-4 else 1e-4
            } else {
                it
            }
        }
        val step = stepDeg.coerceAtLeast(1)
        val points = ArrayList<GeoPoint>(360 / step + 3)
        var lon = -180
        while (lon <= 180) {
            val hourAngleRad = AviationGeoMath.toRad(lon - sub.lonDeg)
            val latRad = atan(-cos(hourAngleRad) / tanDecl)
            points.add(GeoPoint(AviationGeoMath.toDeg(latRad).coerceIn(-85.0, 85.0), lon.toDouble()))
            lon += step
        }
        if (points.lastOrNull()?.lon != 180.0) {
            val hourAngleRad = AviationGeoMath.toRad(180.0 - sub.lonDeg)
            val latRad = atan(-cos(hourAngleRad) / tanDecl)
            points.add(GeoPoint(AviationGeoMath.toDeg(latRad).coerceIn(-85.0, 85.0), 180.0))
        }
        return points
    }

    /** Computes solar elevation (deg) and azimuth (deg from North) at (lat, lon) */
    fun solarPosition(latDeg: Double, lonDeg: Double, epochMs: Long): Pair<Double, Double> {
        val sub = computeSubsolarPoint(epochMs)
        val phi = AviationGeoMath.toRad(latDeg)
        val decl = AviationGeoMath.toRad(sub.declinationDeg)
        val ha = AviationGeoMath.toRad(lonDeg - sub.lonDeg)

        val sinElev = (sin(phi) * sin(decl) + cos(phi) * cos(decl) * cos(ha)).coerceIn(-1.0, 1.0)
        val elevRad = asin(sinElev)
        val elevDeg = AviationGeoMath.toDeg(elevRad)

        val y = -sin(ha) * cos(decl)
        val x = sin(decl) * cos(phi) - cos(decl) * sin(phi) * cos(ha)
        val azDeg = AviationGeoMath.normalizeBearing(AviationGeoMath.toDeg(atan2(y, x)))

        return elevDeg to azDeg
    }

    /** Geometric horizon dip angle in degrees at aircraft altitude h (meters) */
    fun horizonDipDeg(altitudeM: Double): Double {
        val h = altitudeM.coerceAtLeast(0.0)
        val ratio = (AviationGeoMath.EARTH_RADIUS_M / (AviationGeoMath.EARTH_RADIUS_M + h)).coerceIn(-1.0, 1.0)
        return AviationGeoMath.toDeg(acos(ratio))
    }

    /** Computes full Window-Seat Sun, Glare & High-Altitude Sunrise/Sunset Advisor */
    fun computeSunWindowInfo(
        latDeg: Double,
        lonDeg: Double,
        altitudeM: Double,
        headingDeg: Double,
        epochMs: Long
    ): SunWindowInfo {
        val (elev, az) = solarPosition(latDeg, lonDeg, epochMs)
        val dip = horizonDipDeg(altitudeM)
        // Standard refraction (-0.833 deg) plus aircraft geometric horizon dip
        val apparentHorizonDeg = -0.833 - dip
        val isDaylight = elev >= apparentHorizonDeg

        val (_, sunSide) = AviationGeoMath.relativeClockAndSide(az, headingDeg)
        // If low golden sun (<22 deg), recommend sun side for epic views; if bright high glare (>22 deg), recommend shaded opposite side
        val recommendedSide = when {
            !isDaylight -> SeatSide.CENTER
            elev <= 22.0 -> sunSide
            sunSide == SeatSide.LEFT_WINDOW -> SeatSide.RIGHT_WINDOW
            sunSide == SeatSide.RIGHT_WINDOW -> SeatSide.LEFT_WINDOW
            else -> SeatSide.CENTER
        }

        val sub = computeSubsolarPoint(epochMs)
        val phi = AviationGeoMath.toRad(latDeg)
        val decl = AviationGeoMath.toRad(sub.declinationDeg)
        val zenithRad = AviationGeoMath.toRad(90.0 - apparentHorizonDeg)
        val cosHa0 = (cos(zenithRad) - sin(phi) * sin(decl)) / (cos(phi) * cos(decl)).let {
            if (kotlin.math.abs(it) < 1e-6) 1e-6 else it
        }

        val sunriseLabel: String
        val sunsetLabel: String
        var goldenMinRem: Int? = null
        if (cosHa0 > 1.0) {
            sunriseLabel = "Polar Night"
            sunsetLabel = "Polar Night"
        } else if (cosHa0 < -1.0) {
            sunriseLabel = "Midnight Sun"
            sunsetLabel = "Midnight Sun"
        } else {
            val ha0Deg = AviationGeoMath.toDeg(acos(cosHa0))
            val solarNoonUtcHours = ((12.0 - lonDeg / 15.0 - sub.eqTimeMin / 60.0) % 24.0 + 24.0) % 24.0
            val riseUtc = ((solarNoonUtcHours - ha0Deg / 15.0) % 24.0 + 24.0) % 24.0
            val setUtc = ((solarNoonUtcHours + ha0Deg / 15.0) % 24.0 + 24.0) % 24.0
            sunriseLabel = formatUtcHours(riseUtc)
            sunsetLabel = formatUtcHours(setUtc)

            val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = epochMs }
            val nowUtc = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0
            val diffSetH = ((setUtc - nowUtc) + 24.0) % 24.0
            if (diffSetH in 0.0..4.0) {
                goldenMinRem = (diffSetH * 60.0).roundToInt()
            }
        }

        return SunWindowInfo(
            solarElevationDeg = elev,
            solarAzimuthDeg = az,
            sunRelativeSide = sunSide,
            recommendedViewSide = recommendedSide,
            isDaylightAtAltitude = isDaylight,
            horizonDipDeg = dip,
            sunriseUtcLabel = sunriseLabel,
            sunsetUtcLabel = sunsetLabel,
            goldenHourMinutesRemaining = goldenMinRem
        )
    }

    private fun formatUtcHours(h: Double): String {
        val totalMin = (h * 60.0).roundToInt() % 1440
        val hh = floor(totalMin / 60.0).toInt()
        val mm = totalMin % 60
        return String.format(Locale.US, "%02d:%02dZ", hh, mm)
    }
}
