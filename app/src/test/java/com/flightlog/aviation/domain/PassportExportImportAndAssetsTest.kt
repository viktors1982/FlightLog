package com.flightlog.aviation.domain

import com.flightlog.aviation.data.local.FlightEntity
import com.flightlog.aviation.data.local.FlightNoteEntity
import com.flightlog.aviation.data.local.FlightPointEntity
import com.flightlog.aviation.data.model.Airport
import com.flightlog.aviation.data.model.CabinClass
import com.flightlog.aviation.data.model.FlightNoteCategory
import com.flightlog.aviation.data.model.FlightPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PassportExportImportAndAssetsTest {

    private fun assetsDir(): File {
        val candidates = listOf(
            File("src/main/assets"),
            File("app/src/main/assets")
        )
        return candidates.first { it.isDirectory }
    }

    @Test
    fun bundledOfflineAssetsParseCleanlyAndResolveRealWorldGeography() {
        val dir = assetsDir()
        val countries = WorldGeoAssetParser.parseCountriesJson(File(dir, "world_countries.json").readText(Charsets.UTF_8))
        val airports = File(dir, "world_airports.tsv").inputStream().use { WorldGeoAssetParser.parseAirportsTsv(it) }
        val cities = File(dir, "world_cities.tsv").inputStream().use { WorldGeoAssetParser.parseCitiesTsv(it) }

        assertTrue("Expected >= 170 bundled countries, got ${countries.size}", countries.size >= 170)
        assertTrue("Expected >= 5000 bundled commercial airports, got ${airports.size}", airports.size >= 5000)
        assertTrue("Expected >= 240 bundled cities, got ${cities.size}", cities.size >= 240)

        // Verify key airports exist offline
        val byIata = airports.associateBy { it.iata }
        for (code in listOf("RIX", "TLL", "VNO", "LHR", "JFK", "FRA", "DXB", "HND", "SYD", "LAX")) {
            assertNotNull("Expected bundled airport $code", byIata[code])
        }

        // Verify offline country resolution (point-in-polygon)
        val (lvName, lvIso) = FlyoverAndDiversionEngine.resolveCountry(56.949, 24.105, countries)
        assertEquals("LV", lvIso)
        assertTrue(lvName.contains("Latvia", ignoreCase = true))

        val (oceanName, oceanIso) = FlyoverAndDiversionEngine.resolveCountry(40.0, -35.0, countries)
        assertEquals("INT", oceanIso)
        assertTrue(oceanName.contains("International"))

        // Enclave regression: Maseru, Lesotho (-29.31, 27.48) inside South Africa must resolve to Lesotho (LS), not ZA!
        val (lsName, lsIso) = FlyoverAndDiversionEngine.resolveCountry(-29.31, 27.48, countries)
        assertEquals("LS", lsIso)
        assertTrue(lsName.contains("Lesotho", ignoreCase = true))

        // Polar ETOPS regression: high-Arctic route (82°N) must still return all 5 nearest diversion airports
        val polarDiv = FlyoverAndDiversionEngine.findNearestDiversionAirports(82.0, 20.0, 11_500.0, 240f, 19.0, airports, maxResults = 5)
        assertEquals(5, polarDiv.size)

        // Verify "What's Below Me?" & Diversion Radar over Riga and mid-Atlantic ETOPS
        val flyoverRiga = FlyoverAndDiversionEngine.analyze(56.95, 24.10, 11_000.0, 230f, 255.0, 17.5, countries, cities, airports)
        assertTrue(flyoverRiga.nearbyCities.any { it.name.equals("Riga", ignoreCase = true) })
        assertTrue(flyoverRiga.diversionAirports.any { it.airport.iata == "RIX" })
        assertTrue(flyoverRiga.diversionAirports.first().withinGlideRange)

        val midOceanDiv = FlyoverAndDiversionEngine.findNearestDiversionAirports(42.0, -35.0, 11_500.0, 240f, 19.0, airports)
        assertTrue("Mid-Atlantic ETOPS must still return nearest diversion hubs", midOceanDiv.isNotEmpty())
    }

    @Test
    fun etopsMidPacificDiversionNeverSkipsCrossBandHubsAndUsesAglGlideRange() {
        val dir = assetsDir()
        val bundledAirports = File(dir, "world_airports.tsv").inputStream().use { WorldGeoAssetParser.parseAirportsTsv(it) }
        val byIata = bundledAirports.associateBy { it.iata }

        // 1. Mid-Pacific blind-spot regression: flying at (2N, 155W) on LAX->SYD, HNL (21.3N, 19.3 deg away in lat)
        // is ~2,171 km away, far closer than 5 equatorial hubs inside +/-18 deg latitude on other continents.
        val syntheticPacific = listOf(
            Airport("HNL", "PHNL", "Daniel K. Inouye Intl", "Honolulu", "US", "NA", 21.3187, -157.9225, 13, 1),
            Airport("BOG", "SKBO", "El Dorado Intl", "Bogota", "CO", "SA", 4.7016, -74.1469, 8361, 1),
            Airport("UIO", "SEQM", "Mariscal Sucre Intl", "Quito", "EC", "SA", -0.1292, -78.3575, 7841, 1),
            Airport("SIN", "WSSS", "Singapore Changi", "Singapore", "SG", "AS", 1.3502, 103.9944, 22, 1),
            Airport("CGK", "WIII", "Soekarno-Hatta Intl", "Jakarta", "ID", "AS", -6.1256, 106.6559, 34, 1),
            Airport("NBO", "HKJK", "Jomo Kenyatta Intl", "Nairobi", "KE", "AF", -1.3192, 36.9278, 5330, 1)
        )
        val pacificDiv = FlyoverAndDiversionEngine.findNearestDiversionAirports(
            lat = 2.0,
            lon = -155.0,
            altitudeM = 11_582.0,
            groundSpeedMps = 240f,
            glideRatio = 19.0,
            airports = syntheticPacific,
            maxResults = 5
        )
        assertEquals(5, pacificDiv.size)
        assertEquals("HNL must be #1 nearest diversion at (2N, 155W)", "HNL", pacificDiv.first().airport.iata)

        // 2. Real bundled world_airports.tsv global optimality check at Mid-Pacific & South-Pacific ETOPS points
        val tier12 = bundledAirports.filter { it.tier <= 2 }
        for ((lat, lon) in listOf(5.0 to -140.0, -45.0 to -120.0)) {
            val expectedTop5 = tier12
                .sortedBy { AviationGeoMath.distanceMeters(lat, lon, it.lat, it.lon) }
                .take(5)
                .map { it.iata }
            val actualTop5 = FlyoverAndDiversionEngine
                .findNearestDiversionAirports(lat, lon, 11_582.0, 240f, 19.0, bundledAirports, maxResults = 5)
                .map { it.airport.iata }
            assertEquals("ETOPS top-5 at ($lat, $lon) must match global nearest tier 1-2 hubs", expectedTop5, actualTop5)
        }

        // 3. High-elevation AGL glide-range regression (LPB 13,355 ft = 4,071 m; DEN 5,431 ft = 1,655 m)
        val lpb = byIata["LPB"]!!
        val posNearLpb = AviationGeoMath.destinationPoint(lpb.lat, lpb.lon, 90.0, 20_000.0)
        val lpbDiv = FlyoverAndDiversionEngine.findNearestDiversionAirports(
            lat = posNearLpb.lat,
            lon = posNearLpb.lon,
            altitudeM = 3_500.0, // Below LPB field elevation (4,071 m)!
            groundSpeedMps = 200f,
            glideRatio = 17.5,
            airports = listOf(lpb),
            maxResults = 1
        ).first()
        assertFalse("Aircraft below LPB field elevation must NOT report withinGlideRange", lpbDiv.withinGlideRange)

        // Even at zero horizontal distance directly over LPB, altitude below field elevation is NOT within glide range
        val lpbZeroDistBelow = FlyoverAndDiversionEngine.findNearestDiversionAirports(
            lat = lpb.lat,
            lon = lpb.lon,
            altitudeM = 3_500.0,
            groundSpeedMps = 200f,
            glideRatio = 17.5,
            airports = listOf(lpb),
            maxResults = 1
        ).first()
        assertFalse("Zero-distance aircraft below field elevation must NOT report withinGlideRange", lpbZeroDistBelow.withinGlideRange)

        val den = byIata["DEN"]!!
        // At 5,000 m MSL, height above DEN (1,655 m) is ~3,345 m -> AGL glide range ~58.5 km (vs ~87.5 km MSL).
        val pos65KmDen = AviationGeoMath.destinationPoint(den.lat, den.lon, 0.0, 65_000.0)
        val denFar = FlyoverAndDiversionEngine.findNearestDiversionAirports(
            lat = pos65KmDen.lat,
            lon = pos65KmDen.lon,
            altitudeM = 5_000.0,
            groundSpeedMps = 210f,
            glideRatio = 17.5,
            airports = listOf(den),
            maxResults = 1
        ).first()
        assertFalse("65 km from DEN at 5,000 m MSL exceeds AGL glide range (~58.5 km)", denFar.withinGlideRange)

        val pos40KmDen = AviationGeoMath.destinationPoint(den.lat, den.lon, 0.0, 40_000.0)
        val denNear = FlyoverAndDiversionEngine.findNearestDiversionAirports(
            lat = pos40KmDen.lat,
            lon = pos40KmDen.lon,
            altitudeM = 5_000.0,
            groundSpeedMps = 210f,
            glideRatio = 17.5,
            airports = listOf(den),
            maxResults = 1
        ).first()
        assertTrue("40 km from DEN at 5,000 m MSL is within AGL glide range (~58.5 km)", denNear.withinGlideRange)

        // 4. Boundary edge case: maxResults = 0 returns empty cleanly
        assertTrue(FlyoverAndDiversionEngine.findNearestDiversionAirports(56.9, 24.0, 10_000.0, 230f, 17.5, bundledAirports, maxResults = 0).isEmpty())
        val bundledCities = File(dir, "world_cities.tsv").inputStream().use { WorldGeoAssetParser.parseCitiesTsv(it) }
        assertTrue(FlyoverAndDiversionEngine.findNearbyCities(56.9, 24.0, 0.0, bundledCities, maxResults = 0).isEmpty())
    }

    @Test
    fun flightSimulatorCompletesPacificAntimeridianFlightSmoothly() {
        val dir = assetsDir()
        val airports = File(dir, "world_airports.tsv").inputStream().use { WorldGeoAssetParser.parseAirportsTsv(it) }
            .associateBy { it.iata }
        val lax = airports["LAX"]!!
        val syd = airports["SYD"]!!
        val b789 = AircraftCatalog.findByCode("B789")

        val takeoff = FlightSimulatorEngine.sampleAtProgress(lax, syd, b789, 0.03)
        val cruise = FlightSimulatorEngine.sampleAtProgress(lax, syd, b789, 0.50)
        val approach = FlightSimulatorEngine.sampleAtProgress(lax, syd, b789, 0.988)
        val landed = FlightSimulatorEngine.sampleAtProgress(lax, syd, b789, 1.0)

        assertTrue(takeoff.takeoffHorizG > 0.2f)
        assertTrue("Cruise altitude should exceed 10,000m, got ${cruise.altitudeM}", cruise.altitudeM > 10_000.0)
        assertTrue("Dreamliner cabin pressure should correspond to ~6,000 ft (~812 hPa)", cruise.cabinPressureHpa in 790.0..840.0)
        assertTrue("Approach touchdown should register >1.1g spike", approach.verticalG >= 1.15f)
        assertTrue(landed.isFinished)

        // Regression: smooth step-climb respects ceiling & has no 600m altitude cliff at f=0.55 / f=0.82
        val beforeDesc = FlightSimulatorEngine.sampleAtProgress(lax, syd, b789, 0.819)
        val startDesc = FlightSimulatorEngine.sampleAtProgress(lax, syd, b789, 0.821)
        assertTrue("No instant cliff at TOD: ${beforeDesc.altitudeM} vs ${startDesc.altitudeM}", kotlin.math.abs(beforeDesc.altitudeM - startDesc.altitudeM) < 250.0)
        assertTrue("Step climb must not exceed aircraft ceiling", beforeDesc.altitudeM * AviationGeoMath.FEET_PER_METER <= b789.ceilingFt + 1.0)

        // Regression: high-elevation origin (DEN 5,431 ft) -> sea-level dest (RIX 36 ft) cabin pressurizes down to sea level!
        val den = airports["DEN"]!!
        val rix = airports["RIX"]!!
        val a223 = AircraftCatalog.findByCode("A223")
        val denRixLanded = FlightSimulatorEngine.sampleAtProgress(den, rix, a223, 0.995)
        val landedCabinAltM = CabinBarometerEngine.pressureToAltitudeM(denRixLanded.cabinPressureHpa)
        assertTrue("Expected sea-level cabin altitude at RIX landing (<200m), got $landedCabinAltM m", landedCabinAltM < 200.0)
    }

    @Test
    fun passportStatisticsAndUniversalExportImportRoundTrips() {
        val now = 1_734_500_000_000L
        val flight = FlightEntity(
            id = 7L,
            title = "RIX → LHR · BT651",
            flightNumber = "BT651",
            airline = "airBaltic",
            aircraftCode = "A223",
            cabinClass = CabinClass.ECONOMY,
            originIata = "RIX",
            originName = "Riga",
            originCountry = "LV",
            originContinent = "EU",
            originLat = 56.9208,
            originLon = 23.9707,
            destIata = "LHR",
            destName = "London",
            destCountry = "GB",
            destContinent = "EU",
            destLat = 51.4707,
            destLon = -0.4599,
            startTimeMs = now,
            endTimeMs = now + 10_800_000L,
            distanceFlownM = 1_720_000.0,
            greatCircleDistanceM = 1_695_000.0,
            maxAltitudeM = 11_582.0,
            maxSpeedMps = 248f,
            avgSpeedMps = 160f,
            landingScore = 94,
            peakLandingG = 1.12f,
            cosmicDoseMicroSv = 14.5,
            co2KgIcao = 135.0,
            co2eKgRfi = 256.5,
            timezoneDeltaHours = -2.0
        )
        val simFlight = flight.copy(id = 8L, isSimulated = true)

        val statsRealOnly = FlightPassportEngine.compute(listOf(flight, simFlight), includeSimulated = false)
        assertEquals(1, statsRealOnly.totalFlights)
        assertEquals(2, statsRealOnly.uniqueAirports)
        assertEquals(2, statsRealOnly.uniqueCountries)
        assertEquals(1, statsRealOnly.uniqueContinents)
        assertEquals(1720.0, statsRealOnly.totalDistanceKm, 1.0)
        assertTrue(statsRealOnly.earthCircumferences > 0.04)

        val statsAll = FlightPassportEngine.compute(listOf(flight, simFlight), includeSimulated = true)
        assertEquals(2, statsAll.totalFlights)

        // Build sample points & sightings
        val pts = listOf(
            FlightPointEntity(1L, 7L, now, 56.9208, 23.9707, 50.0, 80f, 255f, 10f, 5f, 1012.0, 12.0, 1.05f, FlightPhase.TAKEOFF),
            FlightPointEntity(2L, 7L, now + 3_600_000L, 54.5, 11.5, 11_582.0, 240f, 255f, 0f, 6f, 775.0, 2200.0, 1.00f, FlightPhase.CRUISE),
            FlightPointEntity(3L, 7L, now + 10_800_000L, 51.4707, -0.4599, 25.0, 65f, 260f, -3f, 5f, 1010.0, 28.0, 1.12f, FlightPhase.LANDED)
        )
        val notes = listOf(
            FlightNoteEntity(1L, 7L, now + 3_600_000L, 54.5, 11.5, 11_582.0, 240f, FlightNoteCategory.LANDMARK, "Baltic Sea", "Clear skies", "Kiel")
        )

        // 1. Lossless Backup JSON round-trip
        val json = FlightExporter.toBackupJson(listOf(flight), mapOf(7L to pts), mapOf(7L to notes))
        val restoredJson = FlightImporter.importAuto(json)
        assertEquals(1, restoredJson.size)
        assertEquals("RIX", restoredJson[0].flight.originIata)
        assertEquals(3, restoredJson[0].points.size)
        assertEquals(1, restoredJson[0].notes.size)

        // 2. GPX 1.1 round-trip (including <wpt> sightings + reversed lon/lat attribute order)
        val gpx = FlightExporter.toGpx(flight, pts, notes)
        val restoredGpx = FlightImporter.importAuto(gpx)
        assertEquals(1, restoredGpx.size)
        assertEquals(3, restoredGpx[0].points.size)
        assertEquals(1, restoredGpx[0].notes.size)

        val reversedGpx = """
            <gpx version="1.1"><trk><name>Rev</name><trkseg>
              <trkpt lon="23.9707" lat="56.9208"><ele>50</ele><time>2026-12-18T10:00:00Z</time></trkpt>
              <trkpt lon="-0.4599" lat="51.4707"/>
            </trkseg></trk></gpx>
        """.trimIndent()
        val parsedRev = FlightImporter.importAuto(reversedGpx)
        assertEquals(1, parsedRev.size)
        assertEquals(2, parsedRev[0].points.size)
        assertEquals(56.9208, parsedRev[0].points[0].lat, 0.001)

        // 3. 3D KML round-trip (verifying altitudeMode absolute + extrude 1)
        val kml = FlightExporter.toKml3D(flight, pts, notes)
        assertTrue(kml.contains("<altitudeMode>absolute</altitudeMode>") && kml.contains("<extrude>1</extrude>"))
        val restoredKml = FlightImporter.importAuto(kml)
        assertEquals(1, restoredKml.size)
        assertTrue(restoredKml[0].points.size >= 3)

        // 4. GeoJSON round-trip (including Point sightings)
        val gj = FlightExporter.toGeoJson(flight, pts, notes)
        val restoredGj = FlightImporter.importAuto(gj)
        assertEquals(1, restoredGj.size)
        assertEquals(3, restoredGj[0].points.size)
        assertEquals(1, restoredGj[0].notes.size)

        // 5. FAI IGC round-trip + overnight UTC midnight rollover & HFDTEDATE header
        val igc = FlightExporter.toIgc(flight, pts)
        val restoredIgc = FlightImporter.importAuto(igc)
        assertEquals(1, restoredIgc.size)
        assertEquals(3, restoredIgc[0].points.size)
        assertEquals(56.92, restoredIgc[0].points[0].lat, 0.02)

        val overnightIgc = """
            AFLG001FLIGHTLOG
            HFDTEDATE:181226,01
            HFGTYGLIDERTYPE:B772
            HFGIDGLIDERID:OVERNIGHT
            B2355005655248N02358242EA0220011000
            B0005005600000N02200000EA0220011000
        """.trimIndent()
        val restoredOvernight = FlightImporter.importAuto(overnightIgc)
        assertEquals(1, restoredOvernight.size)
        assertEquals("B772", restoredOvernight[0].flight.aircraftCode)
        assertEquals(600_000L, restoredOvernight[0].flight.endTimeMs!! - restoredOvernight[0].flight.startTimeMs)

        // Unknown aircraft code must NOT be mislabeled Airbus A220-300
        assertEquals("B772", AircraftCatalog.displayName("B772"))
        val passportUnknownAc = FlightPassportEngine.compute(listOf(restoredOvernight[0].flight), includeSimulated = true)
        assertEquals("B772", passportUnknownAc.topAircraft.first().subtitle)

        // Malformed JSON returns empty cleanly without throwing
        assertTrue(FlightImporter.importAuto("{broken_json").isEmpty())

        // 6. CSV & Markdown Dossier
        val csv = FlightExporter.toCsv(pts)
        assertTrue(csv.lines().size >= 4)
        val md = FlightExporter.toMarkdownDossier(flight, notes)
        assertTrue(md.contains("RIX") && md.contains("LHR") && md.contains("Baltic Sea"))
    }
}
