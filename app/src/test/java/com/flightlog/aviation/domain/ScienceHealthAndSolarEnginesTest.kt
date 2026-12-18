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
}
