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
        if (maxResults <= 0) return emptyList()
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
     * computes distance, bearing, diversion flight time, and pure-glide reachability using
     * height above the diversion airport's field elevation ((altM - fieldElevM) * L/D).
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
        if (maxResults <= 0) return emptyList()
        val diversionSpeedKts = (groundSpeedMps * AviationGeoMath.KTS_PER_MPS).coerceIn(220.0, 480.0)
        val safeGlideRatio = glideRatio.coerceAtLeast(0.0)
        val latBandDeg = 18.0
        // Any airport with |ap.lat - lat| > 18 deg is at least 18 * 111.195 km (~2,001.5 km) away,
        // so the fast path is mathematically exact iff the maxResults-th closest is <= 18 * 111 km.
        val guaranteedBandRadiusKm = latBandDeg * 111.0

        fun scoreAirport(ap: Airport): DiversionAirport {
            val distM = AviationGeoMath.distanceMeters(lat, lon, ap.lat, ap.lon)
            val distKm = distM / 1000.0
            val distNm = distM / AviationGeoMath.METERS_PER_NM
            val brg = AviationGeoMath.initialBearingDeg(lat, lon, ap.lat, ap.lon)
            val mins = ((distNm / diversionSpeedKts) * 60.0).roundToInt().coerceAtLeast(1)
            val fieldElevM = ap.elevationFt / AviationGeoMath.FEET_PER_METER
            val heightAboveAirportM = altitudeM - fieldElevM
            val glideRangeKm = if (heightAboveAirportM > 0.0) {
                (heightAboveAirportM * safeGlideRatio) / 1000.0
            } else {
                0.0
            }
            return DiversionAirport(
                airport = ap,
                distanceNm = distNm,
                distanceKm = distKm,
                bearingDeg = brg,
                estimatedMinutes = mins,
                withinGlideRange = heightAboveAirportM >= 0.0 && distKm <= glideRangeKm
            )
        }

        // Fast path: scan large & medium commercial airports within +/-18 deg latitude
        val scored = ArrayList<DiversionAirport>()
        for (ap in airports) {
            if (ap.tier > 2) continue
            if (abs(ap.lat - lat) > latBandDeg) continue
            scored.add(scoreAirport(ap))
        }
        if (scored.size >= maxResults) {
            val fastTop = scored.sortedBy { it.distanceKm }.take(maxResults)
            if (fastTop.last().distanceKm <= guaranteedBandRadiusKm) {
                return fastTop
            }
        }
        // Fallback for mid-ocean & polar ETOPS: include remaining tier 1-2 hubs globally so closer
        // hubs across the +/-18 deg band (e.g. HNL at 21.3N from 2N, 155W) are never skipped.
        for (ap in airports) {
            if (ap.tier > 2) continue
            if (abs(ap.lat - lat) <= latBandDeg) continue
            scored.add(scoreAirport(ap))
        }
        return scored.sortedBy { it.distanceKm }.take(maxResults)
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
