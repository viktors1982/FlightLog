package com.flightlog.aviation.data.repository

import android.content.Context
import com.flightlog.aviation.data.model.Airport
import com.flightlog.aviation.data.model.CountryPolygon
import com.flightlog.aviation.data.model.WorldCity
import com.flightlog.aviation.domain.WorldGeoAssetParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class OfflineWorldData(
    val countries: List<CountryPolygon> = emptyList(),
    val airports: List<Airport> = emptyList(),
    val cities: List<WorldCity> = emptyList(),
    val isLoaded: Boolean = false
)

class OfflineWorldRepository(private val context: Context) {
    private val loadMutex = Mutex()
    private val _worldData = MutableStateFlow(OfflineWorldData())
    val worldData: StateFlow<OfflineWorldData> = _worldData.asStateFlow()

    @Volatile
    private var airportByIata: Map<String, Airport> = emptyMap()

    suspend fun ensureLoaded(): OfflineWorldData {
        if (_worldData.value.isLoaded) return _worldData.value
        return loadMutex.withLock {
            if (_worldData.value.isLoaded) return@withLock _worldData.value
            val loaded = withContext(Dispatchers.IO) {
                val countries = runCatching {
                    context.assets.open("world_countries.json").bufferedReader(Charsets.UTF_8).use {
                        WorldGeoAssetParser.parseCountriesJson(it.readText())
                    }
                }.getOrDefault(emptyList())

                val airports = runCatching {
                    context.assets.open("world_airports.tsv").use {
                        WorldGeoAssetParser.parseAirportsTsv(it)
                    }
                }.getOrDefault(emptyList())

                val cities = runCatching {
                    context.assets.open("world_cities.tsv").use {
                        WorldGeoAssetParser.parseCitiesTsv(it)
                    }
                }.getOrDefault(emptyList())

                airportByIata = airports.associateBy { it.iata.uppercase() }
                OfflineWorldData(
                    countries = countries,
                    airports = airports,
                    cities = cities,
                    isLoaded = true
                )
            }
            _worldData.value = loaded
            loaded
        }
    }

    fun findAirportByIata(iata: String?): Airport? {
        if (iata.isNullOrBlank()) return null
        return airportByIata[iata.trim().uppercase()]
    }

    fun searchAirports(query: String, limit: Int = 25): List<Airport> {
        val list = _worldData.value.airports
        if (list.isEmpty()) return emptyList()
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            // Prioritize popular international hubs + Baltic airports when query is empty
            val featured = setOf("RIX", "LHR", "JFK", "FRA", "AMS", "CDG", "DXB", "HND", "IST", "TLL", "VNO", "HEL", "ARN", "OSL", "CPH", "SIN", "LAX", "SYD")
            return list.filter { it.iata in featured }.take(limit)
        }
        val exactIata = ArrayList<Airport>()
        val prefixMatch = ArrayList<Airport>()
        val containsMatch = ArrayList<Airport>()
        for (ap in list) {
            val iataL = ap.iata.lowercase()
            val icaoL = ap.icao.lowercase()
            val cityL = ap.city.lowercase()
            val nameL = ap.name.lowercase()
            when {
                iataL == q || icaoL == q -> exactIata.add(ap)
                iataL.startsWith(q) || icaoL.startsWith(q) || cityL.startsWith(q) -> prefixMatch.add(ap)
                cityL.contains(q) || nameL.contains(q) || ap.countryCode.lowercase() == q -> containsMatch.add(ap)
            }
        }
        return (exactIata + prefixMatch.sortedBy { it.tier } + containsMatch.sortedBy { it.tier }).take(limit)
    }
}
