package io.github.heartsantor.mytube.data.remote

import io.github.heartsantor.mytube.model.Comment
import kotlinx.serialization.json.JsonElement

enum class CommentOrder(internal val code: Long) { TOP(0), NEWEST(1) }

class CommentPage(
    val comments: ResultPage<CommentThread>,
    val disabled: Boolean,
    /** The exact number with all answers, -1 when unknown. Only the first page has it. */
    val count: Long = -1,
)

class CommentThread(val comment: Comment, val replies: (suspend () -> ResultPage<CommentThread>)?)

/** Reads comments. Each one is spread over the answer: the order is in one place, the texts in another. */
internal class Comments(answer: JsonElement, private val now: Long = System.currentTimeMillis()) {
    class Thread(val comment: Comment, val repliesToken: String?)

    private val entities = answer.list("frameworkUpdates.entityBatchUpdate.mutations")
        .associate { it.string("entityKey") to it.at("payload") }
    private val lists = answer.list("onResponseReceivedEndpoints").flatMap {
        it.list("reloadContinuationItemsCommand.continuationItems") + it.list("appendContinuationItemsAction.continuationItems")
    }

    /** Comments with their answers, or the answers to one comment, which come without that wrapper. */
    val threads: List<Thread> = lists.mapNotNull { item ->
        val thread = item.at("commentThreadRenderer")
        val view = thread.at("commentViewModel.commentViewModel") ?: item.at("commentViewModel") ?: return@mapNotNull null
        val replies = thread.at("replies.commentRepliesRenderer")
        comment(view, creatorReplied = replies.at("viewRepliesCreatorThumbnail") != null)
            ?.let { Thread(it, replies.at("contents").find("token").string()) }
    }

    val next: String? = lists.firstNotNullOfOrNull { it.at("continuationItemRenderer") }.find("token").string()

    val count: Long = YouTubeText.count(lists.firstNotNullOfOrNull { it.text("commentsHeaderRenderer.countText") })

    /** The way to the newest comments first. Only the first page has it. */
    val newest: String? = lists.firstNotNullOfOrNull { it.at("commentsHeaderRenderer") }
        .list("sortMenu.sortFilterSubMenuRenderer.subMenuItems").getOrNull(CommentOrder.NEWEST.ordinal).find("token").string()

    /** A video without comments still has the header above them, a video with comments switched off has neither. */
    val disabled: Boolean = threads.isEmpty() && lists.none { it.at("commentsHeaderRenderer") != null }

    private fun comment(view: JsonElement, creatorReplied: Boolean): Comment? {
        val payload = entities[view.string("commentKey")].at("commentEntityPayload") ?: return null
        val state = entities[view.string("toolbarStateKey")].at("engagementToolbarStateEntityPayload")
        val age = payload.string("properties.publishedTime")
        val edited = age.orEmpty().endsWith(EDITED)
        return Comment(
            id = payload.string("properties.commentId") ?: return null,
            author = payload.string("author.displayName").orEmpty(),
            authorId = payload.string("author.channelId").orEmpty(),
            authorAvatar = payload.string("author.avatarThumbnailUrl"),
            textHtml = RichText.html(payload.at("properties.content")),
            publishedText = age?.removeSuffix(EDITED),
            publishedAt = YouTubeText.date(age, now),
            likes = payload.string("toolbar.likeCountNotliked")?.takeIf { it.isNotBlank() && it != "0" },
            replyCount = YouTubeText.count(payload.string("toolbar.replyCount")).coerceAtLeast(0).toInt(),
            pinned = view.at("pinnedText") != null,
            hearted = state.string("heartState") == "TOOLBAR_HEART_STATE_HEARTED",
            byUploader = payload.isTrue("author.isCreator"),
            edited = edited,
            verified = payload.isTrue("author.isVerified") || payload.isTrue("author.isArtist"),
            creatorReplied = creatorReplied,
        )
    }

    companion object {
        private const val EDITED = " (edited)"
        private const val SECTION = "comments-section"

        /**
         * The token for the first page. YouTube would only give it out with the page of the video,
         * which is many times larger than the comments.
         */
        fun token(videoId: String, order: CommentOrder): String = Proto.encode {
            message(2) { text(2, videoId) }
            number(3, 6)
            message(6) {
                message(4) {
                    text(4, videoId)
                    number(6, order.code)
                    number(15, 2)
                }
                text(8, SECTION)
            }
        }.replace("=", "%3D")
    }
}
