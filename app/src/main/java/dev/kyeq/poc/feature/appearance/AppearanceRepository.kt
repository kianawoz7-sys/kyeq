package dev.kyeq.poc.feature.appearance

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Presentation preference only; no theme value is part of the audio configuration. */
enum class ThemePreference(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

data class AppearanceState(
    val theme: ThemePreference = ThemePreference.SYSTEM,
    val loaded: Boolean = false,
    val error: String? = null,
)

// The context delegate owns a single DataStore instance even across activity recreation.
private val Context.appearanceDataStore by preferencesDataStore(name = "kyeq_appearance")

class AppearanceRepository(private val store: DataStore<Preferences>, scope: CoroutineScope) {
    constructor(context: Context, scope: CoroutineScope) : this(context.applicationContext.appearanceDataStore, scope)

    private val key = stringPreferencesKey("theme_v1")
    private val mutable = MutableStateFlow(AppearanceState())
    val state = mutable.asStateFlow()

    init {
        scope.launch {
            store.data.catch { error ->
                if (error is CancellationException) throw error
                mutable.update { it.copy(loaded = true, error = "Couldn't read your appearance preference.") }
            }.collect { preferences ->
                val stored = preferences[key]
                val theme = ThemePreference.entries.firstOrNull { it.name == stored } ?: ThemePreference.SYSTEM
                mutable.value = AppearanceState(theme = theme, loaded = true)
            }
        }
    }

    suspend fun setTheme(theme: ThemePreference) {
        try {
            store.edit { it[key] = theme.name }
            // Also allows a committed change to recover the UI after an earlier read error.
            mutable.value = AppearanceState(theme = theme, loaded = true)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            mutable.update { it.copy(error = "Couldn't save your appearance preference. Please try again.") }
        }
    }
}
