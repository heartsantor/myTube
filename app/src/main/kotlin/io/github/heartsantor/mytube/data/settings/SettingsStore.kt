package io.github.heartsantor.mytube.data.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore("settings")

class SettingsStore(context: Context, scope: CoroutineScope) {
    private val store = context.applicationContext.dataStore
    private val values = store.data.map(::decode).flowOn(Dispatchers.Default)
    private val first = scope.async(Dispatchers.IO) { values.first() }

    /** The first frame needs the right theme, so this waits for the file. By then most of it has been read. */
    val settings: StateFlow<Settings> by lazy {
        values.stateIn(scope, SharingStarted.Eagerly, runBlocking { first.await() })
    }

    val current get() = settings.value

    /** Nothing that happens now is remembered. Ends with the app, so nobody stays in it by accident. */
    val incognito = MutableStateFlow(false)

    val savesHistory get() = current.saveHistory && !incognito.value
    val savesSearches get() = current.saveSearches && !incognito.value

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
