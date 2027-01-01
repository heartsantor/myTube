package io.github.heartsantor.mytube.data.settings

import io.github.heartsantor.mytube.data.remote.Topic
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNames
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.serializer

enum class ThemeMode { SYSTEM, LIGHT, DARK, BLACK }

enum class CodecPreference(val mimePrefix: String?) {
    AUTO(null),
    AV1("av01"),
    VP9("vp"),
    AVC("avc"),
}

/** What happens to a playing video when the app is left. */
enum class BackgroundMode { STOP, AUDIO, PICTURE_IN_PICTURE }

/** Whether cards on Home play silently while they are in the middle of the screen. */
enum class PreviewMode { ALWAYS, WIFI, OFF }

/** The pages of the main menu. */
enum class StartPage { HOME, SHORTS, SUBSCRIPTIONS, LIBRARY }

/** Where Shorts turn up between other things. */
enum class ShortsPlace { HOME, SUBSCRIPTIONS, SEARCH, CHANNELS }

enum class CaptionBackground { NONE, TRANSPARENT, SOLID }

enum class ResizeMode { FIT, ZOOM, STRETCH }

enum class SegmentAction { SKIP, ASK, OFF }

enum class SegmentCategory(val id: String, val color: Long, val defaultAction: SegmentAction) {
    SPONSOR("sponsor", 0xFF00D400, SegmentAction.SKIP),
    SELF_PROMO("selfpromo", 0xFFFFFF00, SegmentAction.SKIP),
    INTERACTION("interaction", 0xFFCC00FF, SegmentAction.SKIP),
    INTRO("intro", 0xFF00FFFF, SegmentAction.ASK),
    OUTRO("outro", 0xFF0202ED, SegmentAction.ASK),
    PREVIEW("preview", 0xFF008FD6, SegmentAction.OFF),
    HOOK("hook", 0xFF395699, SegmentAction.OFF),
    FILLER("filler", 0xFF7300FF, SegmentAction.OFF),
    MUSIC_OFFTOPIC("music_offtopic", 0xFFFF9900, SegmentAction.SKIP),
    ;

    companion object {
        fun of(id: String) = entries.find { it.id == id }
    }
}

/** Something from a newer version, which this one does not know, must not cost all the other settings. */
internal object KnownActions : JsonTransformingSerializer<Map<SegmentCategory, SegmentAction>>(serializer()) {
    override fun transformDeserialize(element: JsonElement) = JsonObject(
        element.jsonObject.filter { (category, action) ->
            SegmentCategory.entries.any { it.name == category } && SegmentAction.entries.any { it.name == action.jsonPrimitive.content }
        },
    )
}

internal object KnownTopics : JsonTransformingSerializer<List<Topic>>(serializer()) {
    override fun transformDeserialize(element: JsonElement) =
        JsonArray(element.jsonArray.filter { topic -> Topic.entries.any { it.name == topic.jsonPrimitive.content } })
}

internal object KnownPages : JsonTransformingSerializer<List<StartPage>>(serializer()) {
    override fun transformDeserialize(element: JsonElement) =
        JsonArray(element.jsonArray.filter { page -> StartPage.entries.any { it.name == page.jsonPrimitive.content } })
}

/** There once was a single switch for the whole app. */
internal object KnownPlaces : JsonTransformingSerializer<Set<ShortsPlace>>(serializer()) {
    override fun transformDeserialize(element: JsonElement): JsonElement {
        val names = ShortsPlace.entries.map { it.name }
        return when (element) {
            is JsonPrimitive -> JsonArray(if (element.booleanOrNull == true) names.map(::JsonPrimitive) else emptyList())
            else -> JsonArray(element.jsonArray.filter { it.jsonPrimitive.content in names })
        }
    }
}

/** Everything the user can change. Stored as one JSON value, so new fields just need a default. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Settings(
    // Look and language
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** ISO code; null follows the device. */
    val contentCountry: String? = null,
    val startPage: StartPage = StartPage.HOME,
    val previews: PreviewMode = PreviewMode.WIFI,
    /** A link from another app starts without asking what to do with it. */
    val playShared: Boolean = false,
    /** Nobody wants to be told twice that YouTube links can open here. */
    val linkHintClosed: Boolean = false,
    /** What the main menu shows, in this order. Use [menuPages], which knows what is always there. */
    @Serializable(KnownPages::class) val pages: List<StartPage> = StartPage.entries,

    // Picture and sound. Heights are the "1080" in 1080p; 0 means no limit.
    val maxHeightWifi: Int = 0,
    val maxHeightMobile: Int = 480,
    val codec: CodecPreference = CodecPreference.AUTO,
    val resizeMode: ResizeMode = ResizeMode.FIT,
    val ambientMode: Boolean = true,
    val stableVolume: Boolean = false,
    val skipSilence: Boolean = false,
    val audioLanguage: String? = null,
    /** One switch for everything that saves mobile data. */
    val dataSaver: Boolean = false,
    /** Says once when videos begin to use mobile data. */
    val mobileDataNotice: Boolean = true,

    // Playback
    val holdSpeed: Float = 2f,
    val autoplayNext: Boolean = true,
    val resumePlayback: Boolean = true,
    val seekStepSec: Int = 10,
    /** Brightness and volume by sliding along the sides of a full screen video. */
    val gestures: Boolean = true,
    val backgroundMode: BackgroundMode = BackgroundMode.PICTURE_IN_PICTURE,
    /** Pauses when nobody has touched anything for a long time. */
    val askStillWatching: Boolean = true,
    /** A Short that is over makes room for the next one instead of starting again. */
    val shortsPlayNext: Boolean = false,
    /** When the time of the sleep timer is up, the running video may still end. */
    val sleepAfterVideo: Boolean = false,

    // Captions
    val subtitlesEnabled: Boolean = false,
    /** Also without [subtitlesEnabled], while the sound is off. */
    val captionsWhenSilent: Boolean = true,
    val subtitleLanguage: String? = null,
    val subtitleScale: Float = 1f,
    val captionBackground: CaptionBackground = CaptionBackground.TRANSPARENT,
    val captionColor: Long = 0xFFFFFFFF,

    // Services of volunteers
    val sponsorBlock: Boolean = true,
    @Serializable(KnownActions::class) val segmentActions: Map<SegmentCategory, SegmentAction> = emptyMap(),
    /** Offers to jump to the point many people look for. */
    val highlights: Boolean = true,
    /** Sends the id of every opened video to a third party, so it has to be switched on. */
    val showDislikes: Boolean = false,
    val deArrow: Boolean = false,

    // What to show
    @JsonNames("hideShorts") @Serializable(KnownPlaces::class) val hideShortsIn: Set<ShortsPlace> = emptySet(),
    /** YouTube itself leaves out what may not be suitable for everybody. */
    val restrictedMode: Boolean = false,
    val hideWatchedInFeed: Boolean = false,
    val hideComments: Boolean = false,
    val hideRelated: Boolean = false,
    val blockedWords: List<String> = emptyList(),
    /** What to begin Home with. Null until the question was answered, empty when it was skipped. */
    @Serializable(KnownTopics::class) val favoriteTopics: List<Topic>? = null,
    /** Begun, but not watched to the end. */
    val hideStartedInFeed: Boolean = false,
    val hideLiveInFeed: Boolean = false,
    val hidePlannedInFeed: Boolean = false,
    /** Videos outside of these lengths stay out of all lists; 0 is no limit. */
    val minVideoSec: Int = 0,
    val maxVideoSec: Int = 0,
    /** Words that Home offers like a topic, in the order of its pills. */
    val ownTopics: List<String> = emptyList(),

    // Privacy
    val saveHistory: Boolean = true,
    val saveSearches: Boolean = true,
    /** Older history is deleted by itself; 0 keeps it forever. */
    val keepHistoryDays: Int = 0,
    /** Incognito ends after so many minutes without use; 0 leaves it on until the app ends. */
    val incognitoMin: Int = 0,
    /** Minutes away from the app after which it asks who is there. 0 asks every time, null never. */
    val appLockMin: Int? = null,

    // Backups into the folder of the user
    val backupEveryDays: Int = 7,
    val backupsKept: Int = 5,

    // New videos of subscribed channels
    val newVideoAlerts: Boolean = false,
    val alertsEveryHours: Int = 3,
    val alertsOnWifiOnly: Boolean = false,
    /** For a single check a day, in minutes since midnight. */
    val alertsAtMin: Int = 18 * 60,

    // Well-being. Minutes, or minutes since midnight; null is off.
    val breakEveryMin: Int? = null,
    val bedtimeStartMin: Int? = null,
    val bedtimeEndMin: Int? = null,
    val shortsLimitMin: Int? = null,
    /** The bedtime reminder waits for the end of a video that has begun before. */
    val bedtimeAfterVideo: Boolean = false,

    // Television
    val matchFrameRate: Boolean = false,
    /** Whether somebody has found the menu of a video, which needs a long press there. */
    val knowsVideoMenu: Boolean = false,
) {
    /** Hidden in every place, they are gone from the whole app. */
    val hideShorts get() = hideShortsIn.size == ShortsPlace.entries.size

    /** Without the first page and the way to the settings, nobody would find back. */
    val menuPages: List<StartPage>
        get() = (pages + StartPage.HOME + StartPage.LIBRARY).distinct().filterNot { it == StartPage.SHORTS && hideShorts }

    /** A page that is hidden cannot be the first one. */
    val firstPage get() = startPage.takeIf { it in menuPages } ?: StartPage.HOME

    fun actionFor(category: SegmentCategory): SegmentAction = segmentActions[category] ?: category.defaultAction
}
