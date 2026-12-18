package com.flightlog.aviation.ui.planner

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.flightlog.aviation.R
import com.flightlog.aviation.data.model.Airport
import com.flightlog.aviation.data.model.CabinClass
import com.flightlog.aviation.data.model.FlightNoteCategory
import com.flightlog.aviation.data.model.FlightUnitSystem
import com.flightlog.aviation.domain.AircraftCatalog
import com.flightlog.aviation.domain.AviationCarbonEngine
import com.flightlog.aviation.domain.AviationGeoMath
import com.flightlog.aviation.domain.CosmicRadiationEngine
import com.flightlog.aviation.domain.FlightSimulatorEngine
import com.flightlog.aviation.domain.JetLagPlannerEngine
import com.flightlog.aviation.domain.SimFlightPreset
import com.flightlog.aviation.ui.theme.FlightColors
import com.flightlog.aviation.util.FlightFormatUtils
import java.util.Locale

enum class PlanDialogMode {
    START_LIVE,
    START_SIM,
    LOG_PAST
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FlightPlanDialog(
    initialMode: PlanDialogMode,
    defaultOrigin: Airport?,
    defaultAircraftCode: String,
    defaultCabinClass: CabinClass,
    units: FlightUnitSystem,
    searchAirports: (String) -> List<Airport>,
    onDismiss: () -> Unit,
    onStartLive: (Airport?, Airport?, String, String, String, String, CabinClass) -> Unit,
    onStartSim: (Airport, Airport, String, String, CabinClass) -> Unit,
    onLogManual: (Airport, Airport, String, String, String, String, CabinClass, Long, String) -> Unit
) {
    var mode by remember { mutableStateOf(initialMode) }
    var origin by remember { mutableStateOf(defaultOrigin) }
    var destination by remember { mutableStateOf<Airport?>(null) }
    var flightNumber by remember { mutableStateOf("") }
    var airline by remember { mutableStateOf("") }
    var seat by remember { mutableStateOf("14A") }
    var aircraftCode by remember { mutableStateOf(defaultAircraftCode) }
    var cabinClass by remember { mutableStateOf(defaultCabinClass) }
    var notes by remember { mutableStateOf("") }

    var pickingFor by remember { mutableStateOf<String?>(null) } // "ORIGIN" or "DEST"

    if (pickingFor != null) {
        AirportSearchDialog(
            title = if (pickingFor == "ORIGIN") stringResource(R.string.label_select_origin) else stringResource(R.string.label_select_dest),
            searchAirports = searchAirports,
            onSelect = { ap ->
                if (pickingFor == "ORIGIN") origin = ap else destination = ap
                pickingFor = null
            },
            onDismiss = { pickingFor = null }
        )
        return
    }

    val aircraft = remember(aircraftCode) { AircraftCatalog.findByCode(aircraftCode) }
    val previewDistM = remember(origin, destination) {
        if (origin != null && destination != null) {
            AviationGeoMath.distanceMeters(origin!!.lat, origin!!.lon, destination!!.lat, destination!!.lon)
        } else 0.0
    }
    val previewCarbon = remember(previewDistM, aircraft, cabinClass) {
        if (previewDistM > 1000.0) {
            AviationCarbonEngine.calculate(previewDistM / 1000.0, aircraft, cabinClass)
        } else null
    }
    val previewRad = remember(origin, destination, aircraft) {
        if (origin != null && destination != null) {
            val altM = (aircraft.ceilingFt - 4_000).coerceAtLeast(10_000) / AviationGeoMath.FEET_PER_METER
            CosmicRadiationEngine.estimateRouteDose(
                origin!!.lat, origin!!.lon, destination!!.lat, destination!!.lon, altM, aircraft.cruiseSpeedKts
            )
        } else null
    }
    val previewJetLag = remember(origin, destination) {
        if (origin != null && destination != null) {
            JetLagPlannerEngine.buildPlan(origin!!.approxUtcOffsetHours, destination!!.approxUtcOffsetHours)
        } else null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = when (mode) {
                    PlanDialogMode.START_LIVE -> stringResource(R.string.title_plan_live_flight)
                    PlanDialogMode.START_SIM -> stringResource(R.string.title_simulate_flight)
                    PlanDialogMode.LOG_PAST -> stringResource(R.string.title_log_past_flight)
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = mode == PlanDialogMode.START_LIVE,
                        onClick = { mode = PlanDialogMode.START_LIVE },
                        label = { Text(stringResource(R.string.mode_live_gnss)) }
                    )
                    FilterChip(
                        selected = mode == PlanDialogMode.START_SIM,
                        onClick = { mode = PlanDialogMode.START_SIM },
                        label = { Text(stringResource(R.string.mode_simulate)) }
                    )
                    FilterChip(
                        selected = mode == PlanDialogMode.LOG_PAST,
                        onClick = { mode = PlanDialogMode.LOG_PAST },
                        label = { Text(stringResource(R.string.mode_log_past)) }
                    )
                }

                // Origin <-> Destination selector row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AirportSlotButton(
                        modifier = Modifier.weight(1f),
                        label = stringResource(R.string.label_from),
                        airport = origin,
                        onClick = { pickingFor = "ORIGIN" }
                    )
                    IconButton(onClick = {
                        val tmp = origin
                        origin = destination
                        destination = tmp
                    }) {
                        Icon(Icons.Filled.SwapHoriz, contentDescription = null, tint = FlightColors.Sky)
                    }
                    AirportSlotButton(
                        modifier = Modifier.weight(1f),
                        label = stringResource(R.string.label_to),
                        airport = destination,
                        onClick = { pickingFor = "DEST" }
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = flightNumber,
                        onValueChange = { flightNumber = it.take(10) },
                        label = { Text(stringResource(R.string.label_flight_no)) },
                        placeholder = { Text("BT651") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = seat,
                        onValueChange = { seat = it.take(6) },
                        label = { Text(stringResource(R.string.label_seat)) },
                        placeholder = { Text("14A") },
                        singleLine = true,
                        modifier = Modifier.weight(0.7f)
                    )
                }

                OutlinedTextField(
                    value = airline,
                    onValueChange = { airline = it.take(30) },
                    label = { Text(stringResource(R.string.label_airline_opt)) },
                    placeholder = { Text("airBaltic / Lufthansa") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Aircraft quick selector
                Text(stringResource(R.string.label_aircraft_type), style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (ac in listOf("A223", "A20N", "B38M", "B738", "A359", "B789", "B77W", "A388", "E295", "AT76")) {
                        FilterChip(
                            selected = aircraftCode == ac,
                            onClick = { aircraftCode = ac },
                            label = { Text(ac, fontFamily = FontFamily.Monospace) }
                        )
                    }
                }
                Text(
                    text = "${aircraft.name} · ${aircraft.cruiseSpeedKts} kt · Cabin ~${aircraft.typicalCabinAltFt} ft",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Cabin class
                Text(stringResource(R.string.label_cabin_class), style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CabinClass.entries.forEach { cc ->
                        FilterChip(
                            selected = cabinClass == cc,
                            onClick = { cabinClass = cc },
                            label = { Text(cc.name.replace('_', ' ')) }
                        )
                    }
                }

                if (mode == PlanDialogMode.LOG_PAST) {
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it.take(200) },
                        label = { Text(stringResource(R.string.label_notes_opt)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Instant Pre-Flight Intelligence Preview!
                if (previewDistM > 1000.0 && previewCarbon != null && previewRad != null && previewJetLag != null) {
                    val estSec = (previewDistM / (aircraft.cruiseSpeedKts / AviationGeoMath.KTS_PER_MPS)).toLong() + 1500L
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, FlightColors.Sky.copy(alpha = 0.4f))
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.label_preflight_briefing),
                                style = MaterialTheme.typography.labelMedium,
                                color = FlightColors.Sky,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "GC: ${FlightFormatUtils.formatDistance(previewDistM, units)} · Est: ${FlightFormatUtils.formatDurationSeconds(estSec)}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Cosmic: %.1f µSv · CO₂: %.0f kg (RFI %.0f kg)",
                                    previewRad.totalDoseMicroSv,
                                    previewCarbon.co2KgIcaoDirect,
                                    previewCarbon.co2eKgRfi
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "TZ: ${FlightFormatUtils.formatSignedOffsetHours(previewJetLag.timezoneShiftHours)} · Jet Lag Recovery: ${previewJetLag.estimatedRecoveryDays}d",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (previewJetLag.estimatedRecoveryDays >= 3) FlightColors.Amber else FlightColors.Emerald
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            val canConfirm = when (mode) {
                PlanDialogMode.START_LIVE -> true // Allows free-flight GNSS recording even without route!
                PlanDialogMode.START_SIM, PlanDialogMode.LOG_PAST -> origin != null && destination != null && origin!!.iata != destination!!.iata
            }
            Button(
                enabled = canConfirm,
                onClick = {
                    when (mode) {
                        PlanDialogMode.START_LIVE -> onStartLive(origin, destination, flightNumber, airline, aircraftCode, seat, cabinClass)
                        PlanDialogMode.START_SIM -> onStartSim(origin!!, destination!!, flightNumber, aircraftCode, cabinClass)
                        PlanDialogMode.LOG_PAST -> onLogManual(
                            origin!!, destination!!, flightNumber, airline, aircraftCode, seat, cabinClass, System.currentTimeMillis(), notes
                        )
                    }
                }
            ) {
                Icon(Icons.Filled.FlightTakeoff, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = when (mode) {
                        PlanDialogMode.START_LIVE -> stringResource(R.string.btn_start_flight)
                        PlanDialogMode.START_SIM -> stringResource(R.string.btn_start_sim)
                        PlanDialogMode.LOG_PAST -> stringResource(R.string.btn_save_passport)
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) }
        }
    )
}

@Composable
private fun AirportSlotButton(
    modifier: Modifier,
    label: String,
    airport: Airport?,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = airport?.iata ?: "---",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = if (airport != null) FlightColors.Sky else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = airport?.city?.ifBlank { airport.name } ?: stringResource(R.string.tap_to_choose),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        }
    }
}

@Composable
fun AirportSearchDialog(
    title: String,
    searchAirports: (String) -> List<Airport>,
    onSelect: (Airport) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val results = remember(query) { searchAirports(query) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    placeholder = { Text(stringResource(R.string.hint_search_airport)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                ) {
                    items(results, key = { it.iata }) { ap ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(ap) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = ap.iata,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = FlightColors.Sky
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${ap.city.ifBlank { ap.name }} (${ap.countryCode})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                Text(
                                    text = "${ap.icao} · ${ap.name}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_close)) }
        }
    )
}

@Composable
fun SimulatorPresetsDialog(
    onSelectPreset: (SimFlightPreset) -> Unit,
    onCustomRoute: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.title_sim_presets), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.desc_sim_presets),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlightSimulatorEngine.presets.forEach { preset ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectPreset(preset) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(preset.label, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "${preset.flightNumber} · ${AircraftCatalog.findByCode(preset.aircraftCode).name} · FL${preset.cruiseAltitudeFt / 100}",
                                style = MaterialTheme.typography.labelSmall,
                                color = FlightColors.Sky,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                OutlinedButton(onClick = onCustomRoute, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.btn_custom_sim_route))
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddSightingDialog(
    nearestCity: String,
    flightLevel: Int,
    onAdd: (FlightNoteCategory, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var category by remember { mutableStateOf(FlightNoteCategory.LANDMARK) }
    var title by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.title_log_sighting), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "FL$flightLevel · ${nearestCity.ifBlank { "Enroute" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = FlightColors.Cyan,
                    fontFamily = FontFamily.Monospace
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FlightNoteCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.name) }
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(60) },
                    label = { Text(stringResource(R.string.label_sighting_title)) },
                    placeholder = { Text("Alps / Golden Sunset / Aurora") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it.take(180) },
                    label = { Text(stringResource(R.string.label_notes_opt)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onAdd(category, title, desc) }) {
                Text(stringResource(R.string.btn_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) }
        }
    )
}
