package com.flightlog.aviation.ui.passport

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.flightlog.aviation.R
import com.flightlog.aviation.data.local.FlightEntity
import com.flightlog.aviation.data.model.Airport
import com.flightlog.aviation.data.prefs.FlightSettings
import com.flightlog.aviation.domain.AircraftCatalog
import com.flightlog.aviation.domain.FlightPassportStats
import com.flightlog.aviation.domain.JetLagPlannerEngine
import com.flightlog.aviation.domain.TurbulenceAndLandingEngine
import com.flightlog.aviation.ui.cockpit.SectionCard
import com.flightlog.aviation.ui.cockpit.StatusBadge
import com.flightlog.aviation.ui.planner.AirportSearchDialog
import com.flightlog.aviation.ui.theme.FlightColors
import com.flightlog.aviation.util.FlightFormatUtils
import java.util.Locale

@Composable
fun PassportScreen(
    modifier: Modifier = Modifier,
    flights: List<FlightEntity>,
    stats: FlightPassportStats,
    includeSimulated: Boolean,
    settings: FlightSettings,
    worldLoaded: Boolean = true,
    searchAirports: (String) -> List<Airport>,
    findAirport: (String?) -> Airport?,
    onToggleIncludeSim: (Boolean) -> Unit,
    onOpenLogPastFlight: () -> Unit,
    onOpenFlightDetail: (Long) -> Unit
) {
    val units = settings.unitSystem
    var jlOrigin by remember { mutableStateOf(findAirport(settings.homeAirportIata)) }
    var jlDest by remember { mutableStateOf(findAirport("JFK")) }
    var jlPicker by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(worldLoaded, settings.homeAirportIata) {
        if (worldLoaded) {
            if (jlOrigin == null) jlOrigin = findAirport(settings.homeAirportIata)
            if (jlDest == null) jlDest = findAirport("JFK")
        }
    }

    if (jlPicker != null) {
        AirportSearchDialog(
            title = if (jlPicker == "O") stringResource(R.string.label_select_origin) else stringResource(R.string.label_select_dest),
            searchAirports = searchAirports,
            onSelect = { ap ->
                if (jlPicker == "O") jlOrigin = ap else jlDest = ap
                jlPicker = null
            },
            onDismiss = { jlPicker = null }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Passport Hero Card
        item(key = "passport_hero") {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.dp, FlightColors.Sky.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = stringResource(R.string.passport_hero_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "%.2f× Earth · %.1f%% to Moon",
                                    stats.earthCircumferences,
                                    stats.pctDistanceToMoon
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace,
                                color = FlightColors.Cyan
                            )
                        }
                        FilterChip(
                            selected = includeSimulated,
                            onClick = { onToggleIncludeSim(!includeSimulated) },
                            label = { Text(if (includeSimulated) "All (+Sim)" else "Real Only", style = MaterialTheme.typography.labelSmall) }
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        PassportBigStat(stats.totalFlights.toString(), stringResource(R.string.stat_flights), FlightColors.Sky)
                        PassportBigStat(
                            FlightFormatUtils.formatDistance(stats.totalDistanceKm * 1000.0, units),
                            stringResource(R.string.stat_distance),
                            FlightColors.Cyan
                        )
                        PassportBigStat(
                            String.format(Locale.US, "%.1fh", stats.totalDurationHours),
                            stringResource(R.string.stat_air_time),
                            FlightColors.Emerald
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        PassportBigStat(stats.uniqueAirports.toString(), stringResource(R.string.stat_airports), FlightColors.Amber)
                        PassportBigStat(stats.uniqueCountries.toString(), stringResource(R.string.stat_countries), FlightColors.Violet)
                        PassportBigStat("${stats.uniqueContinents}/7", stringResource(R.string.stat_continents), FlightColors.Sky)
                    }

                    Button(onClick = onOpenLogPastFlight, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.btn_log_past_flight), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // 2. Lifetime Cosmic Radiation & Environmental Ledger
        item(key = "passport_science") {
            SectionCard(
                icon = Icons.Filled.Science,
                title = stringResource(R.string.section_lifetime_science),
                accent = FlightColors.Violet
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text(stringResource(R.string.label_lifetime_cosmic), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = String.format(Locale.US, "%.3f mSv (%.1f%% of 1mSv/yr)", stats.totalCosmicDoseMilliSv, stats.totalCosmicDoseMilliSv * 100.0),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = FlightColors.Violet
                        )
                    }
                }
                Text(
                    text = if (settings.includeRfiInCarbon) {
                        String.format(
                            Locale.US,
                            "Carbon: %.2f t CO₂ (ICAO direct) · %.2f t CO₂e (RFI 1.9× contrail impact)",
                            stats.totalCo2TonnesIcao,
                            stats.totalCo2eTonnesRfi
                        )
                    } else {
                        String.format(Locale.US, "Carbon: %.2f t CO₂ (ICAO direct)", stats.totalCo2TonnesIcao)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 3. Personal Flight Records
        if (stats.totalFlights > 0) {
            item(key = "passport_records") {
                SectionCard(
                    icon = Icons.Filled.EmojiEvents,
                    title = stringResource(R.string.section_flight_records),
                    accent = FlightColors.Amber
                ) {
                    stats.longestFlight?.let { f ->
                        RecordRow(
                            stringResource(R.string.record_longest),
                            "${f.originIata}→${f.destIata}",
                            FlightFormatUtils.formatDistance(maxOf(f.distanceFlownM, f.greatCircleDistanceM), units)
                        )
                    }
                    stats.highestFlight?.let { f ->
                        RecordRow(
                            stringResource(R.string.record_highest),
                            "${f.originIata}→${f.destIata}",
                            FlightFormatUtils.formatAltitudeWithFl(f.maxAltitudeM, units)
                        )
                    }
                    stats.fastestFlight?.let { f ->
                        RecordRow(
                            stringResource(R.string.record_fastest),
                            "${f.originIata}→${f.destIata}",
                            FlightFormatUtils.formatSpeed(f.maxSpeedMps, units)
                        )
                    }
                    stats.smoothestLanding?.let { f ->
                        val sc = f.landingScore ?: 0
                        RecordRow(
                            stringResource(R.string.record_smoothest),
                            "${f.originIata}→${f.destIata}",
                            "$sc/100 ${TurbulenceAndLandingEngine.landingGradeLabel(sc)}"
                        )
                    }
                    if (stats.topAirports.isNotEmpty()) {
                        Text(
                            text = "Top Airports: " + stats.topAirports.take(4).joinToString(" · ") { "${it.label} (${it.count})" },
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = FlightColors.Sky
                        )
                    }
                    if (stats.topAircraft.isNotEmpty()) {
                        Text(
                            text = "Top Fleet: " + stats.topAircraft.take(4).joinToString(" · ") { "${it.label} (${it.count})" },
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 4. Interactive Jet Lag Circadian Shift Planner (for any two airports!)
        item(key = "jetlag_tool") {
            val oOff = jlOrigin?.approxUtcOffsetHours ?: 2.0
            val dOff = jlDest?.approxUtcOffsetHours ?: -5.0
            val plan = JetLagPlannerEngine.buildPlan(oOff, dOff)
            SectionCard(
                icon = Icons.Filled.Bedtime,
                title = stringResource(R.string.section_jetlag_planner),
                accent = FlightColors.Cyan
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { jlPicker = "O" }, modifier = Modifier.weight(1f)) {
                        Text("From: ${jlOrigin?.iata ?: "RIX"}", fontFamily = FontFamily.Monospace)
                    }
                    OutlinedButton(onClick = { jlPicker = "D" }, modifier = Modifier.weight(1f)) {
                        Text("To: ${jlDest?.iata ?: "JFK"}", fontFamily = FontFamily.Monospace)
                    }
                }
                Text(
                    text = "Shift: ${FlightFormatUtils.formatSignedOffsetHours(plan.timezoneShiftHours)} · ${plan.direction.name.replace('_', ' ')} · Recovery: ${plan.estimatedRecoveryDays} day(s)",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = if (plan.estimatedRecoveryDays >= 4) FlightColors.Amber else FlightColors.Emerald,
                    fontFamily = FontFamily.Monospace
                )
                Text("Seek Light: ${plan.lightSeekWindow}", style = MaterialTheme.typography.bodySmall)
                Text("Avoid Light: ${plan.lightAvoidWindow}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Melatonin: ${plan.melatoninGuidance}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Caffeine: ${plan.caffeineCutoffAdvice}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Short Trip: ${plan.shortTripAdvice}", style = MaterialTheme.typography.labelSmall, color = FlightColors.Sky)
            }
        }

        // 5. Flight Logbook History List
        item(key = "logbook_header") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.section_flight_logbook, flights.size),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Icon(Icons.Filled.Public, contentDescription = null, tint = FlightColors.Sky, modifier = Modifier.size(20.dp))
            }
        }

        if (flights.isEmpty()) {
            item(key = "empty_logbook") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text(
                        text = stringResource(R.string.empty_logbook_hint),
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(flights, key = { it.id }) { flight ->
                FlightLogbookRow(
                    flight = flight,
                    units = units,
                    onClick = { onOpenFlightDetail(flight.id) }
                )
            }
        }
    }
}

@Composable
private fun PassportBigStat(value: String, label: String, color: Color) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = color
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RecordRow(label: String, route: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("$label ($route)", style = MaterialTheme.typography.bodySmall)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = FlightColors.Amber)
    }
}

@Composable
private fun FlightLogbookRow(
    flight: FlightEntity,
    units: com.flightlog.aviation.data.model.FlightUnitSystem,
    onClick: () -> Unit
) {
    val distM = maxOf(flight.distanceFlownM, flight.greatCircleDistanceM)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Filled.Flight, contentDescription = null, tint = FlightColors.Sky, modifier = Modifier.size(24.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (flight.originIata.isNotBlank() && flight.destIata.isNotBlank()) {
                            "${flight.originIata} → ${flight.destIata}"
                        } else flight.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    if (flight.isSimulated) StatusBadge("SIM", FlightColors.Violet)
                    if (flight.isManualLog) StatusBadge("LOG", FlightColors.Amber)
                    if (flight.isActive) StatusBadge("LIVE", FlightColors.Emerald)
                }
                Text(
                    text = "${FlightFormatUtils.formatDateShort(flight.startTimeMs)} · ${flight.aircraftCode.ifBlank { AircraftCatalog.findByCode(null).code }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = FlightFormatUtils.formatDistance(distM, units),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = FlightColors.Cyan
                )
                Text(
                    text = "FL${(flight.maxAltitudeM * 3.28084 / 100.0).toInt()} · ${String.format(Locale.US, "%.0fµSv", flight.cosmicDoseMicroSv)}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
