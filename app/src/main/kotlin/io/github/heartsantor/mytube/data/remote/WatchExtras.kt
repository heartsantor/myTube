package io.github.heartsantor.mytube.data.remote

import io.github.heartsantor.mytube.model.Chapter
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.Video
import kotlinx.serialization.json.JsonElement

/** How often the part of a video from [startMs] on was watched, from 0 to 1. */
data class HeatPoint(val startMs: Long, val durationMs: Long, val score: Float)

/**
 * What the page of a video tells besides the stream itself. All of it is a bonus: whatever is
 * missing or has changed is simply empty.
 */
data class WatchExtras(
    /** About 100 points of equal length, empty for new, small and live videos. */
    val heatMap: List<HeatPoint> = emptyList(),
    /** The part with the label "Most replayed". */
    val mostReplayedMs: LongRange? = null,
    /** Chapters found by YouTube, for videos without chapters of their own. */
    val autoChapters: List<Chapter> = emptyList(),
    /** Rounded, such as 2800. The comments themselves come with the exact number. -1 when unknown. */
    val commentCount: Long = -1,
    val related: List<MediaItemRef> = emptyList(),
    val relatedShorts: List<Video> = emptyList(),
    /** For [YouTubeRepository.moreRelated]. */
    val moreRelated: String? = null,
    /** The cards that YouTube shows after the end of the video. */
    val endScreen: List<Video> = emptyList(),
    /** For [YouTubeRepository.chatReplay], only set when a stream has ended and its chat was kept. */
    val chatReplay: String? = null,
) {
    internal companion object {
        private const val CHAPTERS = "engagement-panel-macro-markers-auto-chapters"
        private const val COMMENTS = "engagement-panel-comments-section"

        /** Reads the "next" answer. */
        fun parse(answer: JsonElement, now: Long = System.currentTimeMillis()): WatchExtras {
            val page = answer.at("contents.twoColumnWatchNextResults")
            val panels = answer.list("engagementPanels").mapNotNull { it.at("engagementPanelSectionListRenderer") }
                .associateBy { it.string("panelIdentifier") ?: it.string("targetId") }
            // The comments below the video have a token too, which must not be mixed up with this one.
            val related = InnerTubeItems.list(page.at("secondaryResults"), now)
            val chat = page.at("conversationBar.liveChatRenderer")
            val heat = answer.at("frameworkUpdates").findAll("macroMarkersListEntity").map { it.at("markersList") }
                .find { it.string("markerType") == "MARKER_TYPE_HEATMAP" }
            return WatchExtras(
                heatMap = heat.list("markers").mapNotNull(::heatPoint),
                mostReplayedMs = heat.list("markersDecoration.timedMarkerDecorations").firstNotNullOfOrNull { mark ->
                    val from = mark.long("visibleTimeRangeStartMillis") ?: return@firstNotNullOfOrNull null
                    mark.long("visibleTimeRangeEndMillis")?.let { from..it }
                },
                autoChapters = panels[CHAPTERS].findAll("macroMarkersListItemRenderer").mapNotNull(::chapter)
                    .distinctBy(Chapter::startMs),
                commentCount = YouTubeText.count(panels[COMMENTS].text("header.engagementPanelTitleHeaderRenderer.contextualInfo")),
                related = related.items.filterNot { it is Video && it.isShort },
                relatedShorts = related.items.filterIsInstance<Video>().filter { it.isShort },
                moreRelated = related.next,
                endScreen = answer.at("playerOverlays").findAll("endScreenVideoRenderer")
                    .mapNotNull { InnerTubeItems.video(it, now) },
                chatReplay = chat.string("continuations.0.reloadContinuationData.continuation").takeIf { chat.isTrue("isReplay") },
            )
        }

        private fun heatPoint(marker: JsonElement): HeatPoint? = HeatPoint(
            startMs = marker.long("startMillis") ?: return null,
            durationMs = marker.long("durationMillis") ?: return null,
            score = marker.string("intensityScoreNormalized")?.toFloatOrNull() ?: return null,
        )

        private fun chapter(item: JsonElement): Chapter? = Chapter(
            title = item.text("title") ?: return null,
            startMs = (item.long("onTap.watchEndpoint.startTimeSeconds")
                ?: YouTubeText.duration(item.text("timeDescription")) ?: return null) * 1000,
            thumbnail = item.image("thumbnail.thumbnails"),
        )
    }
}
