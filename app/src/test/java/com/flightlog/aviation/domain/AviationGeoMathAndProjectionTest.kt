package com.flightlog.aviation.domain

import com.flightlog.aviation.data.model.CoordFormat
import com.flightlog.aviation.data.model.CountryPolygon
import com.flightlog.aviation.data.model.SeatSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AviationGeoMathAndProjectionTest {

    @Test
    fun greatCircleDistanceMatchesKnownAviationRoutes() {
        // RIX (56.9208, 23.9707) -> LHR (51.4707, -0.4599) ~ 1,695 km
        val rixLhrKm = AviationGeoMath.distanceKm(56.9208, 23.9707, 51.4707, -0.4599)
        assertEquals(1695.0, rixLhrKm, 25.0)

        // RIX -> JFK (40.6394, -73.7793) ~ 6,755 km
        val rixJfkKm = AviationGeoMath.distanceKm(56.9208, 23.9707, 40.6394, -73.7793)
        assertEquals(6755.0, rixJfkKm, 40.0)

        // LAX (33.9425, -118.408) -> SYD (-33.9461, 151.177) across Pacific antimeridian ~ 12,051 km
        val laxSydKm = AviationGeoMath.distanceKm(33.9425, -118.408, -33.9461, 151.177)
        assertEquals(12051.0, laxSydKm, 50.0)
    }

    @Test
    fun slerpAntimeridianCrossingStaysOverPacificNotEurope() {
        // Midpoint of LAX -> SYD must be in the Pacific (around Hawaii / Kiribati, |lon| > 140), NOT prime meridian 0!
        val mid = AviationGeoMath.interpolateGreatCircle(33.9425, -118.408, -33.9461, 151.177, 0.5)
        assertTrue("Expected Pacific longitude near +/-165, got ${mid.lon}", abs(mid.lon) > 140.0)
        assertTrue("Expected near-equatorial midpoint lat, got ${mid.lat}", abs(mid.lat) < 15.0)
    }

    @Test
    fun routeProjectionComputesAlongTrackRemainingAndCrossTrack() {
        val originLat = 56.9208
        val originLon = 23.9707
        val destLat = 51.4707
        val destLon = -0.4599

        val mid = AviationGeoMath.interpolateGreatCircle(originLat, originLon, destLat, destLon, 0.5)
        val proj = AviationGeoMath.projectOntoRoute(originLat, originLon, destLat, destLon, mid.lat, mid.lon)

        assertEquals(0.5f, proj.progressFraction, 0.02f)
        assertEquals(0.0, proj.crossTrackM, 500.0)
        assertEquals(proj.totalDistanceM / 2.0, proj.alongTrackM, 2000.0)
        assertEquals(proj.totalDistanceM / 2.0, proj.remainingM, 2000.0)

        // Zero-length degenerate route edge case
        val zeroProj = AviationGeoMath.projectOntoRoute(originLat, originLon, originLat, originLon, originLat, originLon)
        assertEquals(1f, zeroProj.progressFraction, 0.001f)
    }

    @Test
    fun antipodalSlerpNeverProducesNaNAndAbeamOffTrackReportsTrueRemainingDistance() {
        // Exact antipodal endpoints must never divide by zero / produce NaN
        val midAnti = AviationGeoMath.interpolateGreatCircle(40.0, -3.5, -40.0, 176.5, 0.5)
        assertTrue(midAnti.lat.isFinite() && midAnti.lon.isFinite())
        assertTrue(midAnti.lat in -90.0..90.0 && midAnti.lon in -180.0..180.0)

        // Aircraft 100 km abeam LHR destination (off-track, alongTrack ~ totalM) must still report ~100 km remaining, NOT 0 km!
        val abeamPt = AviationGeoMath.destinationPoint(51.4707, -0.4599, 0.0, 100_000.0)
        val proj = AviationGeoMath.projectOntoRoute(56.9208, 23.9707, 51.4707, -0.4599, abeamPt.lat, abeamPt.lon)
        assertEquals(100_000.0, proj.remainingM, 2_500.0)
    }

    @Test
    fun orthographic3DGlobeVisibilityAndAntipodeCulling() {
        val front = AviationGeoMath.projectOrthographic(56.9, 24.0, 56.9, 24.0, 200f, 300f, 300f)
        assertTrue(front.visible)
        assertEquals(300f, front.x, 1f)
        assertEquals(300f, front.y, 1f)

        val antipode = AviationGeoMath.projectOrthographic(-56.9, -156.0, 56.9, 24.0, 200f, 300f, 300f)
        assertFalse("Antipode on far side of planet must be culled", antipode.visible)
    }

    @Test
    fun pointInPolygonDetectsInsideAndOutsideSquare() {
        val square = CountryPolygon(
            name = "Testland",
            iso2 = "TL",
            continent = "Europe",
            minLat = 10f,
            maxLat = 20f,
            minLon = 30f,
            maxLon = 40f,
            rings = listOf(floatArrayOf(30f, 10f, 40f, 10f, 40f, 20f, 30f, 20f))
        )
        assertTrue(AviationGeoMath.pointInCountry(15.0, 35.0, square))
        assertFalse(AviationGeoMath.pointInCountry(25.0, 35.0, square))
        assertFalse(AviationGeoMath.pointInCountry(15.0, 45.0, square))
    }

    @Test
    fun relativeClockAndWindowSideMappingIsAccurate() {
        val (clockRight, sideRight) = AviationGeoMath.relativeClockAndSide(180.0, 90.0)
        assertEquals(3, clockRight)
        assertEquals(SeatSide.RIGHT_WINDOW, sideRight)

        val (clockLeft, sideLeft) = AviationGeoMath.relativeClockAndSide(0.0, 90.0)
        assertEquals(9, clockLeft)
        assertEquals(SeatSide.LEFT_WINDOW, sideLeft)
    }

    @Test
    fun aviationCoordinateFormatsCoverAllFourStyles() {
        val dm = AviationGeoMath.formatCoordinate(56.9208, 23.9707, CoordFormat.AVIATION_DM)
        assertTrue(dm.contains("56°") && dm.contains("N") && dm.contains("023°") && dm.contains("E"))

        val arinc = AviationGeoMath.formatCoordinate(56.9208, 23.9707, CoordFormat.ARINC)
        assertEquals("57N024E", arinc)

        val dms = AviationGeoMath.formatCoordinate(-33.9461, -118.408, CoordFormat.DMS)
        assertTrue(dms.contains("S") && dms.contains("W"))
    }
}
