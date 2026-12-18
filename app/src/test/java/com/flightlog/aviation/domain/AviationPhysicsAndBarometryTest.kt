package com.flightlog.aviation.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AviationPhysicsAndBarometryTest {

    @Test
    fun isaStandardAtmosphereMatchesTextbookValues() {
        val sea = AviationAtmosphereEngine.computeIsa(0.0)
        assertEquals(15.0, sea.temperatureC, 0.1)
        assertEquals(1013.25, sea.pressureHpa, 0.1)
        assertEquals(661.5, sea.speedOfSoundKts, 1.0)

        val trop = AviationAtmosphereEngine.computeIsa(11_000.0)
        assertEquals(-56.5, trop.temperatureC, 0.2)
        assertEquals(226.32, trop.pressureHpa, 0.5)
        assertEquals(573.6, trop.speedOfSoundKts, 1.5)

        val strat = AviationAtmosphereEngine.computeIsa(15_000.0)
        assertEquals(-56.5, strat.temperatureC, 0.1)
        assertTrue(strat.pressureHpa < 130.0)
    }

    @Test
    fun machWindAndSemicircularRuleCalculations() {
        // 470 kt (~241.8 m/s) at 11,000 m (speed of sound ~295.07 m/s) -> Mach ~0.82
        val mach = AviationAtmosphereEngine.estimateMach(241.8f, 11_000.0)
        assertEquals(0.82, mach, 0.02)

        val tailwind = AviationAtmosphereEngine.estimateWindComponentKts(520.0, 36_000.0, 450)
        assertEquals(70.0, tailwind, 0.1)

        val eastRule = AviationAtmosphereEngine.semicircularRuleLabel(95.0, 35_000.0)
        assertTrue(eastRule.contains("Odd FL") && eastRule.contains("✓"))

        val westRule = AviationAtmosphereEngine.semicircularRuleLabel(270.0, 36_000.0)
        assertTrue(westRule.contains("Even FL") && westRule.contains("✓"))
    }

    @Test
    fun cabinBarometerPressurizationAndEarEqualizationAlert() {
        // Round trip: 7,500 ft (~2,286 m) -> ~767 hPa -> ~2,286 m
        val hpa7500 = CabinBarometerEngine.altitudeMToPressureHpa(2286.0)
        assertEquals(767.0, hpa7500, 5.0)
        val backM = CabinBarometerEngine.pressureToAltitudeM(hpa7500)
        assertEquals(2286.0, backM, 5.0)

        val engine = CabinBarometerEngine()
        // Cruise at FL380 (11,582m, outside ~206 hPa) with cabin pressurized to 765 hPa -> diff ~8.1 PSI
        val r1 = engine.processSample(0L, 765.0, 11_582.0)
        assertTrue("Expected realistic fuselage diff PSI 7.5..8.8, got ${r1.fuselageDiffPsi}", r1.fuselageDiffPsi in 7.5..8.8)
        assertFalse(r1.earEqualizationAlert)
        assertTrue("Cabin boiling point should be ~92C, got ${r1.cabinBoilingPointC}", r1.cabinBoilingPointC in 90.0..94.0)

        // Rapid cabin descent pressurization (+4.5 hPa/min over 40s) must trigger ear equalization warning
        engine.processSample(20_000L, 772.0, 8_000.0)
        val rDescent = engine.processSample(40_000L, 780.0, 5_000.0)
        assertTrue("Rapid cabin pressure increase must trigger ear alert", rDescent.earEqualizationAlert)
    }
}
