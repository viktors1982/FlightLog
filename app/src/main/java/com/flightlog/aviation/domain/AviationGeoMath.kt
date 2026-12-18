package com.flightlog.aviation.domain

import com.flightlog.aviation.data.model.CoordFormat
import com.flightlog.aviation.data.model.CountryPolygon
import com.flightlog.aviation.data.model.SeatSide
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class GeoPoint(val lat: Double, val lon: Double)

data class RouteProjection(
    val alongTrackM: Double,
    val remainingM: Double,
    val totalDistanceM: Double,
    val crossTrackM: Double,
    val progressFraction: Float
)

data class GlobePoint2D(
    val x: Float,
    val y: Float,
    val visible: Boolean,
    val zDepth: Float
)

object AviationGeoMath {
    const val EARTH_RADIUS_M = 6_371_008.8
    const val METERS_PER_NM = 1_852.0
    const val METERS_PER_MILE = 1_609.344
    const val FEET_PER_METER = 3.280839895
    const val KTS_PER_MPS = 1.943844492
    const val FPM_PER_MPS = 196.8503937

    fun toRad(deg: Double): Double = deg * PI / 180.0
    fun toDeg(rad: Double): Double = rad * 180.0 / PI

    fun normalizeLongitude(lon: Double): Double {
        var r = ((lon + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
        if (r == -180.0 && lon > 0.0) r = 180.0
        return r
    }

    fun normalizeBearing(deg: Double): Double = ((deg % 360.0) + 360.0) % 360.0

    fun signedAngleDelta(targetDeg: Double, referenceDeg: Double): Double {
        var diff = (targetDeg - referenceDeg + 540.0) % 360.0 - 180.0
        if (diff < -180.0) diff += 360.0
        return diff
    }

    /** Haversine great-circle distance in meters */
    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = toRad(lat2 - lat1)
        val dLon = toRad(lon2 - lon1)
        val a = sin(dLat / 2.0) * sin(dLat / 2.0) +
            cos(toRad(lat1)) * cos(toRad(lat2)) * sin(dLon / 2.0) * sin(dLon / 2.0)
        val c = 2.0 * atan2(sqrt(a.coerceIn(0.0, 1.0)), sqrt((1.0 - a).coerceIn(0.0, 1.0)))
        return EARTH_RADIUS_M * c
    }

    fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double =
        distanceMeters(lat1, lon1, lat2, lon2) / 1000.0

    fun distanceNm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double =
        distanceMeters(lat1, lon1, lat2, lon2) / METERS_PER_NM

    /** Forward initial great-circle bearing in degrees [0, 360) */
    fun initialBearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = toRad(lat1)
        val phi2 = toRad(lat2)
        val dLon = toRad(lon2 - lon1)
        val y = sin(dLon) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLon)
        return normalizeBearing(toDeg(atan2(y, x)))
    }

    /** Destination coordinate given start, initial bearing (deg), and distance (meters) */
    fun destinationPoint(lat: Double, lon: Double, bearingDeg: Double, distanceM: Double): GeoPoint {
        val delta = distanceM / EARTH_RADIUS_M
        val theta = toRad(bearingDeg)
        val phi1 = toRad(lat)
        val lambda1 = toRad(lon)

        val sinPhi2 = (sin(phi1) * cos(delta) + cos(phi1) * sin(delta) * cos(theta)).coerceIn(-1.0, 1.0)
        val phi2 = asin(sinPhi2)
        val y = sin(theta) * sin(delta) * cos(phi1)
        val x = cos(delta) - sin(phi1) * sin(phi2)
        val lambda2 = lambda1 + atan2(y, x)

        return GeoPoint(
            lat = toDeg(phi2).coerceIn(-89.999, 89.999),
            lon = normalizeLongitude(toDeg(lambda2))
        )
    }

    /** Spherical linear interpolation along the great-circle arc for fraction f in [0, 1] */
    fun interpolateGreatCircle(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double,
        fraction: Double
    ): GeoPoint {
        val f = fraction.coerceIn(0.0, 1.0)
        if (f <= 0.0) return GeoPoint(lat1, lon1)
        if (f >= 1.0) return GeoPoint(lat2, lon2)

        val phi1 = toRad(lat1)
        val lam1 = toRad(lon1)
        val phi2 = toRad(lat2)
        val lam2 = toRad(lon2)

        val x1 = cos(phi1) * cos(lam1)
        val y1 = cos(phi1) * sin(lam1)
        val z1 = sin(phi1)

        val x2 = cos(phi2) * cos(lam2)
        val y2 = cos(phi2) * sin(lam2)
        val z2 = sin(phi2)

        val dot = (x1 * x2 + y1 * y2 + z1 * z2).coerceIn(-1.0, 1.0)
        val omega = acos(dot)
        if (omega < 1e-7) {
            return GeoPoint(lat1 + (lat2 - lat1) * f, normalizeLongitude(lon1 + (lon2 - lon1) * f))
        }
        val sinOmega = sin(omega)
        if (abs(sinOmega) < 1e-7) {
            // Near-antipodal endpoints: rotate smoothly along a great circle passing over the nearer pole
            val midLat = (lat1 + lat2) / 2.0
            val polarLat = if (midLat >= 0.0) 89.5 else -89.5
            val polarLon = normalizeLongitude(lon1)
            return if (f <= 0.5) {
                interpolateGreatCircle(lat1, lon1, polarLat, polarLon, f * 2.0)
            } else {
                interpolateGreatCircle(polarLat, polarLon, lat2, lon2, (f - 0.5) * 2.0)
            }
        }
        val a = sin((1.0 - f) * omega) / sinOmega
        val b = sin(f * omega) / sinOmega

        val x = a * x1 + b * x2
        val y = a * y1 + b * y2
        val z = a * z1 + b * z2

        val lat = toDeg(atan2(z, sqrt(x * x + y * y)))
        val lon = toDeg(atan2(y, x))
        return GeoPoint(lat, normalizeLongitude(lon))
    }

    /** Samples an entire great circle arc into evenly spaced GeoPoints */
    fun sampleGreatCircleArc(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double,
        segments: Int = 64
    ): List<GeoPoint> {
        val n = segments.coerceAtLeast(2)
        return List(n + 1) { i ->
            interpolateGreatCircle(lat1, lon1, lat2, lon2, i.toDouble() / n.toDouble())
        }
    }

    /**
     * Computes spherical Cross-Track Error (XTE, signed: +right, -left) and Along-Track Distance
     * of position (lat, lon) relative to Great Circle route (origin -> destination).
     */
    fun projectOntoRoute(
        originLat: Double,
        originLon: Double,
        destLat: Double,
        destLon: Double,
        curLat: Double,
        curLon: Double
    ): RouteProjection {
        val totalM = distanceMeters(originLat, originLon, destLat, destLon)
        if (totalM < 10.0) {
            return RouteProjection(0.0, 0.0, totalM, 0.0, 1f)
        }
        val d13 = distanceMeters(originLat, originLon, curLat, curLon) / EARTH_RADIUS_M
        val theta13 = toRad(initialBearingDeg(originLat, originLon, curLat, curLon))
        val theta12 = toRad(initialBearingDeg(originLat, originLon, destLat, destLon))

        val sinXte = (sin(d13) * sin(theta13 - theta12)).coerceIn(-1.0, 1.0)
        val deltaXt = asin(sinXte)
        val xteM = deltaXt * EARTH_RADIUS_M

        val cosDeltaXt = cos(deltaXt).coerceAtLeast(1e-9)
        val cosAt = (cos(d13) / cosDeltaXt).coerceIn(-1.0, 1.0)
        var alongM = acos(cosAt) * EARTH_RADIUS_M

        // Check whether current point is behind origin (obtuse angle > 90 deg)
        val angleDiff = abs(signedAngleDelta(toDeg(theta13), toDeg(theta12)))
        if (angleDiff > 90.0) {
            alongM = 0.0
        }
        val clampedAlong = alongM.coerceIn(0.0, totalM)
        val remainingDirect = distanceMeters(curLat, curLon, destLat, destLon)
        // True FMS Distance-To-Go (DTG): smooth everywhere and never falsely reports 0 km when abeam off-track
        val remainingM = remainingDirect.coerceAtLeast(0.0)
        val progress = (clampedAlong / totalM).toFloat().coerceIn(0f, 1f)

        return RouteProjection(
            alongTrackM = clampedAlong,
            remainingM = remainingM,
            totalDistanceM = totalM,
            crossTrackM = xteM,
            progressFraction = progress
        )
    }

    /** Relative clock hour (1..12) and window side for a target bearing relative to aircraft heading */
    fun relativeClockAndSide(targetBearingDeg: Double, headingDeg: Double): Pair<Int, SeatSide> {
        val rel = normalizeBearing(targetBearingDeg - headingDeg)
        val hour = (((rel + 15.0) / 30.0).toInt() % 12).let { if (it == 0) 12 else it }
        val side = when {
            rel in 15.0..165.0 -> SeatSide.RIGHT_WINDOW
            rel in 195.0..345.0 -> SeatSide.LEFT_WINDOW
            else -> SeatSide.CENTER
        }
        return hour to side
    }

    /** 3D Orthographic spherical Earth globe projection centered on (centerLat, centerLon) */
    fun projectOrthographic(
        latDeg: Double,
        lonDeg: Double,
        centerLatDeg: Double,
        centerLonDeg: Double,
        radiusPx: Float,
        cx: Float,
        cy: Float
    ): GlobePoint2D {
        val phi = toRad(latDeg)
        val lam = toRad(lonDeg)
        val phi0 = toRad(centerLatDeg)
        val lam0 = toRad(centerLonDeg)
        val dLam = lam - lam0

        val cosPhi = cos(phi)
        val sinPhi = sin(phi)
        val cosPhi0 = cos(phi0)
        val sinPhi0 = sin(phi0)
        val cosDLam = cos(dLam)

        val z = (sinPhi0 * sinPhi + cosPhi0 * cosPhi * cosDLam).toFloat()
        val x = cx + radiusPx * (cosPhi * sin(dLam)).toFloat()
        val y = cy - radiusPx * (cosPhi0 * sinPhi - sinPhi0 * cosPhi * cosDLam).toFloat()

        return GlobePoint2D(x = x, y = y, visible = z >= -0.02f, zDepth = z)
    }

    /** Ray-casting point-in-polygon check against Natural Earth packed rings [lon0, lat0, ...] */
    fun pointInCountry(lat: Double, lon: Double, country: CountryPolygon): Boolean {
        if (lat < country.minLat || lat > country.maxLat || lon < country.minLon || lon > country.maxLon) {
            return false
        }
        for (ring in country.rings) {
            if (pointInRing(lat, lon, ring)) return true
        }
        return false
    }

    fun pointInRing(lat: Double, lon: Double, ring: FloatArray): Boolean {
        val n = ring.size / 2
        if (n < 3) return false
        var inside = false
        var j = n - 1
        for (i in 0 until n) {
            val xi = ring[i * 2].toDouble()
            val yi = ring[i * 2 + 1].toDouble()
            val xj = ring[j * 2].toDouble()
            val yj = ring[j * 2 + 1].toDouble()
            val intersects = ((yi > lat) != (yj > lat)) &&
                (lon < (xj - xi) * (lat - yi) / ((yj - yi).let { if (abs(it) < 1e-12) 1e-12 else it }) + xi)
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }

    fun formatCoordinate(lat: Double, lon: Double, format: CoordFormat): String {
        val latHem = if (lat >= 0.0) "N" else "S"
        val lonHem = if (lon >= 0.0) "E" else "W"
        val absLat = abs(lat)
        val absLon = abs(lon)
        return when (format) {
            CoordFormat.DD -> String.format(Locale.US, "%.4f°, %.4f°", lat, lon)
            CoordFormat.AVIATION_DM -> {
                val latD = floor(absLat).toInt()
                val latM = (absLat - latD) * 60.0
                val lonD = floor(absLon).toInt()
                val lonM = (absLon - lonD) * 60.0
                String.format(Locale.US, "%02d°%04.1f'%s %03d°%04.1f'%s", latD, latM, latHem, lonD, lonM, lonHem)
            }
            CoordFormat.DMS -> {
                val latD = floor(absLat).toInt()
                val latMinFull = (absLat - latD) * 60.0
                val latM = floor(latMinFull).toInt()
                val latS = ((latMinFull - latM) * 60.0).roundToInt().coerceAtMost(59)
                val lonD = floor(absLon).toInt()
                val lonMinFull = (absLon - lonD) * 60.0
                val lonM = floor(lonMinFull).toInt()
                val lonS = ((lonMinFull - lonM) * 60.0).roundToInt().coerceAtMost(59)
                String.format(Locale.US, "%02d°%02d'%02d\"%s %03d°%02d'%02d\"%s", latD, latM, latS, latHem, lonD, lonM, lonS, lonHem)
            }
            CoordFormat.ARINC -> {
                val latR = absLat.roundToInt().coerceAtMost(90)
                val lonR = absLon.roundToInt().coerceAtMost(180)
                String.format(Locale.US, "%02d%s%03d%s", latR, latHem, lonR, lonHem)
            }
        }
    }
}
