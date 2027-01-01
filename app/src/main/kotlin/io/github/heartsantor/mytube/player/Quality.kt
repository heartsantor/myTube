package io.github.heartsantor.mytube.player

import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.util.UnstableApi
import java.util.Locale
import kotlin.math.abs

/** How the size of the picture is chosen for the current video. */
enum class QualityMode {
    /** As good as the connection allows, within the limits from the settings. */
    AUTO,
    /** At least 720p, even if that means waiting. */
    HIGH,
    /** At most 360p. */
    SAVER,
    /** The [TrackOptions.selectedQuality]. */
    FIXED,
}

@Immutable
data class TrackOptions(
    val qualityMode: QualityMode = QualityMode.AUTO,
    /** One entry per resolution, best first. */
    val qualities: List<QualityOption> = emptyList(),
    /** Every codec and frame rate, for people who want to choose exactly. */
    val allQualities: List<QualityOption> = emptyList(),
    /** Null while the player picks the size by itself. */
    val selectedQuality: QualityOption? = null,
    val audio: List<AudioOption> = emptyList(),
    val subtitles: List<SubtitleOption> = emptyList(),
)

@Immutable
data class AudioOption(val group: TrackGroup, val label: String, val language: String?, val selected: Boolean)

@Immutable
data class SubtitleOption(val group: TrackGroup, val label: String, val language: String?, val selected: Boolean)

@Immutable
data class QualityOption(
    val group: TrackGroup,
    val index: Int,
    /** The "1080" in 1080p. */
    val lines: Int,
    val fps: Int,
    val hdr: Boolean,
    val codec: String,
    val bitrate: Int,
) {
    val label: String
        get() = buildString {
            append(lines).append('p')
            if (fps > 30) append(fps)
            if (hdr) append(" HDR")
        }
}

private val STANDARD_LINES = listOf(144, 240, 360, 480, 720, 1080, 1440, 2160, 4320)

/**
 * The number people know a size by. A widescreen film of 1920×804 is still "1080p", and a vertical
 * video is named after its shorter side.
 */
internal fun qualityLines(width: Int, height: Int): Int {
    val lines = maxOf(minOf(width, height), maxOf(width, height) * 9 / 16)
    return STANDARD_LINES.find { abs(it - lines) <= it / 20 } ?: lines
}

/** Null for a track without a size. */
@OptIn(UnstableApi::class)
internal fun qualityOption(group: TrackGroup, index: Int): QualityOption? {
    val format = group.getFormat(index)
    if (format.width <= 0 || format.height <= 0) return null
    val codec = format.codecs.orEmpty()
    return QualityOption(
        group = group,
        index = index,
        lines = qualityLines(format.width, format.height),
        fps = format.frameRate.toInt(),
        hdr = DashManifest.isHdr(codec),
        codec = DashManifest.codecFamily(codec).uppercase(Locale.ROOT),
        bitrate = format.bitrate,
    )
}

internal val bestQualityFirst: Comparator<QualityOption> =
    compareByDescending<QualityOption> { it.lines }.thenByDescending { it.hdr }.thenByDescending { it.fps }.thenBy { it.bitrate }

/**
 * One entry per resolution. If it comes in several codecs, the one in use is best, because changing to it does
 * not interrupt the picture. After that the order of [mimeTypes] counts.
 */
@OptIn(UnstableApi::class)
internal fun simpleQualities(all: List<QualityOption>, inUse: TrackGroup?, mimeTypes: List<String>): List<QualityOption> {
    fun rank(option: QualityOption) =
        mimeTypes.indexOf(option.group.getFormat(option.index).sampleMimeType).let { if (it < 0) mimeTypes.size else it }
    val best = compareBy<QualityOption> { it.group != inUse }
        .thenBy(::rank).thenByDescending { it.fps }.thenByDescending { it.bitrate }
    return all.groupBy { it.lines }.values.map { it.minWith(best) }.sortedByDescending { it.lines }
}

/** Which sizes of the picture may be loaded. [fixed] only counts for the video it belongs to. */
internal data class QualityLimit(val minLines: Int = 0, val maxLines: Int = Int.MAX_VALUE, val fixed: Format? = null) {

    /**
     * @param lines the sizes to choose from, falling
     * @param wanted index of the one that fits the connection
     */
    fun pick(wanted: Int, lines: List<Int>): Int = when {
        lines[wanted] > maxLines -> lines.indexOfFirst { it <= maxLines }.takeIf { it >= 0 } ?: lines.lastIndex
        lines[wanted] < minLines -> lines.indexOfLast { it in minLines..maxLines }.takeIf { it >= 0 } ?: copy(minLines = 0).pick(0, lines)
        else -> wanted
    }
}

/**
 * @param settingLines the highest quality from the settings, 0 for no limit
 * @param displayLines more than the screen can show is wasted, unless the user insists
 * @param windowLines set while the player is small
 * @param saveData mobile data should be saved
 */
internal fun qualityLimit(
    mode: QualityMode,
    fixed: Format?,
    settingLines: Int,
    displayLines: Int,
    windowLines: Int?,
    saveData: Boolean,
): QualityLimit {
    val auto = QualityLimit(
        maxLines = listOfNotNull(
            settingLines.takeIf { it > 0 },
            displayLines,
            windowLines,
            DATA_SAVER_LINES.takeIf { saveData },
        ).min(),
    )
    return when {
        windowLines != null -> auto
        mode == QualityMode.HIGH -> QualityLimit(minLines = HIGH_LINES, maxLines = displayLines)
        mode == QualityMode.SAVER -> auto.copy(maxLines = minOf(auto.maxLines, SAVER_LINES))
        mode == QualityMode.FIXED -> auto.copy(fixed = fixed)
        else -> auto
    }
}

private const val HIGH_LINES = 720
private const val SAVER_LINES = 360
private const val DATA_SAVER_LINES = 480
