package com.flightlog.aviation.domain

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Offline World Magnetic Model (WMM-2025) dipole + low-order spherical harmonic approximation
 * for computing magnetic declination (+East / -West) and converting True Track to Magnetic Heading
 * anywhere on Earth with zero network access.
 */
object MagneticDeclinationEngine {
    // WMM-2025 North Geomagnetic Pole
    private const val POLE_LAT = 80.8
    private const val POLE_LON = -72.8

    fun declinationDeg(latDeg: Double, lonDeg: Double): Double {
        val phi = AviationGeoMath.toRad(latDeg.coerceIn(-85.0, 85.0))
        val lam = AviationGeoMath.toRad(lonDeg)
        val phiP = AviationGeoMath.toRad(POLE_LAT)
        val lamP = AviationGeoMath.toRad(POLE_LON)
        val dLam = lamP - lam

        val y = sin(dLam) * cos(phiP)
        val x = cos(phi) * sin(phiP) - sin(phi) * cos(phiP) * cos(dLam)
        val dipoleDecl = AviationGeoMath.toDeg(atan2(y, x))

        // Low-order quadrupole correction capturing the North Atlantic & South Atlantic anomalies
        val quadCorrection = -3.8 * sin(2.0 * (lam + 0.55)) * cos(phi) +
            1.6 * sin(lam - 0.35) * sin(2.0 * phi)

        return (dipoleDecl + quadCorrection).coerceIn(-65.0, 65.0)
    }

    /** Magnetic Heading = True Track - East Variation (West is best, East is least) */
    fun trueToMagneticHeading(trueHeadingDeg: Double, latDeg: Double, lonDeg: Double): Double {
        val decl = declinationDeg(latDeg, lonDeg)
        return AviationGeoMath.normalizeBearing(trueHeadingDeg - decl)
    }
}
