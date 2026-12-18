package com.flightlog.aviation.data.model

import java.time.Instant
import java.time.ZoneId

data class Airport(
    val iata: String,
    val icao: String,
    val name: String,
    val city: String,
    val countryCode: String,
    val continentCode: String,
    val lat: Double,
    val lon: Double,
    val elevationFt: Int,
    val tier: Int = 2
) {
    /** DST-aware UTC offset in hours using Android/JVM offline ICU ZoneId rules with solar-longitude fallback */
    val approxUtcOffsetHours: Double
        get() = estimateUtcOffsetHours(countryCode, lon)

    fun utcOffsetHoursAt(epochMs: Long): Double = estimateUtcOffsetHours(countryCode, lon, epochMs)

    companion object {
        private val SINGLE_ZONE_COUNTRIES: Map<String, String> = mapOf(
            "LV" to "Europe/Riga",
            "EE" to "Europe/Tallinn",
            "LT" to "Europe/Vilnius",
            "FI" to "Europe/Helsinki",
            "GR" to "Europe/Athens",
            "RO" to "Europe/Bucharest",
            "BG" to "Europe/Sofia",
            "UA" to "Europe/Kyiv",
            "IL" to "Asia/Jerusalem",
            "EG" to "Africa/Cairo",
            "ZA" to "Africa/Johannesburg",
            "DE" to "Europe/Berlin",
            "FR" to "Europe/Paris",
            "IT" to "Europe/Rome",
            "NL" to "Europe/Amsterdam",
            "BE" to "Europe/Brussels",
            "CH" to "Europe/Zurich",
            "AT" to "Europe/Vienna",
            "PL" to "Europe/Warsaw",
            "SE" to "Europe/Stockholm",
            "NO" to "Europe/Oslo",
            "DK" to "Europe/Copenhagen",
            "CZ" to "Europe/Prague",
            "HU" to "Europe/Budapest",
            "HR" to "Europe/Zagreb",
            "SK" to "Europe/Bratislava",
            "SI" to "Europe/Ljubljana",
            "GB" to "Europe/London",
            "IE" to "Europe/Dublin",
            "IS" to "Atlantic/Reykjavik",
            "MA" to "Africa/Casablanca",
            "TR" to "Europe/Istanbul",
            "SA" to "Asia/Riyadh",
            "QA" to "Asia/Qatar",
            "KW" to "Asia/Kuwait",
            "KE" to "Africa/Nairobi",
            "AE" to "Asia/Dubai",
            "OM" to "Asia/Muscat",
            "GE" to "Asia/Tbilisi",
            "AM" to "Asia/Yerevan",
            "AZ" to "Asia/Baku",
            "IR" to "Asia/Tehran",
            "IN" to "Asia/Kolkata",
            "LK" to "Asia/Colombo",
            "NP" to "Asia/Kathmandu",
            "TH" to "Asia/Bangkok",
            "VN" to "Asia/Ho_Chi_Minh",
            "CN" to "Asia/Shanghai",
            "SG" to "Asia/Singapore",
            "MY" to "Asia/Kuala_Lumpur",
            "HK" to "Asia/Hong_Kong",
            "TW" to "Asia/Taipei",
            "PH" to "Asia/Manila",
            "JP" to "Asia/Tokyo",
            "KR" to "Asia/Seoul",
            "NZ" to "Pacific/Auckland",
            "AR" to "America/Argentina/Buenos_Aires",
            "CL" to "America/Santiago",
            "CO" to "America/Bogota",
            "PE" to "America/Lima"
        )

        fun resolveZoneId(countryCode: String, lon: Double): String? {
            SINGLE_ZONE_COUNTRIES[countryCode]?.let { return it }
            return when (countryCode) {
                "ES" -> if (lon < -10.0) "Atlantic/Canary" else "Europe/Madrid"
                "PT" -> if (lon < -20.0) "Atlantic/Azores" else "Europe/Lisbon"
                "US" -> when {
                    lon < -145.0 -> "Pacific/Honolulu"
                    lon < -128.0 -> "America/Anchorage"
                    lon < -114.5 -> "America/Los_Angeles"
                    lon < -102.0 -> "America/Denver"
                    lon < -86.0 -> "America/Chicago"
                    else -> "America/New_York"
                }
                "CA" -> when {
                    lon < -119.0 -> "America/Vancouver"
                    lon < -102.0 -> "America/Edmonton"
                    lon < -90.0 -> "America/Winnipeg"
                    lon < -67.0 -> "America/Toronto"
                    else -> "America/Halifax"
                }
                "AU" -> when {
                    lon < 129.0 -> "Australia/Perth"
                    lon < 141.0 -> "Australia/Adelaide"
                    else -> "Australia/Sydney"
                }
                "ID" -> when {
                    lon < 115.0 -> "Asia/Jakarta"
                    lon < 128.0 -> "Asia/Makassar"
                    else -> "Asia/Jayapura"
                }
                "MX" -> when {
                    lon < -110.0 -> "America/Tijuana"
                    else -> "America/Mexico_City"
                }
                "BR" -> when {
                    lon < -60.0 -> "America/Manaus"
                    else -> "America/Sao_Paulo"
                }
                else -> null
            }
        }

        fun estimateUtcOffsetHours(
            countryCode: String,
            lon: Double,
            epochMs: Long = System.currentTimeMillis()
        ): Double {
            val zoneName = resolveZoneId(countryCode, lon)
            if (zoneName != null) {
                val offsetSec = runCatching {
                    ZoneId.of(zoneName).rules.getOffset(Instant.ofEpochMilli(epochMs)).totalSeconds
                }.getOrNull()
                if (offsetSec != null) {
                    return offsetSec / 3600.0
                }
            }
            return kotlin.math.round(lon / 15.0).coerceIn(-12.0, 14.0)
        }
    }
}

data class WorldCity(
    val name: String,
    val country: String,
    val countryCode: String,
    val lat: Double,
    val lon: Double,
    val population: Int
)

data class CountryPolygon(
    val name: String,
    val iso2: String,
    val continent: String,
    val minLat: Float,
    val maxLat: Float,
    val minLon: Float,
    val maxLon: Float,
    /** Each FloatArray holds interleaved [lon0, lat0, lon1, lat1, ...] */
    val rings: List<FloatArray>
)

data class AircraftProfile(
    val code: String,
    val name: String,
    val manufacturer: String,
    val category: String,
    val cruiseSpeedKts: Int,
    val cruiseMach: Double,
    val ceilingFt: Int,
    val typicalCabinAltFt: Int,
    val fuelBurnKgPerKm: Double,
    val typicalSeats: Int,
    val glideRatio: Double = 17.0
)
