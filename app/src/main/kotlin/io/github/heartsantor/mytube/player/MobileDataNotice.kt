package io.github.heartsantor.mytube.player

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import io.github.heartsantor.mytube.data.settings.Settings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

private val Context.dataStore by preferencesDataStore("mobile_data")
private val TOLD = booleanPreferencesKey("told")

/** Tells once that videos use mobile data now, and again only after another connection. Starting the app anew is no reason. */
class MobileDataNotice internal constructor(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.dataStore)

    /** @param tell may wait for a good moment, and is stopped when the connection changes */
    suspend fun follow(mobileData: Flow<Boolean>, tell: suspend () -> Unit) = mobileData.collectLatest { isMobile ->
        val told = store.data.first()[TOLD] == true
        if (isMobile && !told) tell()
        if (isMobile != told) store.edit { it[TOLD] = isMobile }
    }
}

/** The "480" of 480p that the current video has at most on mobile data. Null is no limit. */
internal fun mobileDataLines(settings: Settings, tracks: TrackOptions): Int? =
    if (tracks.qualityMode == QualityMode.FIXED) tracks.selectedQuality?.lines
    else qualityLimit(
        tracks.qualityMode, fixed = null, settings.maxHeightMobile, displayLines = Int.MAX_VALUE, windowLines = null, settings.dataSaver,
    ).maxLines.takeIf { it < Int.MAX_VALUE }
