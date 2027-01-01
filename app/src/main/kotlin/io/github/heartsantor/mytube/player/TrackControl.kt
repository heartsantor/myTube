package io.github.heartsantor.mytube.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlayer
import io.github.heartsantor.mytube.data.local.ChannelSettingsEntity
import io.github.heartsantor.mytube.data.settings.CodecPreference
import io.github.heartsantor.mytube.data.settings.SettingsStore
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Picture quality, sound track and subtitles of the current video. */
@OptIn(UnstableApi::class)
internal class TrackControl(
    context: Context,
    private val player: ExoPlayer,
    private val limit: AtomicReference<QualityLimit>,
    private val state: MutableStateFlow<PlaybackState>,
    private val settings: SettingsStore,
    private val network: Network,
) {
    private val displayLines = displayLines(context)
    private var channel: ChannelSettingsEntity? = null
    private var mode = QualityMode.AUTO
    private var fixed: Format? = null
    private var decoderFailed = false
    /** The videos at which a decoder has failed. One may be chance, but after a second one the next would fail as well. */
    private var failedVideos = 0
    private val plainCodec get() = decoderFailed || failedVideos > 1
    private var subtitles: Boolean? = null

    /** The most lines worth loading while the player is small; null for its full size. */
    var windowLines: Int? = null
        set(value) {
            field = value
            updateLimit()
        }

    /** Nobody sees the picture, so only the sound is loaded. */
    var pictureHidden = false
        set(value) {
            field = value
            applySettings()
        }

    /** Nothing can be heard, so the captions come by themselves unless somebody has decided about them. */
    var silent = false
        set(value) {
            if (field == value) return
            field = value
            applySettings()
        }

    /** What was chosen for one video ends with it. */
    fun leaveVideo() {
        mode = QualityMode.AUTO
        fixed = null
        decoderFailed = false
        subtitles = null
        change { clearOverrides() }
    }

    fun setChannel(channel: ChannelSettingsEntity?) {
        // A new choice for the channel is meant for this video as well.
        if (channel?.subtitles != this.channel?.subtitles) subtitles = null
        this.channel = channel
        applySettings()
    }

    fun applySettings() {
        val s = settings.current
        val codec = if (plainCodec) CodecPreference.AVC else s.codec
        change {
            setPreferredVideoMimeTypes(*VideoCodecs.order(codec).toTypedArray())
            setPreferredAudioLanguage(s.audioLanguage)
            setPreferredTextLanguage(s.subtitleLanguage ?: Locale.getDefault().language)
            val isTranslated = state.value.translation?.cues?.isNotEmpty() == true
            setTrackTypeDisabled(C.TRACK_TYPE_TEXT, isTranslated || !(subtitles ?: channel?.subtitles ?: (s.subtitlesEnabled || silent && s.captionsWhenSilent)))
            setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, pictureHidden || state.value.audioOnly)
        }
        updateLimit()
    }

    /** To be called when the connection or the settings have changed. */
    fun updateLimit() {
        val s = settings.current
        val metered = network.isMetered
        limit.set(
            qualityLimit(
                mode = mode,
                fixed = fixed,
                settingLines = if (metered) s.maxHeightMobile else s.maxHeightWifi,
                displayLines = displayLines,
                windowLines = windowLines,
                saveData = metered && s.dataSaver,
            ),
        )
    }

    /** The oldest codec plays everywhere. Returns false if that has been tried already for this video. */
    fun usePlainCodec(): Boolean {
        if (decoderFailed) return false
        decoderFailed = true
        failedVideos++
        mode = QualityMode.AUTO
        fixed = null
        change { clearOverridesOfType(C.TRACK_TYPE_VIDEO) }
        applySettings()
        return true
    }

    fun setQualityMode(mode: QualityMode) {
        this.mode = mode
        fixed = null
        change { clearOverridesOfType(C.TRACK_TYPE_VIDEO) }
        updateLimit()
        showTracks(player.currentTracks)
    }

    fun setQuality(option: QualityOption) {
        val group = player.currentTracks.groups.find { it.mediaTrackGroup == option.group } ?: return
        mode = QualityMode.FIXED
        fixed = option.group.getFormat(option.index)
        updateLimit()
        // All sizes of the same codec stay selected, so the limit can change between them without a stop.
        val playable = (0 until group.length).filter(group::isTrackSupported)
        change { setOverrideForType(TrackSelectionOverride(option.group, playable)) }
        showTracks(player.currentTracks)
    }

    fun setAudio(option: AudioOption) = change {
        setOverrideForType(TrackSelectionOverride(option.group, (0 until option.group.length).toList()))
    }

    /** Null turns subtitles off. */
    fun setSubtitle(option: SubtitleOption?) {
        subtitles = option != null
        change {
            clearOverridesOfType(C.TRACK_TYPE_TEXT)
            setTrackTypeDisabled(C.TRACK_TYPE_TEXT, option == null)
            option?.let { addOverride(TrackSelectionOverride(it.group, 0)) }
        }
    }

    fun showTracks(tracks: Tracks) {
        val all = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.flatMap { group ->
            (0 until group.length).filter(group::isTrackSupported).mapNotNull { qualityOption(group.mediaTrackGroup, it) }
        }
        val inUse = tracks.groups.find { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }?.mediaTrackGroup
        val audio = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO && it.isSupported }.map {
            val format = it.getTrackFormat(0)
            AudioOption(it.mediaTrackGroup, label(format), format.language, it.isSelected)
        }
        val options = TrackOptions(
            qualityMode = mode,
            qualities = simpleQualities(all, inUse, VideoCodecs.order(settings.current.codec)),
            allQualities = all.sortedWith(bestQualityFirst),
            selectedQuality = all.find { it.group.getFormat(it.index) == fixed },
            // The same language comes in several codecs; one entry per language is enough.
            audio = audio.sortedByDescending { it.selected }.distinctBy { it.label to it.language },
            subtitles = subtitleOptions(tracks),
        )
        state.update { it.copy(tracks = options) }
    }

    private fun change(block: TrackSelectionParameters.Builder.() -> Unit) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().apply(block).build()
    }
}

@OptIn(UnstableApi::class)
internal fun subtitleOptions(tracks: Tracks): List<SubtitleOption> =
    tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT && it.isSupported }.map {
        val format = it.getTrackFormat(0)
        SubtitleOption(it.mediaTrackGroup, label(format), format.language, it.isSelected)
    }

private fun label(format: Format): String =
    format.label?.saidOnce() ?: format.language?.let { Locale.forLanguageTag(it).displayName } ?: "—"

/** The joined streams of YouTube call captions "Deutsch Deutsch". */
internal fun String.saidOnce(): String {
    val half = length / 2
    return if (length % 2 == 1 && this[half] == ' ' && take(half) == drop(half + 1)) take(half) else this
}

/** The smallest picture that fills the screen. A bit larger than needed looks sharper than a bit smaller. */
@OptIn(UnstableApi::class)
internal fun displayLines(context: Context): Int {
    val size = Util.getCurrentDisplayModeSize(context)
    return listOf(480, 720, 1080, 1440, 2160).firstOrNull { it >= minOf(size.x, size.y) * 0.98 } ?: Int.MAX_VALUE
}
