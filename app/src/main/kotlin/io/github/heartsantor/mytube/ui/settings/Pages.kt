package io.github.heartsantor.mytube.ui.settings

import android.content.res.Resources
import android.icu.text.MeasureFormat.FormatWidth
import androidx.compose.ui.graphics.Color
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.BackgroundMode
import io.github.heartsantor.mytube.data.settings.CaptionBackground
import io.github.heartsantor.mytube.data.settings.CodecPreference
import io.github.heartsantor.mytube.data.settings.PreviewMode
import io.github.heartsantor.mytube.data.settings.SegmentAction
import io.github.heartsantor.mytube.data.settings.SegmentCategory
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.data.settings.ThemeMode
import io.github.heartsantor.mytube.notify.ONCE_A_DAY
import io.github.heartsantor.mytube.ui.WatchTimeRoute
import io.github.heartsantor.mytube.ui.formatLanguage
import io.github.heartsantor.mytube.ui.formatSpan
import io.github.heartsantor.mytube.ui.formatSpeed
import io.github.heartsantor.mytube.ui.withOwnDigits
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.map
import org.schabi.newpipe.extractor.ServiceList

private val needsHistory: (Settings) -> Int? = { if (it.saveHistory) null else R.string.needs_history }
private val decidedByDataSaver: (Settings) -> Int? = { if (it.dataSaver) R.string.data_saver_decides else null }

fun generalPage(device: Device): List<Item> = listOfNotNull(
    ChoiceLine(
        R.string.theme,
        words = R.string.theme_words,
        options = { ThemeMode.entries },
        get = { it.theme },
        set = { copy(theme = it) },
        detail = { if (it == ThemeMode.BLACK) getString(R.string.theme_black_about) else null },
    ) {
        getString(
            when (it) {
                ThemeMode.SYSTEM -> R.string.same_as_device
                ThemeMode.LIGHT -> R.string.theme_light
                ThemeMode.DARK -> R.string.theme_dark
                ThemeMode.BLACK -> R.string.theme_black
            },
        )
    },
    OtherLine(R.string.app_language, words = R.string.app_language_words) { LanguageRow() },
    ChoiceLine(
        R.string.content_country,
        about = R.string.content_country_about,
        words = R.string.content_country_words,
        options = { countries },
        get = { it.contentCountry },
        set = { copy(contentCountry = it) },
        sorted = true,
    ) { code -> code?.let { Locale.Builder().setRegion(it).build().displayCountry } ?: getString(R.string.same_as_device) },
    ChoiceLine(
        R.string.start_page,
        words = R.string.start_page_words,
        // A page that is hidden cannot be the first one.
        options = { it.menuPages },
        get = { it.firstPage },
        set = { copy(startPage = it) },
    ) { getString(it.label) },
    OtherLine(R.string.menu_pages, words = R.string.menu_pages_words) { MenuPagesRow() },
    OtherLine(R.string.home_topics, words = R.string.home_topics_words) { HomeTopics() },
    ChoiceLine(
        R.string.previews,
        about = R.string.previews_about,
        words = R.string.previews_words,
        blocked = decidedByDataSaver,
        options = { PreviewMode.entries },
        get = { it.previews },
        set = { copy(previews = it) },
    ) {
        getString(
            when (it) {
                PreviewMode.ALWAYS -> R.string.previews_always
                PreviewMode.WIFI -> R.string.wifi_only
                PreviewMode.OFF -> R.string.off
            },
        )
    }.takeIf { device.hasMovingPictures },
    hideShorts,
    OtherLine(R.string.widget_add, R.string.widget_about, R.string.widget_words) { AddWidget() }.takeIf { device.takesWidgets },
    OtherLine(R.string.open_links, R.string.open_links_about, R.string.open_links_words) { OpenLinksRow() }.takeIf { device.asksForLinks },
    SwitchLine(
        R.string.play_shared,
        about = R.string.play_shared_about,
        words = R.string.play_shared_words,
        isOn = { it.playShared },
        set = { copy(playShared = it) },
    ).takeUnless { device.isTv },
)

private val hideShorts = OtherLine(R.string.hide_shorts, R.string.hide_shorts_about, R.string.hide_shorts_words) { HideShortsRow() }

private val countries: List<String?> by lazy { listOf(null) + ServiceList.YouTube.supportedCountries.map { it.countryCode } }

fun playbackPage(device: Device): List<Item> = listOfNotNull(
    Heading(R.string.playback_next),
    SwitchLine(R.string.autoplay, words = R.string.autoplay_words, isOn = { it.autoplayNext }, set = { copy(autoplayNext = it) }),
    SwitchLine(
        R.string.resume,
        words = R.string.resume_words,
        // The place to go on from is a part of the history.
        blocked = needsHistory,
        isOn = { it.resumePlayback },
        set = { copy(resumePlayback = it) },
    ),
    SwitchLine(
        R.string.setting_still_watching,
        about = R.string.setting_still_watching_about,
        words = R.string.still_watching_words,
        isOn = { it.askStillWatching },
        set = { copy(askStillWatching = it) },
    ),
    SwitchLine(
        R.string.shorts_play_next_setting,
        about = R.string.shorts_play_next_about,
        words = R.string.shorts_play_next_words,
        blocked = { if (it.hideShorts) R.string.shorts_hidden else null },
        isOn = { it.shortsPlayNext },
        set = { copy(shortsPlayNext = it) },
    ),
    ChoiceLine(
        R.string.background_mode,
        words = R.string.background_mode_words,
        options = { BackgroundMode.entries.filter { it != BackgroundMode.PICTURE_IN_PICTURE || device.hasPip } },
        get = { if (it.backgroundMode == BackgroundMode.PICTURE_IN_PICTURE && !device.hasPip) BackgroundMode.AUDIO else it.backgroundMode },
        set = { copy(backgroundMode = it) },
        detail = { if (it == BackgroundMode.PICTURE_IN_PICTURE) getString(R.string.background_pip_about) else null },
    ) {
        getString(
            when (it) {
                BackgroundMode.STOP -> R.string.background_stop
                BackgroundMode.AUDIO -> R.string.background_audio
                BackgroundMode.PICTURE_IN_PICTURE -> R.string.background_pip
            },
        )
    }.takeUnless { device.isTv },

    Heading(R.string.playback_controls),
    ChoiceLine(
        R.string.seek_step,
        about = if (device.isTv) R.string.seek_step_about_tv else R.string.seek_step_about,
        words = R.string.seek_step_words,
        options = { listOf(5, 10, 15, 20, 30, 60) },
        get = { it.seekStepSec },
        set = { copy(seekStepSec = it) },
    ) { getQuantityString(R.plurals.seconds, it, it) },
    ChoiceLine(
        R.string.hold_speed,
        about = R.string.hold_speed_about,
        words = R.string.hold_speed_words,
        options = { listOf(1.5f, 1.75f, 2f, 2.5f, 3f) },
        get = { it.holdSpeed },
        set = { copy(holdSpeed = it) },
    ) { formatSpeed(it) }.takeUnless { device.isTv },
    SwitchLine(
        R.string.gestures,
        about = R.string.gestures_about,
        words = R.string.gestures_words,
        isOn = { it.gestures },
        set = { copy(gestures = it) },
    ).takeUnless { device.isTv },

    Heading(R.string.playback_picture_sound),
    // On a television the video fills the screen, so there is nothing around it.
    SwitchLine(
        R.string.ambient_mode,
        about = R.string.ambient_mode_about,
        words = R.string.ambient_light_words,
        isOn = { it.ambientMode },
        set = { copy(ambientMode = it) },
    ).takeUnless { device.isTv },
    SwitchLine(
        R.string.stable_volume,
        about = R.string.stable_volume_about,
        words = R.string.stable_volume_words,
        isOn = { it.stableVolume },
        set = { copy(stableVolume = it) },
    ),
    SwitchLine(
        R.string.skip_silence,
        about = R.string.skip_silence_about,
        words = R.string.skip_silence_words,
        isOn = { it.skipSilence },
        set = { copy(skipSilence = it) },
    ),
    ChoiceLine(
        R.string.sound_language,
        about = R.string.sound_language_about,
        words = R.string.sound_language_words,
        options = { s -> languages(s.audioLanguage) },
        get = { it.audioLanguage },
        set = { copy(audioLanguage = it) },
        sorted = true,
    ) { languageName(it, R.string.sound_original) },
    LinkLine(
        R.string.channel_settings,
        words = R.string.channel_settings_words,
        target = SettingsPage.CHANNELS.route(),
        value = { countText { it.channelSettings.all } },
    ),
)

/** The simple choices for the picture, with the highest resolution each of them allows. */
private enum class QualityChoice(val wifi: Int, val mobile: Int) {
    AUTO(1080, 480),
    HIGHER(0, 1080),
    SAVER(480, 360),
}

fun qualityPage(device: Device): List<Item> = listOfNotNull(
    quality(
        if (device.isTv) R.string.quality_tv else R.string.quality_wifi,
        height = QualityChoice::wifi,
        get = { it.maxHeightWifi },
        set = { copy(maxHeightWifi = it) },
    ),
    quality(
        R.string.quality_mobile,
        blocked = decidedByDataSaver,
        height = QualityChoice::mobile,
        get = { it.maxHeightMobile },
        set = { copy(maxHeightMobile = it) },
    ).takeUnless { device.isTv },
    SwitchLine(
        R.string.data_saver,
        about = R.string.data_saver_about,
        words = R.string.data_saver_words,
        isOn = { it.dataSaver },
        set = { copy(dataSaver = it) },
    ).takeUnless { device.isTv },
    SwitchLine(
        R.string.mobile_data_notice,
        about = R.string.mobile_data_notice_about,
        words = R.string.data_saver_words,
        isOn = { it.mobileDataNotice },
        set = { copy(mobileDataNotice = it) },
    ).takeUnless { device.isTv },

    Heading(R.string.advanced),
    heightLimit(
        if (device.isTv) R.string.limit_tv else R.string.limit_wifi,
        get = { it.maxHeightWifi },
        set = { copy(maxHeightWifi = it) },
    ),
    heightLimit(
        R.string.limit_mobile,
        blocked = decidedByDataSaver,
        get = { it.maxHeightMobile },
        set = { copy(maxHeightMobile = it) },
    ).takeUnless { device.isTv },
    SwitchLine(
        R.string.match_frame_rate,
        about = R.string.match_frame_rate_about,
        words = R.string.match_frame_rate_words,
        isOn = { it.matchFrameRate },
        set = { copy(matchFrameRate = it) },
    ).takeIf { device.isTv },
    ChoiceLine(
        R.string.codec,
        about = R.string.codec_about,
        words = R.string.codec_words,
        options = { CodecPreference.entries },
        get = { it.codec },
        set = { copy(codec = it) },
    ) {
        when (it) {
            CodecPreference.AUTO -> getString(R.string.codec_auto)
            CodecPreference.AVC -> "H.264 (AVC)"
            else -> it.name
        }
    },
)

private fun quality(
    title: Int,
    height: (QualityChoice) -> Int,
    get: (Settings) -> Int,
    set: Settings.(Int) -> Settings,
    blocked: (Settings) -> Int? = { null },
) = ChoiceLine(
    title,
    words = R.string.quality_words,
    blocked = blocked,
    options = { QualityChoice.entries.map(height) },
    get = get,
    set = set,
    detail = { if (it == 0) getString(R.string.quality_unlimited) else getString(R.string.quality_up_to, heightName(it)) },
) { value ->
    when (QualityChoice.entries.find { height(it) == value }) {
        QualityChoice.AUTO -> getString(R.string.quality_auto)
        QualityChoice.HIGHER -> getString(R.string.quality_high)
        QualityChoice.SAVER -> getString(R.string.quality_saver)
        null -> if (value == 0) getString(R.string.no_limit) else getString(R.string.quality_custom, heightName(value))
    }
}

private fun heightLimit(title: Int, get: (Settings) -> Int, set: Settings.(Int) -> Settings, blocked: (Settings) -> Int? = { null }) =
    ChoiceLine(
        title,
        words = R.string.quality_words,
        blocked = blocked,
        options = { listOf(0, 2160, 1440, 1080, 720, 480, 360, 240) },
        get = get,
        set = set,
    ) { if (it == 0) getString(R.string.no_limit) else heightName(it) }

private fun heightName(height: Int) = if (height == 2160) "2160p (4K)" else "${height}p"

fun captionsPage(): List<Item> = listOf(
    Picture(R.string.captions_example) { CaptionExample() },
    SwitchLine(
        R.string.captions_on,
        about = R.string.captions_on_about,
        words = R.string.captions_words,
        isOn = { it.subtitlesEnabled },
        set = { copy(subtitlesEnabled = it) },
    ),
    SwitchLine(
        R.string.captions_silent,
        about = R.string.captions_silent_about,
        words = R.string.captions_words,
        blocked = { if (it.subtitlesEnabled) R.string.captions_always else null },
        isOn = { it.captionsWhenSilent },
        set = { copy(captionsWhenSilent = it) },
    ),
    ChoiceLine(
        R.string.captions_language,
        words = R.string.captions_language_words,
        options = { s -> languages(s.subtitleLanguage) },
        get = { it.subtitleLanguage },
        set = { copy(subtitleLanguage = it) },
        sorted = true,
    ) { languageName(it, R.string.same_as_device) },
    ChoiceLine(
        R.string.captions_size,
        words = R.string.captions_size_words,
        options = { listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f) },
        get = { it.subtitleScale },
        set = { copy(subtitleScale = it) },
        slider = true,
    ) { "${(it * 100).toInt()}%" },
    ChoiceLine(
        R.string.captions_color,
        words = R.string.captions_color_words,
        options = { captionColors.keys.toList() },
        get = { it.captionColor },
        set = { copy(captionColor = it) },
    ) { getString(captionColors[it] ?: R.string.color_white) },
    ChoiceLine(
        R.string.captions_background,
        words = R.string.captions_background_words,
        options = { CaptionBackground.entries },
        get = { it.captionBackground },
        set = { copy(captionBackground = it) },
    ) {
        getString(
            when (it) {
                CaptionBackground.NONE -> R.string.none
                CaptionBackground.TRANSPARENT -> R.string.background_transparent
                CaptionBackground.SOLID -> R.string.background_solid
            },
        )
    },
)

private val captionColors = linkedMapOf(
    0xFFFFFFFF to R.string.color_white,
    0xFFFFFF00 to R.string.color_yellow,
    0xFF7CFC7C to R.string.color_green,
    0xFF66E0FF to R.string.color_cyan,
)

fun sponsorBlockPage(): List<Item> = buildList {
    add(Note(R.string.sponsorblock_intro))
    add(SwitchLine(R.string.sponsorblock_enable, words = R.string.sponsorblock_words, isOn = { it.sponsorBlock }, set = { copy(sponsorBlock = it) }))
    add(Heading(R.string.sponsorblock_kinds))
    SegmentCategory.entries.forEach { category ->
        add(
            ChoiceLine(
                category.label,
                about = category.about,
                words = R.string.sponsorblock_words,
                blocked = { if (it.sponsorBlock) null else R.string.sponsorblock_off },
                options = { SegmentAction.entries },
                get = { it.actionFor(category) },
                set = { copy(segmentActions = segmentActions + (category to it)) },
                detail = {
                    getString(
                        when (it) {
                            SegmentAction.SKIP -> R.string.segment_skip_about
                            SegmentAction.ASK -> R.string.segment_ask_about
                            SegmentAction.OFF -> R.string.segment_off_about
                        },
                    )
                },
                color = Color(category.color),
            ) {
                getString(
                    when (it) {
                        SegmentAction.SKIP -> R.string.segment_skip
                        SegmentAction.ASK -> R.string.segment_ask
                        SegmentAction.OFF -> R.string.off
                    },
                )
            },
        )
    }
    add(
        SwitchLine(
            R.string.jump_to_highlight,
            about = R.string.jump_to_highlight_about,
            words = R.string.sponsorblock_words,
            blocked = { if (it.sponsorBlock) null else R.string.sponsorblock_off },
            isOn = { it.highlights },
            set = { copy(highlights = it) },
        ),
    )
    add(Note(R.string.sponsorblock_data))
}

val SegmentCategory.label: Int
    get() = when (this) {
        SegmentCategory.SPONSOR -> R.string.segment_sponsor
        SegmentCategory.SELF_PROMO -> R.string.segment_selfpromo
        SegmentCategory.INTERACTION -> R.string.segment_interaction
        SegmentCategory.INTRO -> R.string.segment_intro
        SegmentCategory.OUTRO -> R.string.segment_outro
        SegmentCategory.PREVIEW -> R.string.segment_preview
        SegmentCategory.HOOK -> R.string.segment_hook
        SegmentCategory.FILLER -> R.string.segment_filler
        SegmentCategory.MUSIC_OFFTOPIC -> R.string.segment_music
    }

private val SegmentCategory.about: Int
    get() = when (this) {
        SegmentCategory.SPONSOR -> R.string.segment_sponsor_about
        SegmentCategory.SELF_PROMO -> R.string.segment_selfpromo_about
        SegmentCategory.INTERACTION -> R.string.segment_interaction_about
        SegmentCategory.INTRO -> R.string.segment_intro_about
        SegmentCategory.OUTRO -> R.string.segment_outro_about
        SegmentCategory.PREVIEW -> R.string.segment_preview_about
        SegmentCategory.HOOK -> R.string.segment_hook_about
        SegmentCategory.FILLER -> R.string.segment_filler_about
        SegmentCategory.MUSIC_OFFTOPIC -> R.string.segment_music_about
    }

fun notificationsPage(device: Device): List<Item> {
    // Televisions do not show the notifications of apps.
    if (device.isTv) return emptyList()
    val blocked: (Settings) -> Int? = { if (it.newVideoAlerts) null else R.string.alerts_off }
    return listOf(
        OtherLine(R.string.alerts, R.string.alerts_about, R.string.alerts_words) { AlertsSwitch() },
        OtherLine(R.string.alerts_channels, words = R.string.alerts_channels_words) { AlertChannels() },
        OtherLine(R.string.alerts_sound, R.string.alerts_sound_about, R.string.alerts_sound_words) { AlertSound() },
        ChoiceLine(
            R.string.alerts_every,
            words = R.string.alerts_every_words,
            blocked = blocked,
            options = { listOf(1, 3, 6, 12, ONCE_A_DAY) },
            get = { it.alertsEveryHours },
            set = { copy(alertsEveryHours = it) },
        ) { getQuantityString(R.plurals.every_hours, it, it) },
        ChoiceLine(
            R.string.alerts_at,
            words = R.string.alerts_at_words,
            blocked = { blocked(it) ?: if (it.alertsEveryHours == ONCE_A_DAY) null else R.string.alerts_at_blocked },
            options = { halfHours },
            get = { it.alertsAtMin },
            set = { copy(alertsAtMin = it) },
        ) { formatClock(it) },
        SwitchLine(
            R.string.wifi_only,
            words = R.string.alerts_wifi_words,
            blocked = blocked,
            isOn = { it.alertsOnWifiOnly },
            set = { copy(alertsOnWifiOnly = it) },
        ),
    )
}

fun privacyPage(device: Device): List<Item> = listOfNotNull(
    SwitchLine(
        R.string.save_history,
        about = R.string.save_history_about,
        words = R.string.save_history_words,
        isOn = { it.saveHistory },
        set = { copy(saveHistory = it) },
    ),
    SwitchLine(R.string.save_searches, words = R.string.save_searches_words, isOn = { it.saveSearches }, set = { copy(saveSearches = it) }),
    OtherLine(R.string.incognito, R.string.incognito_about, R.string.incognito_words) { IncognitoSwitch() },
    ChoiceLine(
        R.string.incognito_end,
        words = R.string.incognito_words,
        options = { listOf(0, 15, 30, 60, 120) },
        get = { it.incognitoMin },
        set = { copy(incognitoMin = it) },
    ) { if (it == 0) getString(R.string.incognito_end_never) else getString(R.string.incognito_end_after, formatSpan(TimeUnit.MINUTES.toMillis(it.toLong()))) },
    // A television has no screen lock that could be asked.
    if (device.isTv) null else OtherLine(R.string.app_lock, R.string.app_lock_about, R.string.app_lock_words) { AppLockRow() },
    Heading(R.string.clear_title),
    OtherLine(R.string.delete_automatically, words = R.string.keep_history_words) { KeepHistory() },
    OtherLine(R.string.clear_history, words = R.string.clear_history_words) { ClearHistory() },
    OtherLine(R.string.clear_searches, words = R.string.clear_searches_words) { ClearSearches() },
    OtherLine(R.string.clear_cache, R.string.clear_cache_about, R.string.clear_cache_words) { ClearCache() },
    Heading(R.string.volunteer_services),
    LinkLine(
        R.string.settings_sponsorblock,
        about = R.string.sponsorblock_link_about,
        target = SettingsPage.SPONSORBLOCK.route(),
        value = { onOff { it.sponsorBlock } },
    ),
    SwitchLine(
        R.string.better_titles,
        about = R.string.better_titles_about,
        words = R.string.better_titles_words,
        isOn = { it.deArrow },
        set = { copy(deArrow = it) },
    ),
    SwitchLine(
        R.string.show_dislikes,
        about = R.string.show_dislikes_about,
        words = R.string.show_dislikes_words,
        isOn = { it.showDislikes },
        set = { copy(showDislikes = it) },
    ),
)

fun contentPage(): List<Item> = listOf(
    Heading(R.string.content_hidden),
    LinkLine(
        R.string.hidden_channels,
        words = R.string.hidden_channels_words,
        target = SettingsPage.HIDDEN_CHANNELS.route(),
        value = { countText { it.library.hiddenChannels } },
    ),
    LinkLine(
        R.string.hidden_videos,
        words = R.string.hidden_videos_words,
        target = SettingsPage.HIDDEN_VIDEOS.route(),
        value = { countText { it.reactions.notInterested } },
    ),
    LinkLine(
        R.string.blocked_words,
        words = R.string.blocked_words_words,
        target = SettingsPage.HIDDEN_WORDS.route(),
        value = { countText { c -> c.settings.settings.map { it.blockedWords } } },
    ),
    Heading(R.string.content_less),
    SwitchLine(
        R.string.restricted_mode,
        about = R.string.restricted_mode_about,
        words = R.string.restricted_mode_words,
        isOn = { it.restrictedMode },
        set = { copy(restrictedMode = it) },
    ),
    hideShorts,
    SwitchLine(R.string.hide_comments, words = R.string.hide_comments_words, isOn = { it.hideComments }, set = { copy(hideComments = it) }),
    SwitchLine(
        R.string.hide_related,
        words = R.string.hide_related_words,
        isOn = { it.hideRelated },
        set = { copy(hideRelated = it) },
    ),
    ChoiceLine(
        R.string.hide_shorter,
        about = R.string.hide_length_about,
        words = R.string.hide_length_words,
        options = { listOf(0, 1, 2, 3, 5, 10, 20).map { it * 60 } },
        get = { it.minVideoSec },
        // Otherwise nothing would be left.
        set = { copy(minVideoSec = it, maxVideoSec = if (maxVideoSec <= it) 0 else maxVideoSec) },
    ) { lengthText(it) },
    ChoiceLine(
        R.string.hide_longer,
        about = R.string.hide_length_about,
        words = R.string.hide_length_words,
        options = { listOf(0, 5, 10, 20, 30, 60, 120, 180).map { it * 60 } },
        get = { it.maxVideoSec },
        set = { copy(maxVideoSec = it, minVideoSec = if (it in 1..minVideoSec) 0 else minVideoSec) },
    ) { lengthText(it) },
    Heading(R.string.content_feed),
    SwitchLine(
        R.string.subs_hide_watched,
        words = R.string.hide_watched_words,
        blocked = needsHistory,
        isOn = { it.hideWatchedInFeed },
        set = { copy(hideWatchedInFeed = it) },
    ),
    SwitchLine(
        R.string.subs_hide_started,
        words = R.string.hide_watched_words,
        blocked = needsHistory,
        isOn = { it.hideStartedInFeed },
        set = { copy(hideStartedInFeed = it) },
    ),
    SwitchLine(R.string.subs_hide_live, words = R.string.hide_live_words, isOn = { it.hideLiveInFeed }, set = { copy(hideLiveInFeed = it) }),
    SwitchLine(R.string.subs_hide_planned, words = R.string.hide_live_words, isOn = { it.hidePlannedInFeed }, set = { copy(hidePlannedInFeed = it) }),
)

private fun Resources.lengthText(seconds: Int) = if (seconds == 0) getString(R.string.off) else formatSpan(TimeUnit.SECONDS.toMillis(seconds.toLong()))

/** Shown when the reminder is switched on. */
private const val BEDTIME_START = 23 * 60
private const val BEDTIME_END = 6 * 60

fun timePage(): List<Item> {
    val bedtimeOff: (Settings) -> Int? = { if (it.bedtimeStartMin == null) R.string.bedtime_off else null }
    return listOf(
        LinkLine(R.string.time_watched, words = R.string.time_watched_words, target = WatchTimeRoute, value = { timeToday() }),
        Heading(R.string.time_reminders),
        ChoiceLine(
            R.string.break_every,
            about = R.string.break_every_about,
            words = R.string.break_every_words,
            options = { listOf(null, 15, 30, 45, 60, 90, 120, 180) },
            get = { it.breakEveryMin },
            set = { copy(breakEveryMin = it) },
        ) { it?.let { min -> getString(R.string.every_time, formatSpan(min * 60_000L, FormatWidth.WIDE)) } ?: getString(R.string.off) },
        SwitchLine(
            R.string.bedtime,
            about = R.string.setting_bedtime_about,
            words = R.string.bedtime_words,
            isOn = { it.bedtimeStartMin != null },
            set = { on -> copy(bedtimeStartMin = BEDTIME_START.takeIf { on }, bedtimeEndMin = BEDTIME_END.takeIf { on }) },
        ),
        SwitchLine(
            R.string.bedtime_after_video,
            about = R.string.bedtime_after_video_about,
            words = R.string.bedtime_words,
            blocked = bedtimeOff,
            isOn = { it.bedtimeAfterVideo },
            set = { copy(bedtimeAfterVideo = it) },
        ),
        // Both at the same time would mean no night at all.
        clockTime(R.string.bedtime_start, bedtimeOff, { it.bedtimeStartMin ?: BEDTIME_START }, { it.bedtimeEndMin }) { copy(bedtimeStartMin = it) },
        clockTime(R.string.bedtime_end, bedtimeOff, { it.bedtimeEndMin ?: BEDTIME_END }, { it.bedtimeStartMin }) { copy(bedtimeEndMin = it) },
        ChoiceLine(
            R.string.shorts_limit,
            about = R.string.shorts_limit_about,
            words = R.string.shorts_limit_words,
            blocked = { if (it.hideShorts) R.string.shorts_hidden else null },
            options = { listOf(null, 15, 30, 45, 60, 90, 120) },
            get = { it.shortsLimitMin },
            set = { copy(shortsLimitMin = it) },
        ) { it?.let { min -> formatSpan(min * 60_000L, FormatWidth.WIDE) } ?: getString(R.string.no_limit) },
    )
}

private val halfHours = (0..<24 * 60 step 30).toList()

private fun clockTime(title: Int, blocked: (Settings) -> Int?, get: (Settings) -> Int, other: (Settings) -> Int?, set: Settings.(Int) -> Settings) =
    ChoiceLine(
        title,
        words = R.string.bedtime_words,
        blocked = blocked,
        options = { s -> halfHours.filter { it != other(s) } },
        get = get,
        set = set,
    ) { formatClock(it) }

/** @param minutes since midnight */
internal fun formatClock(minutes: Int): String =
    LocalTime.MIDNIGHT.plusMinutes(minutes.toLong()).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withOwnDigits())

fun backupPage(): List<Item> = listOf(
    Note(R.string.backup_intro),
    OtherLine(R.string.backup_create, R.string.backup_create_about, R.string.backup_create_words) { CreateBackup() },
    OtherLine(R.string.backup_restore, R.string.backup_restore_about, R.string.backup_restore_words) { RestoreBackup() },
    OtherLine(R.string.backup_auto, R.string.backup_auto_about, R.string.backup_auto_words) { AutomaticBackup() },
    Heading(R.string.import_title),
    OtherLine(R.string.import_row, R.string.import_row_about, R.string.import_words) { ImportRow() },
    Heading(R.string.export_title),
    OtherLine(R.string.export_subscriptions, R.string.export_subscriptions_about, R.string.export_subscriptions_words) { ExportSubscriptions() },
    OtherLine(R.string.export_playlist, R.string.export_playlist_about, R.string.export_playlist_words) { ExportPlaylist() },
)

fun aboutPage(): List<Item> = listOf(
    Note(R.string.about_text),
    OtherLine(R.string.version) { VersionRow() },
    LinkLine(R.string.source_code, words = R.string.source_code_words, target = SOURCE_URL, value = { SOURCE_URL.removePrefix("https://") }),
    LinkLine(R.string.licenses, about = R.string.licenses_about, words = R.string.licenses_words, target = SettingsPage.LICENSES.route()),
    Heading(R.string.about_privacy),
    Note(R.string.about_privacy_text),
    Heading(R.string.about_videos),
    Note(R.string.about_videos_text),
)

private const val SOURCE_URL = "https://github.com/heartsantor/myTube"

/** The languages YouTube itself is offered in. */
private val LANGUAGES = (
    "af am ar as az be bg bn bs ca cs da de el en es et eu fa fi fil fr gl gu he hi hr hu hy id is it ja ka kk km kn ko ky lo lt lv " +
        "mk ml mn mr ms my ne nl no or pa pl pt ro ru si sk sl sq sr sv sw ta te th tr uk ur uz vi zh zu"
    ).split(' ')

/** @param chosen can also come from the player, where a video may offer any language */
private fun languages(chosen: String?): List<String?> = (listOf(null, chosen) + LANGUAGES).distinct()

private fun Resources.languageName(code: String?, standard: Int): String =
    if (code == null) getString(standard) else formatLanguage(code)
