package io.github.heartsantor.mytube.data.remote

import io.github.heartsantor.mytube.model.ChatMessage
import kotlinx.serialization.json.JsonElement

/** The newest messages of a running chat. */
class ChatPage(
    val messages: List<ChatMessage>,
    /** For the following messages, null when the chat is over. */
    val next: String?,
    /** How long YouTube wants the app to wait before it asks again. */
    val waitMs: Long,
    val allMessages: String? = null,
)

/** A piece of the chat of an ended stream, with a position in every message. */
class ChatReplayPage(val messages: List<ChatMessage>, val next: String?, val allMessages: String? = null)

/** Reads the chat of live streams. Kinds of messages that are not known are left out. */
internal class LiveChat(answer: JsonElement) {
    private val page = answer.at("continuationContents.liveChatContinuation")
    private val continuations = page.list("continuations").flatMap { entry ->
        listOf("invalidationContinuationData", "timedContinuationData", "liveChatReplayContinuationData", "reloadContinuationData")
            .mapNotNull(entry::at)
    }

    val next: String? = continuations.firstNotNullOfOrNull { it.string("continuation") }

    /** Starts the chat with every message. YouTube first leaves out what looks like spam. Only the first page has it. */
    val allMessages: String? = page.list("header.liveChatHeaderRenderer.viewSelector.sortFilterSubMenuRenderer.subMenuItems")
        .getOrNull(1)?.string("continuation.reloadContinuationData.continuation")

    val waitMs: Long = (continuations.firstNotNullOfOrNull { it.long("timeoutMs") } ?: DEFAULT_WAIT_MS)
        .coerceIn(MIN_WAIT_MS, MAX_WAIT_MS)

    val messages: List<ChatMessage> = page.list("actions").flatMap { action ->
        val replay = action.at("replayChatItemAction") ?: return@flatMap listOfNotNull(message(action, null))
        replay.list("actions").mapNotNull { message(it, replay.long("videoOffsetTimeMsec")) }
    }.distinctBy(ChatMessage::id)

    private fun message(action: JsonElement, positionMs: Long?): ChatMessage? {
        val item = action.at("addChatItemAction.item")
        val (kind, data) = KINDS.firstNotNullOfOrNull { (name, kind) -> item.at(name)?.let { kind to it } } ?: return null
        val badges = data.list("authorBadges").mapNotNull { it.at("liveChatAuthorBadgeRenderer") }
        val icons = badges.mapNotNull { it.string("icon.iconType") }
        return ChatMessage(
            id = data.string("id") ?: return null,
            author = data.text("authorName").orEmpty().trim(),
            authorId = data.string("authorExternalChannelId").orEmpty(),
            authorAvatar = data.image("authorPhoto.thumbnails") ?: data.at("authorAvatar").find("sources").image(),
            textHtml = text(data, kind),
            kind = kind,
            positionMs = positionMs,
            sentAt = data.long("timestampUsec")?.div(1000),
            byOwner = "OWNER" in icons,
            byModerator = "MODERATOR" in icons,
            // Members wear a picture of the channel's own.
            byMember = badges.any { it.at("customThumbnail") != null },
            verified = "VERIFIED" in icons,
            amount = data.text("purchaseAmountText"),
            color = (data.long("bodyBackgroundColor") ?: data.long("moneyChipBackgroundColor"))?.toInt(),
            image = data.image("sticker.thumbnails") ?: data.image("giftImage.sources"),
        )
    }

    private fun text(data: JsonElement, kind: ChatMessage.Kind): String = when (kind) {
        ChatMessage.Kind.GIFT -> RichText.html(data.at("text"))
        // "Member for 5 months" comes with a message, "Welcome!" without one.
        ChatMessage.Kind.MEMBERSHIP -> listOf("headerPrimaryText", "headerSubtext", "message")
            .map { part -> data.at(part).let { if (it.at("runs") != null) RichText.html(it) else RichText.escape(it.text().orEmpty()) } }
            .filter { it.isNotEmpty() }.joinToString("<br>")
        else -> RichText.html(data.at("message"))
    }

    private companion object {
        val KINDS = listOf(
            "liveChatTextMessageRenderer" to ChatMessage.Kind.TEXT,
            "liveChatPaidMessageRenderer" to ChatMessage.Kind.SUPER_CHAT,
            "liveChatPaidStickerRenderer" to ChatMessage.Kind.STICKER,
            "liveChatMembershipItemRenderer" to ChatMessage.Kind.MEMBERSHIP,
            "giftMessageViewModel" to ChatMessage.Kind.GIFT,
        )
        const val DEFAULT_WAIT_MS = 5_000L
        const val MIN_WAIT_MS = 1_000L
        const val MAX_WAIT_MS = 30_000L
    }
}
