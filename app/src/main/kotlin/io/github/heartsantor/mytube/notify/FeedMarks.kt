package io.github.heartsantor.mytube.notify

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.dataStore by preferencesDataStore("feed_marks")

/** How current the stored feed is, and how much of it the user has had in front of them. */
class FeedMarks(context: Context) {
    private val store = context.applicationContext.dataStore

    /** When all channels were last looked through. */
    suspend fun checkedAt() = get(CHECKED_AT)
    suspend fun setCheckedAt(time: Long) = set(CHECKED_AT, time)

    /** Uploads up to this moment were on the page "Subscriptions" in an earlier visit. */
    suspend fun seenUntil() = get(SEEN_UNTIL)
    suspend fun setSeenUntil(time: Long) = set(SEEN_UNTIL, time)

    private suspend fun get(key: Preferences.Key<Long>) = store.data.first()[key] ?: 0L

    private suspend fun set(key: Preferences.Key<Long>, value: Long) {
        store.edit { it[key] = value }
    }

    private companion object {
        val CHECKED_AT = longPreferencesKey("checkedAt")
        val SEEN_UNTIL = longPreferencesKey("seenUntil")
    }
}
