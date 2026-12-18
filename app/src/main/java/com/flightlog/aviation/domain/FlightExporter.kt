package com.flightlog.aviation.domain

import com.flightlog.aviation.data.local.FlightEntity
import com.flightlog.aviation.data.local.FlightNoteEntity
import com.flightlog.aviation.data.local.FlightPointEntity
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

object FlightExporter {

    private fun isoUtc(epochMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(epochMs))
    }

    private fun xmlEscape(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    /** GPX 1.1 with aviation elevation and speed/cabin metadata */
    fun toGpx(
        flight: FlightEntity,
        points: List<FlightPointEntity>,
        notes: List<FlightNoteEntity> = emptyList()
    ): String = buildString {
        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine("""<gpx version="1.1" creator="FlightLog Android" xmlns="http://www.topografix.com/GPX/1/1">""")
        appendLine("  <metadata>")
        appendLine("    <name>${xmlEscape(flight.title)}</name>")
        appendLine("    <desc>${xmlEscape("${flight.originIata}->${flight.destIata} ${flight.flightNumber} ${flight.aircraftCode}")}</desc>")
        appendLine("    <time>${isoUtc(flight.startTimeMs)}</time>")
        appendLine("  </metadata>")
        for (n in notes) {
            appendLine("""  <wpt lat="${String.format(Locale.US, "%.6f", n.lat)}" lon="${String.format(Locale.US, "%.6f", n.lon)}">""")
            appendLine("    <ele>${String.format(Locale.US, "%.1f", n.altitudeM)}</ele>")
            appendLine("    <time>${isoUtc(n.timestampMs)}</time>")
            appendLine("    <name>${xmlEscape(n.title)}</name>")
            appendLine("    <desc>${xmlEscape(n.description.ifBlank { n.nearestCity })}</desc>")
            appendLine("  </wpt>")
        }
        appendLine("  <trk>")
        appendLine("    <name>${xmlEscape(flight.title)}</name>")
        appendLine("    <trkseg>")
        for (p in points) {
            appendLine("""      <trkpt lat="${String.format(Locale.US, "%.6f", p.lat)}" lon="${String.format(Locale.US, "%.6f", p.lon)}">""")
            appendLine("        <ele>${String.format(Locale.US, "%.1f", p.altitudeM)}</ele>")
            appendLine("        <time>${isoUtc(p.timestampMs)}</time>")
            appendLine("      </trkpt>")
        }
        appendLine("    </trkseg>")
        appendLine("  </trk>")
        appendLine("</gpx>")
    }

    /** 3D Altitude-Extruded KML 2.2 for Google Earth (flight arc floats in 3D space!) */
    fun toKml3D(
        flight: FlightEntity,
        points: List<FlightPointEntity>,
        notes: List<FlightNoteEntity> = emptyList()
    ): String = buildString {
        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine("""<kml xmlns="http://www.opengis.net/kml/2.2">""")
        appendLine("  <Document>")
        appendLine("    <name>${xmlEscape(flight.title)}</name>")
        appendLine("    <description>${xmlEscape("FlightLog 3D Flight Path · ${flight.originIata} -> ${flight.destIata}")}</description>")
        appendLine("    <Style id=\"flightArc3D\">")
        appendLine("      <LineStyle><color>ffffe500</color><width>3</width></LineStyle>")
        appendLine("      <PolyStyle><color>44f8bd38</color></PolyStyle>")
        appendLine("    </Style>")
        appendLine("    <Placemark>")
        appendLine("      <name>${xmlEscape(flight.title)}</name>")
        appendLine("      <styleUrl>#flightArc3D</styleUrl>")
        appendLine("      <LineString>")
        appendLine("        <extrude>1</extrude>")
        appendLine("        <tessellate>1</tessellate>")
        appendLine("        <altitudeMode>absolute</altitudeMode>")
        appendLine("        <coordinates>")
        for (p in points) {
            appendLine(String.format(Locale.US, "          %.6f,%.6f,%.1f", p.lon, p.lat, p.altitudeM))
        }
        appendLine("        </coordinates>")
        appendLine("      </LineString>")
        appendLine("    </Placemark>")
        for (n in notes) {
            appendLine("    <Placemark>")
            appendLine("      <name>${xmlEscape(n.title)}</name>")
            appendLine("      <description>${xmlEscape(n.description)}</description>")
            appendLine("      <Point><altitudeMode>absolute</altitudeMode><coordinates>${String.format(Locale.US, "%.6f,%.6f,%.1f", n.lon, n.lat, n.altitudeM)}</coordinates></Point>")
            appendLine("    </Placemark>")
        }
        appendLine("  </Document>")
        appendLine("</kml>")
    }

    /** GeoJSON RFC 7946 with 3D [lon, lat, alt] coordinates */
    fun toGeoJson(
        flight: FlightEntity,
        points: List<FlightPointEntity>,
        notes: List<FlightNoteEntity> = emptyList()
    ): String {
        val features = JSONArray()
        val coords = JSONArray()
        for (p in points) {
            coords.put(JSONArray().put(p.lon).put(p.lat).put(p.altitudeM))
        }
        val trackFeature = JSONObject().apply {
            put("type", "Feature")
            put("properties", JSONObject().apply {
                put("title", flight.title)
                put("flightNumber", flight.flightNumber)
                put("aircraft", flight.aircraftCode)
                put("origin", flight.originIata)
                put("destination", flight.destIata)
                put("distanceKm", flight.distanceFlownM / 1000.0)
                put("maxAltitudeM", flight.maxAltitudeM)
                put("cosmicDoseMicroSv", flight.cosmicDoseMicroSv)
                put("co2KgIcao", flight.co2KgIcao)
                put("co2eKgRfi", flight.co2eKgRfi)
            })
            put("geometry", JSONObject().apply {
                put("type", "LineString")
                put("coordinates", coords)
            })
        }
        features.put(trackFeature)

        for (n in notes) {
            features.put(JSONObject().apply {
                put("type", "Feature")
                put("properties", JSONObject().apply {
                    put("title", n.title)
                    put("category", n.category.name)
                    put("nearestCity", n.nearestCity)
                    put("timestamp", isoUtc(n.timestampMs))
                })
                put("geometry", JSONObject().apply {
                    put("type", "Point")
                    put("coordinates", JSONArray().put(n.lon).put(n.lat).put(n.altitudeM))
                })
            })
        }

        return JSONObject().apply {
            put("type", "FeatureCollection")
            put("features", features)
        }.toString(2)
    }

    /** FAI IGC Aviation Flight Recorder Format (standard across gliding/aviation analysis tools) */
    fun toIgc(flight: FlightEntity, points: List<FlightPointEntity>): String = buildString {
        val dateFmt = SimpleDateFormat("ddMMyy", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val timeFmt = SimpleDateFormat("HHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        appendLine("AFLG001FLIGHTLOG")
        appendLine("HFDTE${dateFmt.format(Date(flight.startTimeMs))}")
        appendLine("HFPLTPILOTINCHARGE:FLIGHTLOG PASSENGER")
        appendLine("HFGTYGLIDERTYPE:${flight.aircraftCode}")
        appendLine("HFGIDGLIDERID:${flight.flightNumber.ifBlank { "${flight.originIata}-${flight.destIata}" }}")
        appendLine("HFDTM100GPSDATUM:WGS-84")
        for (p in points) {
            val t = timeFmt.format(Date(p.timestampMs))
            val latStr = formatIgcLat(p.lat)
            val lonStr = formatIgcLon(p.lon)
            val baroAlt = (p.cabinAltitudeM ?: p.altitudeM).roundToInt().coerceIn(0, 99999)
            val gnssAlt = p.altitudeM.roundToInt().coerceIn(0, 99999)
            appendLine(String.format(Locale.US, "B%s%s%sA%05d%05d", t, latStr, lonStr, baroAlt, gnssAlt))
        }
    }

    private fun formatIgcLat(lat: Double): String {
        val hem = if (lat >= 0.0) 'N' else 'S'
        val a = abs(lat)
        val deg = floor(a).toInt().coerceAtMost(89)
        val minsThousandths = ((a - deg) * 60_000.0).roundToInt().coerceIn(0, 59999)
        return String.format(Locale.US, "%02d%05d%c", deg, minsThousandths, hem)
    }

    private fun formatIgcLon(lon: Double): String {
        val hem = if (lon >= 0.0) 'E' else 'W'
        val a = abs(lon)
        val deg = floor(a).toInt().coerceAtMost(179)
        val minsThousandths = ((a - deg) * 60_000.0).roundToInt().coerceIn(0, 59999)
        return String.format(Locale.US, "%03d%05d%c", deg, minsThousandths, hem)
    }

    /** Raw aviation telemetry CSV */
    fun toCsv(points: List<FlightPointEntity>): String = buildString {
        appendLine("timestamp_utc,epoch_ms,lat,lon,altitude_m,altitude_ft,speed_mps,speed_kts,bearing_deg,vsi_mps,cabin_hpa,cabin_alt_m,vertical_g,phase,estimated")
        for (p in points) {
            appendLine(
                String.format(
                    Locale.US,
                    "%s,%d,%.6f,%.6f,%.1f,%.0f,%.2f,%.1f,%.1f,%.2f,%s,%s,%.3f,%s,%s",
                    isoUtc(p.timestampMs),
                    p.timestampMs,
                    p.lat,
                    p.lon,
                    p.altitudeM,
                    p.altitudeM * AviationGeoMath.FEET_PER_METER,
                    p.speedMps,
                    p.speedMps * AviationGeoMath.KTS_PER_MPS,
                    p.bearingDeg,
                    p.verticalSpeedMps,
                    p.cabinPressureHpa?.let { String.format(Locale.US, "%.2f", it) } ?: "",
                    p.cabinAltitudeM?.let { String.format(Locale.US, "%.1f", it) } ?: "",
                    p.verticalG,
                    p.phase.name,
                    p.isEstimated
                )
            )
        }
    }

    /** Human-readable Markdown Flight Dossier */
    fun toMarkdownDossier(flight: FlightEntity, notes: List<FlightNoteEntity> = emptyList()): String = buildString {
        appendLine("# ${flight.title}")
        appendLine()
        appendLine("- **Route:** ${flight.originIata} (${flight.originName}) → ${flight.destIata} (${flight.destName})")
        if (flight.flightNumber.isNotBlank()) appendLine("- **Flight:** ${flight.flightNumber} ${flight.airline}")
        appendLine("- **Aircraft:** ${AircraftCatalog.findByCode(flight.aircraftCode).name} (`${flight.aircraftCode}`)")
        appendLine("- **Date (UTC):** ${isoUtc(flight.startTimeMs)}")
        appendLine("- **Distance:** ${String.format(Locale.US, "%.1f km (%.0f NM)", maxOf(flight.distanceFlownM, flight.greatCircleDistanceM) / 1000.0, maxOf(flight.distanceFlownM, flight.greatCircleDistanceM) / AviationGeoMath.METERS_PER_NM)}")
        appendLine("- **Max Altitude:** ${String.format(Locale.US, "%.0f ft / %.0f m (FL%03d)", flight.maxAltitudeM * AviationGeoMath.FEET_PER_METER, flight.maxAltitudeM, (flight.maxAltitudeM * AviationGeoMath.FEET_PER_METER / 100.0).toInt())}")
        appendLine("- **Max Ground Speed:** ${String.format(Locale.US, "%.0f kt / %.0f km/h", flight.maxSpeedMps * AviationGeoMath.KTS_PER_MPS, flight.maxSpeedMps * 3.6)}")
        if (flight.maxCabinAltitudeM > 100.0) {
            appendLine("- **Peak Cabin Altitude:** ${String.format(Locale.US, "%.0f ft (min %.1f hPa)", flight.maxCabinAltitudeM * AviationGeoMath.FEET_PER_METER, flight.minCabinPressureHpa)}")
        }
        flight.landingScore?.let {
            appendLine("- **Landing Smoothness:** $it/100 (${TurbulenceAndLandingEngine.landingGradeLabel(it)}, peak ${String.format(Locale.US, "%.2fg", flight.peakLandingG)})")
        }
        appendLine("- **Cosmic Radiation Dose:** ${String.format(Locale.US, "%.1f µSv", flight.cosmicDoseMicroSv)}")
        appendLine("- **Carbon Footprint:** ${String.format(Locale.US, "%.1f kg CO₂ (ICAO) · %.1f kg CO₂e (RFI 1.9×)", flight.co2KgIcao, flight.co2eKgRfi)}")
        if (notes.isNotEmpty()) {
            appendLine()
            appendLine("## In-Flight Sightings & Log Notes")
            for (n in notes) {
                appendLine("- `${isoUtc(n.timestampMs)}` **[${n.category.name}] ${n.title}** — ${n.nearestCity} (${String.format(Locale.US, "%.0f ft", n.altitudeM * AviationGeoMath.FEET_PER_METER)})")
            }
        }
    }

    /** Full FlightLog JSON Archive for lossless backup & restore */
    fun toBackupJson(
        flights: List<FlightEntity>,
        pointsByFlight: Map<Long, List<FlightPointEntity>>,
        notesByFlight: Map<Long, List<FlightNoteEntity>>
    ): String {
        val root = JSONObject()
        root.put("format", "FlightLogBackup")
        root.put("version", 1)
        root.put("exportedAt", isoUtc(System.currentTimeMillis()))

        val flightsArr = JSONArray()
        for (f in flights) {
            val fo = JSONObject().apply {
                put("title", f.title)
                put("flightNumber", f.flightNumber)
                put("airline", f.airline)
                put("aircraftCode", f.aircraftCode)
                put("seatNumber", f.seatNumber)
                put("cabinClass", f.cabinClass.name)
                put("originIata", f.originIata)
                put("originName", f.originName)
                put("originCountry", f.originCountry)
                put("originContinent", f.originContinent)
                if (f.originLat != null) put("originLat", f.originLat)
                if (f.originLon != null) put("originLon", f.originLon)
                put("originElevFt", f.originElevFt)
                put("destIata", f.destIata)
                put("destName", f.destName)
                put("destCountry", f.destCountry)
                put("destContinent", f.destContinent)
                if (f.destLat != null) put("destLat", f.destLat)
                if (f.destLon != null) put("destLon", f.destLon)
                put("destElevFt", f.destElevFt)
                put("startTimeMs", f.startTimeMs)
                if (f.endTimeMs != null) put("endTimeMs", f.endTimeMs)
                put("scheduledDurationMin", f.scheduledDurationMin)
                put("distanceFlownM", f.distanceFlownM)
                put("greatCircleDistanceM", f.greatCircleDistanceM)
                put("maxAltitudeM", f.maxAltitudeM)
                put("maxSpeedMps", f.maxSpeedMps.toDouble())
                put("avgSpeedMps", f.avgSpeedMps.toDouble())
                put("maxCabinAltitudeM", f.maxCabinAltitudeM)
                put("minCabinPressureHpa", f.minCabinPressureHpa)
                put("maxTurbulenceG", f.maxTurbulenceG.toDouble())
                put("minTurbulenceG", f.minTurbulenceG.toDouble())
                put("peakTakeoffG", f.peakTakeoffG.toDouble())
                put("peakLandingG", f.peakLandingG.toDouble())
                if (f.landingScore != null) put("landingScore", f.landingScore)
                put("cosmicDoseMicroSv", f.cosmicDoseMicroSv)
                put("co2KgIcao", f.co2KgIcao)
                put("co2eKgRfi", f.co2eKgRfi)
                put("timezoneDeltaHours", f.timezoneDeltaHours)
                put("isSimulated", f.isSimulated)
                put("isManualLog", f.isManualLog)
                put("notes", f.notes)
            }

            val ptsArr = JSONArray()
            for (p in pointsByFlight[f.id].orEmpty()) {
                ptsArr.put(JSONObject().apply {
                    put("t", p.timestampMs)
                    put("la", p.lat)
                    put("lo", p.lon)
                    put("al", p.altitudeM)
                    put("sp", p.speedMps.toDouble())
                    put("br", p.bearingDeg.toDouble())
                    put("vs", p.verticalSpeedMps.toDouble())
                    put("ac", p.accuracyM.toDouble())
                    if (p.cabinPressureHpa != null) put("cp", p.cabinPressureHpa)
                    if (p.cabinAltitudeM != null) put("ca", p.cabinAltitudeM)
                    put("vg", p.verticalG.toDouble())
                    put("ph", p.phase.name)
                    put("es", p.isEstimated)
                })
            }
            fo.put("points", ptsArr)

            val notesArr = JSONArray()
            for (n in notesByFlight[f.id].orEmpty()) {
                notesArr.put(JSONObject().apply {
                    put("t", n.timestampMs)
                    put("la", n.lat)
                    put("lo", n.lon)
                    put("al", n.altitudeM)
                    put("sp", n.speedMps.toDouble())
                    put("cat", n.category.name)
                    put("title", n.title)
                    put("desc", n.description)
                    put("city", n.nearestCity)
                })
            }
            fo.put("sightings", notesArr)
            flightsArr.put(fo)
        }
        root.put("flights", flightsArr)
        return root.toString(2)
    }
}
