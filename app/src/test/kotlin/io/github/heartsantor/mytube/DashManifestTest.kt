package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.player.DashManifest
import io.github.heartsantor.mytube.player.DashSubtitle
import io.github.heartsantor.mytube.player.DashTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class DashManifestTest {
    private fun track(id: String, codec: String, mime: String = "video/webm", height: Int = 1080, hdr: Boolean = false) =
        DashTrack(id, "https://example.com/v?a=1&b=2", mime, codec, 1000, 0..219, 220..999, 1920, height, 30, hdr)

    private fun sets(xml: String): List<Element> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.byteInputStream()).getElementsByTagName("AdaptationSet")
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    @Test
    fun `groups what can be switched without a new decoder`() {
        val video = listOf(
            track("303", "vp9"), track("302", "vp9", height = 720), track("335", "vp9.2", hdr = true),
            track("299", "avc1.64002A", "video/mp4"),
        )
        val audio = listOf(
            track("140-en", "mp4a.40.2", "audio/mp4").copy(language = "en", label = "English", role = "main"),
            track("140-bn", "mp4a.40.2", "audio/mp4").copy(language = "bn", label = "Bangla", role = "dub"),
        )
        val subtitles = listOf(DashSubtitle("https://example.com/s?x=1&y=2", "application/ttml+xml", "en", "Tom & \"Jerry\""))
        val sets = sets(DashManifest.build(video, audio, subtitles, 60))

        assertEquals(listOf("video", "video", "video", "audio", "audio", "text"), sets.map { it.getAttribute("contentType") })
        val vp9 = sets[0].getElementsByTagName("Representation")
        assertEquals(listOf("302", "303"), (0 until vp9.length).map { (vp9.item(it) as Element).getAttribute("id") })
        assertEquals("https://example.com/v?a=1&b=2", sets[0].getElementsByTagName("BaseURL").item(0).textContent)
        assertEquals("Tom & \"Jerry\"", sets[5].getElementsByTagName("Label").item(0).textContent)
    }

    @Test
    fun `recognizes HDR by the codec`() {
        assertTrue(DashManifest.isHdr("vp9.2"))
        assertTrue(DashManifest.isHdr("vp09.02.51.10.01.09.16.09.00"))
        assertTrue(DashManifest.isHdr("av01.0.13M.10.0.110.09.16.09.0"))
        assertFalse(DashManifest.isHdr("av01.0.13M.08"))
        assertFalse(DashManifest.isHdr("vp9"))
        assertFalse(DashManifest.isHdr("avc1.64002A"))
    }
}
