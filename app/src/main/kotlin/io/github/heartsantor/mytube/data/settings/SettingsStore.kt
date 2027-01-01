package io.github.heartsantor.mytube.data.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore("settings")

class SettingsStore(context: Context, scope: CoroutineScope) {
    private val store = context.applicationContext.dataStore
    private val values = store.data.map(::decode)

    /** Read once up front, so the first frame already has the right theme. */
    val settings: StateFlow<Settings> =
        values.stateIn(scope, SharingStarted.Eagerly, runBlocking { values.first() })

    val current get() = settings.value

    suspend fun update(change: (Settings) -> Settings) {
        store.edit { it[KEY] = json.encodeToString(change(decode(it))) }
    }

    private fun decode(preferences: Preferences): Settings =
        preferences[KEY]?.let { runCatching { json.decodeFromString<Settings>(it) }.getOrNull() } ?: Settings()

    private companion object {
        val KEY = stringPreferencesKey("settings")
        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
    }
}
