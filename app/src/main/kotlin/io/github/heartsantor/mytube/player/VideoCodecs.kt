package io.github.heartsantor.mytube.player

import android.media.MediaCodecList
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import io.github.heartsantor.mytube.data.settings.CodecPreference

@OptIn(UnstableApi::class)
internal object VideoCodecs {
    /** Best first. Asking the device for its decoders is slow the first time, so the app does that early. */
    fun order(preference: CodecPreference): List<String> = when (preference) {
        CodecPreference.AV1 -> listOf(MimeTypes.VIDEO_AV1, MimeTypes.VIDEO_VP9, MimeTypes.VIDEO_H264)
        CodecPreference.VP9 -> listOf(MimeTypes.VIDEO_VP9, MimeTypes.VIDEO_H264)
        CodecPreference.AVC -> listOf(MimeTypes.VIDEO_H264)
        CodecPreference.AUTO ->
            listOf(MimeTypes.VIDEO_AV1, MimeTypes.VIDEO_VP9).filter(hardwareDecoders::contains) + MimeTypes.VIDEO_H264
    }

    /** Newer codecs save data, but decoding them in software stutters and drains the battery. */
    private val hardwareDecoders: Set<String> by lazy {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { !it.isEncoder }
            .filter {
                if (Build.VERSION.SDK_INT >= 29) it.isHardwareAccelerated
                else !it.name.startsWith("OMX.google.") && !it.name.startsWith("c2.android.")
            }
            .flatMap { it.supportedTypes.toList() }
            .toSet()
    }
}
