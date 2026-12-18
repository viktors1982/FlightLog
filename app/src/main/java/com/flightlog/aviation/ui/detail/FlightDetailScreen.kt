package com.flightlog.aviation.ui.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.flightlog.aviation.R
import com.flightlog.aviation.data.local.FlightEntity
import com.flightlog.aviation.data.local.FlightNoteEntity
import com.flightlog.aviation.data.local.FlightPointEntity
import com.flightlog.aviation.data.model.Airport
import com.flightlog.aviation.data.model.MapProjectionMode
import com.flightlog.aviation.data.model.MapTileSource
import com.flightlog.aviation.data.model.TrackRenderSample
import com.flightlog.aviation.data.prefs.FlightSettings
import com.flightlog.aviation.data.repository.OfflineWorldData
import com.flightlog.aviation.domain.AircraftCatalog
import com.flightlog.aviation.domain.JetLagPlannerEngine
import com.flightlog.aviation.domain.TurbulenceAndLandingEngine
import com.flightlog.aviation.ui.cockpit.SectionCard
import com.flightlog.aviation.ui.components.FlightProfileChartCanvas
import com.flightlog.aviation.ui.components.WorldFlightMapCanvas
import com.flightlog.aviation.ui.theme.FlightColors
import com.flightlog.aviation.util.FlightFormatUtils
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FlightDetailScreen(
    flight: FlightEntity,
    points: List<FlightPointEntity>,
    notes: List<FlightNoteEntity>,
    worldData: OfflineWorldData,
    settings: FlightSettings,
    onBack: () -> Unit,
    onExport: (String) -> Unit,
    onDelete: () -> Unit
) {
    val units = settings.unitSystem
    var isPlaying by remember { mutableStateOf(false) }
    var playbackFrac by remember { mutableFloatStateOf(0f) }
    var playbackSpeed by remember { mutableIntStateOf(15) }
    var globeMode by remember { mutableStateOf(MapProjectionMode.PLANET_GLOBE_3D) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val renderSamples = remember(points) {
        points.map { TrackRenderSample(it.lat, it.lon, it.altitudeM, it.speedMps, it.verticalG, it.phase) }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.confirm_delete_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.confirm_delete_body, flight.title)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FlightColors.Coral,
                        contentColor = androidx.compose.ui.graphics.Color.White
                    )
                ) {
                    Text(stringResource(R.string.btn_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    LaunchedEffect(isPlaying, playbackSpeed, points.size) {
        while (isPlaying && points.size >= 2) {
            delay(50L)
            playbackFrac += 0.002f * (playbackSpeed / 10f)
            if (playbackFrac >= 1f) {
                playbackFrac = 1f
                isPlaying = false
            }
        }
    }

    val currentPt = remember(points, playbackFrac) {
        if (points.isEmpty()) null
        else points[(playbackFrac.coerceIn(0f, 1f) * (points.lastIndex)).roundToInt()]
    }

    val originAp = remember(flight) {
        if (flight.originLat != null && flight.originLon != null) {
            Airport(flight.originIata, "", flight.originName, flight.originName, flight.originCountry, flight.originContinent, flight.originLat, flight.originLon, flight.originElevFt)
        } else null
    }
    val destAp = remember(flight) {
        if (flight.destLat != null && flight.destLon != null) {
            Airport(flight.destIata, "", flight.destName, flight.destName, flight.destCountry, flight.destContinent, flight.destLat, flight.destLon, flight.destElevFt)
        } else null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(flight.title, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(
                            text = "${AircraftCatalog.displayName(flight.aircraftCode)} · ${FlightFormatUtils.formatDateShort(flight.startTimeMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.btn_back))
                    }
                },
                actions = {
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.btn_delete), tint = FlightColors.Coral)
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Interactive Planet Map / 3D Globe Flight Playback Window
            item(key = "detail_map") {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        WorldFlightMapCanvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(250.dp)
                                .clip(RoundedCornerShape(12.dp)),
                            countries = worldData.countries,
                            cities = worldData.cities,
                            airports = worldData.airports,
                            projectionMode = globeMode,
                            tileSource = MapTileSource.OFFLINE_VECTOR,
                            allowOnlineTiles = false,
                            tileCacheManager = null,
                            aircraftLat = currentPt?.lat ?: flight.originLat,
                            aircraftLon = currentPt?.lon ?: flight.originLon,
                            aircraftHeadingDeg = currentPt?.bearingDeg ?: 0f,
                            aircraftLabel = currentPt?.let { "FL${(it.altitudeM * 3.28084 / 100.0).toInt()}" } ?: "",
                            originAirport = originAp,
                            destinationAirport = destAp,
                            flownTrack = points.map { it.lat to it.lon },
                            trackSamples = renderSamples,
                            trackColorMode = settings.trackColorMode,
                            showTerminator = true,
                            showGraticule = true,
                            showCities = true,
                            showAirports = false,
                            followAircraft = isPlaying,
                            epochMs = currentPt?.timestampMs ?: flight.startTimeMs
                        )

                        // Playback Controls
                        if (points.size >= 2) {
                            Slider(
                                value = playbackFrac,
                                onValueChange = {
                                    isPlaying = false
                                    playbackFrac = it
                                }
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(onClick = {
                                        if (playbackFrac >= 0.99f) playbackFrac = 0f
                                        isPlaying = !isPlaying
                                    }) {
                                        Icon(if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (isPlaying) stringResource(R.string.btn_pause) else stringResource(R.string.btn_replay))
                                    }
                                    FilterChip(
                                        selected = globeMode == MapProjectionMode.PLANET_GLOBE_3D,
                                        onClick = {
                                            globeMode = if (globeMode == MapProjectionMode.PLANET_GLOBE_3D) {
                                                MapProjectionMode.WORLD_FLAT_2D
                                            } else MapProjectionMode.PLANET_GLOBE_3D
                                        },
                                        label = { Text(if (globeMode == MapProjectionMode.PLANET_GLOBE_3D) "3D" else "2D") }
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    for (sp in listOf(5, 15, 60)) {
                                        FilterChip(
                                            selected = playbackSpeed == sp,
                                            onClick = { playbackSpeed = sp },
                                            label = { Text("${sp}×", style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                            }
                            currentPt?.let { pt ->
                                Text(
                                    text = "${FlightFormatUtils.formatUtcClock(pt.timestampMs)} · ${FlightFormatUtils.formatAltitudeWithFl(pt.altitudeM, units)} · ${FlightFormatUtils.formatSpeed(pt.speedMps, units)} · ${pt.phase.name}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = FlightColors.Cyan
                                )
                            }
                        }
                    }
                }
            }

            // 2. Telemetry Profile Chart (Altitude / Cabin Altitude / Ground Speed)
            if (points.size >= 2) {
                item(key = "detail_chart") {
                    SectionCard(
                        icon = Icons.AutoMirrored.Filled.ShowChart,
                        title = stringResource(R.string.section_flight_profile),
                        accent = FlightColors.Cyan
                    ) {
                        FlightProfileChartCanvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp),
                            points = points,
                            playbackFraction = playbackFrac
                        )
                        Text(
                            text = "Cyan: True Altitude · Green: Cabin Baro Altitude · Amber: Ground Speed",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 3. Complete Aviation Telemetry & Science Breakdown
            item(key = "detail_stats") {
                val distM = maxOf(flight.distanceFlownM, flight.greatCircleDistanceM)
                val durMs = ((flight.endTimeMs ?: flight.startTimeMs) - flight.startTimeMs)
                    .takeIf { it > 60_000L } ?: (flight.scheduledDurationMin * 60_000L)
                val jl = JetLagPlannerEngine.buildPlan(0.0, flight.timezoneDeltaHours)

                SectionCard(
                    icon = Icons.Filled.Timeline,
                    title = stringResource(R.string.section_flight_dossier),
                    accent = FlightColors.Sky
                ) {
                    DossierLine("Distance", "${FlightFormatUtils.formatDistance(distM, units)} (GC ${FlightFormatUtils.formatDistance(flight.greatCircleDistanceM, units)})")
                    DossierLine("Duration", FlightFormatUtils.formatDurationMs(durMs))
                    DossierLine("Max Altitude", FlightFormatUtils.formatAltitudeWithFl(flight.maxAltitudeM, units))
                    DossierLine("Max / Avg Speed", "${FlightFormatUtils.formatSpeed(flight.maxSpeedMps, units)} / ${FlightFormatUtils.formatSpeed(flight.avgSpeedMps, units)}")
                    if (flight.maxCabinAltitudeM > 100.0) {
                        DossierLine("Peak Cabin Alt", "${FlightFormatUtils.formatAltitude(flight.maxCabinAltitudeM, units)} (min ${String.format(Locale.US, "%.1f", flight.minCabinPressureHpa)} hPa)")
                    }
                    DossierLine("G-Load Envelope", String.format(Locale.US, "%.2fg .. %.2fg", flight.minTurbulenceG, flight.maxTurbulenceG))
                    flight.landingScore?.let { sc ->
                        DossierLine("Landing Score", "$sc/100 (${TurbulenceAndLandingEngine.landingGradeLabel(sc)}, ${String.format(Locale.US, "%.2fg", flight.peakLandingG)})")
                    }
                    DossierLine("Cosmic Radiation", String.format(Locale.US, "%.1f µSv (%.1f dental X-rays)", flight.cosmicDoseMicroSv, flight.cosmicDoseMicroSv / 5.0))
                    val carbonText = if (settings.includeRfiInCarbon) {
                        String.format(Locale.US, "%.0f kg CO₂ (ICAO) · %.0f kg CO₂e (RFI 1.9×)", flight.co2KgIcao, flight.co2eKgRfi)
                    } else {
                        String.format(Locale.US, "%.0f kg CO₂ (ICAO direct)", flight.co2KgIcao)
                    }
                    DossierLine("Carbon Footprint", carbonText)
                    DossierLine("Timezone / Jet Lag", "${FlightFormatUtils.formatSignedOffsetHours(flight.timezoneDeltaHours)} · ${jl.estimatedRecoveryDays}d recovery")
                    if (flight.notes.isNotBlank()) {
                        Text(flight.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            // 4. Geotagged In-Flight Sightings
            if (notes.isNotEmpty()) {
                item(key = "detail_notes") {
                    SectionCard(
                        icon = Icons.Filled.Timeline,
                        title = stringResource(R.string.section_sightings, notes.size),
                        accent = FlightColors.Emerald
                    ) {
                        notes.forEach { n ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "[${n.category.name}] ${n.title} · FL${(n.altitudeM * 3.28084 / 100.0).toInt()}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${FlightFormatUtils.formatUtcClock(n.timestampMs)} · ${n.nearestCity} ${if (n.description.isNotBlank()) "· ${n.description}" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // 5. OLED Story Card & Universal Aviation Exports (GPX, 3D KML, GeoJSON, IGC, CSV, MD)
            item(key = "detail_exports") {
                SectionCard(
                    icon = Icons.Filled.Share,
                    title = stringResource(R.string.section_share_export),
                    accent = FlightColors.Amber
                ) {
                    Button(onClick = { onExport("PNG_CARD") }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.btn_share_story_card), fontWeight = FontWeight.SemiBold)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for ((fmt, label) in listOf(
                            "KML" to "3D KML (Google Earth)",
                            "GPX" to "GPX 1.1",
                            "IGC" to "FAI IGC",
                            "GEOJSON" to "GeoJSON",
                            "CSV" to "Telemetry CSV",
                            "MD" to "Markdown Dossier"
                        )) {
                            OutlinedButton(onClick = { onExport(fmt) }) {
                                Text(label, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DossierLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
    }
}
