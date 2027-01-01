package io.github.heartsantor.mytube.player

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QualityLimitTest {
    private val lines = listOf(2160, 1080, 720, 480, 360, 144)

    private fun limit(
        mode: QualityMode = QualityMode.AUTO,
        fixed: Format? = null,
        settingLines: Int = 0,
        displayLines: Int = 1080,
        windowLines: Int? = null,
        saveData: Boolean = false,
    ) = qualityLimit(mode, fixed, settingLines, displayLines, windowLines, saveData)

    private fun QualityLimit.chosen(fastEnoughFor: Int) = lines[pick(lines.indexOf(fastEnoughFor), lines)]

    @Test
    fun `automatic follows the connection up to the size of the screen`() {
        assertEquals(1080, limit().chosen(fastEnoughFor = 2160))
        assertEquals(480, limit().chosen(fastEnoughFor = 480))
        assertEquals(2160, limit(displayLines = Int.MAX_VALUE).chosen(fastEnoughFor = 2160))
    }

    @Test
    fun `the lowest of all limits counts`() {
        assertEquals(720, limit(settingLines = 720).chosen(2160))
        assertEquals(1080, limit(settingLines = 2160).chosen(2160))
        assertEquals(480, limit(settingLines = 720, saveData = true).chosen(2160))
        assertEquals(360, limit(settingLines = 720, windowLines = 360).chosen(2160))
    }

    @Test
    fun `high waits rather than getting blurred`() {
        val high = limit(QualityMode.HIGH, settingLines = 480, saveData = true)
        assertEquals(720, high.chosen(fastEnoughFor = 144))
        assertEquals(1080, high.chosen(fastEnoughFor = 1080))
        assertEquals(1080, high.chosen(fastEnoughFor = 2160))
        // A video without large sizes plays in its best one.
        assertEquals(0, high.pick(1, listOf(480, 360)))
    }

    @Test
    fun `saver stays small`() {
        assertEquals(360, limit(QualityMode.SAVER).chosen(2160))
        assertEquals(144, limit(QualityMode.SAVER).chosen(144))
    }

    @Test
    fun `a small player needs no more, whatever was chosen`() {
        val format = Format.Builder().setWidth(3840).setHeight(2160).build()
        assertEquals(format, limit(QualityMode.FIXED, format).fixed)
        assertNull(limit(QualityMode.FIXED, format, windowLines = 360).fixed)
        assertEquals(360, limit(QualityMode.HIGH, windowLines = 360).chosen(2160))
    }

    @Test
    fun `something is played even if every size is too large`() {
        assertEquals(1, QualityLimit(maxLines = 360).pick(0, listOf(1080, 720)))
    }

    private fun group(mimeType: String, codecs: String, vararg sizes: Pair<Int, Float>) = TrackGroup(
        *sizes.map { (height, fps) ->
            Format.Builder().setSampleMimeType(mimeType).setCodecs(codecs)
                .setWidth(height * 16 / 9).setHeight(height).setFrameRate(fps).setAverageBitrate(height * 1000).build()
        }.toTypedArray(),
    )

    private val avc = group(MimeTypes.VIDEO_H264, "avc1.640028", 1080 to 30f, 720 to 60f, 720 to 30f)
    private val vp9 = group(MimeTypes.VIDEO_VP9, "vp09.00.51.08", 2160 to 30f, 1080 to 30f, 720 to 30f)
    private val all = listOf(avc, vp9).flatMap { group -> List(group.length) { qualityOption(group, it)!! } }

    @Test
    fun `one entry per size with the best codec`() {
        val simple = simpleQualities(all, inUse = null, listOf(MimeTypes.VIDEO_VP9, MimeTypes.VIDEO_H264))
        assertEquals(listOf("2160p", "1080p", "720p"), simple.map { it.label })
        assertEquals(listOf("VP9", "VP9", "VP9"), simple.map { it.codec })
    }

    @Test
    fun `the codec in use is kept where possible`() {
        val simple = simpleQualities(all, inUse = avc, listOf(MimeTypes.VIDEO_VP9, MimeTypes.VIDEO_H264))
        assertEquals(listOf("2160p", "1080p", "720p60"), simple.map { it.label })
        assertEquals(listOf("VP9", "AVC", "AVC"), simple.map { it.codec })
    }

    @Test
    fun `the advanced list has every track`() {
        assertEquals(
            listOf("2160p VP9", "1080p AVC", "1080p VP9", "720p60 AVC", "720p AVC", "720p VP9"),
            all.sortedWith(bestQualityFirst).map { "${it.label} ${it.codec}" },
        )
    }

    @Test
    fun `a track without a size is no choice`() {
        assertNull(qualityOption(TrackGroup(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).build()), 0))
    }
}
