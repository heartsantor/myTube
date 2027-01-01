package io.github.heartsantor.mytube.data.remote

import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.PollChoice
import io.github.heartsantor.mytube.model.Post
import io.github.heartsantor.mytube.model.RemotePlaylist
import kotlinx.serialization.json.JsonElement

/** @property comments null when nobody can write any */
class PostDetails(val post: Post, val comments: (suspend (CommentOrder) -> CommentPage)?)

/** The posts of a channel. Voting, liking and answering need an account, so they can only be read. */
internal object Posts {

    fun parse(answer: JsonElement, channel: Channel, now: Long = System.currentTimeMillis()): List<Post> =
        answer.findAll("backstagePostRenderer").mapNotNull { post(it, channel, now) }.distinctBy(Post::id)

    /** Asks for the page of one post. */
    fun params(postId: String, channelId: String): String = Proto.encode {
        message(56) {
            text(2, channelId)
            text(3, postId)
            text(11, channelId)
        }
    }

    private fun post(post: JsonElement, channel: Channel, now: Long): Post? {
        val attachment = post.at("backstageAttachment")
        val poll = attachment.at("pollRenderer")
        val published = post.text("publishedTimeText")
        return Post(
            id = post.string("postId") ?: return null,
            channel = author(post) ?: channel,
            textHtml = RichText.html(post.at("contentText")),
            publishedText = published,
            publishedAt = YouTubeText.date(published, now),
            likes = YouTubeText.count(post.text("voteCount")),
            comments = YouTubeText.count(post.text("actionButtons.commentActionButtonsRenderer.replyButton.buttonRenderer.text")),
            images = attachment.findAll("backstageImageRenderer")
                .mapNotNull { it.image("image.thumbnails", maxWidth = 1_280) },
            video = attachment.at("videoRenderer")?.let { InnerTubeItems.video(it, now) },
            playlist = InnerTubeItems.list(attachment, now).items.filterIsInstance<RemotePlaylist>().firstOrNull(),
            pollChoices = poll.list("choices").mapNotNull(::choice),
            pollVotes = YouTubeText.count(poll.text("totalVotes")),
        )
    }

    /** A shared post comes from another channel. */
    private fun author(post: JsonElement): Channel? {
        val author = post.at("authorText.runs.0")
        return Channel(
            id = author.string("navigationEndpoint.browseEndpoint.browseId") ?: return null,
            name = author.string("text") ?: return null,
            avatar = post.image("authorThumbnail.thumbnails"),
        )
    }

    private fun choice(choice: JsonElement): PollChoice? = PollChoice(
        text = choice.text("text") ?: return null,
        image = choice.image("image.thumbnails"),
        share = choice.string("voteRatioIfNotSelected")?.toFloatOrNull(),
    )
}
