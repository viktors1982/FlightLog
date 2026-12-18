package com.flightlog.aviation.ui.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.flightlog.aviation.BuildConfig
import com.flightlog.aviation.R
import com.flightlog.aviation.data.model.Airport
import com.flightlog.aviation.data.model.AppThemeMode
import com.flightlog.aviation.data.model.CabinClass
import com.flightlog.aviation.data.model.CoordFormat
import com.flightlog.aviation.data.model.FlightUnitSystem
import com.flightlog.aviation.data.model.TrackColorMode
import com.flightlog.aviation.data.prefs.FlightSettings
import com.flightlog.aviation.ui.cockpit.SectionCard
import com.flightlog.aviation.ui.planner.AirportSearchDialog
import com.flightlog.aviation.ui.theme.FlightColors
import com.flightlog.aviation.util.AppLanguage
import com.flightlog.aviation.util.AppLocaleManager
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    settings: FlightSettings,
    tileCacheSizeBytes: Long,
    airportsLoadedCount: Int,
    countriesLoadedCount: Int,
    searchAirports: (String) -> List<Airport>,
    onSetTheme: (AppThemeMode) -> Unit,
    onSetUnits: (FlightUnitSystem) -> Unit,
    onSetCoordFormat: (CoordFormat) -> Unit,
    onSetTrackColorMode: (TrackColorMode) -> Unit = {},
    onSetHomeAirport: (String) -> Unit,
    onSetDefaultCabin: (CabinClass) -> Unit,
    onToggleRfi: (Boolean) -> Unit,
    onToggleOnlineTiles: (Boolean) -> Unit,
    onToggleDeadReckoning: (Boolean) -> Unit,
    onToggleEarAlert: (Boolean) -> Unit,
    onToggleHealthReminders: (Boolean) -> Unit,
    onClearTileCache: () -> Unit,
    onExportBackup: () -> Unit,
    onImportTrackText: (String, String) -> Unit
) {
    val context = LocalContext.current
    var currentLang by remember { mutableStateOf(AppLocaleManager.getCurrentLanguage(context)) }
    var pickingHomeAirport by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                    onImportTrackText(it.readText(), uri.lastPathSegment ?: "Imported Flight")
                }
            }
        }
    }

    if (pickingHomeAirport) {
        AirportSearchDialog(
            title = stringResource(R.string.settings_home_airport),
            searchAirports = searchAirports,
            onSelect = { ap ->
                onSetHomeAirport(ap.iata)
                pickingHomeAirport = false
            },
            onDismiss = { pickingHomeAirport = false }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Units & Aviation Formats
        item(key = "set_units") {
            SectionCard(
                icon = Icons.Filled.Tune,
                title = stringResource(R.string.settings_section_units),
                accent = FlightColors.Sky
            ) {
                Text(stringResource(R.string.settings_unit_system), style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((u, lbl) in listOf(
                        FlightUnitSystem.AVIATION to "Aviation (ft · kt · NM)",
                        FlightUnitSystem.METRIC to "Metric (m · km/h · km)",
                        FlightUnitSystem.IMPERIAL to "Imperial (ft · mph · mi)"
                    )) {
                        FilterChip(
                            selected = settings.unitSystem == u,
                            onClick = { onSetUnits(u) },
                            label = { Text(lbl) }
                        )
                    }
                }

                Text(stringResource(R.string.settings_coord_format), style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((fmt, lbl) in listOf(
                        CoordFormat.AVIATION_DM to "56°55.4'N",
                        CoordFormat.DMS to "DMS",
                        CoordFormat.DD to "Decimal",
                        CoordFormat.ARINC to "ARINC 57N024E"
                    )) {
                        FilterChip(
                            selected = settings.coordFormat == fmt,
                            onClick = { onSetCoordFormat(fmt) },
                            label = { Text(lbl, fontFamily = FontFamily.Monospace) }
                        )
                    }
                }

                Text(stringResource(R.string.settings_track_color), style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((mode, lbl) in listOf(
                        TrackColorMode.ALTITUDE to stringResource(R.string.track_color_altitude),
                        TrackColorMode.SPEED to stringResource(R.string.track_color_speed),
                        TrackColorMode.PHASE to stringResource(R.string.track_color_phase),
                        TrackColorMode.TURBULENCE to stringResource(R.string.track_color_turbulence),
                        TrackColorMode.SOLID to stringResource(R.string.track_color_solid)
                    )) {
                        FilterChip(
                            selected = settings.trackColorMode == mode,
                            onClick = { onSetTrackColorMode(mode) },
                            label = { Text(lbl) }
                        )
                    }
                }
            }
        }

        // 2. Defaults (Home Airport, Cabin Class, RFI Carbon)
        item(key = "set_defaults") {
            SectionCard(
                icon = Icons.Filled.Flight,
                title = stringResource(R.string.settings_section_flight_defaults),
                accent = FlightColors.Cyan
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(stringResource(R.string.settings_home_airport), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text("Current: ${settings.homeAirportIata}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = FlightColors.Sky)
                    }
                    OutlinedButton(onClick = { pickingHomeAirport = true }) {
                        Text(stringResource(R.string.btn_change))
                    }
                }
                Text(stringResource(R.string.label_cabin_class), style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CabinClass.entries.forEach { cc ->
                        FilterChip(
                            selected = settings.defaultCabinClass == cc,
                            onClick = { onSetDefaultCabin(cc) },
                            label = { Text(cc.name.replace('_', ' ')) }
                        )
                    }
                }
                ToggleRow(
                    title = stringResource(R.string.settings_rfi_title),
                    subtitle = stringResource(R.string.settings_rfi_desc),
                    checked = settings.includeRfiInCarbon,
                    onCheckedChange = onToggleRfi
                )
            }
        }

        // 3. Sensors, Dead-Reckoning & Cabin Health
        item(key = "set_sensors") {
            SectionCard(
                icon = Icons.Filled.HealthAndSafety,
                title = stringResource(R.string.settings_section_sensors),
                accent = FlightColors.Emerald
            ) {
                ToggleRow(
                    title = stringResource(R.string.settings_dr_title),
                    subtitle = stringResource(R.string.settings_dr_desc),
                    checked = settings.deadReckoningFallbackEnabled,
                    onCheckedChange = onToggleDeadReckoning
                )
                ToggleRow(
                    title = stringResource(R.string.settings_ear_alert_title),
                    subtitle = stringResource(R.string.settings_ear_alert_desc),
                    checked = settings.earPressureAlertEnabled,
                    onCheckedChange = onToggleEarAlert
                )
                ToggleRow(
                    title = stringResource(R.string.settings_health_title),
                    subtitle = stringResource(R.string.settings_health_desc),
                    checked = settings.cabinHealthRemindersEnabled,
                    onCheckedChange = onToggleHealthReminders
                )
            }
        }

        // 4. Offline Planet Map & Optional Pre-Flight Corridor Tile Cache
        item(key = "set_maps") {
            SectionCard(
                icon = Icons.Filled.CloudDownload,
                title = stringResource(R.string.settings_section_offline_maps),
                accent = FlightColors.Amber
            ) {
                Text(
                    text = "Bundled offline assets: $countriesLoadedCount nations (Natural Earth 110m) · $airportsLoadedCount global airports (OurAirports)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ToggleRow(
                    title = stringResource(R.string.settings_online_tiles_title),
                    subtitle = stringResource(R.string.settings_online_tiles_desc),
                    checked = settings.allowOnlineTiles,
                    onCheckedChange = onToggleOnlineTiles
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = String.format(Locale.US, "Cached tiles: %.2f MB", tileCacheSizeBytes / (1024.0 * 1024.0)),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                    OutlinedButton(onClick = onClearTileCache) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.btn_clear_cache))
                    }
                }
            }
        }

        // 5. Appearance & Language (English + Latviešu)
        item(key = "set_appearance") {
            SectionCard(
                icon = Icons.Filled.Palette,
                title = stringResource(R.string.settings_section_appearance),
                accent = FlightColors.Violet
            ) {
                Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((m, lbl) in listOf(
                        AppThemeMode.OLED_BLACK to stringResource(R.string.theme_oled),
                        AppThemeMode.DARK to stringResource(R.string.theme_dark),
                        AppThemeMode.LIGHT to stringResource(R.string.theme_light),
                        AppThemeMode.SYSTEM to stringResource(R.string.theme_system)
                    )) {
                        FilterChip(
                            selected = settings.themeMode == m,
                            onClick = { onSetTheme(m) },
                            label = { Text(lbl) }
                        )
                    }
                }

                Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((lang, lbl) in listOf(
                        AppLanguage.SYSTEM to stringResource(R.string.lang_system),
                        AppLanguage.ENGLISH to stringResource(R.string.lang_en),
                        AppLanguage.LATVIAN to stringResource(R.string.lang_lv)
                    )) {
                        FilterChip(
                            selected = currentLang == lang,
                            onClick = {
                                currentLang = lang
                                AppLocaleManager.setLanguage(context, lang)
                            },
                            label = { Text(lbl) }
                        )
                    }
                }
            }
        }

        // 6. Data Portability: Backup & Universal Import (GPX, KML, GeoJSON, IGC, JSON)
        item(key = "set_backup") {
            SectionCard(
                icon = Icons.Filled.Backup,
                title = stringResource(R.string.settings_section_data),
                accent = FlightColors.Sky
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onExportBackup,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.btn_backup_json))
                    }
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.btn_import_track))
                    }
                }
            }
        }

        // 7. LogHub Auto-Update Integration & About
        item(key = "set_loghub") {
            SectionCard(
                icon = Icons.Filled.SystemUpdate,
                title = stringResource(R.string.settings_section_updates),
                accent = FlightColors.Cyan
            ) {
                Text(
                    text = stringResource(R.string.settings_loghub_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = {
                        val hubIntent = Intent("com.loghub.suite.ACTION_CHECK_UPDATES").apply {
                            putExtra("extra_package_id", context.packageName)
                            putExtra("extra_auto_check", true)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching {
                            context.startActivity(hubIntent)
                        }.onFailure {
                            val webIntent = Intent(
                                Intent.ACTION_VIEW,
                                "https://github.com/viktors1982/FlightLog/releases/latest".toUri()
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            runCatching { context.startActivity(webIntent) }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.btn_check_loghub_updates), fontWeight = FontWeight.SemiBold)
                }
            }
        }

        item(key = "set_about") {
            SectionCard(
                icon = Icons.Filled.Info,
                title = "${stringResource(R.string.app_name)} v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE})",
                accent = FlightColors.Slate
            ) {
                Text(
                    text = stringResource(R.string.about_flightlog_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
