package io.github.heartsantor.mytube.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The expected values were all taken from YouTube's own pages. */
class ProtoTest {
    @Test
    fun `numbers above one byte and fields above 15 take more bytes`() {
        // The example from the description of the format: field 1 with 150 is 08 96 01.
        assertEquals("CJYB", Proto.encode { number(1, 150) })
        assertEquals("yAEB", Proto.encode { number(25, 1) })
        assertEquals("", Proto.encode { })
    }

    @Test
    fun `search types, dates and durations`() {
        val types = mapOf(
            SearchType.VIDEOS to "EgIQAQ==", SearchType.SHORTS to "EgIQCQ==", SearchType.CHANNELS to "EgIQAg==",
            SearchType.PLAYLISTS to "EgIQAw==", SearchType.MOVIES to "EgIQBA==",
        )
        assertEquals(types, SearchType.entries.associateWith { SearchOptions(type = it).encode() })
        assertEquals(
            listOf("EgIIAg==", "EgIIAw==", "EgIIBA==", "EgIIBQ=="),
            SearchDate.entries.map { SearchOptions(date = it).encode() },
        )
        assertEquals(
            listOf("EgIYBA==", "EgIYBQ==", "EgIYAg=="),
            SearchDuration.entries.map { SearchOptions(duration = it).encode() },
        )
    }

    @Test
    fun `search features`() {
        val features = mapOf(
            SearchFeature.LIVE to "EgJAAQ==", SearchFeature.UHD_4K to "EgJwAQ==", SearchFeature.HD to "EgIgAQ==",
            SearchFeature.SUBTITLES to "EgIoAQ==", SearchFeature.CREATIVE_COMMONS to "EgIwAQ==",
            SearchFeature.HDR to "EgPIAQE=", SearchFeature.LOCATION to "EgO4AQE=",
        )
        assertEquals(features, SearchFeature.entries.associateWith { SearchOptions(features = setOf(it)).encode() })
    }

    @Test
    fun `search options can be combined`() {
        assertNull(SearchOptions().encode())
        assertEquals("CAM=", SearchOptions(order = SearchOrder.POPULARITY).encode())
        assertEquals("QgIIAQ==", SearchOptions(exact = true).encode())
        // 08 03 12 06 08 03 10 01 18 02
        val all = SearchOptions(SearchType.VIDEOS, SearchDate.THIS_WEEK, SearchDuration.LONG, order = SearchOrder.POPULARITY)
        assertEquals("CAMSBggDEAEYAg==", all.encode())
    }

    @Test
    fun `token for the comments`() {
        assertEquals(
            "Eg0SC2RRdzR3OVdnWGNRGAYyJSIRIgtkUXc0dzlXZ1hjUTAAeAJCEGNvbW1lbnRzLXNlY3Rpb24%3D",
            Comments.token("dQw4w9WgXcQ", CommentOrder.TOP),
        )
        assertEquals(
            "Eg0SC2RRdzR3OVdnWGNRGAYyJSIRIgtkUXc0dzlXZ1hjUTABeAJCEGNvbW1lbnRzLXNlY3Rpb24%3D",
            Comments.token("dQw4w9WgXcQ", CommentOrder.NEWEST),
        )
    }

    @Test
    fun `start of the Shorts feed`() = assertEquals("CgtfOUpuMmo2dGNPMCgD", ShortsFeed.start("_9Jn2j6tcO0"))
}
