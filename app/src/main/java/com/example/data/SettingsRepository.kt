package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.TestMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "pingyab_settings")

data class ScannerSettings(
    val testMode: TestMode = TestMode.BOTH,
    val timeoutMs: Int = 3500,
    val concurrency: Int = 8,
    val probesPerNode: Int = 3,
    val enableTlsCheck: Boolean = true,
    val enableGeoLookup: Boolean = true,
    val darkTheme: Boolean = true
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val TEST_MODE = stringPreferencesKey("test_mode")
        val TIMEOUT_MS = intPreferencesKey("timeout_ms")
        val CONCURRENCY = intPreferencesKey("concurrency")
        val PROBES = intPreferencesKey("probes_per_node")
        val TLS_CHECK = booleanPreferencesKey("enable_tls_check")
        val GEO_LOOKUP = booleanPreferencesKey("enable_geo_lookup")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
    }

    val settingsFlow: Flow<ScannerSettings> = context.dataStore.data.map { prefs ->
        val rawMode = prefs[Keys.TEST_MODE] ?: TestMode.BOTH.name
        val mode = runCatching { TestMode.valueOf(rawMode) }.getOrDefault(TestMode.BOTH)
        ScannerSettings(
            testMode = mode,
            timeoutMs = (prefs[Keys.TIMEOUT_MS] ?: 3500).coerceIn(1000, 10000),
            concurrency = (prefs[Keys.CONCURRENCY] ?: 8).coerceIn(2, 16),
            probesPerNode = (prefs[Keys.PROBES] ?: 3).coerceIn(1, 5),
            enableTlsCheck = prefs[Keys.TLS_CHECK] ?: true,
            enableGeoLookup = prefs[Keys.GEO_LOOKUP] ?: true,
            darkTheme = prefs[Keys.DARK_THEME] ?: true
        )
    }

    suspend fun setTestMode(mode: TestMode) {
        context.dataStore.edit { it[Keys.TEST_MODE] = mode.name }
    }

    suspend fun setTimeoutMs(value: Int) {
        context.dataStore.edit { it[Keys.TIMEOUT_MS] = value.coerceIn(1000, 10000) }
    }

    suspend fun setConcurrency(value: Int) {
        context.dataStore.edit { it[Keys.CONCURRENCY] = value.coerceIn(2, 16) }
    }

    suspend fun setProbesPerNode(value: Int) {
        context.dataStore.edit { it[Keys.PROBES] = value.coerceIn(1, 5) }
    }

    suspend fun setEnableTlsCheck(enabled: Boolean) {
        context.dataStore.edit { it[Keys.TLS_CHECK] = enabled }
    }

    suspend fun setEnableGeoLookup(enabled: Boolean) {
        context.dataStore.edit { it[Keys.GEO_LOOKUP] = enabled }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DARK_THEME] = enabled }
    }
}
