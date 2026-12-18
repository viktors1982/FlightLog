package com.flightlog.aviation.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.flightlog.aviation.data.model.AppThemeMode
import com.flightlog.aviation.data.model.CabinClass
import com.flightlog.aviation.data.model.CoordFormat
import com.flightlog.aviation.data.model.FlightUnitSystem
import com.flightlog.aviation.data.model.MapProjectionMode
import com.flightlog.aviation.data.model.MapTileSource
import com.flightlog.aviation.data.model.TrackColorMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.flightSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "flightlog_settings"
)

data class FlightSettings(
    val themeMode: AppThemeMode = AppThemeMode.OLED_BLACK,
    val unitSystem: FlightUnitSystem = FlightUnitSystem.AVIATION,
    val coordFormat: CoordFormat = CoordFormat.AVIATION_DM,
    val mapProjection: MapProjectionMode = MapProjectionMode.PLANET_GLOBE_3D,
    val mapTileSource: MapTileSource = MapTileSource.OFFLINE_VECTOR,
    val allowOnlineTiles: Boolean = false,
    val trackColorMode: TrackColorMode = TrackColorMode.ALTITUDE,
    val homeAirportIata: String = "RIX",
    val defaultCabinClass: CabinClass = CabinClass.ECONOMY,
    val defaultAircraftCode: String = "A223",
    val includeRfiInCarbon: Boolean = true,
    val showTerminator: Boolean = true,
    val showGraticule: Boolean = true,
    val showCitiesOnMap: Boolean = true,
    val showAirportsOnMap: Boolean = true,
    val showPassportArcsOnMap: Boolean = false,
    val earPressureAlertEnabled: Boolean = true,
    val cabinHealthRemindersEnabled: Boolean = true,
    val deadReckoningFallbackEnabled: Boolean = true,
    val onboardingCompleted: Boolean = false,
    val activeFlightId: Long = -1L,
    val simSpeedMultiplier: Int = 15
)

class FlightSettingsRepository(context: Context) {
    private val store = context.applicationContext.flightSettingsDataStore

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val UNITS = stringPreferencesKey("unit_system")
        val COORD_FORMAT = stringPreferencesKey("coord_format")
        val PROJECTION = stringPreferencesKey("map_projection")
        val TILE_SOURCE = stringPreferencesKey("map_tile_source")
        val ALLOW_ONLINE_TILES = booleanPreferencesKey("allow_online_tiles")
        val TRACK_COLOR = stringPreferencesKey("track_color_mode")
        val HOME_AIRPORT = stringPreferencesKey("home_airport_iata")
        val CABIN_CLASS = stringPreferencesKey("default_cabin_class")
        val AIRCRAFT_CODE = stringPreferencesKey("default_aircraft_code")
        val INCLUDE_RFI = booleanPreferencesKey("include_rfi_carbon")
        val SHOW_TERMINATOR = booleanPreferencesKey("show_terminator")
        val SHOW_GRATICULE = booleanPreferencesKey("show_graticule")
        val SHOW_CITIES = booleanPreferencesKey("show_cities")
        val SHOW_AIRPORTS = booleanPreferencesKey("show_airports")
        val SHOW_PASSPORT_ARCS = booleanPreferencesKey("show_passport_arcs")
        val EAR_ALERT = booleanPreferencesKey("ear_pressure_alert")
        val HEALTH_REMINDERS = booleanPreferencesKey("cabin_health_reminders")
        val DEAD_RECKONING = booleanPreferencesKey("dead_reckoning_fallback")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_completed")
        val ACTIVE_FLIGHT_ID = longPreferencesKey("active_flight_id")
        val SIM_SPEED = intPreferencesKey("sim_speed_multiplier")
    }

    val settingsFlow: Flow<FlightSettings> = store.data.map { p ->
        FlightSettings(
            themeMode = parseEnum(p[Keys.THEME], AppThemeMode.OLED_BLACK),
            unitSystem = parseEnum(p[Keys.UNITS], FlightUnitSystem.AVIATION),
            coordFormat = parseEnum(p[Keys.COORD_FORMAT], CoordFormat.AVIATION_DM),
            mapProjection = parseEnum(p[Keys.PROJECTION], MapProjectionMode.PLANET_GLOBE_3D),
            mapTileSource = parseEnum(p[Keys.TILE_SOURCE], MapTileSource.OFFLINE_VECTOR),
            allowOnlineTiles = p[Keys.ALLOW_ONLINE_TILES] ?: false,
            trackColorMode = parseEnum(p[Keys.TRACK_COLOR], TrackColorMode.ALTITUDE),
            homeAirportIata = p[Keys.HOME_AIRPORT] ?: "RIX",
            defaultCabinClass = parseEnum(p[Keys.CABIN_CLASS], CabinClass.ECONOMY),
            defaultAircraftCode = p[Keys.AIRCRAFT_CODE] ?: "A223",
            includeRfiInCarbon = p[Keys.INCLUDE_RFI] ?: true,
            showTerminator = p[Keys.SHOW_TERMINATOR] ?: true,
            showGraticule = p[Keys.SHOW_GRATICULE] ?: true,
            showCitiesOnMap = p[Keys.SHOW_CITIES] ?: true,
            showAirportsOnMap = p[Keys.SHOW_AIRPORTS] ?: true,
            showPassportArcsOnMap = p[Keys.SHOW_PASSPORT_ARCS] ?: false,
            earPressureAlertEnabled = p[Keys.EAR_ALERT] ?: true,
            cabinHealthRemindersEnabled = p[Keys.HEALTH_REMINDERS] ?: true,
            deadReckoningFallbackEnabled = p[Keys.DEAD_RECKONING] ?: true,
            onboardingCompleted = p[Keys.ONBOARDING_DONE] ?: false,
            activeFlightId = p[Keys.ACTIVE_FLIGHT_ID] ?: -1L,
            simSpeedMultiplier = (p[Keys.SIM_SPEED] ?: 15).coerceIn(1, 120)
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        store.edit { it[Keys.THEME] = mode.name }
    }

    suspend fun setUnitSystem(unitSystem: FlightUnitSystem) {
        store.edit { it[Keys.UNITS] = unitSystem.name }
    }

    suspend fun setCoordFormat(format: CoordFormat) {
        store.edit { it[Keys.COORD_FORMAT] = format.name }
    }

    suspend fun setMapProjection(mode: MapProjectionMode) {
        store.edit { it[Keys.PROJECTION] = mode.name }
    }

    suspend fun setMapTileSource(source: MapTileSource) {
        store.edit { it[Keys.TILE_SOURCE] = source.name }
    }

    suspend fun setAllowOnlineTiles(allow: Boolean) {
        store.edit {
            it[Keys.ALLOW_ONLINE_TILES] = allow
            if (!allow) it[Keys.TILE_SOURCE] = MapTileSource.OFFLINE_VECTOR.name
        }
    }

    suspend fun setTrackColorMode(mode: TrackColorMode) {
        store.edit { it[Keys.TRACK_COLOR] = mode.name }
    }

    suspend fun setHomeAirportIata(iata: String) {
        store.edit { it[Keys.HOME_AIRPORT] = iata.uppercase().take(3) }
    }

    suspend fun setDefaultCabinClass(cabinClass: CabinClass) {
        store.edit { it[Keys.CABIN_CLASS] = cabinClass.name }
    }

    suspend fun setDefaultAircraftCode(code: String) {
        store.edit { it[Keys.AIRCRAFT_CODE] = code }
    }

    suspend fun setIncludeRfiInCarbon(enabled: Boolean) {
        store.edit { it[Keys.INCLUDE_RFI] = enabled }
    }

    suspend fun setShowTerminator(show: Boolean) {
        store.edit { it[Keys.SHOW_TERMINATOR] = show }
    }

    suspend fun setShowGraticule(show: Boolean) {
        store.edit { it[Keys.SHOW_GRATICULE] = show }
    }

    suspend fun setShowCitiesOnMap(show: Boolean) {
        store.edit { it[Keys.SHOW_CITIES] = show }
    }

    suspend fun setShowAirportsOnMap(show: Boolean) {
        store.edit { it[Keys.SHOW_AIRPORTS] = show }
    }

    suspend fun setShowPassportArcsOnMap(show: Boolean) {
        store.edit { it[Keys.SHOW_PASSPORT_ARCS] = show }
    }

    suspend fun setEarPressureAlertEnabled(enabled: Boolean) {
        store.edit { it[Keys.EAR_ALERT] = enabled }
    }

    suspend fun setCabinHealthRemindersEnabled(enabled: Boolean) {
        store.edit { it[Keys.HEALTH_REMINDERS] = enabled }
    }

    suspend fun setDeadReckoningFallbackEnabled(enabled: Boolean) {
        store.edit { it[Keys.DEAD_RECKONING] = enabled }
    }

    suspend fun setOnboardingCompleted(done: Boolean) {
        store.edit { it[Keys.ONBOARDING_DONE] = done }
    }

    suspend fun setActiveFlightId(flightId: Long) {
        store.edit { it[Keys.ACTIVE_FLIGHT_ID] = flightId }
    }

    suspend fun setSimSpeedMultiplier(speed: Int) {
        store.edit { it[Keys.SIM_SPEED] = speed.coerceIn(1, 120) }
    }

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, fallback: T): T =
        raw?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: fallback
}
