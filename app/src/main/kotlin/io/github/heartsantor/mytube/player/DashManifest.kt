package io.github.heartsantor.mytube.player

/** A single-file stream with its own segment index, as YouTube serves them. */
data class DashTrack(
    val id: String,
    val url: String,
    val mimeType: String,
    val codec: String,
    val bitrate: Int,
    val initRange: IntRange,
    val indexRange: IntRange,
    val width: Int = 0,
    val height: Int = 0,
    val fps: Int = 0,
    val hdr: Boolean = false,
    val language: String? = null,
    val label: String? = null,
    val role: String? = null,
)

data class DashSubtitle(val url: String, val mimeType: String, val language: String, val label: String)

/**
 * Describes all streams of a video in one DASH manifest.
 *
 * ExoPlayer can then adapt the quality to the connection, and switch quality, audio track or
 * subtitles without reloading the video.
 */
object DashManifest {

    fun build(
        video: List<DashTrack>,
        audio: List<DashTrack>,
        subtitles: List<DashSubtitle>,
        durationSec: Long,
    ): String = buildString {
        append("""<MPD xmlns="urn:mpeg:dash:schema:mpd:2011" type="static" """)
        append("""profiles="urn:mpeg:dash:profile:isoff-main:2011" minBufferTime="PT1.5S" """)
        append("""mediaPresentationDuration="PT${durationSec}S"><Period>""")

        // Only streams of one codec can be swapped for each other mid-playback.
        video.groupBy { Triple(it.mimeType, codecFamily(it.codec), it.hdr) }.values.forEach { group ->
            append("""<AdaptationSet contentType="video" mimeType="${group[0].mimeType}" subsegmentAlignment="true">""")
            group.sortedBy { it.height * it.width }.forEach { track ->
                representation(track, """width="${track.width}" height="${track.height}" frameRate="${track.fps}"""")
            }
            append("</AdaptationSet>")
        }

        audio.groupBy { listOf(it.mimeType, codecFamily(it.codec), it.language, it.label, it.role) }.values.forEach { group ->
            val first = group[0]
            append("""<AdaptationSet contentType="audio" mimeType="${first.mimeType}" subsegmentAlignment="true"""")
            first.language?.let { append(""" lang="${escape(it)}"""") }
            append(">")
            first.role?.let { append("""<Role schemeIdUri="urn:mpeg:dash:role:2011" value="$it"/>""") }
            first.label?.let { append("<Label>${escape(it)}</Label>") }
            group.sortedBy { it.bitrate }.forEach { representation(it, "") }
            append("</AdaptationSet>")
        }

        subtitles.forEachIndexed { i, subtitle ->
            append("""<AdaptationSet contentType="text" mimeType="${subtitle.mimeType}" lang="${escape(subtitle.language)}">""")
            append("""<Role schemeIdUri="urn:mpeg:dash:role:2011" value="subtitle"/>""")
            append("<Label>${escape(subtitle.label)}</Label>")
            append("""<Representation id="text-$i" bandwidth="256"><BaseURL>${escape(subtitle.url)}</BaseURL></Representation>""")
            append("</AdaptationSet>")
        }
        append("</Period></MPD>")
    }

    private fun StringBuilder.representation(track: DashTrack, attributes: String) {
        append("""<Representation id="${escape(track.id)}" bandwidth="${track.bitrate}" codecs="${escape(track.codec)}" $attributes>""")
        append("<BaseURL>${escape(track.url)}</BaseURL>")
        append("""<SegmentBase indexRange="${track.indexRange.first}-${track.indexRange.last}">""")
        append("""<Initialization range="${track.initRange.first}-${track.initRange.last}"/></SegmentBase>""")
        append("</Representation>")
    }

    fun codecFamily(codec: String): String = when {
        codec.startsWith("av01") -> "av1"
        codec.startsWith("vp9") || codec.startsWith("vp09") -> "vp9"
        codec.startsWith("avc") -> "avc"
        else -> codec.substringBefore('.')
    }

    /** True for 10-bit AV1 and VP9 profile 2, which YouTube only uses for HDR. */
    fun isHdr(codec: String): Boolean {
        val parts = codec.split('.')
        return when (codecFamily(codec)) {
            "av1" -> parts.getOrNull(3) == "10"
            "vp9" -> codec == "vp9.2" || (parts[0] == "vp09" && parts.getOrNull(1) == "02")
            else -> false
        }
    }

    private fun escape(text: String) = text
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
