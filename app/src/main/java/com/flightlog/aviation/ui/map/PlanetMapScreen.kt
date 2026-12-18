package com.flightlog.aviation.ui.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.NightlightRound
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.flightlog.aviation.data.map.MapTileCacheManager
import com.flightlog.aviation.data.model.LiveFlightTelemetry
import com.flightlog.aviation.data.model.MapProjectionMode
import com.flightlog.aviation.data.model.MapTileSource
import com.flightlog.aviation.data.prefs.FlightSettings
import com.flightlog.aviation.data.repository.OfflineWorldData
import com.flightlog.aviation.domain.PassportRouteArc
import com.flightlog.aviation.ui.components.WorldFlightMapCanvas
import com.flightlog.aviation.ui.theme.FlightColors
import com.flightlog.aviation.util.FlightFormatUtils
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanetMapScreen(
    modifier: Modifier = Modifier,
    telemetry: LiveFlightTelemetry,
    worldData: OfflineWorldData,
    settings: FlightSettings,
    passportArcs: List<PassportRouteArc>,
    tileCacheManager: MapTileCacheManager,
    prefetchStatus: String?,
    onSetProjection: (MapProjectionMode) -> Unit,
    onSetTileSource: (MapTileSource) -> Unit,
    onToggleTerminator: (Boolean) -> Unit,
    onToggleCities: (Boolean) -> Unit,
    onToggleAirports: (Boolean) -> Unit,
    onTogglePassportArcs: (Boolean) -> Unit,
    onPrefetchCorridor: () -> Unit
) {
    var followAircraft by remember { mutableStateOf(true) }
    var recenterNonce by remember { mutableIntStateOf(0) }
    val units = settings.unitSystem

    Box(modifier = modifier.fillMaxSize()) {
        // Full-Screen 100% Offline Planet Globe / World Vector Map
        WorldFlightMapCanvas(
            modifier = Modifier.fillMaxSize(),
            countries = worldData.countries,
            cities = worldData.cities,
            airports = worldData.airports,
            projectionMode = settings.mapProjection,
            tileSource = settings.mapTileSource,
            allowOnlineTiles = settings.allowOnlineTiles,
            tileCacheManager = tileCacheManager,
            aircraftLat = telemetry.lat,
            aircraftLon = telemetry.lon,
            aircraftHeadingDeg = telemetry.trueTrackDeg,
            aircraftLabel = if (telemetry.isRecording) "FL${telemetry.flightLevel}" else "",
            originAirport = telemetry.originAirport,
            destinationAirport = telemetry.destinationAirport,
            flownTrack = telemetry.liveTrackPoints,
            trackSamples = telemetry.liveTrackSamples,
            trackColorMode = settings.trackColorMode,
            passportArcs = if (settings.showPassportArcsOnMap) passportArcs else emptyList(),
            showTerminator = settings.showTerminator,
            showGraticule = settings.showGraticule,
            showCities = settings.showCitiesOnMap,
            showAirports = settings.showAirportsOnMap,
            followAircraft = followAircraft,
            recenterNonce = recenterNonce,
            onUserPan = { followAircraft = false }
        )

        // Top Floating Aviation HUD Strip
        Card(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(12.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xD9050F1B)),
            border = BorderStroke(1.dp, FlightColors.Sky.copy(alpha = 0.45f))
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (telemetry.originAirport != null && telemetry.destinationAirport != null) {
                            "${telemetry.originAirport.iata} → ${telemetry.destinationAirport.iata} · ${(telemetry.progressFraction * 100).toInt()}%"
                        } else {
                            stringResource(R.string.map_planet_offline_title)
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = Color.White
                    )
                    Text(
                        text = telemetry.overflownCountry.ifBlank { "${worldData.countries.size} nations offline" },
                        style = MaterialTheme.typography.labelSmall,
                        color = FlightColors.Cyan
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "ALT ${FlightFormatUtils.formatAltitudeWithFl(telemetry.altitudeM, units)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = FlightColors.Sky
                    )
                    Text(
                        text = "GS ${FlightFormatUtils.formatSpeed(telemetry.groundSpeedMps, units)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = FlightColors.Emerald
                    )
                    Text(
                        text = if (telemetry.totalRouteDistanceM > 1000.0) {
                            "REM ${FlightFormatUtils.formatDistance(telemetry.distanceRemainingM, units)}"
                        } else {
                            "FLOWN ${FlightFormatUtils.formatDistance(telemetry.distanceFlownM, units)}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = FlightColors.Amber
                    )
                }

                // Quick Layer Chips
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(
                        selected = settings.mapProjection == MapProjectionMode.PLANET_GLOBE_3D,
                        onClick = {
                            val next = if (settings.mapProjection == MapProjectionMode.PLANET_GLOBE_3D) {
                                MapProjectionMode.WORLD_FLAT_2D
                            } else {
                                MapProjectionMode.PLANET_GLOBE_3D
                            }
                            onSetProjection(next)
                        },
                        leadingIcon = {
                            Icon(
                                if (settings.mapProjection == MapProjectionMode.PLANET_GLOBE_3D) Icons.Filled.Public else Icons.Filled.Map,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                if (settings.mapProjection == MapProjectionMode.PLANET_GLOBE_3D) "3D Globe" else "2D World",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    )
                    FilterChip(
                        selected = settings.showTerminator,
                        onClick = { onToggleTerminator(!settings.showTerminator) },
                        leadingIcon = { Icon(Icons.Filled.NightlightRound, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        label = { Text(stringResource(R.string.chip_day_night), style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = settings.showPassportArcsOnMap,
                        onClick = { onTogglePassportArcs(!settings.showPassportArcsOnMap) },
                        leadingIcon = { Icon(Icons.Filled.Route, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        label = { Text(stringResource(R.string.chip_passport_arcs), style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = settings.showCitiesOnMap,
                        onClick = { onToggleCities(!settings.showCitiesOnMap) },
                        label = { Text(stringResource(R.string.chip_cities), style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = settings.showAirportsOnMap,
                        onClick = { onToggleAirports(!settings.showAirportsOnMap) },
                        label = { Text(stringResource(R.string.chip_airports), style = MaterialTheme.typography.labelSmall) }
                    )
                }

                if ((settings.allowOnlineTiles || settings.mapTileSource != MapTileSource.OFFLINE_VECTOR) &&
                    settings.mapProjection == MapProjectionMode.WORLD_FLAT_2D
                ) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MapTileSource.entries.forEach { src ->
                            FilterChip(
                                selected = settings.mapTileSource == src,
                                onClick = { onSetTileSource(src) },
                                label = { Text(src.name.replace('_', ' '), style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }
        }

        // Bottom Info Strip + Prefetch Corridor + Recenter FAB
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (prefetchStatus != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xE00A192A),
                    border = BorderStroke(1.dp, FlightColors.Cyan)
                ) {
                    Text(
                        text = prefetchStatus,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = FlightColors.Cyan
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xD9050F1B),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val nearestCity = telemetry.nearbyCities.firstOrNull()
                        val nearestDiv = telemetry.diversionAirports.firstOrNull()
                        Text(
                            text = if (nearestCity != null) {
                                String.format(Locale.US, "Below: %s (%.0f km · %d o'clock)", nearestCity.name, nearestCity.distanceKm, nearestCity.relativeClockHour)
                            } else {
                                stringResource(R.string.hint_pinch_drag_planet)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                            fontWeight = FontWeight.Medium
                        )
                        if (nearestDiv != null) {
                            Text(
                                text = String.format(Locale.US, "Divert: %s · %.0f NM (%d min)", nearestDiv.airport.iata, nearestDiv.distanceNm, nearestDiv.estimatedMinutes),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = FlightColors.Sky
                            )
                        }
                        if (settings.allowOnlineTiles && telemetry.originAirport != null && telemetry.destinationAirport != null) {
                            Spacer(Modifier.height(4.dp))
                            OutlinedButton(
                                onClick = onPrefetchCorridor,
                                enabled = prefetchStatus == null
                            ) {
                                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.btn_prefetch_corridor), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                Spacer(Modifier.width(10.dp))

                FloatingActionButton(
                    onClick = {
                        followAircraft = true
                        recenterNonce++
                    },
                    containerColor = if (followAircraft) FlightColors.Sky else Color(0xE0132538),
                    contentColor = if (followAircraft) Color.Black else FlightColors.Sky
                ) {
                    Icon(Icons.Filled.GpsFixed, contentDescription = stringResource(R.string.btn_recenter))
                }
            }
        }
    }
}
