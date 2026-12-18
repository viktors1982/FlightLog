package com.flightlog.aviation.domain

import com.flightlog.aviation.data.model.Airport
import com.flightlog.aviation.data.model.CountryPolygon
import com.flightlog.aviation.data.model.WorldCity
import org.json.JSONArray
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

object WorldGeoAssetParser {

    fun parseCountriesJson(jsonText: String): List<CountryPolygon> {
        val arr = JSONArray(jsonText)
        val out = ArrayList<CountryPolygon>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val name = obj.optString("n", "Unknown")
            val iso2 = obj.optString("c", "--")
            val continent = obj.optString("r", "Other")
            val b = obj.getJSONArray("b")
            val minLat = b.getDouble(0).toFloat()
            val maxLat = b.getDouble(1).toFloat()
            val minLon = b.getDouble(2).toFloat()
            val maxLon = b.getDouble(3).toFloat()
            val pArr = obj.getJSONArray("p")
            val rings = ArrayList<FloatArray>(pArr.length())
            for (r in 0 until pArr.length()) {
                val coords = pArr.getJSONArray(r)
                val fa = FloatArray(coords.length())
                for (k in 0 until coords.length()) {
                    fa[k] = coords.getDouble(k).toFloat()
                }
                if (fa.size >= 6) rings.add(fa)
            }
            if (rings.isNotEmpty()) {
                out.add(CountryPolygon(name, iso2, continent, minLat, maxLat, minLon, maxLon, rings))
            }
        }
        return out
    }

    fun parseAirportsTsv(stream: InputStream): List<Airport> {
        val out = ArrayList<Airport>(5500)
        BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).useLines { lines ->
            for (line in lines) {
                if (line.isBlank()) continue
                val parts = line.split('\t')
                if (parts.size < 9) continue
                val lat = parts[6].toDoubleOrNull() ?: continue
                val lon = parts[7].toDoubleOrNull() ?: continue
                val elev = parts[8].toIntOrNull() ?: 0
                val tier = parts.getOrNull(9)?.toIntOrNull() ?: 2
                out.add(
                    Airport(
                        iata = parts[0],
                        icao = parts[1],
                        name = parts[2],
                        city = parts[3],
                        countryCode = parts[4],
                        continentCode = parts[5],
                        lat = lat,
                        lon = lon,
                        elevationFt = elev,
                        tier = tier
                    )
                )
            }
        }
        return out
    }

    fun parseCitiesTsv(stream: InputStream): List<WorldCity> {
        val out = ArrayList<WorldCity>(300)
        BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).useLines { lines ->
            for (line in lines) {
                if (line.isBlank()) continue
                val parts = line.split('\t')
                if (parts.size < 6) continue
                val lat = parts[3].toDoubleOrNull() ?: continue
                val lon = parts[4].toDoubleOrNull() ?: continue
                val pop = parts[5].toIntOrNull() ?: 0
                out.add(
                    WorldCity(
                        name = parts[0],
                        country = parts[1],
                        countryCode = parts[2],
                        lat = lat,
                        lon = lon,
                        population = pop
                    )
                )
            }
        }
        return out
    }
}
