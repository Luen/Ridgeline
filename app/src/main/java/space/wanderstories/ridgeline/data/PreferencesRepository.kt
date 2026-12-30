package space.wanderstories.ridgeline.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.ridgelineDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ridgeline_prefs"
)

data class AppSettings(
    val useMetricUnits: Boolean = true,
    val useTrueNorth: Boolean = true,
    val darkTheme: Boolean = true,
    val mapLayer: MapLayerType = MapLayerType.OPEN_TOPO,
    val showGridOverlay: Boolean = true,
    val showRangeRings: Boolean = true,
    val seaLevelPressureHpa: Double = 1013.25
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val USE_METRIC = booleanPreferencesKey("use_metric_units")
        val USE_TRUE_NORTH = booleanPreferencesKey("use_true_north")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val MAP_LAYER = stringPreferencesKey("map_layer")
        val SHOW_GRID = booleanPreferencesKey("show_grid_overlay")
        val SHOW_RANGE_RINGS = booleanPreferencesKey("show_range_rings")
        val SEA_LEVEL_HPA = doublePreferencesKey("sea_level_hpa")
        val USE_WITHOUT_ACCOUNT = booleanPreferencesKey("use_without_account")
    }

    val settingsFlow: Flow<AppSettings> = context.applicationContext.ridgelineDataStore.data.map { prefs ->
        AppSettings(
            useMetricUnits = prefs[Keys.USE_METRIC] ?: true,
            useTrueNorth = prefs[Keys.USE_TRUE_NORTH] ?: true,
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            mapLayer = MapLayerType.fromRaw(prefs[Keys.MAP_LAYER]),
            showGridOverlay = prefs[Keys.SHOW_GRID] ?: true,
            showRangeRings = prefs[Keys.SHOW_RANGE_RINGS] ?: true,
            seaLevelPressureHpa = prefs[Keys.SEA_LEVEL_HPA] ?: 1013.25
        )
    }

    /** Whether the user chose to use the app without signing in. */
    val useWithoutAccountFlow: Flow<Boolean> = context.applicationContext.ridgelineDataStore.data
        .map { it[Keys.USE_WITHOUT_ACCOUNT] ?: false }

    suspend fun setUseWithoutAccount(enabled: Boolean) {
        context.applicationContext.ridgelineDataStore.edit { it[Keys.USE_WITHOUT_ACCOUNT] = enabled }
    }

    suspend fun setUseMetricUnits(enabled: Boolean) {
        context.applicationContext.ridgelineDataStore.edit { it[Keys.USE_METRIC] = enabled }
    }

    suspend fun setUseTrueNorth(enabled: Boolean) {
        context.applicationContext.ridgelineDataStore.edit { it[Keys.USE_TRUE_NORTH] = enabled }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.applicationContext.ridgelineDataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setMapLayer(layer: MapLayerType) {
        context.applicationContext.ridgelineDataStore.edit { it[Keys.MAP_LAYER] = layer.name }
    }

    suspend fun setShowGridOverlay(enabled: Boolean) {
        context.applicationContext.ridgelineDataStore.edit { it[Keys.SHOW_GRID] = enabled }
    }

    suspend fun setShowRangeRings(enabled: Boolean) {
        context.applicationContext.ridgelineDataStore.edit { it[Keys.SHOW_RANGE_RINGS] = enabled }
    }

    suspend fun setSeaLevelPressureHpa(hpa: Double) {
        context.applicationContext.ridgelineDataStore.edit {
            it[Keys.SEA_LEVEL_HPA] = hpa.coerceIn(900.0, 1100.0)
        }
    }
}
