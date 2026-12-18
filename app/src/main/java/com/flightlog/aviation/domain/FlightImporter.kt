package com.flightlog.aviation.domain

import com.flightlog.aviation.data.local.FlightEntity
import com.flightlog.aviation.data.local.FlightNoteEntity
import com.flightlog.aviation.data.local.FlightPointEntity
import com.flightlog.aviation.data.model.CabinClass
import com.flightlog.aviation.data.model.FlightNoteCategory
import com.flightlog.aviation.data.model.FlightPhase
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class ImportedFlightBundle(
    val flight: FlightEntity,
    val points: List<FlightPointEntity>,
    val notes: List<FlightNoteEntity>
)

object FlightImporter {

    fun importAuto(content: String, fallbackName: String = "Imported Flight"): List<ImportedFlightBundle> {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return emptyList()
        return when {
            trimmed.startsWith("{") -> importJsonOrGeoJson(trimmed, fallbackName)
            trimmed.contains("<gpx", ignoreCase = true) -> listOfNotNull(importGpx(trimmed, fallbackName))
            trimmed.contains("<kml", ignoreCase = true) -> listOfNotNull(importKml(trimmed, fallbackName))
            trimmed.startsWith("A") && trimmed.contains("\nB") -> listOfNotNull(importIgc(trimmed, fallbackName))
            else -> emptyList()
        }
    }

    private fun importJsonOrGeoJson(text: String, fallbackName: String): List<ImportedFlightBundle> {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
        if (root.optString("format") == "FlightLogBackup") {
            return importBackupJson(root)
        }
        if (root.optString("type") == "FeatureCollection") {
            return listOfNotNull(importGeoJson(root, fallbackName))
        }
        return emptyList()
    }

    private fun importBackupJson(root: JSONObject): List<ImportedFlightBundle> {
        val arr = root.optJSONArray("flights") ?: return emptyList()
        val result = ArrayList<ImportedFlightBundle>(arr.length())
        for (i in 0 until arr.length()) {
            val fo = arr.getJSONObject(i)
            val ptsArr = fo.optJSONArray("points")
            val pts = ArrayList<FlightPointEntity>()
            if (ptsArr != null) {
                for (k in 0 until ptsArr.length()) {
                    val po = ptsArr.getJSONObject(k)
                    pts.add(
                        FlightPointEntity(
                            flightId = 0L,
                            timestampMs = po.optLong("t", System.currentTimeMillis()),
                            lat = po.getDouble("la"),
                            lon = po.getDouble("lo"),
                            altitudeM = po.optDouble("al", 0.0),
                            speedMps = po.optDouble("sp", 0.0).toFloat(),
                            bearingDeg = po.optDouble("br", 0.0).toFloat(),
                            verticalSpeedMps = po.optDouble("vs", 0.0).toFloat(),
                            accuracyM = po.optDouble("ac", 10.0).toFloat(),
                            cabinPressureHpa = if (po.has("cp")) po.optDouble("cp") else null,
                            cabinAltitudeM = if (po.has("ca")) po.optDouble("ca") else null,
                            verticalG = po.optDouble("vg", 1.0).toFloat(),
                            phase = runCatching { FlightPhase.valueOf(po.optString("ph", "CRUISE")) }.getOrDefault(FlightPhase.CRUISE),
                            isEstimated = po.optBoolean("es", false)
                        )
                    )
                }
            }

            val notesArr = fo.optJSONArray("sightings")
            val notes = ArrayList<FlightNoteEntity>()
            if (notesArr != null) {
                for (k in 0 until notesArr.length()) {
                    val no = notesArr.getJSONObject(k)
                    notes.add(
                        FlightNoteEntity(
                            flightId = 0L,
                            timestampMs = no.optLong("t", System.currentTimeMillis()),
                            lat = no.getDouble("la"),
                            lon = no.getDouble("lo"),
                            altitudeM = no.optDouble("al", 0.0),
                            speedMps = no.optDouble("sp", 0.0).toFloat(),
                            category = runCatching { FlightNoteCategory.valueOf(no.optString("cat", "LANDMARK")) }.getOrDefault(FlightNoteCategory.LANDMARK),
                            title = no.optString("title", "Sighting"),
                            description = no.optString("desc", ""),
                            nearestCity = no.optString("city", "")
                        )
                    )
                }
            }

            val flight = FlightEntity(
                title = fo.optString("title", "Restored Flight"),
                flightNumber = fo.optString("flightNumber", ""),
                airline = fo.optString("airline", ""),
                aircraftCode = fo.optString("aircraftCode", "A223"),
                seatNumber = fo.optString("seatNumber", ""),
                cabinClass = runCatching { CabinClass.valueOf(fo.optString("cabinClass", "ECONOMY")) }.getOrDefault(CabinClass.ECONOMY),
                originIata = fo.optString("originIata", ""),
                originName = fo.optString("originName", ""),
                originCountry = fo.optString("originCountry", ""),
                originContinent = fo.optString("originContinent", ""),
                originLat = if (fo.has("originLat")) fo.optDouble("originLat") else null,
                originLon = if (fo.has("originLon")) fo.optDouble("originLon") else null,
                originElevFt = fo.optInt("originElevFt", 0),
                destIata = fo.optString("destIata", ""),
                destName = fo.optString("destName", ""),
                destCountry = fo.optString("destCountry", ""),
                destContinent = fo.optString("destContinent", ""),
                destLat = if (fo.has("destLat")) fo.optDouble("destLat") else null,
                destLon = if (fo.has("destLon")) fo.optDouble("destLon") else null,
                destElevFt = fo.optInt("destElevFt", 0),
                startTimeMs = fo.optLong("startTimeMs", System.currentTimeMillis()),
                endTimeMs = if (fo.has("endTimeMs")) fo.optLong("endTimeMs") else null,
                scheduledDurationMin = fo.optInt("scheduledDurationMin", 0),
                distanceFlownM = fo.optDouble("distanceFlownM", 0.0),
                greatCircleDistanceM = fo.optDouble("greatCircleDistanceM", 0.0),
                maxAltitudeM = fo.optDouble("maxAltitudeM", 0.0),
                maxSpeedMps = fo.optDouble("maxSpeedMps", 0.0).toFloat(),
                avgSpeedMps = fo.optDouble("avgSpeedMps", 0.0).toFloat(),
                maxCabinAltitudeM = fo.optDouble("maxCabinAltitudeM", 0.0),
                minCabinPressureHpa = fo.optDouble("minCabinPressureHpa", 0.0),
                maxTurbulenceG = fo.optDouble("maxTurbulenceG", 1.0).toFloat(),
                minTurbulenceG = fo.optDouble("minTurbulenceG", 1.0).toFloat(),
                peakTakeoffG = fo.optDouble("peakTakeoffG", 0.0).toFloat(),
                peakLandingG = fo.optDouble("peakLandingG", 0.0).toFloat(),
                landingScore = if (fo.has("landingScore")) fo.optInt("landingScore") else null,
                cosmicDoseMicroSv = fo.optDouble("cosmicDoseMicroSv", 0.0),
                co2KgIcao = fo.optDouble("co2KgIcao", 0.0),
                co2eKgRfi = fo.optDouble("co2eKgRfi", 0.0),
                timezoneDeltaHours = fo.optDouble("timezoneDeltaHours", 0.0),
                isSimulated = fo.optBoolean("isSimulated", false),
                isManualLog = fo.optBoolean("isManualLog", false),
                isActive = false,
                pointCount = pts.size,
                notes = fo.optString("notes", "")
            )
            result.add(ImportedFlightBundle(flight, pts, notes))
        }
        return result
    }

    private fun importGeoJson(root: JSONObject, fallbackName: String): ImportedFlightBundle? {
        val features = root.optJSONArray("features") ?: return null
        val pts = ArrayList<FlightPointEntity>()
        val notes = ArrayList<FlightNoteEntity>()
        var title = fallbackName
        var origin = ""
        var dest = ""
        var aircraft = "A223"
        val now = System.currentTimeMillis()
        for (i in 0 until features.length()) {
            val f = features.optJSONObject(i) ?: continue
            val geom = f.optJSONObject("geometry") ?: continue
            val geomType = geom.optString("type")
            val props = f.optJSONObject("properties")
            if (geomType == "LineString") {
                if (props != null) {
                    title = props.optString("title", title)
                    origin = props.optString("origin", origin)
                    dest = props.optString("destination", dest)
                    aircraft = props.optString("aircraft", aircraft)
                }
                val coords = geom.optJSONArray("coordinates") ?: continue
                for (k in 0 until coords.length()) {
                    val c = coords.optJSONArray(k) ?: continue
                    if (c.length() < 2) continue
                    val lon = c.getDouble(0)
                    val lat = c.getDouble(1)
                    val alt = if (c.length() >= 3) c.getDouble(2) else 0.0
                    pts.add(
                        FlightPointEntity(
                            flightId = 0L,
                            timestampMs = now + k * 5000L,
                            lat = lat,
                            lon = lon,
                            altitudeM = alt,
                            speedMps = 0f,
                            bearingDeg = 0f,
                            verticalSpeedMps = 0f,
                            accuracyM = 10f,
                            cabinPressureHpa = null,
                            cabinAltitudeM = null,
                            verticalG = 1.0f,
                            phase = FlightPhase.CRUISE
                        )
                    )
                }
            } else if (geomType == "Point") {
                val c = geom.optJSONArray("coordinates") ?: continue
                if (c.length() < 2) continue
                val lon = c.getDouble(0)
                val lat = c.getDouble(1)
                val alt = if (c.length() >= 3) c.getDouble(2) else 0.0
                val ts = props?.optString("timestamp")?.let { parseIsoTime(it) } ?: now
                val cat = runCatching { FlightNoteCategory.valueOf(props?.optString("category", "LANDMARK") ?: "LANDMARK") }
                    .getOrDefault(FlightNoteCategory.LANDMARK)
                notes.add(
                    FlightNoteEntity(
                        flightId = 0L,
                        timestampMs = ts,
                        lat = lat,
                        lon = lon,
                        altitudeM = alt,
                        speedMps = 0f,
                        category = cat,
                        title = props?.optString("title", "Sighting") ?: "Sighting",
                        description = props?.optString("description", "") ?: "",
                        nearestCity = props?.optString("nearestCity", "") ?: ""
                    )
                )
            }
        }
        if (pts.isEmpty()) return null
        return buildBundleFromPoints(title, origin, dest, aircraft, pts, notes)
    }

    private fun importGpx(text: String, fallbackName: String): ImportedFlightBundle? {
        val nameRegex = Regex("<name>(.*?)</name>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val title = nameRegex.find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() } ?: fallbackName
        val latAttrRegex = Regex("""\blat=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val lonAttrRegex = Regex("""\blon=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val trkptRegex = Regex(
            """<trkpt\b([^>]*?)(?:/>|>(.*?)</trkpt>)""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        val wptRegex = Regex(
            """<wpt\b([^>]*?)(?:/>|>(.*?)</wpt>)""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        val eleRegex = Regex("<ele>([^<]+)</ele>", RegexOption.IGNORE_CASE)
        val timeRegex = Regex("<time>([^<]+)</time>", RegexOption.IGNORE_CASE)
        val descRegex = Regex("<desc>(.*?)</desc>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

        val pts = ArrayList<FlightPointEntity>()
        val fallbackStart = System.currentTimeMillis()
        var idx = 0
        for (m in trkptRegex.findAll(text)) {
            val attrs = m.groupValues[1]
            val lat = latAttrRegex.find(attrs)?.groupValues?.get(1)?.toDoubleOrNull() ?: continue
            val lon = lonAttrRegex.find(attrs)?.groupValues?.get(1)?.toDoubleOrNull() ?: continue
            val body = m.groupValues[2]
            val ele = eleRegex.find(body)?.groupValues?.get(1)?.trim()?.toDoubleOrNull() ?: 0.0
            val ts = timeRegex.find(body)?.groupValues?.get(1)?.trim()?.let { parseIsoTime(it) }
                ?: (fallbackStart + idx * 5000L)
            pts.add(
                FlightPointEntity(
                    flightId = 0L,
                    timestampMs = ts,
                    lat = lat,
                    lon = lon,
                    altitudeM = ele,
                    speedMps = 0f,
                    bearingDeg = 0f,
                    verticalSpeedMps = 0f,
                    accuracyM = 10f,
                    cabinPressureHpa = null,
                    cabinAltitudeM = null,
                    verticalG = 1.0f,
                    phase = FlightPhase.CRUISE
                )
            )
            idx++
        }

        val notes = ArrayList<FlightNoteEntity>()
        for (m in wptRegex.findAll(text)) {
            val attrs = m.groupValues[1]
            val lat = latAttrRegex.find(attrs)?.groupValues?.get(1)?.toDoubleOrNull() ?: continue
            val lon = lonAttrRegex.find(attrs)?.groupValues?.get(1)?.toDoubleOrNull() ?: continue
            val body = m.groupValues[2]
            val ele = eleRegex.find(body)?.groupValues?.get(1)?.trim()?.toDoubleOrNull() ?: 0.0
            val ts = timeRegex.find(body)?.groupValues?.get(1)?.trim()?.let { parseIsoTime(it) } ?: fallbackStart
            val wName = nameRegex.find(body)?.groupValues?.get(1)?.trim()?.ifBlank { "Waypoint" } ?: "Waypoint"
            val wDesc = descRegex.find(body)?.groupValues?.get(1)?.trim().orEmpty()
            notes.add(
                FlightNoteEntity(
                    flightId = 0L,
                    timestampMs = ts,
                    lat = lat,
                    lon = lon,
                    altitudeM = ele,
                    speedMps = 0f,
                    category = FlightNoteCategory.LANDMARK,
                    title = wName,
                    description = wDesc,
                    nearestCity = ""
                )
            )
        }

        if (pts.isEmpty()) return null
        return buildBundleFromPoints(title, "", "", "A223", pts, notes)
    }

    private fun importKml(text: String, fallbackName: String): ImportedFlightBundle? {
        val nameRegex = Regex("<name>(.*?)</name>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val title = nameRegex.find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() } ?: fallbackName
        val coordsRegex = Regex("<coordinates>(.*?)</coordinates>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val pts = ArrayList<FlightPointEntity>()
        val baseTs = System.currentTimeMillis()
        var idx = 0
        for (m in coordsRegex.findAll(text)) {
            val tokens = m.groupValues[1].trim().split(Regex("\\s+"))
            if (tokens.size < 2) continue
            for (tok in tokens) {
                val parts = tok.split(',')
                if (parts.size < 2) continue
                val lon = parts[0].toDoubleOrNull() ?: continue
                val lat = parts[1].toDoubleOrNull() ?: continue
                val alt = parts.getOrNull(2)?.toDoubleOrNull() ?: 0.0
                pts.add(
                    FlightPointEntity(
                        flightId = 0L,
                        timestampMs = baseTs + idx * 5000L,
                        lat = lat,
                        lon = lon,
                        altitudeM = alt,
                        speedMps = 0f,
                        bearingDeg = 0f,
                        verticalSpeedMps = 0f,
                        accuracyM = 10f,
                        cabinPressureHpa = null,
                        cabinAltitudeM = null,
                        verticalG = 1.0f,
                        phase = FlightPhase.CRUISE
                    )
                )
                idx++
            }
        }
        if (pts.isEmpty()) return null
        return buildBundleFromPoints(title, "", "", "A223", pts)
    }

    private fun importIgc(text: String, fallbackName: String): ImportedFlightBundle? {
        val pts = ArrayList<FlightPointEntity>()
        var baseDayMs = System.currentTimeMillis()
        var dayOffsetMs = 0L
        var lastRawTs = Long.MIN_VALUE
        var title = fallbackName
        var aircraftCode = "A223"
        val dateRegex = Regex("""(\d{6})""")
        val lines = text.lines()
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.startsWith("HFDTE")) {
                // Supports both legacy "HFDTE181226" and modern "HFDTEDATE:181226,01"
                val datePart = dateRegex.find(line.substring(5))?.groupValues?.get(1)
                if (datePart != null) {
                    val sdf = SimpleDateFormat("ddMMyy", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                    runCatching { baseDayMs = sdf.parse(datePart)?.time ?: baseDayMs }
                }
            } else if (line.startsWith("HFGTY") && line.contains(':')) {
                aircraftCode = line.substringAfter(':').trim().ifBlank { aircraftCode }
            } else if (line.startsWith("HFGID") && line.contains(':')) {
                title = line.substringAfter(':').trim().ifBlank { title }
            } else if (line.startsWith("B") && line.length >= 35) {
                val hh = line.substring(1, 3).toIntOrNull() ?: continue
                val mm = line.substring(3, 5).toIntOrNull() ?: continue
                val ss = line.substring(5, 7).toIntOrNull() ?: continue
                val latDeg = line.substring(7, 9).toIntOrNull() ?: continue
                val latMinTh = line.substring(9, 14).toIntOrNull() ?: continue
                val latSign = if (line[14] == 'S') -1.0 else 1.0
                val lonDeg = line.substring(15, 18).toIntOrNull() ?: continue
                val lonMinTh = line.substring(18, 23).toIntOrNull() ?: continue
                val lonSign = if (line[23] == 'W') -1.0 else 1.0
                val baroAlt = line.substring(25, 30).toIntOrNull()?.toDouble()
                val gnssAlt = line.substring(30, 35).toIntOrNull()?.toDouble() ?: baroAlt ?: 0.0

                val lat = latSign * (latDeg + latMinTh / 60_000.0)
                val lon = lonSign * (lonDeg + lonMinTh / 60_000.0)
                val secOfDayMs = (hh * 3600L + mm * 60L + ss) * 1000L
                // Handle UTC midnight rollover cleanly on overnight long-haul flights
                if (lastRawTs != Long.MIN_VALUE && secOfDayMs + 3_600_000L < lastRawTs) {
                    dayOffsetMs += 86_400_000L
                }
                lastRawTs = secOfDayMs
                val ts = baseDayMs + dayOffsetMs + secOfDayMs
                pts.add(
                    FlightPointEntity(
                        flightId = 0L,
                        timestampMs = ts,
                        lat = lat,
                        lon = lon,
                        altitudeM = gnssAlt,
                        speedMps = 0f,
                        bearingDeg = 0f,
                        verticalSpeedMps = 0f,
                        accuracyM = 10f,
                        cabinPressureHpa = null,
                        cabinAltitudeM = baroAlt,
                        verticalG = 1.0f,
                        phase = FlightPhase.CRUISE
                    )
                )
            }
        }
        if (pts.isEmpty()) return null
        return buildBundleFromPoints(title, "", "", aircraftCode, pts)
    }

    private fun buildBundleFromPoints(
        title: String,
        originIata: String,
        destIata: String,
        aircraftCode: String,
        rawPts: List<FlightPointEntity>,
        notes: List<FlightNoteEntity> = emptyList()
    ): ImportedFlightBundle {
        val enriched = ArrayList<FlightPointEntity>(rawPts.size)
        var totalDistM = 0.0
        var maxAlt = 0.0
        var maxSpd = 0f
        var cosmicMicroSv = 0.0

        for (i in rawPts.indices) {
            val cur = rawPts[i]
            var spd = cur.speedMps
            var brg = cur.bearingDeg
            var vsi = cur.verticalSpeedMps
            if (i > 0) {
                val prev = rawPts[i - 1]
                val d = AviationGeoMath.distanceMeters(prev.lat, prev.lon, cur.lat, cur.lon)
                totalDistM += d
                val dt = ((cur.timestampMs - prev.timestampMs) / 1000.0).coerceAtLeast(1.0)
                if (spd <= 0f) spd = (d / dt).toFloat().coerceIn(0f, 380f)
                brg = AviationGeoMath.initialBearingDeg(prev.lat, prev.lon, cur.lat, cur.lon).toFloat()
                vsi = ((cur.altitudeM - prev.altitudeM) / dt).toFloat()
                cosmicMicroSv += CosmicRadiationEngine.doseRateMicroSvPerHr(cur.lat, cur.lon, cur.altitudeM) * (dt / 3600.0)
            }
            if (cur.altitudeM > maxAlt) maxAlt = cur.altitudeM
            if (spd > maxSpd) maxSpd = spd
            enriched.add(cur.copy(speedMps = spd, bearingDeg = brg, verticalSpeedMps = vsi))
        }

        val first = enriched.first()
        val last = enriched.last()
        val gcDist = AviationGeoMath.distanceMeters(first.lat, first.lon, last.lat, last.lon)
        val durSec = ((last.timestampMs - first.timestampMs) / 1000.0).coerceAtLeast(1.0)
        val carbon = AviationCarbonEngine.calculate(
            greatCircleKm = maxOf(totalDistM, gcDist) / 1000.0,
            aircraft = AircraftCatalog.findByCode(aircraftCode),
            cabinClass = CabinClass.ECONOMY
        )

        val flight = FlightEntity(
            title = title,
            aircraftCode = aircraftCode,
            originIata = originIata,
            originLat = first.lat,
            originLon = first.lon,
            destIata = destIata,
            destLat = last.lat,
            destLon = last.lon,
            startTimeMs = first.timestampMs,
            endTimeMs = last.timestampMs,
            distanceFlownM = totalDistM,
            greatCircleDistanceM = gcDist,
            maxAltitudeM = maxAlt,
            maxSpeedMps = maxSpd,
            avgSpeedMps = (totalDistM / durSec).toFloat(),
            cosmicDoseMicroSv = cosmicMicroSv,
            co2KgIcao = carbon.co2KgIcaoDirect,
            co2eKgRfi = carbon.co2eKgRfi,
            pointCount = enriched.size
        )
        return ImportedFlightBundle(flight, enriched, notes)
    }

    private fun parseIsoTime(raw: String): Long? {
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX"
        )
        for (p in patterns) {
            runCatching {
                val sdf = SimpleDateFormat(p, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                return sdf.parse(raw)?.time
            }
        }
        return null
    }
}
