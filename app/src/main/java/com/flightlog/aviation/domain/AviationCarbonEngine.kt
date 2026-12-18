package com.flightlog.aviation.domain

import com.flightlog.aviation.data.model.AircraftProfile
import com.flightlog.aviation.data.model.CabinClass

data class AviationCarbonEstimate(
    val greatCircleKm: Double,
    val adjustedDistanceKm: Double,
    val fuelBurnPerPaxKg: Double,
    val fuelBurnPerPaxLiters: Double,
    val co2KgIcaoDirect: Double,
    val co2eKgRfi: Double,
    val rfiMultiplier: Double,
    val treesNeededPerYear: Double
)

/**
 * Aviation carbon footprint & Jet-A1 fuel burn calculator combining:
 * 1. ICAO Carbon Emissions Calculator (ICEC) methodology:
 *    - Great Circle Distance + ICAO stage-length detour uplift (+50 km <550km, +100 km 550-5500km, +125 km >5500km)
 *    - Aircraft fuel burn per km, passenger load factor (~82%), passenger-to-freight factor (~0.92 narrowbody / 0.82 widebody)
 *    - Jet-A1 stoichiometric emission factor: 3.16 kg CO2 per kg fuel burned
 *    - Cabin class seating-area multiplier (Economy 1.0x, Premium 1.5x, Business 2.6x, First 4.0x)
 * 2. Transparent Non-CO2 Climate Impact (RFI = 1.9x DEFRA/IPCC contrail/NOx multiplier) shown alongside ICAO direct CO2.
 */
object AviationCarbonEngine {
    const val JET_A1_CO2_PER_KG = 3.16
    const val JET_A1_DENSITY_KG_PER_L = 0.804
    const val DEFAULT_RFI_MULTIPLIER = 1.9
    private const val DEFAULT_LOAD_FACTOR = 0.82
    private const val KG_CO2_ABSORBED_PER_TREE_YEAR = 21.77

    fun icaoDetourUpliftKm(greatCircleKm: Double): Double = when {
        greatCircleKm <= 0.0 -> 0.0
        greatCircleKm < 550.0 -> 50.0
        greatCircleKm <= 5_500.0 -> 100.0
        else -> 125.0
    }

    fun calculate(
        greatCircleKm: Double,
        aircraft: AircraftProfile,
        cabinClass: CabinClass,
        rfiMultiplier: Double = DEFAULT_RFI_MULTIPLIER
    ): AviationCarbonEstimate {
        if (greatCircleKm <= 1.0) {
            return AviationCarbonEstimate(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, rfiMultiplier, 0.0)
        }
        val adjustedKm = greatCircleKm + icaoDetourUpliftKm(greatCircleKm)
        // LTO (Landing & Take-Off) cycle extra fuel burn proportional to aircraft size
        val ltoFuelKg = aircraft.fuelBurnKgPerKm * 120.0
        val totalFlightFuelKg = ltoFuelKg + adjustedKm * aircraft.fuelBurnKgPerKm

        // Passenger vs belly-cargo allocation (ICAO passenger-to-freight factor)
        val paxWeightFactor = if (aircraft.category == "Widebody" || aircraft.category == "Superjumbo") 0.82 else 0.94
        val occupiedSeats = (aircraft.typicalSeats * DEFAULT_LOAD_FACTOR).coerceAtLeast(1.0)

        val economyPaxFuelKg = (totalFlightFuelKg * paxWeightFactor) / occupiedSeats
        val paxFuelKg = economyPaxFuelKg * cabinClass.co2Multiplier
        val paxFuelLiters = paxFuelKg / JET_A1_DENSITY_KG_PER_L

        val co2Direct = paxFuelKg * JET_A1_CO2_PER_KG
        val co2Rfi = co2Direct * rfiMultiplier

        return AviationCarbonEstimate(
            greatCircleKm = greatCircleKm,
            adjustedDistanceKm = adjustedKm,
            fuelBurnPerPaxKg = paxFuelKg,
            fuelBurnPerPaxLiters = paxFuelLiters,
            co2KgIcaoDirect = co2Direct,
            co2eKgRfi = co2Rfi,
            rfiMultiplier = rfiMultiplier,
            treesNeededPerYear = co2Rfi / KG_CO2_ABSORBED_PER_TREE_YEAR
        )
    }
}
