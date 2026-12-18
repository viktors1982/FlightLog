package com.flightlog.aviation

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.core.content.ContextCompat
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardTravel
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.flightlog.aviation.ui.FlightLogViewModel
import com.flightlog.aviation.ui.FlightUiEvent
import com.flightlog.aviation.ui.cockpit.CockpitScreen
import com.flightlog.aviation.ui.detail.FlightDetailScreen
import com.flightlog.aviation.ui.map.PlanetMapScreen
import com.flightlog.aviation.ui.onboarding.OnboardingScreen
import com.flightlog.aviation.ui.passport.PassportScreen
import com.flightlog.aviation.ui.planner.AddSightingDialog
import com.flightlog.aviation.ui.planner.FlightPlanDialog
import com.flightlog.aviation.ui.planner.PlanDialogMode
import com.flightlog.aviation.ui.planner.SimulatorPresetsDialog
import com.flightlog.aviation.ui.settings.SettingsScreen
import com.flightlog.aviation.ui.theme.FlightColors
import com.flightlog.aviation.ui.theme.FlightLogTheme
import com.flightlog.aviation.util.AppLocaleManager

class MainActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: FlightLogViewModel = viewModel()
            LifecycleEventEffect(Lifecycle.Event.ON_START) {
                vm.recoverOrphanedActiveFlightIfNeeded()
            }
            val loadedSettings by vm.settingsLoaded.collectAsStateWithLifecycle()

            val s = loadedSettings
            if (s == null) {
                FlightLogTheme(themeMode = com.flightlog.aviation.data.model.AppThemeMode.OLED_BLACK) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    )
                }
            } else {
                FlightLogTheme(themeMode = s.themeMode) {
                    if (!s.onboardingCompleted) {
                        OnboardingScreen(onFinish = { vm.setOnboardingCompleted(true) })
                    } else {
                        FlightLogRootApp(viewModel = vm)
                    }
                }
            }
        }
    }
}

private enum class MainTab {
    COCKPIT,
    PLANET_MAP,
    PASSPORT,
    SETTINGS
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FlightLogRootApp(viewModel: FlightLogViewModel) {
    val context = LocalContext.current
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val worldData by viewModel.worldData.collectAsStateWithLifecycle()
    val flights by viewModel.flights.collectAsStateWithLifecycle()
    val passportStats by viewModel.passportStats.collectAsStateWithLifecycle()
    val includeSim by viewModel.includeSimInPassport.collectAsStateWithLifecycle()
    val prefetchStatus by viewModel.prefetchStatus.collectAsStateWithLifecycle()
    val tileCacheBytes by viewModel.tileCacheSizeBytes.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTabIdx by rememberSaveable { mutableIntStateOf(0) }
    val selectedTab = MainTab.entries[selectedTabIdx]
    var selectedDetailFlightId by rememberSaveable { mutableStateOf<Long?>(null) }

    var planDialogMode by remember { mutableStateOf<PlanDialogMode?>(null) }
    var showSimPresets by remember { mutableStateOf(false) }
    var showAddSighting by remember { mutableStateOf(false) }
    var pendingLiveStart by remember { mutableStateOf<(() -> Unit)?>(null) }

    val livePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        pendingLiveStart?.invoke()
        pendingLiveStart = null
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { ev ->
            when (ev) {
                is FlightUiEvent.ShowMessage -> snackbarHostState.showSnackbar(ev.message)
                is FlightUiEvent.ShareFile -> {
                    val shareIntent = viewModel.buildShareIntent(ev.file, ev.mimeType, ev.title)
                    runCatching { context.startActivity(shareIntent) }
                }
            }
        }
    }

    // Detail Screen overlay when a flight is opened from Logbook
    val detailId = selectedDetailFlightId
    if (detailId != null) {
        BackHandler { selectedDetailFlightId = null }
        val flight by viewModel.observeFlight(detailId).collectAsStateWithLifecycle(initialValue = null)
        val pts by viewModel.observePoints(detailId).collectAsStateWithLifecycle(initialValue = emptyList())
        val notes by viewModel.observeNotes(detailId).collectAsStateWithLifecycle(initialValue = emptyList())
        val f = flight
        if (f != null) {
            FlightDetailScreen(
                flight = f,
                points = pts,
                notes = notes,
                worldData = worldData,
                settings = settings,
                onBack = { selectedDetailFlightId = null },
                onExport = { fmt -> viewModel.exportFlight(f.id, fmt) },
                onDelete = {
                    viewModel.deleteFlight(f.id)
                    selectedDetailFlightId = null
                }
            )
            return
        }
    }

    // Dialogs
    planDialogMode?.let { mode ->
        FlightPlanDialog(
            initialMode = mode,
            defaultOrigin = viewModel.findAirport(settings.homeAirportIata),
            defaultAircraftCode = settings.defaultAircraftCode,
            defaultCabinClass = settings.defaultCabinClass,
            units = settings.unitSystem,
            searchAirports = viewModel::searchAirports,
            onDismiss = { planDialogMode = null },
            onStartLive = { o, d, fn, air, ac, seat, cc ->
                planDialogMode = null
                val startAction = { viewModel.startLiveFlight(o, d, fn, air, ac, seat, cc) }
                val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                if (hasFine) {
                    startAction()
                } else {
                    pendingLiveStart = startAction
                    val perms = buildList {
                        add(Manifest.permission.ACCESS_FINE_LOCATION)
                        add(Manifest.permission.ACCESS_COARSE_LOCATION)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }.toTypedArray()
                    livePermLauncher.launch(perms)
                }
            },
            onStartSim = { o, d, fn, ac, cc ->
                planDialogMode = null
                viewModel.startSimulatedFlight(o, d, fn, ac, cc)
            },
            onLogManual = { o, d, fn, air, ac, seat, cc, ts, notesTxt ->
                planDialogMode = null
                viewModel.logManualPastFlight(o, d, fn, air, ac, seat, cc, ts, notesTxt)
            }
        )
    }

    if (showSimPresets) {
        SimulatorPresetsDialog(
            onSelectPreset = { preset ->
                showSimPresets = false
                viewModel.startPresetSimulation(preset)
            },
            onCustomRoute = {
                showSimPresets = false
                planDialogMode = PlanDialogMode.START_SIM
            },
            onDismiss = { showSimPresets = false }
        )
    }

    if (showAddSighting) {
        AddSightingDialog(
            nearestCity = telemetry.nearbyCities.firstOrNull()?.name ?: telemetry.overflownCountry,
            flightLevel = telemetry.flightLevel,
            onAdd = { cat, title, desc ->
                showAddSighting = false
                viewModel.addInFlightSighting(cat, title, desc)
            },
            onDismiss = { showAddSighting = false }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold)
                        Text(
                            text = if (telemetry.isRecording) {
                                "${telemetry.flightPhase.name} · FL${telemetry.flightLevel}"
                            } else {
                                stringResource(R.string.app_subtitle)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (telemetry.isRecording) FlightColors.Cyan else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { planDialogMode = PlanDialogMode.START_LIVE }) {
                        Icon(
                            Icons.Filled.FlightTakeoff,
                            contentDescription = stringResource(R.string.btn_start_flight),
                            tint = FlightColors.Sky
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == MainTab.COCKPIT,
                    onClick = { selectedTabIdx = MainTab.COCKPIT.ordinal },
                    icon = { Icon(Icons.Filled.Speed, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_cockpit)) }
                )
                NavigationBarItem(
                    selected = selectedTab == MainTab.PLANET_MAP,
                    onClick = { selectedTabIdx = MainTab.PLANET_MAP.ordinal },
                    icon = { Icon(Icons.Filled.Public, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_planet_map)) }
                )
                NavigationBarItem(
                    selected = selectedTab == MainTab.PASSPORT,
                    onClick = { selectedTabIdx = MainTab.PASSPORT.ordinal },
                    icon = { Icon(Icons.Filled.CardTravel, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_passport)) }
                )
                NavigationBarItem(
                    selected = selectedTab == MainTab.SETTINGS,
                    onClick = { selectedTabIdx = MainTab.SETTINGS.ordinal },
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_settings)) }
                )
            }
        }
    ) { innerPadding ->
        when (selectedTab) {
            MainTab.COCKPIT -> CockpitScreen(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                telemetry = telemetry,
                settings = settings,
                onOpenPlanLive = { planDialogMode = PlanDialogMode.START_LIVE },
                onOpenSimPresets = { showSimPresets = true },
                onTogglePause = { viewModel.togglePauseFlight() },
                onStopFlight = { viewModel.stopActiveFlight() },
                onSetSimSpeed = { viewModel.setSimSpeed(it) },
                onAddSighting = { showAddSighting = true },
                onOpenPlanetMap = { selectedTabIdx = MainTab.PLANET_MAP.ordinal }
            )

            MainTab.PLANET_MAP -> PlanetMapScreen(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                telemetry = telemetry,
                worldData = worldData,
                settings = settings,
                passportArcs = passportStats.routeArcs,
                tileCacheManager = viewModel.tileCacheManager,
                prefetchStatus = prefetchStatus,
                onSetProjection = viewModel::setMapProjection,
                onSetTileSource = viewModel::setMapTileSource,
                onToggleTerminator = viewModel::setShowTerminator,
                onToggleCities = viewModel::setShowCitiesOnMap,
                onToggleAirports = viewModel::setShowAirportsOnMap,
                onTogglePassportArcs = viewModel::setShowPassportArcsOnMap,
                onPrefetchCorridor = {
                    val o = telemetry.originAirport
                    val d = telemetry.destinationAirport
                    if (o != null && d != null) {
                        viewModel.prefetchCorridorTiles(o, d)
                    }
                }
            )

            MainTab.PASSPORT -> PassportScreen(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                flights = flights,
                stats = passportStats,
                includeSimulated = includeSim,
                settings = settings,
                worldLoaded = worldData.isLoaded,
                searchAirports = viewModel::searchAirports,
                findAirport = viewModel::findAirport,
                onToggleIncludeSim = viewModel::toggleIncludeSimInPassport,
                onOpenLogPastFlight = { planDialogMode = PlanDialogMode.LOG_PAST },
                onOpenFlightDetail = { selectedDetailFlightId = it }
            )

            MainTab.SETTINGS -> SettingsScreen(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                settings = settings,
                tileCacheSizeBytes = tileCacheBytes,
                airportsLoadedCount = worldData.airports.size,
                countriesLoadedCount = worldData.countries.size,
                searchAirports = viewModel::searchAirports,
                onSetTheme = viewModel::setThemeMode,
                onSetUnits = viewModel::setUnitSystem,
                onSetCoordFormat = viewModel::setCoordFormat,
                onSetTrackColorMode = viewModel::setTrackColorMode,
                onSetHomeAirport = viewModel::setHomeAirportIata,
                onSetDefaultCabin = viewModel::setDefaultCabinClass,
                onToggleRfi = viewModel::setIncludeRfiInCarbon,
                onToggleOnlineTiles = viewModel::setAllowOnlineTiles,
                onToggleDeadReckoning = viewModel::setDeadReckoningFallbackEnabled,
                onToggleEarAlert = viewModel::setEarPressureAlertEnabled,
                onToggleHealthReminders = viewModel::setCabinHealthRemindersEnabled,
                onClearTileCache = viewModel::clearTileCache,
                onExportBackup = viewModel::exportFullBackup,
                onImportTrackText = viewModel::importFromText
            )
        }
    }
}
