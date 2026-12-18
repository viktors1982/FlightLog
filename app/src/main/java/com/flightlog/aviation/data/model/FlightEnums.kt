package com.flightlog.aviation.data.model

enum class AppThemeMode {
    OLED_BLACK,
    DARK,
    LIGHT,
    SYSTEM
}

enum class FlightUnitSystem {
    AVIATION, // ft, kt, NM, fpm
    METRIC,   // m, km/h, km, m/s
    IMPERIAL  // ft, mph, mi, fpm
}

enum class CoordFormat {
    AVIATION_DM, // 56°55.4'N 023°58.3'E
    DMS,         // 56°55'24"N 23°58'18"E
    DD,          // 56.9233, 23.9717
    ARINC        // 57N024E
}

enum class MapProjectionMode {
    WORLD_FLAT_2D,
    PLANET_GLOBE_3D
}

enum class MapTileSource(val tileUrlTemplate: String?, val maxZoom: Int) {
    OFFLINE_VECTOR(null, 12),
    CARTO_DARK("https://a.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}.png", 10),
    OSM_STANDARD("https://tile.openstreetmap.org/{z}/{x}/{y}.png", 10),
    OPEN_TOPO("https://a.tile.opentopomap.org/{z}/{x}/{y}.png", 9)
}

enum class TrackColorMode {
    ALTITUDE,
    SPEED,
    PHASE,
    TURBULENCE,
    SOLID
}

enum class FlightPhase {
    PARKED,
    TAXI,
    TAKEOFF,
    CLIMB,
    CRUISE,
    DESCENT,
    APPROACH,
    LANDED
}

enum class CabinClass(val co2Multiplier: Double) {
    ECONOMY(1.0),
    PREMIUM_ECONOMY(1.5),
    BUSINESS(2.6),
    FIRST(4.0)
}

enum class TurbulenceLevel {
    SMOOTH,
    LIGHT,
    MODERATE,
    SEVERE
}

enum class FlightNoteCategory {
    LANDMARK,
    SUNSET,
    TURBULENCE,
    AURORA,
    WEATHER,
    CABIN,
    TAKEOFF,
    LANDING
}

enum class GnssConstellation {
    GPS,
    GALILEO,
    GLONASS,
    BEIDOU,
    QZSS,
    IRNSS,
    SBAS,
    UNKNOWN
}

enum class PositionSource {
    GNSS_LIVE,
    DEAD_RECKONING,
    SIMULATED,
    NONE
}

enum class SeatSide {
    LEFT_WINDOW,
    CENTER,
    RIGHT_WINDOW
}
