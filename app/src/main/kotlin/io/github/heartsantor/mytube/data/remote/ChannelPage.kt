package io.github.heartsantor.mytube.data.remote

import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.Video
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException

/** The lists of a channel, named by the last part of their address. */
enum class ChannelTab(internal val path: String) {
    VIDEOS("videos"),
    SHORTS("shorts"),
    LIVE("streams"),
    RELEASES("releases"),
    PODCASTS("podcasts"),
    COURSES("courses"),
    PLAYLISTS("playlists"),
}

/** Offered for videos, Shorts and live streams. */
enum class ChannelOrder(internal val label: String) { LATEST("Latest"), POPULAR("Popular"), OLDEST("Oldest") }

data class ChannelLink(val title: String, val url: String)

/**
 * A row on the first page of a channel. [playlistId] or [tab] leads to everything the row is a part of.
 *
 * @param title null for the one video the channel greets its visitors with
 */
data class ChannelShelf(
    val title: String?,
    val items: List<MediaItemRef>,
    val playlistId: String? = null,
    val tab: ChannelTab? = null,
) {
    val key get() = "$title:${items.first().key}"
}

class ChannelDetails internal constructor(
    val channel: Channel,
    /** Such as "@name". */
    val handle: String?,
    val banner: String?,
    val description: String,
    /** -1 when unknown. */
    val videoCount: Long,
    /** The one link that YouTube shows first. All of them are in [ChannelAbout]. */
    val link: ChannelLink?,
    val hasPosts: Boolean,
    /** Also true while it is not known that the first page is empty. */
    val hasHome: Boolean,
    /** Null while nobody has asked for the first page. Empty when the channel has put nothing there. */
    internal val shelves: List<ChannelShelf>?,
    internal val aboutToken: String?,
    internal val tabParams: Map<ChannelTab, String>,
    /** First pages that are already here. Opening a channel brings its videos along. */
    internal val pages: ConcurrentHashMap<ChannelTab, ChannelTabPage>,
) {
    val tabs get() = ChannelTab.entries.filter { it in tabParams }

    /** What [YouTubeRepository.channelTab] can sort a tab by, known once the tab has been opened. */
    fun orders(tab: ChannelTab): List<ChannelOrder> = pages[tab]?.orders?.keys.orEmpty().sorted()
}

/** What a channel tells about itself on request. */
class ChannelAbout(
    val links: List<ChannelLink>,
    val country: String?,
    val joinedAt: Long?,
    /** All views of all videos together, -1 when unknown. */
    val views: Long,
)

/** The first page of a tab, with one token for each order YouTube offers. */
internal class ChannelTabPage(answer: JsonElement, now: Long = System.currentTimeMillis()) {
    val page = InnerTubeItems.page(answer, now)
    val orders: Map<ChannelOrder, String> = answer.findAll("chipViewModel").mapNotNull { chip ->
        val order = ChannelOrder.entries.find { it.label == chip.text("text") } ?: return@mapNotNull null
        chip.find("token").string()?.let { order to it }
    }.toMap()
}

internal object ChannelPage {
    private const val HOME = "featured"

    fun parse(answer: JsonElement, now: Long = System.currentTimeMillis()): ChannelDetails {
        val data = answer.at("metadata.channelMetadataRenderer")
        val id = data.string("externalId") ?: throw ContentNotAvailableException(
            answer.list("alerts").firstNotNullOfOrNull { it.text("alertRenderer.text") } ?: "No such channel",
        )
        val header = answer.at("header.pageHeaderRenderer.content.pageHeaderViewModel")
        val facts = header.list("metadata.contentMetadataViewModel.metadataRows")
            .flatMap { it.list("metadataParts") }.mapNotNull { it.text("text") }
        val tabs = answer.list("contents.twoColumnBrowseResultsRenderer.tabs").mapNotNull { it.at("tabRenderer") }
        val params = tabs.mapNotNull { tab -> params(tab)?.let { path(tab) to it } }.toMap()
        val selected = tabs.find { it.isTrue("selected") }
        val open = selected?.let { tab -> ChannelTab.entries.find { it.path == path(tab) } }
        val channel = Channel(
            id = id,
            name = data.string("title").orEmpty(),
            avatar = data.image("avatar.thumbnails"),
            subscribers = YouTubeText.count(facts.find { "subscriber" in it }),
            verified = InnerTubeItems.isVerified(header.at("title")),
        )

        val shelves = selected?.takeIf { path(it) == HOME }?.let { shelves(it, channel, now) }

        return ChannelDetails(
            channel = channel,
            handle = facts.find { it.startsWith("@") },
            banner = header.image("banner.imageBannerViewModel.image.sources", maxWidth = 1_280),
            description = data.string("description").orEmpty(),
            videoCount = YouTubeText.count(facts.find { it.endsWith(" video") || it.endsWith(" videos") }),
            link = header.at("attribution.attributionViewModel.text")?.let { text ->
                val url = RichText.url(text.at("commandRuns.0.onTap.innertubeCommand"))
                url?.let { ChannelLink(text.string("content").orEmpty().trim(), it) }
            },
            hasPosts = "posts" in params,
            hasHome = HOME in params && shelves?.isEmpty() != true,
            shelves = shelves,
            aboutToken = header.at("attribution").find("token").string() ?: header.at("description").find("token").string(),
            tabParams = ChannelTab.entries.mapNotNull { tab -> params[tab.path]?.let { tab to it } }.toMap(),
            pages = ConcurrentHashMap<ChannelTab, ChannelTabPage>().apply {
                if (open != null) put(open, ChannelTabPage(answer, now))
            },
        )
    }

    /** Posts are left out, they have a tab of their own. */
    private fun shelves(home: JsonElement, channel: Channel, now: Long): List<ChannelShelf> =
        home.list("content.sectionListRenderer.contents").flatMap { it.list("itemSectionRenderer.contents") }.mapNotNull { part ->
            val (kind, shelf) = (part as? JsonObject)?.entries?.firstOrNull() ?: return@mapNotNull null
            val items = InnerTubeItems.list(part, now).items.map { it.ownedBy(channel) }.ifEmpty { return@mapNotNull null }
            val allShorts = items.all { it is Video && it.isShort }
            ChannelShelf(
                title = shelf.text("title").takeIf { kind.endsWith("helfRenderer") },
                items = items,
                playlistId = shelf.string("endpoint.browseEndpoint.browseId")?.takeIf { it.startsWith("VL") }?.drop(2),
                tab = if (allShorts) ChannelTab.SHORTS else ChannelTab.entries.find { it.path == path(shelf) },
            )
        }.distinctBy(ChannelShelf::key)

    private fun path(tab: JsonElement) =
        tab.string("endpoint.commandMetadata.webCommandMetadata.url").orEmpty().substringBefore('?').substringAfterLast('/')

    private fun params(tab: JsonElement) = tab.string("endpoint.browseEndpoint.params")

    fun about(answer: JsonElement): ChannelAbout? {
        val about = answer.find("aboutChannelViewModel") ?: return null
        return ChannelAbout(
            links = about.list("links").mapNotNull { entry ->
                val link = entry.at("channelExternalLinkViewModel")
                val url = RichText.url(link.at("link.commandRuns.0.onTap.innertubeCommand")) ?: return@mapNotNull null
                ChannelLink(link.text("title") ?: url, url)
            },
            country = about.text("country"),
            joinedAt = YouTubeText.date(about.text("joinedDateText"), now = 0),
            views = YouTubeText.count(about.text("viewCountText")),
        )
    }
}
