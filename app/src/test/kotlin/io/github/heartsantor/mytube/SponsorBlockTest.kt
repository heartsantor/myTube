package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.data.remote.SponsorBlock
import io.github.heartsantor.mytube.data.settings.SegmentAction
import io.github.heartsantor.mytube.data.settings.SegmentCategory
import io.github.heartsantor.mytube.data.settings.Settings
import org.junit.Assert.assertEquals
import org.junit.Test

class SponsorBlockTest {
    @Test
    fun `only keeps usable segments of the video that was asked for`() {
        // A hash prefix matches many videos, so the answer also contains segments of others.
        val body = """[
            {"videoID":"mine","segments":[
                {"UUID":"b","category":"outro","segment":[100.5,120],"votes":3},
                {"UUID":"a","category":"sponsor","segment":[10,20.25]},
                {"UUID":"c","category":"brand_new_category","segment":[1,2]},
                {"UUID":"d","category":"intro","segment":[5,5]}]},
            {"videoID":"other","segments":[{"UUID":"e","category":"sponsor","segment":[0,9]}]}]"""
        val segments = SponsorBlock.parse(body, "mine")
        assertEquals(listOf("a", "b"), segments.map { it.id })
        assertEquals(10_000L to 20_250L, segments[0].startMs to segments[0].endMs)
        assertEquals(SegmentCategory.OUTRO, segments[1].category)
    }

    @Test
    fun `sends four characters of the hash`() {
        // SHA-256 of "abc" is the well-known test vector ba7816bf…
        assertEquals("ba78", SponsorBlock.hashPrefix("abc"))
    }

    @Test
    fun `user choice wins over the default and the main switch over both`() {
        val settings = Settings(segmentActions = mapOf(SegmentCategory.SPONSOR to SegmentAction.ASK))
        assertEquals(SegmentAction.ASK, settings.actionFor(SegmentCategory.SPONSOR))
        assertEquals(SegmentAction.SKIP, settings.actionFor(SegmentCategory.SELF_PROMO))
        assertEquals(SegmentAction.OFF, settings.copy(sponsorBlock = false).actionFor(SegmentCategory.SPONSOR))
    }
}
