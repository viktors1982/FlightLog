package com.flightlog.aviation.domain

import com.flightlog.aviation.data.model.CabinClass
import com.flightlog.aviation.data.model.GnssConstellation
import com.flightlog.aviation.data.model.SatelliteInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScienceHealthAndSolarEnginesTest {

    @Test
    fun cosmicRadiationIncreasesWithAltitudeAndPolarLatitude() {
        val seaLevel = CosmicRadiationEngine.doseRateMicroSvPerHr(56.9, 24.0, 0.0)
        val fl360Eq = CosmicRadiationEngine.doseRateMicroSvPerHr(0.0, 20.0, 11_000.0)
        val fl360Polar = CosmicRadiationEngine.doseRateMicroSvPerHr(72.0, -40.0, 11_000.0)

        assertTrue("Sea level should be < 0.1 uSv/h, got $seaLevel", seaLevel < 0.1)
        assertTrue("Cruise altitude must far exceed sea level", fl360Eq > 1.5)
        assertTrue("Polar route must be >2x equatorial dose rate (eq=$fl360Eq, polar=$fl360Polar)", fl360Polar > fl360Eq * 2.0)

        // Realistic transatlantic RIX -> JFK dose ~ 30..65 uSv
        val rixJfk = CosmicRadiationEngine.estimateRouteDose(56.9208, 23.9707, 40.6394, -73.7793, 11_582.0, 480)
        assertTrue("Expected RIX-JFK cosmic dose 25..75 uSv, got ${rixJfk.totalDoseMicroSv}", rixJfk.totalDoseMicroSv in 25.0..75.0)
    }

    @Test
    fun icaoCarbonCalculatorAndRfiAndCabinClassScaling() {
        val a223 = AircraftCatalog.findByCode("A223")
        val eco = AviationCarbonEngine.calculate(1695.0, a223, CabinClass.ECONOMY)
        val biz = AviationCarbonEngine.calculate(1695.0, a223, CabinClass.BUSINESS)

        assertEquals(100.0, AviationCarbonEngine.icaoDetourUpliftKm(1695.0), 0.1)
        assertTrue("Expected realistic RIX-LHR Economy CO2 90..220 kg, got ${eco.co2KgIcaoDirect}", eco.co2KgIcaoDirect in 90.0..220.0)
        assertEquals(eco.co2KgIcaoDirect * 1.9, eco.co2eKgRfi, 0.01)
        assertEquals(eco.co2KgIcaoDirect * 2.6, biz.co2KgIcaoDirect, 0.01)
    }

    @Test
    fun jetLagPlannerModelsEastwardWestwardAsymmetryAndDateLineWrap() {
        // 6h Westward (e.g. Europe -> US East Coast): ~4 days recovery
        val west = JetLagPlannerEngine.buildPlan(1.0, -5.0)
        assertEquals(JetLagDirection.WESTWARD_DELAY, west.direction)
        assertEquals(-6.0, west.timezoneShiftHours, 0.01)

        // 6h Eastward (e.g. US East Coast -> Europe): ~6 days recovery (harder!)
        val east = JetLagPlannerEngine.buildPlan(-5.0, 1.0)
        assertEquals(JetLagDirection.EASTWARD_ADVANCE, east.direction)
        assertEquals(6.0, east.timezoneShiftHours, 0.01)
        assertTrue("Eastward recovery (${east.estimatedRecoveryDays}d) must exceed westward (${west.estimatedRecoveryDays}d)", east.estimatedRecoveryDays > west.estimatedRecoveryDays)

        // International Date Line wrap: UTC-8 (LAX) -> UTC+10 (SYD) is -6h shortest shift, not +18h
        val pacificDelta = JetLagPlannerEngine.shortestTimezoneDelta(-8.0, 10.0)
        assertEquals(-6.0, pacificDelta, 0.01)
    }

    @Test
    fun cabinHealthSpo2ReflectsDreamlinerVsStandardCabin() {
        val b787 = CabinHealthEngine.evaluate(6_000.0, 3_600_000L, false)
        val a320 = CabinHealthEngine.evaluate(8_000.0, 3_600_000L, false)
        assertTrue("6,000 ft cabin SpO2 (${b787.estimatedSpo2Pct}) must be higher than 8,000 ft (${a320.estimatedSpo2Pct})", b787.estimatedSpo2Pct > a320.estimatedSpo2Pct)
        assertEquals(250, b787.recommendedWaterMlSoFar)
    }

    @Test
    fun solarTerminatorHorizonDipAndGnssDopSolver() {
        // At FL380 (11,582m), geometric horizon dip is ~3.45 degrees
        val dip = SolarTerminatorEngine.horizonDipDeg(11_582.0)
        assertEquals(3.45, dip, 0.15)

        val curve = SolarTerminatorEngine.terminatorCurve(1_718_971_200_000L, 5) // June solstice
        assertTrue(curve.size >= 70)
        assertTrue(curve.all { it.lat in -85.0..85.0 })

        // Well-distributed 6-satellite geometry -> HDOP < 2.0
        val goodSats = listOf(
            SatelliteInfo(1, GnssConstellation.GPS, 0f, 40f, 38f, true, true),
            SatelliteInfo(2, GnssConstellation.GPS, 90f, 40f, 36f, true, true),
            SatelliteInfo(3, GnssConstellation.GALILEO, 180f, 40f, 39f, true, true),
            SatelliteInfo(4, GnssConstellation.GALILEO, 270f, 40f, 37f, true, true),
            SatelliteInfo(5, GnssConstellation.GPS, 45f, 80f, 42f, true, true),
            SatelliteInfo(6, GnssConstellation.GLONASS, 225f, 30f, 32f, true, false)
        )
        val metrics = GnssAviationAnalyzer.analyze(goodSats)
        assertEquals(6, metrics.satellitesUsed)
        assertEquals(5, metrics.dualBandL5Count)
        assertTrue("Expected crisp HDOP < 2.0, got ${metrics.hdop}", metrics.hdop in 0.5f..2.0f)

        // < 4 satellites -> invalid DOP 99.9
        val poor = GnssAviationAnalyzer.computeDop(goodSats.take(3))
        assertEquals(99.9f, poor.first, 0.1f)

        // DST-aware offline ICU ZoneId UTC offsets: Riga winter (+2) vs summer (+3), Canary Islands vs Madrid
        val jan15Ms = 1_768_478_400_000L // 2026-01-15T12:00:00Z
        val jul15Ms = 1_784_116_800_000L // 2026-07-15T12:00:00Z
        assertEquals(2.0, com.flightlog.aviation.data.model.Airport.estimateUtcOffsetHours("LV", 24.0, jan15Ms), 0.01)
        assertEquals(3.0, com.flightlog.aviation.data.model.Airport.estimateUtcOffsetHours("LV", 24.0, jul15Ms), 0.01)
        assertEquals(0.0, com.flightlog.aviation.data.model.Airport.estimateUtcOffsetHours("ES", -15.4, jan15Ms), 0.01)
        assertEquals(1.0, com.flightlog.aviation.data.model.Airport.estimateUtcOffsetHours("ES", -3.6, jan15Ms), 0.01)

        // Equation of Time in November (~+16 min) reflected in subsolar point
        val nov3Ms = 1_793_707_200_000L // 2026-11-03T12:00:00Z
        val subNov = SolarTerminatorEngine.computeSubsolarPoint(nov3Ms)
        assertTrue("Expected positive November EoT (~16 min), got ${subNov.eqTimeMin}", subNov.eqTimeMin in 12.0..18.0)
    }

    @Test
    fun equinoxTinyNegativeAndPositiveDeclinationTerminatorMatchesDayNightHemisphere() {
        // Autumnal equinox tiny negative declination (~-0.00118 deg, |tan(decl)| < 1e-4)
        val autumnalNegMs = 1_790_220_300_000L // 2026-09-24T03:25:00Z
        val subNeg = SolarTerminatorEngine.computeSubsolarPoint(autumnalNegMs)
        assertTrue(
            "Expected tiny negative declination in (-0.0057, 0), got ${subNeg.declinationDeg}",
            subNeg.declinationDeg < 0.0 && subNeg.declinationDeg > -0.0057
        )
        val negCurve = SolarTerminatorEngine.terminatorCurve(autumnalNegMs, stepDeg = 1)
        val negAntiLon = AviationGeoMath.normalizeLongitude(subNeg.lonDeg + 180.0)
        val negMiddayPt = negCurve.minBy { kotlin.math.abs(AviationGeoMath.signedAngleDelta(it.lon, subNeg.lonDeg)) }
        val negMidnightPt = negCurve.minBy { kotlin.math.abs(AviationGeoMath.signedAngleDelta(it.lon, negAntiLon)) }
        // With decl < 0, WorldFlightMapCanvas closes night shading to North Pole (+85 deg):
        // subsolar midday must be near +85 deg (unshaded daylight) and antisolar midnight near -85 deg (shaded night).
        assertTrue("Tiny-negative equinox midday terminator must approach +85 deg, got ${negMiddayPt.lat}", negMiddayPt.lat > 80.0)
        assertTrue("Tiny-negative equinox midnight terminator must approach -85 deg, got ${negMidnightPt.lat}", negMidnightPt.lat < -80.0)
        assertTrue(SolarTerminatorEngine.solarPosition(0.0, subNeg.lonDeg, autumnalNegMs).first > 80.0)
        assertTrue(SolarTerminatorEngine.solarPosition(0.0, negAntiLon, autumnalNegMs).first < -80.0)

        // Vernal equinox tiny positive declination (~+0.00100 deg, |tan(decl)| < 1e-4)
        val vernalPosMs = 1_774_109_040_000L // 2026-03-21T16:04:00Z
        val subPos = SolarTerminatorEngine.computeSubsolarPoint(vernalPosMs)
        assertTrue(
            "Expected tiny positive declination in (0, 0.0057), got ${subPos.declinationDeg}",
            subPos.declinationDeg > 0.0 && subPos.declinationDeg < 0.0057
        )
        val posCurve = SolarTerminatorEngine.terminatorCurve(vernalPosMs, stepDeg = 1)
        val posAntiLon = AviationGeoMath.normalizeLongitude(subPos.lonDeg + 180.0)
        val posMiddayPt = posCurve.minBy { kotlin.math.abs(AviationGeoMath.signedAngleDelta(it.lon, subPos.lonDeg)) }
        val posMidnightPt = posCurve.minBy { kotlin.math.abs(AviationGeoMath.signedAngleDelta(it.lon, posAntiLon)) }
        // With decl >= 0, WorldFlightMapCanvas closes night shading to South Pole (-85 deg):
        // subsolar midday must be near -85 deg (unshaded daylight) and antisolar midnight near +85 deg (shaded night).
        assertTrue("Tiny-positive equinox midday terminator must approach -85 deg, got ${posMiddayPt.lat}", posMiddayPt.lat < -80.0)
        assertTrue("Tiny-positive equinox midnight terminator must approach +85 deg, got ${posMidnightPt.lat}", posMidnightPt.lat > 80.0)

        // Non-divisor stepDeg (e.g. 7) and clamped stepDeg (0) still span the full [-180, +180] longitude range
        val oddStepCurve = SolarTerminatorEngine.terminatorCurve(autumnalNegMs, stepDeg = 7)
        assertEquals(-180.0, oddStepCurve.first().lon, 0.001)
        assertEquals(180.0, oddStepCurve.last().lon, 0.001)
        val clampedStepCurve = SolarTerminatorEngine.terminatorCurve(autumnalNegMs, stepDeg = 0)
        assertEquals(-180.0, clampedStepCurve.first().lon, 0.001)
        assertEquals(180.0, clampedStepCurve.last().lon, 0.001)
    }
}
