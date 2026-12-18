package com.flightlog.aviation.domain

import com.flightlog.aviation.data.local.FlightEntity
import java.util.Calendar
import java.util.TimeZone

data class PassportCountItem(val label: String, val count: Int, val subtitle: String = "")

data class PassportRouteArc(
    val originIata: String,
    val destIata: String,
    val originLat: Double,
    val originLon: Double,
    val destLat: Double,
    val destLon: Double,
    val flightCount: Int
)

data class FlightPassportStats(
    val totalFlights: Int,
    val realFlights: Int,
    val simulatedFlights: Int,
    val totalDistanceKm: Double,
    val totalDistanceNm: Double,
    val totalDurationHours: Double,
    val earthCircumferences: Double,
    val pctDistanceToMoon: Double,
    val uniqueAirports: Int,
    val uniqueCountries: Int,
    val uniqueContinents: Int,
    val visitedContinents: List<String>,
    val totalCosmicDoseMilliSv: Double,
    val totalCo2TonnesIcao: Double,
    val totalCo2eTonnesRfi: Double,
    val topAirports: List<PassportCountItem>,
    val topRoutes: List<PassportCountItem>,
    val topAircraft: List<PassportCountItem>,
    val flightsByYear: List<Pair<Int, Int>>,
    val longestFlight: FlightEntity?,
    val shortestFlight: FlightEntity?,
    val highestFlight: FlightEntity?,
    val fastestFlight: FlightEntity?,
    val smoothestLanding: FlightEntity?,
    val routeArcs: List<PassportRouteArc>
)

object FlightPassportEngine {
    const val EARTH_CIRCUMFERENCE_KM = 40_075.017
    const val EARTH_TO_MOON_KM = 384_400.0

    fun compute(flights: List<FlightEntity>, includeSimulated: Boolean = false): FlightPassportStats {
        val realList = flights.filter { !it.isSimulated }
        val simList = flights.filter { it.isSimulated }
        val active = if (includeSimulated) flights else realList

        var distM = 0.0
        var durMs = 0L
        var cosmicMicroSv = 0.0
        var co2Icao = 0.0
        var co2Rfi = 0.0

        val airportCounts = HashMap<String, Int>()
        val airportNames = HashMap<String, String>()
        val countrySet = HashSet<String>()
        val continentSet = HashSet<String>()
        val routeCounts = HashMap<String, Int>()
        val aircraftCounts = HashMap<String, Int>()
        val yearCounts = HashMap<Int, Int>()
        val arcMap = HashMap<String, PassportRouteArc>()

        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))

        for (f in active) {
            val fDistM = if (f.distanceFlownM > 100.0) f.distanceFlownM else f.greatCircleDistanceM
            distM += fDistM
            val fDur = if (f.endTimeMs != null && f.endTimeMs > f.startTimeMs) {
                f.endTimeMs - f.startTimeMs
            } else {
                f.scheduledDurationMin * 60_000L
            }
            durMs += fDur.coerceAtLeast(0L)
            cosmicMicroSv += f.cosmicDoseMicroSv
            co2Icao += f.co2KgIcao
            co2Rfi += f.co2eKgRfi

            if (f.originIata.isNotBlank()) {
                airportCounts[f.originIata] = (airportCounts[f.originIata] ?: 0) + 1
                if (f.originName.isNotBlank()) airportNames[f.originIata] = f.originName
            }
            if (f.destIata.isNotBlank()) {
                airportCounts[f.destIata] = (airportCounts[f.destIata] ?: 0) + 1
                if (f.destName.isNotBlank()) airportNames[f.destIata] = f.destName
            }
            if (f.originCountry.isNotBlank() && f.originCountry != "--") countrySet.add(f.originCountry)
            if (f.destCountry.isNotBlank() && f.destCountry != "--") countrySet.add(f.destCountry)
            if (f.originContinent.isNotBlank() && f.originContinent != "--") continentSet.add(f.originContinent)
            if (f.destContinent.isNotBlank() && f.destContinent != "--") continentSet.add(f.destContinent)

            if (f.originIata.isNotBlank() && f.destIata.isNotBlank()) {
                val routeKey = listOf(f.originIata, f.destIata).sorted().joinToString(" ↔ ")
                routeCounts[routeKey] = (routeCounts[routeKey] ?: 0) + 1
                if (f.originLat != null && f.originLon != null && f.destLat != null && f.destLon != null) {
                    val existing = arcMap[routeKey]
                    arcMap[routeKey] = if (existing == null) {
                        PassportRouteArc(
                            originIata = f.originIata,
                            destIata = f.destIata,
                            originLat = f.originLat,
                            originLon = f.originLon,
                            destLat = f.destLat,
                            destLon = f.destLon,
                            flightCount = 1
                        )
                    } else {
                        existing.copy(flightCount = existing.flightCount + 1)
                    }
                }
            }

            if (f.aircraftCode.isNotBlank()) {
                aircraftCounts[f.aircraftCode] = (aircraftCounts[f.aircraftCode] ?: 0) + 1
            }

            cal.timeInMillis = f.startTimeMs
            val yr = cal.get(Calendar.YEAR)
            yearCounts[yr] = (yearCounts[yr] ?: 0) + 1
        }

        val totalKm = distM / 1000.0
        val totalNm = distM / AviationGeoMath.METERS_PER_NM

        val withDistance = active.filter { maxOf(it.distanceFlownM, it.greatCircleDistanceM) > 1000.0 }
        val longest = withDistance.maxByOrNull { maxOf(it.distanceFlownM, it.greatCircleDistanceM) }
        val shortest = withDistance.minByOrNull { maxOf(it.distanceFlownM, it.greatCircleDistanceM) }
        val highest = active.filter { it.maxAltitudeM > 100.0 }.maxByOrNull { it.maxAltitudeM }
        val fastest = active.filter { it.maxSpeedMps > 20f }.maxByOrNull { it.maxSpeedMps }
        val smoothest = active.filter { it.landingScore != null }.maxByOrNull { it.landingScore ?: 0 }

        return FlightPassportStats(
            totalFlights = active.size,
            realFlights = realList.size,
            simulatedFlights = simList.size,
            totalDistanceKm = totalKm,
            totalDistanceNm = totalNm,
            totalDurationHours = durMs / 3_600_000.0,
            earthCircumferences = totalKm / EARTH_CIRCUMFERENCE_KM,
            pctDistanceToMoon = (totalKm / EARTH_TO_MOON_KM) * 100.0,
            uniqueAirports = airportCounts.size,
            uniqueCountries = countrySet.size,
            uniqueContinents = continentSet.size,
            visitedContinents = continentSet.sorted(),
            totalCosmicDoseMilliSv = cosmicMicroSv / 1000.0,
            totalCo2TonnesIcao = co2Icao / 1000.0,
            totalCo2eTonnesRfi = co2Rfi / 1000.0,
            topAirports = airportCounts.entries
                .sortedByDescending { it.value }
                .take(6)
                .map { PassportCountItem(it.key, it.value, airportNames[it.key] ?: "") },
            topRoutes = routeCounts.entries
                .sortedByDescending { it.value }
                .take(6)
                .map { PassportCountItem(it.key, it.value) },
            topAircraft = aircraftCounts.entries
                .sortedByDescending { it.value }
                .take(6)
                .map { PassportCountItem(it.key, it.value, AircraftCatalog.findByCode(it.key).name) },
            flightsByYear = yearCounts.entries.sortedBy { it.key }.map { it.key to it.value },
            longestFlight = longest,
            shortestFlight = shortest,
            highestFlight = highest,
            fastestFlight = fastest,
            smoothestLanding = smoothest,
            routeArcs = arcMap.values.sortedByDescending { it.flightCount }
        )
    }
}
