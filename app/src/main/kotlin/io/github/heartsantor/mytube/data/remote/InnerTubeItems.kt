package io.github.heartsantor.mytube.data.remote

import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.YouTubeIds
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The cards of one answer in their order, and the token that loads more of them. */
internal class ItemPage(val items: List<MediaItemRef>, val next: String?)

/** Items on a channel's own pages leave out whose they are. */
internal fun Video.ownedBy(channel: Channel) = copy(
    channelId = channelId.ifEmpty { channel.id },
    channelName = channelName.ifEmpty { channel.name },
    channelAvatar = channelAvatar ?: channel.avatar,
)

internal fun MediaItemRef.ownedBy(channel: Channel): MediaItemRef = when (this) {
    is Video -> ownedBy(channel)
    is RemotePlaylist -> copy(channelName = channelName.ifEmpty { channel.name })
    is Channel -> this
}

/**
 * Turns YouTube's "renderers", the building blocks of its pages, into the app's own models.
 *
 * The same few renderers appear on every page, only nested differently. So instead of following one
 * exact path per page, [page] walks through the answer and picks up every renderer it knows.
 */
internal object InnerTubeItems {
    /** The parts of an answer that hold lists. The header and the side panels have buttons and tokens of their own. */
    private val LIST_PARTS = listOf(
        "contents", "onResponseReceivedActions", "onResponseReceivedCommands", "onResponseReceivedEndpoints",
    )
    private val SKIPPED = setOf("header", "adSlotRenderer")
    private val PARSERS: Map<String, (JsonElement, Long) -> MediaItemRef?> = mapOf(
        "lockupViewModel" to ::lockup,
        "shortsLockupViewModel" to ::short,
        "channelRenderer" to { renderer, _ -> channel(renderer) },
        "gridChannelRenderer" to { renderer, _ -> channel(renderer) },
        "videoRenderer" to ::video,
        "gridVideoRenderer" to ::video,
        "compactVideoRenderer" to ::video,
        "channelVideoPlayerRenderer" to ::video,
        "endScreenVideoRenderer" to ::video,
        "playlistVideoRenderer" to ::video,
        "playlistPanelVideoRenderer" to ::video,
    )

    /** Names with "s" at the end are whole lists, whose first token can be anything. */
    private val NEXT_PAGE = setOf("continuationItemRenderer", "continuationItemViewModel")
    private const val CARD_TYPE = "LOCKUP_CONTENT_TYPE_"

    /** The same card also shows channels, games and things to buy. */
    private val PLAYLIST_TYPES = setOf("PLAYLIST", "ALBUM", "PODCAST", "COURSE", "SHOW", "STATION")

    /** The main list of an answer. */
    fun page(answer: JsonElement, now: Long = System.currentTimeMillis()): ItemPage =
        list(JsonArray(LIST_PARTS.mapNotNull(answer::at)), now)

    /** The rows of a topic page, each with its own cards. */
    fun shelves(answer: JsonElement, now: Long = System.currentTimeMillis()): List<List<MediaItemRef>> =
        listOf("richShelfRenderer", "shelfRenderer").flatMap { answer.at("contents").findAll(it) }
            .map { list(it, now).items }
            .filter { it.isNotEmpty() }

    fun list(part: JsonElement?, now: Long): ItemPage {
        val items = mutableListOf<MediaItemRef>()
        var next: String? = null
        walk(part) { name, renderer ->
            val parser = PARSERS[name]
            when {
                parser != null -> parser(renderer, now)?.let(items::add)
                name in NEXT_PAGE -> next = renderer.find("token").string() ?: next
            }
            parser != null
        }
        return ItemPage(items.distinctBy(MediaItemRef::key), next)
    }

    /** Calls [visit] for everything below [element] in order, without going into what it has taken. */
    private fun walk(element: JsonElement?, visit: (String, JsonElement) -> Boolean) {
        when (element) {
            is JsonObject -> element.forEach { (name, value) ->
                if (name !in SKIPPED && !visit(name, value)) walk(value, visit)
            }
            is JsonArray -> element.forEach { walk(it, visit) }
            else -> Unit
        }
    }

    /** The older card, still used in search, on topic pages and for live streams. */
    fun video(renderer: JsonElement, now: Long): Video? {
        val id = renderer.string("videoId") ?: return null
        val title = renderer.text("title") ?: return null
        val badges = renderer.list("badges").mapNotNull { it.string("metadataBadgeRenderer.style") }
        if (badges.any(::isMembersOnly)) return null

        val owner = renderer.at("ownerText") ?: renderer.at("shortBylineText")
        val overlay = renderer.list("thumbnailOverlays").firstNotNullOfOrNull { it.at("thumbnailOverlayTimeStatusRenderer") }
        val style = overlay.string("style")
        val age = renderer.text("publishedTimeText")
        val views = renderer.text("viewCountText") ?: renderer.text("shortViewCountText")
        return Video(
            id = id,
            title = title,
            // When several channels made it together, there is a list of them, the main one first.
            channelId = channelId(owner),
            channelName = owner.text().orEmpty(),
            channelAvatar = renderer.image(
                "channelThumbnailSupportedRenderers.channelThumbnailWithLinkRenderer.thumbnail.thumbnails",
            ) ?: renderer.image("channelThumbnail.thumbnails"),
            // The video at the top of a channel comes without one.
            thumbnail = renderer.image("thumbnail.thumbnails") ?: YouTubeIds.pictureUrl(id),
            moving = renderer.image("richThumbnail.movingThumbnailRenderer.movingThumbnailDetails.thumbnails"),
            durationSec = YouTubeText.duration(renderer.text("lengthText") ?: overlay.text("text")) ?: 0,
            views = YouTubeText.count(views),
            publishedText = age,
            publishedAt = renderer.long("upcomingEventData.startTime")?.times(1000) ?: YouTubeText.date(age, now),
            // The video at the top of a channel only says it with its viewers.
            isLive = style == "LIVE" || badges.any { it.endsWith("LIVE_NOW") } || views.orEmpty().endsWith(" watching"),
            isShort = style == "SHORTS" || renderer.at("navigationEndpoint.reelWatchEndpoint") != null,
        )
    }

    /** The last videos of the channel somebody has searched for. YouTube shows them in a box beside the results. */
    fun videosBesideSearch(answer: JsonElement, now: Long): List<Video> {
        val box = answer.at("contents").find("universalWatchCardRenderer")
        val header = box.at("header.watchCardRichHeaderRenderer")
        val channel = Channel(channelId(header.at("titleNavigationEndpoint")), header.text("title").orEmpty(), header.image("avatar.thumbnails"))
        return box.at("sections").findAll("watchCardCompactVideoRenderer").mapNotNull { card ->
            // "4.2m views • 8 days ago"
            val numbers = card.text("subtitle").orEmpty().split(" • ")
            val age = numbers.getOrNull(1)
            Video(
                id = card.string("navigationEndpoint.watchEndpoint.videoId") ?: return@mapNotNull null,
                title = card.text("title") ?: return@mapNotNull null,
                thumbnail = card.image("thumbnail.thumbnails"),
                durationSec = YouTubeText.duration(card.text("lengthText")) ?: 0,
                views = YouTubeText.count(numbers.first()),
                publishedText = age,
                publishedAt = YouTubeText.date(age, now),
            ).ownedBy(channel)
        }
    }

    /** The newer card, one layout for videos, playlists, podcasts and courses. */
    private fun lockup(card: JsonElement, now: Long): MediaItemRef? {
        val id = card.string("contentId") ?: return null
        val data = card.at("metadata.lockupMetadataViewModel")
        val title = data.text("title") ?: return null
        val type = card.string("contentType").orEmpty().removePrefix(CARD_TYPE)
        val rows = data.list("metadata.contentMetadataViewModel.metadataRows")
        val parts = rows.flatMap { it.list("metadataParts") }.filter { it.text("text") != null }
        val overlays = card.at("contentImage").findAll("thumbnailBadgeViewModel")
        if (type in PLAYLIST_TYPES) {
            val owner = parts.firstOrNull()?.text("text")
                .takeIf { type != "SHOW" && it !in setOf("Playlist", "Course", "Podcast") }
            return RemotePlaylist(
                id = id,
                title = title,
                thumbnail = card.at("contentImage").find("sources").image(),
                channelName = owner.orEmpty(),
                videoCount = overlays.maxOfOrNull { YouTubeText.count(it.text("text")) } ?: -1,
            )
        }
        if (type != "VIDEO" && type != "SHORT") return null
        if (rows.flatMap { it.list("badges") }.any { isMembersOnly(it.string("badgeViewModel.badgeStyle").orEmpty()) }) return null

        val views = parts.find(::isViews)
        val date = parts.find { it !== views && YouTubeText.date(it.text("text"), now) != null }
        // What is left is the owner. In a channel's own tabs the cards leave it out.
        val owner = parts.find { it !== views && it !== date }
        return Video(
            id = id,
            title = title,
            channelId = channelId(owner).ifEmpty { channelId(data.at("image")) },
            channelName = owner.text("text").orEmpty(),
            channelAvatar = data.at("image").find("sources").image(),
            thumbnail = card.image("contentImage.thumbnailViewModel.image.sources"),
            moving = card.list("contentImage.thumbnailViewModel.overlays")
                .firstNotNullOfOrNull { it.image("animatedThumbnailOverlayViewModel.thumbnail.sources") },
            durationSec = overlays.firstNotNullOfOrNull { YouTubeText.duration(it.text("text")) } ?: 0,
            views = YouTubeText.count(views.text("text")),
            publishedText = date.text("text"),
            publishedAt = YouTubeText.date(date.text("text"), now),
            isLive = overlays.any { it.string("badgeStyle").orEmpty().endsWith("_LIVE") },
            isShort = type == "SHORT",
        )
    }

    private fun channelId(owner: JsonElement?): String =
        owner.findAll("browseId").firstNotNullOfOrNull { id -> id.string()?.takeIf { it.startsWith("UC") } }.orEmpty()

    private fun isViews(part: JsonElement): Boolean =
        part.string("leadingIcon.name") == "PLAY_ARROW_OUTLINED" ||
            part.text("text").orEmpty().let { text ->
                VIEW_WORDS.any { text.endsWith(it) } && YouTubeText.count(text) >= 0
            }

    private val VIEW_WORDS = listOf(" view", " views", " watching", " watching now", " waiting")

    private fun short(card: JsonElement, now: Long): Video? {
        val id = card.string("onTap.innertubeCommand.reelWatchEndpoint.videoId") ?: return null
        // "48m views · 1 yr ago", the age only in search.
        val details = card.list("overlayMetadata.secondRow.metadataParts").firstNotNullOfOrNull { it.text("text") }
            ?: card.text("overlayMetadata.secondaryText")
        val age = details?.substringAfter(" · ", "")?.ifEmpty { null }
        return Video(
            id = id,
            title = card.text("overlayMetadata.primaryText") ?: return null,
            thumbnail = card.at("thumbnailViewModel").find("sources").image(),
            views = YouTubeText.count(details?.substringBefore(" · ")),
            publishedText = age,
            publishedAt = YouTubeText.date(age, now),
            isShort = true,
        )
    }

    private fun channel(renderer: JsonElement): Channel? {
        // Search shows the handle where the subscribers used to be, and those where the videos were.
        val subscribers = listOf("subscriberCountText", "videoCountText").mapNotNull { renderer.text(it) }
            .find { "subscriber" in it }
        return Channel(
            id = renderer.string("channelId") ?: return null,
            name = renderer.text("title") ?: return null,
            avatar = renderer.image("thumbnail.thumbnails"),
            subscribers = YouTubeText.count(subscribers),
            verified = isVerified(renderer.at("ownerBadges")),
        )
    }

    /** Verified channels have a check mark, artists a note. Older parts name the icon differently. */
    fun isVerified(element: JsonElement?): Boolean = (element.findAll("iconType") + element.findAll("imageName")).any {
        it.string().orEmpty().startsWith("CHECK_CIRCLE") || it.string() == "AUDIO_BADGE"
    }

    /** Such videos cannot be played without an account, so they would only be a dead end. */
    private fun isMembersOnly(badgeStyle: String) = badgeStyle.endsWith("MEMBERS_ONLY")
}

/** Takes one card from every row in turn, so that not one row fills the top of the list. */
internal fun <T : MediaItemRef> mixed(rows: List<List<T>>): List<T> =
    (0 until (rows.maxOfOrNull { it.size } ?: 0))
        .flatMap { i -> rows.mapNotNull { it.getOrNull(i) } }
        .distinctBy(MediaItemRef::key)
