package io.github.heartsantor.mytube.ui

import io.github.heartsantor.mytube.model.YouTubeIds
import kotlinx.serialization.Serializable

// Main pages
@Serializable data object HomeRoute
@Serializable data object ShortsRoute
@Serializable data object SubscriptionsRoute
@Serializable data object LibraryRoute

// Pages opened from others

/** One Short and then others. What was around it is handed over by `OpenedShort`. */
@Serializable data class ShortRoute(val id: String)

@Serializable data class SearchRoute(val query: String? = null)
/** [tab] is the one to start with, see [YouTubeIds.Link.Channel]. */
@Serializable data class ChannelRoute(val id: String, val tab: String? = null)

/** Without [channelId] YouTube has to be asked for it first. */
@Serializable data class PostRoute(val id: String, val channelId: String? = null)
@Serializable data class PlaylistRoute(val id: String)
@Serializable data object AllChannelsRoute
@Serializable data object NotificationsRoute
@Serializable data object HistoryRoute
@Serializable data object PlaylistsRoute
@Serializable data object LikedRoute
@Serializable data object MomentsRoute
@Serializable data object WatchTimeRoute
@Serializable data class LocalPlaylistRoute(val id: Long)

/** [page] names a part of the settings; null is the overview. */
@Serializable data class SettingsRoute(val page: String? = null)

/** Something outside the UI, such as a shared link, asks to show a screen. */
sealed interface AppRequest {
    data class OpenLink(val link: YouTubeIds.Link) : AppRequest
    /** Another app has shared a video, which is no reason to stop what plays. */
    data class Share(val link: YouTubeIds.Link.Video) : AppRequest
    data class Search(val query: String) : AppRequest
    data class Open(val route: Any) : AppRequest
    data object ShowPlayer : AppRequest
}
