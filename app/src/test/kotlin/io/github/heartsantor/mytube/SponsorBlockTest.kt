package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.data.remote.SkipSegment
import io.github.heartsantor.mytube.data.remote.SponsorBlock
import io.github.heartsantor.mytube.data.remote.VideoLabel
import io.github.heartsantor.mytube.data.remote.VideoMarks
import io.github.heartsantor.mytube.data.settings.SegmentAction
import io.github.heartsantor.mytube.data.settings.SegmentCategory
import io.github.heartsantor.mytube.data.settings.Settings
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
        val segments = SponsorBlock.parse(body, "mine").segments
        assertEquals(listOf("a", "b"), segments.map { it.id })
        assertEquals(10_000L to 20_250L, segments[0].startMs to segments[0].endMs)
        assertEquals(SegmentCategory.OUTRO, segments[1].category)
    }

    @Test
    fun `a highlight and a label are no parts to skip`() {
        val body = """[{"videoID":"mine","segments":[
            {"UUID":"a","category":"poi_highlight","actionType":"poi","segment":[29.5,29.5],"votes":1},
            {"UUID":"b","category":"poi_highlight","actionType":"poi","segment":[61.25,61.25],"votes":7},
            {"UUID":"c","category":"chapter","actionType":"full","segment":[0,0],"votes":9},
            {"UUID":"d","category":"exclusive_access","actionType":"full","segment":[0,0],"votes":2},
            {"UUID":"e","category":"hook","actionType":"skip","segment":[0,4.5],"votes":2},
            {"UUID":"f","category":"sponsor","actionType":"mute","segment":[5,9],"votes":2}]}]"""
        assertEquals(
            VideoMarks(listOf(SkipSegment("e", SegmentCategory.HOOK, 0, 4_500)), highlightMs = 61_250, label = VideoLabel.EXCLUSIVE_ACCESS),
            SponsorBlock.parse(body, "mine"),
        )
        assertEquals(VideoMarks(), SponsorBlock.parse(body, "another"))
    }

    @Test
    fun `settings from before the newer kinds still load`() {
        val stored = """{"sponsorBlock":true,"segmentActions":{"SPONSOR":"ASK","FILLER":"SKIP","GONE":"SKIP"}}"""
        val settings = Json.decodeFromString<Settings>(stored)
        assertEquals(mapOf(SegmentCategory.SPONSOR to SegmentAction.ASK, SegmentCategory.FILLER to SegmentAction.SKIP), settings.segmentActions)
        assertEquals(SegmentAction.OFF, settings.actionFor(SegmentCategory.HOOK))
        assertTrue(settings.highlights)
    }

    @Test
    fun `sends only the first characters of the hash`() {
        // SHA-256 of "abc" is the well-known test vector ba7816bf…
        assertEquals("ba781", SponsorBlock.hashPrefix("abc", length = 5))
    }

    @Test
    fun `user choice wins over the default and the main switch over both`() {
        val settings = Settings(segmentActions = mapOf(SegmentCategory.SPONSOR to SegmentAction.ASK))
        assertEquals(SegmentAction.ASK, settings.actionFor(SegmentCategory.SPONSOR))
        assertEquals(SegmentAction.SKIP, settings.actionFor(SegmentCategory.SELF_PROMO))
    }
}
