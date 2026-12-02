package com.screencompanions.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.companionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "screen_companions_prefs"
)

data class CompanionSettings(
    val manualPaused: Boolean = false,
    val quietPackages: Set<String> = emptySet(),
    val enabledCharacterIds: Set<String> = setOf(CompanionPreferences.DEFAULT_CHARACTER_ID),
    val characterScale: Float = 1.0f,
    val activityEnergy: Float = 1.0f,
    val biplaneIntervalMinutes: Int = 10
)

class CompanionPreferences(context: Context) {

    private val appContext = context.applicationContext

    val settingsFlow: Flow<CompanionSettings> = appContext.companionDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            CompanionSettings(
                manualPaused = prefs[KEY_MANUAL_PAUSED] ?: false,
                quietPackages = prefs[KEY_QUIET_PACKAGES] ?: emptySet(),
                enabledCharacterIds = prefs[KEY_ENABLED_CHARACTERS]
                    ?: setOf(DEFAULT_CHARACTER_ID),
                characterScale = (prefs[KEY_CHARACTER_SCALE] ?: 1.0f).coerceIn(0.75f, 2.0f),
                activityEnergy = (prefs[KEY_ACTIVITY_ENERGY] ?: 1.0f).coerceIn(0.5f, 2.0f),
                biplaneIntervalMinutes = (prefs[KEY_BIPLANE_INTERVAL_MIN] ?: 10).coerceIn(2, 60)
            )
        }

    suspend fun setManualPaused(paused: Boolean) {
        appContext.companionDataStore.edit { prefs ->
            prefs[KEY_MANUAL_PAUSED] = paused
        }
    }

    suspend fun toggleCharacterEnabled(characterId: String, enabled: Boolean) {
        appContext.companionDataStore.edit { prefs ->
            val current = prefs[KEY_ENABLED_CHARACTERS] ?: setOf(DEFAULT_CHARACTER_ID)
            prefs[KEY_ENABLED_CHARACTERS] = if (enabled) {
                current + characterId
            } else {
                current - characterId
            }
        }
    }

    suspend fun setCharacterScale(scale: Float) {
        appContext.companionDataStore.edit { prefs ->
            prefs[KEY_CHARACTER_SCALE] = scale.coerceIn(0.75f, 2.0f)
        }
    }

    suspend fun setActivityEnergy(energy: Float) {
        appContext.companionDataStore.edit { prefs ->
            prefs[KEY_ACTIVITY_ENERGY] = energy.coerceIn(0.5f, 2.0f)
        }
    }

    suspend fun setBiplaneIntervalMinutes(minutes: Int) {
        appContext.companionDataStore.edit { prefs ->
            prefs[KEY_BIPLANE_INTERVAL_MIN] = minutes.coerceIn(2, 60)
        }
    }

    suspend fun toggleQuietPackage(packageName: String, isQuiet: Boolean) {
        appContext.companionDataStore.edit { prefs ->
            val current = prefs[KEY_QUIET_PACKAGES] ?: emptySet()
            prefs[KEY_QUIET_PACKAGES] = if (isQuiet) {
                current + packageName
            } else {
                current - packageName
            }
        }
    }

    companion object {
        const val DEFAULT_CHARACTER_ID = "ace_aviator"

        private val KEY_MANUAL_PAUSED = booleanPreferencesKey("manual_paused")
        private val KEY_QUIET_PACKAGES = stringSetPreferencesKey("quiet_packages")
        private val KEY_ENABLED_CHARACTERS = stringSetPreferencesKey("enabled_characters")
        private val KEY_CHARACTER_SCALE = floatPreferencesKey("character_scale")
        private val KEY_ACTIVITY_ENERGY = floatPreferencesKey("activity_energy")
        private val KEY_BIPLANE_INTERVAL_MIN = intPreferencesKey("biplane_interval_minutes")
    }
}
