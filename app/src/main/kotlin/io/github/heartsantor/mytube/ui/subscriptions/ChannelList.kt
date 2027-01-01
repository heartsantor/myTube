package io.github.heartsantor.mytube.ui.subscriptions

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import java.util.concurrent.TimeUnit

enum class ChannelOrder(@StringRes val label: Int) {
    NAME(R.string.channels_by_name),
    UPLOAD(R.string.channels_by_upload),
    WATCHED(R.string.channels_by_watched),
}

/** @property newest when the channel last uploaded something; null when that is not known */
@Immutable
data class ListedChannel(val subscription: SubscriptionEntity, val newest: Long?) {
    val id get() = subscription.channelId

    fun isSilent(now: Long) = newest != null && now - newest > YEAR_MS
}

private val YEAR_MS = TimeUnit.DAYS.toMillis(365)

/**
 * @param channels sorted by name, which also decides where two are equal
 * @param group null for all, which is also shown when the group is gone
 */
fun listChannels(
    channels: List<SubscriptionEntity>,
    query: String,
    group: String?,
    order: ChannelOrder,
    newest: Map<String, Long>,
    watched: Map<String, Int>,
): List<ListedChannel> {
    val members = channels.filter { group in it.groups }
    val found = members.ifEmpty { channels }
        .filter { it.name.contains(query.trim(), ignoreCase = true) }
        .map { ListedChannel(it, newest[it.channelId]) }
    return when (order) {
        ChannelOrder.NAME -> found
        ChannelOrder.UPLOAD -> found.sortedByDescending { it.newest ?: 0L }
        ChannelOrder.WATCHED -> found.sortedByDescending { watched[it.id] ?: 0 }
    }
}
