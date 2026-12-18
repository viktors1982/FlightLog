package com.flightlog.aviation.domain

import com.flightlog.aviation.data.model.Airport
import com.flightlog.aviation.data.model.FlightPhase
import com.flightlog.aviation.data.model.TurbulenceLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlightPhaseProgressAndTurbulenceTest {

    @Test
    fun eightPhaseFlightStateMachineTracksFullLifecycle() {
        val clf = FlightPhaseClassifier()
        assertEquals(FlightPhase.PARKED, clf.classify(0.0, 40.0, 0.0, originElevationFt = 36))
        assertEquals(FlightPhase.TAXI, clf.classify(15.0, 40.0, 0.0, originElevationFt = 36))
        assertEquals(FlightPhase.TAKEOFF, clf.classify(110.0, 80.0, 200.0, originElevationFt = 36, longitudinalG = 0.30f))
        assertEquals(FlightPhase.CLIMB, clf.classify(280.0, 12_000.0, 2200.0, originElevationFt = 36))
        assertEquals(FlightPhase.CRUISE, clf.classify(450.0, 37_000.0, 20.0, originElevationFt = 36))
        assertEquals(FlightPhase.DESCENT, clf.classify(360.0, 22_000.0, -1800.0, destElevationFt = 83, distanceRemainingNm = 80.0))
        assertEquals(FlightPhase.APPROACH, clf.classify(150.0, 2_200.0, -750.0, destElevationFt = 83, distanceRemainingNm = 8.0))
        // After airborne, slowing down on arrival runway must be LANDED, not PARKED!
        assertEquals(FlightPhase.LANDED, clf.classify(20.0, 90.0, 0.0, destElevationFt = 83, distanceRemainingNm = 0.5))
    }

    @Test
    fun topOfDescentThreeToOneRuleAndDeadReckoning() {
        val rix = Airport("RIX", "EVRA", "Riga", "Riga", "LV", "EU", 56.9208, 23.9707, 36, 1)
        val lhr = Airport("LHR", "EGLL", "Heathrow", "London", "GB", "EU", 51.4707, -0.4599, 83, 1)
        val mid = AviationGeoMath.interpolateGreatCircle(rix.lat, rix.lon, lhr.lat, lhr.lon, 0.5)

        val snap = FlightProgressEngine.computeProgress(
            origin = rix,
            destination = lhr,
            currentLat = mid.lat,
            currentLon = mid.lon,
            altitudeFt = 37_000.0,
            groundSpeedMps = 230f,
            nowEpochMs = 1_700_000_000_000L
        )
        assertEquals(0.5f, snap.progressFraction, 0.02f)
        assertNotNull(snap.todDistanceNm)
        // Remaining ~457 NM, descent needed for 37,000 ft = ~111 NM -> TOD ~346 NM ahead
        assertEquals(346.0, snap.todDistanceNm!!, 25.0)
        assertNotNull(snap.eteSeconds)
        assertTrue(snap.eteSeconds!! > 3000L)

        // Dead reckoning moves forward toward destination along Great Circle
        val (drPos, _) = FlightProgressEngine.estimateDeadReckoningPosition(
            lastLat = mid.lat,
            lastLon = mid.lon,
            origin = rix,
            destination = lhr,
            lastGroundSpeedMps = 230f,
            lastBearingDeg = 255.0,
            elapsedSinceFixSec = 60.0,
            cruiseSpeedKts = 450
        )
        val distBefore = AviationGeoMath.distanceMeters(mid.lat, mid.lon, lhr.lat, lhr.lon)
        val distAfter = AviationGeoMath.distanceMeters(drPos.lat, drPos.lon, lhr.lat, lhr.lon)
        assertTrue("Dead reckoning should move aircraft closer to LHR", distAfter < distBefore - 12_000.0)
    }

    @Test
    fun turbulenceClassificationAndButterLandingScorer() {
        assertEquals(TurbulenceLevel.SMOOTH, TurbulenceAndLandingEngine.classifyTurbulence(0.02f))
        assertEquals(TurbulenceLevel.LIGHT, TurbulenceAndLandingEngine.classifyTurbulence(0.09f))
        assertEquals(TurbulenceLevel.MODERATE, TurbulenceAndLandingEngine.classifyTurbulence(0.20f))
        assertEquals(TurbulenceLevel.SEVERE, TurbulenceAndLandingEngine.classifyTurbulence(0.35f))

        val butter = TurbulenceAndLandingEngine.computeLandingScore(1.12f, 110.0)
        assertTrue("Expected Butter >= 90, got $butter", butter >= 90)
        assertEquals("Butter", TurbulenceAndLandingEngine.landingGradeLabel(butter))

        val hard = TurbulenceAndLandingEngine.computeLandingScore(1.85f, 550.0)
        assertTrue("Expected Hard < 45, got $hard", hard < 45)
        assertEquals("Hard", TurbulenceAndLandingEngine.landingGradeLabel(hard))

        // Regression: high-altitude approach turbulence (3,000 ft AGL) must NOT trigger a premature landing score
        val eng = TurbulenceAndLandingEngine()
        val highApproachBump = eng.processAccelSample(0f, 0f, 13.5f, FlightPhase.APPROACH, -800.0, 10_000L, aglFt = 3_000.0)
        assertEquals(null, highApproachBump.landingScore)

        // Regression: peak G 150ms after initial wheel contact near runway MUST update peakLandingG (no 2000ms lockout)
        val touchInit = eng.processAccelSample(0f, 0f, 11.2f, FlightPhase.APPROACH, -180.0, 20_000L, aglFt = 50.0)
        assertNotNull(touchInit.landingScore)
        val touchPeak = eng.processAccelSample(0f, 0f, 14.3f, FlightPhase.LANDED, -220.0, 20_150L, aglFt = 10.0)
        assertTrue("Expected true touchdown peak > 1.35g, got ${touchPeak.peakLandingG}", touchPeak.peakLandingG > 1.35f)
        val capturedScore = touchPeak.landingScore!!

        // Subsequent taxi pothole 15s later must NOT overwrite the finalized touchdown score
        val taxiBump = eng.processAccelSample(0f, 0f, 17.0f, FlightPhase.LANDED, 0.0, 35_000L, aglFt = 0.0)
        assertEquals(capturedScore, taxiBump.landingScore)
    }

    @Test
    fun flightProgressPreservesLargerAccumulatedTrackDistanceOnDetours() {
        val rix = Airport("RIX", "EVRA", "Riga", "Riga", "LV", "EU", 56.9208, 23.9707, 36, 1)
        val lhr = Airport("LHR", "EGLL", "Heathrow", "London", "GB", "EU", 51.4707, -0.4599, 83, 1)
        val mid = AviationGeoMath.interpolateGreatCircle(rix.lat, rix.lon, lhr.lat, lhr.lon, 0.5)
        val snap = FlightProgressEngine.computeProgress(
            origin = rix,
            destination = lhr,
            currentLat = mid.lat,
            currentLon = mid.lon,
            altitudeFt = 37_000.0,
            groundSpeedMps = 230f,
            nowEpochMs = 1_700_000_000_000L,
            accumulatedTrackM = 950_000.0
        )
        assertEquals(950_000.0, snap.distanceFlownM, 1.0)
    }

    @Test
    fun flightPointFilterAllowsJetCruiseAndRejectsTeleportSpikes() {
        val filter = FlightPointFilter()
        val f1 = filter.filter(RawFlightFix(1000L, 56.9208, 23.9707, 11_000.0, 250f, 260f, 12f))
        assertTrue(f1.accepted)

        // Normal jet cruise step: ~250 m/s for 2s = 500m West
        val nextPt = AviationGeoMath.destinationPoint(56.9208, 23.9707, 260.0, 500.0)
        val f2 = filter.filter(RawFlightFix(3000L, nextPt.lat, nextPt.lon, 11_002.0, 250f, 260f, 12f))
        assertTrue("Valid 900 km/h cruise fix must be accepted", f2.accepted)

        // Impossible GPS multipath teleport: 15 km jump in 1 second (54,000 km/h) -> rejected!
        val badPt = AviationGeoMath.destinationPoint(nextPt.lat, nextPt.lon, 260.0, 15_000.0)
        val f3 = filter.filter(RawFlightFix(4000L, badPt.lat, badPt.lon, 11_000.0, 250f, 260f, 12f))
        assertFalse("Impossible teleport spike must be rejected", f3.accepted)

        // Poor accuracy > 250m rejected
        val f4 = filter.filter(RawFlightFix(5000L, nextPt.lat, nextPt.lon, 11_000.0, 250f, 260f, 400f))
        assertFalse(f4.accepted)
    }
}
