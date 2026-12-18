package com.flightlog.aviation.domain

import com.flightlog.aviation.data.model.FlightPhase
import com.flightlog.aviation.service.BackgroundFgsRecoveryPolicy
import com.flightlog.aviation.service.BackgroundRecoveryAction
import com.flightlog.aviation.util.FlightCardRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ceil

class ServicePolicyRecoveryAndCardFittingTest {

    @Test
    fun android11To16BackgroundFgsRecoveryPolicyPreventsBootAndTimeoutCrashes() {
        // Android 15 & 16 BOOT_COMPLETED without ACCESS_BACKGROUND_LOCATION must DEFER (never start FGS)
        for (sdk in listOf(35, 36)) {
            assertEquals(
                BackgroundRecoveryAction.DEFER_TO_FOREGROUND,
                BackgroundFgsRecoveryPolicy.decide(
                    sdkInt = sdk,
                    hasFineOrCoarseLocation = true,
                    hasBackgroundLocation = false,
                    isBootOrPackageRestart = true
                )
            )
            assertEquals(
                BackgroundRecoveryAction.DEFER_TO_FOREGROUND,
                BackgroundFgsRecoveryPolicy.decide(
                    sdkInt = sdk,
                    hasFineOrCoarseLocation = false,
                    hasBackgroundLocation = false,
                    isBootOrPackageRestart = true
                )
            )
            // With ACCESS_BACKGROUND_LOCATION + fine/coarse, LOCATION FGS IS permitted from BOOT_COMPLETED
            assertEquals(
                BackgroundRecoveryAction.START_LOCATION_FGS,
                BackgroundFgsRecoveryPolicy.decide(
                    sdkInt = sdk,
                    hasFineOrCoarseLocation = true,
                    hasBackgroundLocation = true,
                    isBootOrPackageRestart = true
                )
            )
            // Non-boot Watchdog worker falls back to DATA_SYNC unless timed out, in which case it defers
            assertEquals(
                BackgroundRecoveryAction.START_DATA_SYNC_FGS,
                BackgroundFgsRecoveryPolicy.decide(
                    sdkInt = sdk,
                    hasFineOrCoarseLocation = true,
                    hasBackgroundLocation = false,
                    isBootOrPackageRestart = false,
                    dataSyncTimedOut = false
                )
            )
            assertEquals(
                BackgroundRecoveryAction.DEFER_TO_FOREGROUND,
                BackgroundFgsRecoveryPolicy.decide(
                    sdkInt = sdk,
                    hasFineOrCoarseLocation = true,
                    hasBackgroundLocation = false,
                    isBootOrPackageRestart = false,
                    dataSyncTimedOut = true
                )
            )
        }

        // Android 14 BOOT_COMPLETED without ACCESS_BACKGROUND_LOCATION uses DATA_SYNC cleanly
        assertEquals(
            BackgroundRecoveryAction.START_DATA_SYNC_FGS,
            BackgroundFgsRecoveryPolicy.decide(
                sdkInt = 34,
                hasFineOrCoarseLocation = true,
                hasBackgroundLocation = false,
                isBootOrPackageRestart = true
            )
        )
        assertEquals(
            BackgroundRecoveryAction.START_LOCATION_FGS,
            BackgroundFgsRecoveryPolicy.decide(
                sdkInt = 34,
                hasFineOrCoarseLocation = true,
                hasBackgroundLocation = true,
                isBootOrPackageRestart = true
            )
        )

        // Android 9 (API 28, pre-background-location split) with fine location starts LOCATION FGS
        assertEquals(
            BackgroundRecoveryAction.START_LOCATION_FGS,
            BackgroundFgsRecoveryPolicy.decide(
                sdkInt = 28,
                hasFineOrCoarseLocation = true,
                hasBackgroundLocation = false,
                isBootOrPackageRestart = true
            )
        )
    }

    @Test
    fun simulatedFlightRecoveryRestoresProportionalElapsedDurationAndMilestones() {
        val a359 = AircraftCatalog.findByCode("A359")
        val routeDistM = 6_750_000.0 // ~RIX -> JFK
        val nominalSec = routeDistM / (a359.cruiseSpeedKts / AviationGeoMath.KTS_PER_MPS)

        // Halfway through flight: elapsed time should restore to ~50% of nominal cruise duration
        val half = FlightSimulatorEngine.estimateRecoveryState(
            distanceFlownM = routeDistM * 0.5,
            greatCircleDistanceM = routeDistM,
            aircraft = a359
        )
        assertEquals(0.5, half.progress, 0.001)
        assertEquals((nominalSec * 500.0).toLong(), half.elapsedMs)
        assertTrue(half.takeoffSampled)
        assertFalse(half.touchdownSampled)

        // Distance > GC clamps progress at 0.98 so final approach/touchdown still finishes cleanly
        val nearEnd = FlightSimulatorEngine.estimateRecoveryState(
            distanceFlownM = routeDistM * 1.15,
            greatCircleDistanceM = routeDistM,
            aircraft = a359
        )
        assertEquals(0.98, nearEnd.progress, 0.001)
        assertEquals((0.98 * nominalSec * 1000.0).toLong(), nearEnd.elapsedMs)

        // Degenerate short/empty route stays safely zero
        val zero = FlightSimulatorEngine.estimateRecoveryState(500.0, 500.0, a359)
        assertEquals(0.0, zero.progress, 0.0001)
        assertEquals(0L, zero.elapsedMs)
        assertFalse(zero.takeoffSampled)
    }

    @Test
    fun turbulenceEngineRestoreStatePreservesPersistedExtremaAcrossRecovery() {
        val engine = TurbulenceAndLandingEngine()
        engine.restoreState(
            minG = 0.72f,
            maxG = 1.48f,
            peakTakeoffG = 0.31f,
            peakLandingG = 1.16f,
            landingScore = 91
        )
        // Smooth cruise sample after recovery must NOT erase previously recorded takeoff/turbulence/landing metrics
        val snap = engine.processSimulatedLoadG(
            loadG = 1.01f,
            phase = FlightPhase.CRUISE,
            verticalSpeedFpm = 0.0,
            takeoffHorizG = 0f,
            timestampMs = 10_000L,
            aglFt = 36_000.0
        )
        assertEquals(0.72f, snap.minG, 0.001f)
        assertEquals(1.48f, snap.maxG, 0.001f)
        assertEquals(0.31f, snap.peakTakeoffG, 0.001f)
        assertEquals(1.16f, snap.peakLandingG, 0.001f)
        assertEquals(91, snap.landingScore)

        // Invalid 0f defaults from legacy records safely normalize to 1.0f
        engine.restoreState(minG = 0f, maxG = 0f, peakTakeoffG = -1f, peakLandingG = 0f, landingScore = null)
        val norm = engine.processSimulatedLoadG(1.0f, FlightPhase.CRUISE, 0.0, 0f, 11_000L, 36_000.0)
        assertEquals(1.0f, norm.minG, 0.001f)
        assertEquals(1.0f, norm.maxG, 0.001f)
        assertEquals(0f, norm.peakTakeoffG, 0.001f)
    }

    @Test
    fun storyCardFitTextHandlesQuantizedFontHintingAndEllipsizesLongLinesCleanly() {
        // Simulate Skia monospace bold quantized integer-pixel glyph advance (ceil(0.62 * size) per char)
        val quantizedMeasure: (String, Float) -> Float = { s, sz ->
            val charAdvance = ceil(sz * 0.62f)
            s.length * charAdvance
        }

        // 1. Short string stays at base size untouched
        val shortFit = FlightCardRenderer.fitTextToWidth(
            text = "1,695 km",
            maxWidth = 412f,
            baseTextSize = 36f,
            minTextSize = 24f,
            measureWidth = quantizedMeasure
        )
        assertEquals("1,695 km", shortFit.text)
        assertEquals(36f, shortFit.textSize, 0.01f)

        // 2. Slightly overflowing metric string with quantized font hinting shrinks without premature ellipsis
        val metric = "100,000 ft · FL1000" // 19 chars: at 36f -> 19*23=437px > 412px; fits fully at ~33f without ellipsis!
        val metricFit = FlightCardRenderer.fitTextToWidth(
            text = metric,
            maxWidth = 412f,
            baseTextSize = 36f,
            minTextSize = 24f,
            measureWidth = quantizedMeasure
        )
        assertEquals("Should shrink font size cleanly instead of truncating prematurely", metric, metricFit.text)
        assertTrue("Scaled size must respect minTextSize floor", metricFit.textSize in 24f..35.9f)
        assertTrue("Fitted width must stay strictly <= maxWidth", quantizedMeasure(metricFit.text, metricFit.textSize) <= 412f)

        // 3. Very long airport/city line hits minTextSize and ellipsizes cleanly inside 952px content width
        val longCities = "Daniel K. Inouye International Airport Honolulu  to  Kingsford Smith International Airport Sydney Australia"
        val cityFit = FlightCardRenderer.fitTextToWidth(
            text = longCities,
            maxWidth = 952f,
            baseTextSize = 30f,
            minTextSize = 22f,
            measureWidth = quantizedMeasure
        )
        assertEquals(22f, cityFit.textSize, 0.01f)
        assertTrue("Expected ellipsis on overlong city line, got '${cityFit.text}'", cityFit.text.endsWith("…"))
        assertTrue("Ellipsized line must stay strictly <= 952px", quantizedMeasure(cityFit.text, cityFit.textSize) <= 952f)

        // 4. Empty / zero-width edge cases
        assertEquals("", FlightCardRenderer.fitTextToWidth("", 400f, 30f, 20f, quantizedMeasure).text)
        assertEquals("", FlightCardRenderer.fitTextToWidth("RIX → LHR", 0f, 30f, 20f, quantizedMeasure).text)
    }
}
