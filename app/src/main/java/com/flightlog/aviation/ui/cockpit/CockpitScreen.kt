package com.flightlog.aviation.ui.cockpit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.LocalAirport
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.flightlog.aviation.R
import com.flightlog.aviation.data.model.LiveFlightTelemetry
import com.flightlog.aviation.data.model.PositionSource
import com.flightlog.aviation.data.model.SeatSide
import com.flightlog.aviation.data.prefs.FlightSettings
import com.flightlog.aviation.domain.AviationGeoMath
import com.flightlog.aviation.domain.CosmicRadiationEngine
import com.flightlog.aviation.domain.TurbulenceAndLandingEngine
import com.flightlog.aviation.ui.components.GnssSkyplotCanvas
import com.flightlog.aviation.ui.components.PrimaryFlightDisplayCanvas
import com.flightlog.aviation.ui.components.TurbulenceSeismographCanvas
import com.flightlog.aviation.ui.theme.FlightColors
import com.flightlog.aviation.util.FlightFormatUtils
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CockpitScreen(
    modifier: Modifier = Modifier,
    telemetry: LiveFlightTelemetry,
    settings: FlightSettings,
    onOpenPlanLive: () -> Unit,
    onOpenSimPresets: () -> Unit,
    onTogglePause: () -> Unit,
    onStopFlight: () -> Unit,
    onSetSimSpeed: (Int) -> Unit,
    onAddSighting: () -> Unit,
    onOpenPlanetMap: () -> Unit
) {
    val units = settings.unitSystem

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Ear Equalization Barotrauma Alert Banner
        if (telemetry.isRecording && settings.earPressureAlertEnabled && telemetry.earEqualizationAlert) {
            item(key = "ear_alert") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = FlightColors.Amber.copy(alpha = 0.16f)),
                    border = BorderStroke(1.dp, FlightColors.Amber)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = FlightColors.Amber)
                        Column {
                            Text(
                                text = stringResource(R.string.alert_ear_pressure_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = FlightColors.Amber
                            )
                            Text(
                                text = stringResource(R.string.alert_ear_pressure_body),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        // 1b. DVT Leg-Stretch Health Reminder Banner (when cabinHealthRemindersEnabled)
        if (telemetry.isRecording && settings.cabinHealthRemindersEnabled && telemetry.dvtStretchDue) {
            item(key = "dvt_alert") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = FlightColors.Emerald.copy(alpha = 0.14f)),
                    border = BorderStroke(1.dp, FlightColors.Emerald)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Filled.Science, contentDescription = null, tint = FlightColors.Emerald)
                        Column {
                            Text(
                                text = stringResource(R.string.alert_dvt_stretch_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = FlightColors.Emerald
                            )
                            Text(
                                text = stringResource(R.string.alert_dvt_stretch_body),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        // 2. Hero Flight Control & Progress Card (Altitude, Flown, Remaining, ETA, TOD)
        item(key = "hero_progress") {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.dp, if (telemetry.isRecording) FlightColors.Sky.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Header row: Route IATA + Phase + Source Badges
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val routeTxt = if (telemetry.originAirport != null && telemetry.destinationAirport != null) {
                                "${telemetry.originAirport.iata} → ${telemetry.destinationAirport.iata}"
                            } else {
                                stringResource(R.string.cockpit_ready_title)
                            }
                            Text(
                                text = routeTxt,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = if (telemetry.isRecording) {
                                    buildString {
                                        if (telemetry.flightNumber.isNotBlank()) append("${telemetry.flightNumber} · ")
                                        append(telemetry.aircraftCode)
                                        if (telemetry.overflownCountry.isNotBlank()) append(" · ${telemetry.overflownCountry}")
                                    }
                                } else {
                                    stringResource(R.string.cockpit_ready_subtitle)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            StatusBadge(
                                text = telemetry.flightPhase.name,
                                color = FlightColors.forPhase(telemetry.flightPhase)
                            )
                            val (srcText, srcCol) = when (telemetry.positionSource) {
                                PositionSource.GNSS_LIVE -> "LIVE GNSS" to FlightColors.Emerald
                                PositionSource.DEAD_RECKONING -> "EST DR" to FlightColors.Amber
                                PositionSource.SIMULATED -> "SIM ${telemetry.simSpeedMultiplier}×" to FlightColors.Violet
                                PositionSource.NONE -> "STANDBY" to FlightColors.Slate
                            }
                            StatusBadge(text = srcText, color = srcCol)
                        }
                    }

                    // Progress Bar + Flown / Remaining / ETE / TOD
                    if (telemetry.totalRouteDistanceM > 1000.0) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearProgressIndicator(
                                progress = { telemetry.progressFraction.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(6.dp)),
                                color = FlightColors.Cyan,
                                trackColor = MaterialTheme.colorScheme.surface
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                MetricSmall(
                                    label = stringResource(R.string.metric_flown),
                                    value = FlightFormatUtils.formatDistance(telemetry.distanceFlownM, units),
                                    accent = FlightColors.Cyan
                                )
                                MetricSmall(
                                    label = stringResource(R.string.metric_progress),
                                    value = "${(telemetry.progressFraction * 100).roundToInt()}%",
                                    accent = MaterialTheme.colorScheme.onSurface,
                                    alignEnd = false
                                )
                                MetricSmall(
                                    label = stringResource(R.string.metric_remaining),
                                    value = FlightFormatUtils.formatDistance(telemetry.distanceRemainingM, units),
                                    accent = FlightColors.Amber,
                                    alignEnd = true
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                MetricSmall(
                                    label = stringResource(R.string.metric_ete),
                                    value = telemetry.eteSeconds?.let { FlightFormatUtils.formatDurationSeconds(it) } ?: "—",
                                    accent = FlightColors.Sky
                                )
                                MetricSmall(
                                    label = stringResource(R.string.metric_tod),
                                    value = telemetry.todDistanceNm?.let { nm ->
                                        if (nm <= 5.0) "DESCEND NOW"
                                        else String.format(Locale.US, "%.0f NM · %dm", nm, telemetry.todMinutesRemaining ?: 0)
                                    } ?: "—",
                                    accent = FlightColors.Emerald
                                )
                                MetricSmall(
                                    label = stringResource(R.string.metric_xte),
                                    value = String.format(Locale.US, "%+.1f km", telemetry.crossTrackErrorKm),
                                    accent = MaterialTheme.colorScheme.onSurfaceVariant,
                                    alignEnd = true
                                )
                            }
                            if (telemetry.midpointDistanceKm != null || telemetry.requiredDescentFpm != null) {
                                val midPart = telemetry.midpointDistanceKm?.let {
                                    "Midpoint in ${FlightFormatUtils.formatDistance(it * 1000.0, units)}"
                                }
                                val descPart = telemetry.requiredDescentFpm?.let { "Req V/S -$it fpm" }
                                Text(
                                    text = listOfNotNull(midPart, descPart).joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Action Buttons
                    if (!telemetry.isRecording) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onOpenPlanLive,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.FlightTakeoff, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.btn_start_flight), fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = onOpenSimPresets,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.btn_demo_sim))
                            }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = onTogglePause,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    if (telemetry.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (telemetry.isPaused) stringResource(R.string.btn_resume) else stringResource(R.string.btn_pause))
                            }
                            OutlinedButton(
                                onClick = onAddSighting,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.AddLocationAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.btn_log_sighting))
                            }
                            Button(
                                onClick = onStopFlight,
                                colors = ButtonDefaults.buttonColors(containerColor = FlightColors.Coral, contentColor = Color.White)
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                        if (telemetry.isSimulated) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (spd in listOf(1, 10, 25, 60, 120)) {
                                    FilterChip(
                                        selected = telemetry.simSpeedMultiplier == spd,
                                        onClick = { onSetSimSpeed(spd) },
                                        label = { Text("${spd}×", fontFamily = FontFamily.Monospace) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Primary Flight Display (Glass Cockpit PFD) + Live Coordinates + Open Planet Map button
        item(key = "pfd_card") {
            SectionCard(
                icon = Icons.Filled.Speed,
                title = stringResource(R.string.section_pfd),
                accent = FlightColors.Cyan
            ) {
                PrimaryFlightDisplayCanvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp),
                    pitchDeg = telemetry.pitchDeg,
                    rollDeg = telemetry.rollDeg,
                    altitudeM = telemetry.altitudeM,
                    speedMps = telemetry.groundSpeedMps,
                    mach = telemetry.estimatedMach,
                    verticalSpeedMps = telemetry.verticalSpeedMps,
                    headingDeg = telemetry.trueTrackDeg,
                    units = units
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MetricTile(
                        modifier = Modifier.weight(1f),
                        label = stringResource(R.string.metric_altitude),
                        value = FlightFormatUtils.formatAltitudeWithFl(telemetry.altitudeM, units)
                    )
                    Spacer(Modifier.width(8.dp))
                    MetricTile(
                        modifier = Modifier.weight(1f),
                        label = stringResource(R.string.metric_ground_speed),
                        value = "${FlightFormatUtils.formatSpeed(telemetry.groundSpeedMps, units)} · M${String.format(Locale.US, "%.2f", telemetry.estimatedMach)}"
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MetricTile(
                        modifier = Modifier.weight(1f),
                        label = stringResource(R.string.metric_vsi),
                        value = FlightFormatUtils.formatVerticalSpeed(telemetry.verticalSpeedMps, units)
                    )
                    Spacer(Modifier.width(8.dp))
                    val normTrue = ((telemetry.trueTrackDeg.roundToInt() % 360) + 360) % 360
                    val normMag = ((telemetry.magneticHeadingDeg.roundToInt() % 360) + 360) % 360
                    MetricTile(
                        modifier = Modifier.weight(1f),
                        label = stringResource(R.string.metric_hdg_mag),
                        value = String.format(
                            Locale.US,
                            "%03d°T / %03d°M (%+.0f°)",
                            normTrue,
                            normMag,
                            telemetry.magneticDeclinationDeg
                        )
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = AviationGeoMath.formatCoordinate(telemetry.lat, telemetry.lon, settings.coordFormat),
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = FlightColors.Sky
                    )
                    OutlinedButton(onClick = onOpenPlanetMap) {
                        Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.btn_planet_map))
                    }
                }
            }
        }

        // 4. Multi-Zone Flight Clock (Origin / Dest / UTC Zulu)
        item(key = "world_clock") {
            val nowMs = if (telemetry.lastUpdatedMs > 0L) telemetry.lastUpdatedMs else System.currentTimeMillis()
            SectionCard(
                icon = Icons.Filled.Public,
                title = stringResource(R.string.section_world_clock),
                accent = FlightColors.Sky
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    MetricSmall(
                        label = telemetry.originAirport?.iata ?: "ORIGIN",
                        value = FlightFormatUtils.formatOffsetClock(nowMs, telemetry.originAirport?.utcOffsetHoursAt(nowMs) ?: 2.0),
                        accent = FlightColors.Emerald
                    )
                    MetricSmall(
                        label = "UTC ZULU",
                        value = FlightFormatUtils.formatUtcClock(nowMs),
                        accent = FlightColors.Cyan
                    )
                    MetricSmall(
                        label = telemetry.destinationAirport?.iata ?: "DEST",
                        value = FlightFormatUtils.formatOffsetClock(nowMs, telemetry.destinationAirport?.utcOffsetHoursAt(nowMs) ?: 0.0),
                        accent = FlightColors.Amber,
                        alignEnd = true
                    )
                }
                telemetry.etaEpochMs?.let { eta ->
                    val destOff = telemetry.destinationAirport?.utcOffsetHoursAt(eta) ?: 0.0
                    Text(
                        text = "ETA: ${FlightFormatUtils.formatOffsetClock(eta, destOff)} · ${FlightFormatUtils.formatUtcClock(eta)} · ${telemetry.semicircularRuleLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 5. Cabin Barometer & ISA Atmospheric Physics
        item(key = "cabin_baro") {
            SectionCard(
                icon = Icons.Filled.Compress,
                title = stringResource(R.string.section_cabin_atmosphere),
                accent = FlightColors.Emerald
            ) {
                val cabinAltTxt = telemetry.cabinAltitudeM?.let { FlightFormatUtils.formatAltitude(it, units) } ?: "No Barometer"
                val cabinHpaTxt = telemetry.cabinPressureHpa?.let {
                    String.format(Locale.US, "%.1f hPa (%.2f inHg)", it, it * 0.02953)
                } ?: "—"
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(
                        modifier = Modifier.weight(1f),
                        label = stringResource(R.string.metric_cabin_alt),
                        value = cabinAltTxt
                    )
                    MetricTile(
                        modifier = Modifier.weight(1f),
                        label = stringResource(R.string.metric_outside_oat),
                        value = String.format(Locale.US, "%.0f°C · %.0f hPa", telemetry.estimatedOatC, telemetry.ambientPressureHpa)
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(
                        modifier = Modifier.weight(1f),
                        label = stringResource(R.string.metric_cabin_pressure),
                        value = cabinHpaTxt
                    )
                    MetricTile(
                        modifier = Modifier.weight(1f),
                        label = stringResource(R.string.metric_fuselage_diff),
                        value = String.format(
                            Locale.US,
                            "ΔP %.2f PSI · Boil %.0f°C",
                            telemetry.fuselageDiffPsi,
                            telemetry.cabinBoilingPointC
                        )
                    )
                }
                val windLabel = when {
                    telemetry.windComponentKts > 8.0 -> String.format(Locale.US, "Tailwind +%.0f kt", telemetry.windComponentKts)
                    telemetry.windComponentKts < -8.0 -> String.format(Locale.US, "Headwind %.0f kt", abs(telemetry.windComponentKts))
                    else -> "Calm / Crosswind"
                }
                Text(
                    text = "Pressure Rate: ${String.format(Locale.US, "%+.2f hPa/min", telemetry.cabinPressureRateHpaPerMin)} · $windLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        // 6. Turbulence G-Meter & Butter Landing Scorer
        item(key = "turbulence") {
            SectionCard(
                icon = Icons.Filled.Air,
                title = stringResource(R.string.section_turbulence),
                accent = FlightColors.forTurbulence(telemetry.turbulenceLevel)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = String.format(Locale.US, "%.2f g  (RMS %.3fg)", telemetry.currentVerticalG, telemetry.turbulenceRmsG),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    StatusBadge(
                        text = telemetry.turbulenceLevel.name,
                        color = FlightColors.forTurbulence(telemetry.turbulenceLevel)
                    )
                }
                TurbulenceSeismographCanvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(78.dp),
                    historyG = telemetry.recentGHistory
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    MetricSmall(
                        label = "MIN / MAX G",
                        value = String.format(Locale.US, "%.2fg / %.2fg", telemetry.minVerticalG, telemetry.maxVerticalG),
                        accent = FlightColors.Sky
                    )
                    MetricSmall(
                        label = "TAKEOFF G",
                        value = if (telemetry.peakTakeoffG > 0.05f) String.format(Locale.US, "+%.2fg", telemetry.peakTakeoffG) else "—",
                        accent = FlightColors.Amber
                    )
                    MetricSmall(
                        label = "LANDING",
                        value = telemetry.landingScore?.let { "$it/100 ${TurbulenceAndLandingEngine.landingGradeLabel(it)}" } ?: "—",
                        accent = FlightColors.Emerald,
                        alignEnd = true
                    )
                }
            }
        }

        // 7. Cosmic Radiation, Aviation Health & Carbon Science
        item(key = "science_health") {
            val radSummary = CosmicRadiationEngine.buildSummary(
                doseRateMicroSvPerHr = telemetry.cosmicDoseRateMicroSvPerHr,
                totalDoseMicroSv = telemetry.cumulativeCosmicDoseMicroSv,
                geomagneticLatDeg = CosmicRadiationEngine.geomagneticLatitudeDeg(telemetry.lat, telemetry.lon)
            )
            SectionCard(
                icon = Icons.Filled.Science,
                title = stringResource(R.string.section_cosmic_health),
                accent = FlightColors.Violet
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(
                        modifier = Modifier.weight(1f),
                        label = stringResource(R.string.metric_cosmic_rate),
                        value = String.format(Locale.US, "%.2f µSv/h", radSummary.doseRateMicroSvPerHr)
                    )
                    MetricTile(
                        modifier = Modifier.weight(1f),
                        label = stringResource(R.string.metric_cosmic_total),
                        value = String.format(Locale.US, "%.1f µSv (%.1f X-ray)", radSummary.totalDoseMicroSv, radSummary.dentalXrayEquivalent)
                    )
                }
                if (settings.cabinHealthRemindersEnabled) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile(
                            modifier = Modifier.weight(1f),
                            label = stringResource(R.string.metric_cabin_spo2),
                            value = String.format(Locale.US, "%.1f%% SpO₂ · %d ml H₂O", telemetry.estimatedSpo2Pct, telemetry.recommendedWaterMl)
                        )
                        MetricTile(
                            modifier = Modifier.weight(1f),
                            label = stringResource(R.string.metric_dvt_stretch),
                            value = if (telemetry.dvtStretchDue) "STRETCH NOW" else "${telemetry.nextStretchMinutes} min"
                        )
                    }
                    Text(
                        text = "Cabin Physiology: ${telemetry.hypoxiaLevel} · ≈ ${String.format(Locale.US, "%.0f", radSummary.bananaEquivalentCount)} bananas",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val carbonLine = if (settings.includeRfiInCarbon) {
                    String.format(
                        Locale.US,
                        "Carbon: %.0f kg CO₂ (ICAO) · %.0f kg CO₂e (RFI 1.9×) · MagLat %.0f°",
                        telemetry.co2KgIcao,
                        telemetry.co2eKgRfi,
                        radSummary.geomagneticLatDeg
                    )
                } else {
                    String.format(
                        Locale.US,
                        "Carbon: %.0f kg CO₂ (ICAO direct) · MagLat %.0f°",
                        telemetry.co2KgIcao,
                        radSummary.geomagneticLatDeg
                    )
                }
                Text(
                    text = carbonLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        // 8. Window-Seat Sun Advisor & "What's Below Me?" Flyover Landmarks
        item(key = "flyover_sun") {
            SectionCard(
                icon = Icons.Filled.WbSunny,
                title = stringResource(R.string.section_flyover_sun),
                accent = FlightColors.Amber
            ) {
                telemetry.sunWindowInfo?.let { sun ->
                    val sideTxt = when (sun.recommendedViewSide) {
                        SeatSide.LEFT_WINDOW -> stringResource(R.string.side_left_window)
                        SeatSide.RIGHT_WINDOW -> stringResource(R.string.side_right_window)
                        SeatSide.CENTER -> stringResource(R.string.side_either_window)
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Best Window View: $sideTxt · Sun Elev ${String.format(Locale.US, "%+.1f°", sun.solarElevationDeg)}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = FlightColors.Amber
                            )
                            Text(
                                text = buildString {
                                    append("Sunrise ${sun.sunriseUtcLabel} · Sunset ${sun.sunsetUtcLabel} · Dip ${String.format(Locale.US, "%.1f°", sun.horizonDipDeg)}")
                                    sun.goldenHourMinutesRemaining?.let { append(" · Sunset in ${it}m") }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Text(
                    text = "Overflying: ${telemetry.overflownCountry.ifBlank { "Scanning offline polygons…" }}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                if (telemetry.nearbyCities.isNotEmpty()) {
                    telemetry.nearbyCities.take(4).forEach { city ->
                        val sideShort = when (city.windowSide) {
                            SeatSide.LEFT_WINDOW -> "LEFT"
                            SeatSide.RIGHT_WINDOW -> "RIGHT"
                            SeatSide.CENTER -> "AHEAD/AFT"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${city.name} (${city.extraTag})", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            Text(
                                text = String.format(Locale.US, "%.0f km · %d o'clock · %s", city.distanceKm, city.relativeClockHour, sideShort),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = FlightColors.Sky
                            )
                        }
                    }
                }
            }
        }

        // 9. Emergency Nearest Diversion Airports (ETOPS Radar)
        if (telemetry.diversionAirports.isNotEmpty()) {
            item(key = "diversions") {
                SectionCard(
                    icon = Icons.Filled.LocalAirport,
                    title = stringResource(R.string.section_diversion_radar),
                    accent = FlightColors.Coral
                ) {
                    telemetry.diversionAirports.take(4).forEach { div ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${div.airport.iata} (${div.airport.icao}) · ${div.airport.city.ifBlank { div.airport.name }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                Text(
                                    text = "BRG ${div.bearingDeg.roundToInt()}° · Elev ${div.airport.elevationFt} ft${if (div.withinGlideRange) " · IN GLIDE RANGE" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (div.withinGlideRange) FlightColors.Emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            Text(
                                text = String.format(Locale.US, "%.0f NM · %dm", div.distanceNm, div.estimatedMinutes),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = FlightColors.Sky
                            )
                        }
                    }
                }
            }
        }

        // 10. Window-Seat GNSS Satellite Skyplot Radar
        item(key = "gnss_skyplot") {
            SectionCard(
                icon = Icons.Filled.SatelliteAlt,
                title = stringResource(R.string.section_gnss_window),
                accent = FlightColors.Cyan
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GnssSkyplotCanvas(
                        modifier = Modifier.size(136.dp),
                        satellites = telemetry.satellites
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = telemetry.windowReceptionQuality,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (telemetry.satellitesUsed >= 5) FlightColors.Emerald else FlightColors.Amber
                        )
                        Text(
                            text = "Fix: ${telemetry.satellitesUsed}/${telemetry.satellitesVisible} sats · L5 Dual: ${telemetry.dualBandL5Count}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = String.format(Locale.US, "HDOP %.1f · PDOP %.1f · %.0f dB-Hz", telemetry.hdop, telemetry.pdop, telemetry.avgCn0DbHz),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(R.string.tip_window_seat_gnss),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SectionCard(
    icon: ImageVector,
    title: String,
    accent: Color,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            content()
        }
    }
}

@Composable
fun StatusBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = color
        )
    }
}

@Composable
private fun MetricSmall(
    label: String,
    value: String,
    accent: Color,
    alignEnd: Boolean = false
) {
    Column(horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = accent
        )
    }
}

@Composable
private fun MetricTile(
    modifier: Modifier,
    label: String,
    value: String
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
        }
    }
}
