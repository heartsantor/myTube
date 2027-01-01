package io.github.heartsantor.mytube.data.settings

import kotlinx.serialization.Serializable

enum class ThemeMode { SYSTEM, LIGHT, DARK, BLACK }

enum class CodecPreference(val mimePrefix: String?) {
    AUTO(null),
    AV1("av01"),
    VP9("vp"),
    AVC("avc"),
}

/** What happens to a playing video when the app is left. */
enum class BackgroundMode { STOP, AUDIO, PICTURE_IN_PICTURE }

enum class ResizeMode { FIT, ZOOM, STRETCH }

enum class RepeatMode { OFF, ONE, ALL }

enum class SegmentAction { SKIP, ASK, OFF }

enum class SegmentCategory(val id: String, val color: Long, val defaultAction: SegmentAction) {
    SPONSOR("sponsor", 0xFF00D400, SegmentAction.SKIP),
    SELF_PROMO("selfpromo", 0xFFFFFF00, SegmentAction.SKIP),
    INTERACTION("interaction", 0xFFCC00FF, SegmentAction.SKIP),
    INTRO("intro", 0xFF00FFFF, SegmentAction.ASK),
    OUTRO("outro", 0xFF0202ED, SegmentAction.ASK),
    PREVIEW("preview", 0xFF008FD6, SegmentAction.OFF),
    FILLER("filler", 0xFF7300FF, SegmentAction.OFF),
    MUSIC_OFFTOPIC("music_offtopic", 0xFFFF9900, SegmentAction.SKIP),
    ;

    companion object {
        fun of(id: String) = entries.find { it.id == id }
    }
}

/** Everything the user can change. Stored as one JSON value, so new fields just need a default. */
@Serializable
data class Settings(
    val theme: ThemeMode = ThemeMode.DARK,
    /** ISO codes; null follows the device. */
    val contentLanguage: String? = null,
    val contentCountry: String? = null,

    /** Highest video height to pick on its own; 0 means no limit. */
    val maxHeightWifi: Int = 0,
    val maxHeightMobile: Int = 480,
    val codec: CodecPreference = CodecPreference.AUTO,
    val speed: Float = 1f,
    val resizeMode: ResizeMode = ResizeMode.FIT,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val autoplayNext: Boolean = true,
    val resumePlayback: Boolean = true,
    val seekStepSec: Int = 10,
    val gestures: Boolean = true,
    val backgroundMode: BackgroundMode = BackgroundMode.PICTURE_IN_PICTURE,

    val subtitlesEnabled: Boolean = false,
    val subtitleLanguage: String? = null,
    val subtitleScale: Float = 1f,
    val audioLanguage: String? = null,

    val sponsorBlock: Boolean = true,
    val segmentActions: Map<SegmentCategory, SegmentAction> = emptyMap(),

    val saveHistory: Boolean = true,
    val saveSearches: Boolean = true,
    val hideShorts: Boolean = false,
    val hideWatchedInFeed: Boolean = false,
) {
    fun actionFor(category: SegmentCategory): SegmentAction =
        if (!sponsorBlock) SegmentAction.OFF else segmentActions[category] ?: category.defaultAction
}
