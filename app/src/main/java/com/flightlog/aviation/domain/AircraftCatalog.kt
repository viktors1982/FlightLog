package com.flightlog.aviation.domain

import com.flightlog.aviation.data.model.AircraftProfile

object AircraftCatalog {
    val all: List<AircraftProfile> = listOf(
        AircraftProfile("A223", "Airbus A220-300", "Airbus", "Narrowbody", 447, 0.78, 41_000, 7_200, 2.35, 145, 17.5),
        AircraftProfile("A221", "Airbus A220-100", "Airbus", "Narrowbody", 447, 0.78, 41_000, 7_200, 2.15, 120, 17.5),
        AircraftProfile("A20N", "Airbus A320neo", "Airbus", "Narrowbody", 454, 0.78, 39_800, 7_600, 2.45, 180, 17.0),
        AircraftProfile("A21N", "Airbus A321neo / XLR", "Airbus", "Narrowbody", 455, 0.78, 39_800, 7_600, 2.75, 220, 17.2),
        AircraftProfile("A320", "Airbus A320-200", "Airbus", "Narrowbody", 450, 0.78, 39_100, 7_800, 2.85, 174, 17.0),
        AircraftProfile("A319", "Airbus A319", "Airbus", "Narrowbody", 447, 0.78, 39_100, 7_800, 2.65, 144, 16.8),
        AircraftProfile("A339", "Airbus A330-900neo", "Airbus", "Widebody", 475, 0.82, 41_450, 7_000, 5.40, 290, 19.0),
        AircraftProfile("A333", "Airbus A330-300", "Airbus", "Widebody", 470, 0.82, 41_100, 7_500, 6.10, 290, 18.5),
        AircraftProfile("A359", "Airbus A350-900", "Airbus", "Widebody", 488, 0.85, 43_100, 6_000, 5.80, 325, 20.0),
        AircraftProfile("A35K", "Airbus A350-1000", "Airbus", "Widebody", 490, 0.85, 43_100, 6_000, 6.45, 366, 20.0),
        AircraftProfile("A388", "Airbus A380-800", "Airbus", "Superjumbo", 490, 0.85, 43_000, 6_500, 11.80, 525, 20.0),
        AircraftProfile("B38M", "Boeing 737 MAX 8", "Boeing", "Narrowbody", 453, 0.79, 41_000, 7_500, 2.48, 178, 17.2),
        AircraftProfile("B738", "Boeing 737-800", "Boeing", "Narrowbody", 450, 0.785, 41_000, 7_900, 2.90, 186, 17.0),
        AircraftProfile("B739", "Boeing 737-900ER", "Boeing", "Narrowbody", 452, 0.79, 41_000, 7_900, 3.05, 195, 17.0),
        AircraftProfile("B748", "Boeing 747-8I", "Boeing", "Widebody", 493, 0.855, 43_100, 6_800, 9.90, 410, 18.0),
        AircraftProfile("B752", "Boeing 757-200", "Boeing", "Narrowbody", 460, 0.80, 42_000, 7_800, 3.85, 200, 18.0),
        AircraftProfile("B763", "Boeing 767-300ER", "Boeing", "Widebody", 465, 0.80, 43_100, 7_600, 5.10, 240, 18.0),
        AircraftProfile("B77W", "Boeing 777-300ER", "Boeing", "Widebody", 490, 0.84, 43_100, 7_200, 7.60, 365, 19.3),
        AircraftProfile("B788", "Boeing 787-8 Dreamliner", "Boeing", "Widebody", 488, 0.85, 43_100, 6_000, 4.95, 248, 21.0),
        AircraftProfile("B789", "Boeing 787-9 Dreamliner", "Boeing", "Widebody", 490, 0.85, 43_100, 6_000, 5.45, 290, 21.0),
        AircraftProfile("E295", "Embraer E195-E2", "Embraer", "Regional Jet", 445, 0.78, 41_000, 7_400, 2.10, 132, 16.5),
        AircraftProfile("E190", "Embraer E190", "Embraer", "Regional Jet", 440, 0.78, 41_000, 7_600, 2.25, 100, 16.0),
        AircraftProfile("CRJ9", "Bombardier CRJ-900", "Bombardier", "Regional Jet", 445, 0.78, 41_000, 7_800, 1.95, 90, 15.5),
        AircraftProfile("AT76", "ATR 72-600", "ATR", "Turboprop", 275, 0.45, 25_000, 7_500, 1.35, 72, 15.0),
        AircraftProfile("DH8D", "De Havilland Dash 8 Q400", "De Havilland", "Turboprop", 350, 0.56, 27_000, 7_600, 1.65, 78, 15.5),
        AircraftProfile("C172", "Cessna 172 Skyhawk", "Cessna", "General Aviation", 122, 0.19, 14_000, 10_000, 0.15, 4, 9.0)
    )

    fun findByCodeOrNull(code: String?): AircraftProfile? =
        if (code.isNullOrBlank()) null else all.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) }

    fun findByCode(code: String?): AircraftProfile =
        findByCodeOrNull(code) ?: all.first()

    /** Returns full aircraft name when in catalog, or preserves unknown ICAO code verbatim */
    fun displayName(code: String?): String {
        val trimmed = code?.trim().orEmpty()
        if (trimmed.isEmpty()) return all.first().name
        return findByCodeOrNull(trimmed)?.name ?: trimmed.uppercase()
    }
}
