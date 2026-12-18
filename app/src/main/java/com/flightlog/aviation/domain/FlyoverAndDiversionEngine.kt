package com.flightlog.aviation.domain

import com.flightlog.aviation.data.model.Airport
import com.flightlog.aviation.data.model.CountryPolygon
import com.flightlog.aviation.data.model.DiversionAirport
import com.flightlog.aviation.data.model.NearbyFeature
import com.flightlog.aviation.data.model.WorldCity
import kotlin.math.abs
import kotlin.math.roundToInt

data class FlyoverSummary(
    val countryName: String,
    val countryIso2: String,
    val nearbyCities: List<NearbyFeature>,
    val diversionAirports: List<DiversionAirport>
)

/**
 * 100% offline spatial discovery engine ("What's Below Me Right Now?" & ETOPS Diversion Radar).
 * Uses bundled Natural Earth country polygons, populated places, and OurAirports database.
 */
object FlyoverAndDiversionEngine {

    fun resolveCountry(lat: Double, lon: Double, countries: List<CountryPolygon>): Pair<String, String> {
        var bestMatch: CountryPolygon? = null
        var bestArea = Double.MAX_VALUE
        for (c in countries) {
            if (AviationGeoMath.pointInCountry(lat, lon, c)) {
                // Prefer smaller enclosing bounding box so enclaves (e.g. Lesotho inside South Africa) resolve accurately
                val area = (c.maxLat - c.minLat).toDouble() * (c.maxLon - c.minLon).toDouble()
                if (area < bestArea) {
                    bestArea = area
                    bestMatch = c
                }
            }
        }
        return bestMatch?.let { it.name to it.iso2 } ?: ("International Waters" to "INT")
    }

    fun findNearbyCities(
        lat: Double,
        lon: Double,
        headingDeg: Double,
        cities: List<WorldCity>,
        maxResults: Int = 5,
        maxRadiusKm: Double = 450.0
    ): List<NearbyFeature> {
        val candidates = ArrayList<NearbyFeature>()
        val maxLatDelta = (maxRadiusKm / 111.0) + 1.5
        for (city in cities) {
            if (abs(city.lat - lat) > maxLatDelta) continue
            val distKm = AviationGeoMath.distanceKm(lat, lon, city.lat, city.lon)
            if (distKm <= maxRadiusKm) {
                val brg = AviationGeoMath.initialBearingDeg(lat, lon, city.lat, city.lon)
                val (clock, side) = AviationGeoMath.relativeClockAndSide(brg, headingDeg)
                candidates.add(
                    NearbyFeature(
                        name = city.name,
                        subtitle = city.country,
                        lat = city.lat,
                        lon = city.lon,
                        distanceKm = distKm,
                        bearingDeg = brg,
                        relativeClockHour = clock,
                        windowSide = side,
                        extraTag = city.countryCode
                    )
                )
            }
        }
        return candidates.sortedBy { it.distanceKm }.take(maxResults)
    }

    /**
     * Emergency Diversion & ETOPS Radar: finds the nearest major commercial airports (tier 1 & 2),
     * computes distance, bearing, diversion flight time, and pure-glide reachability (altitude * L/D).
     */
    fun findNearestDiversionAirports(
        lat: Double,
        lon: Double,
        altitudeM: Double,
        groundSpeedMps: Float,
        glideRatio: Double,
        airports: List<Airport>,
        maxResults: Int = 5
    ): List<DiversionAirport> {
        val glideRangeKm = (altitudeM.coerceAtLeast(0.0) * glideRatio) / 1000.0
        val diversionSpeedKts = (groundSpeedMps * AviationGeoMath.KTS_PER_MPS).coerceIn(220.0, 480.0)

        // Prefer large & medium commercial airports
        val scored = ArrayList<DiversionAirport>()
        for (ap in airports) {
            if (ap.tier > 2) continue
            if (abs(ap.lat - lat) > 18.0) continue
            val distM = AviationGeoMath.distanceMeters(lat, lon, ap.lat, ap.lon)
            val distKm = distM / 1000.0
            val distNm = distM / AviationGeoMath.METERS_PER_NM
            val brg = AviationGeoMath.initialBearingDeg(lat, lon, ap.lat, ap.lon)
            val mins = ((distNm / diversionSpeedKts) * 60.0).roundToInt().coerceAtLeast(1)
            scored.add(
                DiversionAirport(
                    airport = ap,
                    distanceNm = distNm,
                    distanceKm = distKm,
                    bearingDeg = brg,
                    estimatedMinutes = mins,
                    withinGlideRange = distKm <= glideRangeKm
                )
            )
        }
        if (scored.size >= maxResults) {
            return scored.sortedBy { it.distanceKm }.take(maxResults)
        }
        // Fallback for mid-ocean & polar ETOPS: search all tier 1-2 hubs globally so we always return maxResults nearest
        return airports
            .asSequence()
            .filter { it.tier <= 2 }
            .map { ap ->
                val distM = AviationGeoMath.distanceMeters(lat, lon, ap.lat, ap.lon)
                val distKm = distM / 1000.0
                val distNm = distM / AviationGeoMath.METERS_PER_NM
                DiversionAirport(
                    airport = ap,
                    distanceNm = distNm,
                    distanceKm = distKm,
                    bearingDeg = AviationGeoMath.initialBearingDeg(lat, lon, ap.lat, ap.lon),
                    estimatedMinutes = ((distNm / diversionSpeedKts) * 60.0).roundToInt().coerceAtLeast(1),
                    withinGlideRange = distKm <= glideRangeKm
                )
            }
            .sortedBy { it.distanceKm }
            .take(maxResults)
            .toList()
    }

    fun analyze(
        lat: Double,
        lon: Double,
        altitudeM: Double,
        groundSpeedMps: Float,
        headingDeg: Double,
        glideRatio: Double,
        countries: List<CountryPolygon>,
        cities: List<WorldCity>,
        airports: List<Airport>
    ): FlyoverSummary {
        val (countryName, iso2) = resolveCountry(lat, lon, countries)
        val nearby = findNearbyCities(lat, lon, headingDeg, cities)
        val diversions = findNearestDiversionAirports(lat, lon, altitudeM, groundSpeedMps, glideRatio, airports)
        return FlyoverSummary(countryName, iso2, nearby, diversions)
    }
}
