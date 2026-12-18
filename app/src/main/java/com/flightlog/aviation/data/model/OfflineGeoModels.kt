package com.flightlog.aviation.data.model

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
    /** Approximate solar-longitude timezone offset in hours, refined for known regions */
    val approxUtcOffsetHours: Double
        get() = estimateUtcOffsetHours(countryCode, lon)

    companion object {
        fun estimateUtcOffsetHours(countryCode: String, lon: Double): Double = when (countryCode) {
            "LV", "EE", "LT", "FI", "GR", "RO", "BG", "UA", "IL", "EG", "ZA" -> 2.0
            "DE", "FR", "ES", "IT", "NL", "BE", "CH", "AT", "PL", "SE", "NO", "DK", "CZ", "HU", "HR", "SK", "SI" -> 1.0
            "GB", "IE", "PT", "IS", "MA" -> 0.0
            "TR", "SA", "QA", "KW", "KE" -> 3.0
            "AE", "OM", "GE", "AM", "AZ" -> 4.0
            "IN", "LK" -> 5.5
            "TH", "VN", "ID" -> 7.0
            "CN", "SG", "MY", "HK", "TW", "PH" -> 8.0
            "JP", "KR" -> 9.0
            "NZ" -> 12.0
            else -> kotlin.math.round(lon / 15.0).coerceIn(-12.0, 14.0)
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
