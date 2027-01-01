package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.data.backup.Backup
import io.github.heartsantor.mytube.data.backup.BackupPart
import io.github.heartsantor.mytube.data.backup.ImportException
import io.github.heartsantor.mytube.data.backup.ImportFile
import io.github.heartsantor.mytube.data.backup.ImportProblem
import io.github.heartsantor.mytube.data.backup.ImportSource
import io.github.heartsantor.mytube.data.backup.Importer
import io.github.heartsantor.mytube.data.backup.MAX_IMPORTED_HISTORY
import io.github.heartsantor.mytube.data.backup.TitleLookup
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val NOW = 1_800_000_000_000L
private const val CHANNEL_A = "UCaaaaaaaaaaaaaaaaaaaaaa"
private const val CHANNEL_B = "UCbbbbbbbbbbbbbbbbbbbbbb"
private const val VIDEO_A = "aaaaaaaaaaa"
private const val VIDEO_B = "bbbbbbbbbbb"

class ImporterTest {
    private fun read(content: ByteArray, name: String = "file"): ImportFile =
        Importer(File(System.getProperty("java.io.tmpdir")!!), NOW).read(content.inputStream(), name)

    private fun read(text: String, name: String = "file") = read(text.toByteArray(), name)

    private fun problem(text: String) = assertThrows(ImportException::class.java) { read(text) }.problem

    private fun zip(vararg files: Pair<String, String>) = zip(files.associate { (name, text) -> name to text.toByteArray() })

    private fun zip(files: Map<String, ByteArray>) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            files.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
        }
    }.toByteArray()

    private fun Backup.channels() = subscriptions.map { it.channelId to it.name }

    /** The videos of each playlist, as they are shown. */
    private fun Backup.lists() = playlists.associate { list ->
        list.name to playlistItems.filter { it.playlistId == list.id }.sortedByDescending { it.position }.map { it.videoId }
    }

    private val subscriptionsCsv = "Channel Id,Channel Url,Channel Title\r\n" +
        "$CHANNEL_A,http://www.youtube.com/channel/$CHANNEL_A,Blender\r\n" +
        "$CHANNEL_B,http://www.youtube.com/channel/$CHANNEL_B,\"Cooking, slowly \"\"well\"\"\"\r\n\r\n" +
        "$CHANNEL_A,http://www.youtube.com/channel/$CHANNEL_A,Blender\r\n"

    private val playlistCsv = "Video ID,Playlist Video Creation Timestamp\n" +
        "$VIDEO_A,2026-05-04T10:00:00+00:00\n$VIDEO_B,2026-05-05T10:00:00+00:00\n"

    private fun watched(id: String, title: String, time: String, extra: String = "") =
        """{"header":"YouTube","title":"$title","titleUrl":"https://www.youtube.com/watch?v\u003d$id",
            "subtitles":[{"name":"Blender","url":"https://www.youtube.com/channel/$CHANNEL_A"}],"time":"$time"$extra}"""

    @Test
    fun `reads subscriptions from Google Takeout`() {
        val file = read(subscriptionsCsv)
        assertEquals(ImportSource.TAKEOUT, file.source)
        assertEquals(listOf(CHANNEL_A to "Blender", CHANNEL_B to "Cooking, slowly \"well\""), file.content.channels())
    }

    @Test
    fun `reads a playlist from Google Takeout without titles`() {
        val file = read("\uFEFF$playlistCsv", "Road trip-videos.csv")
        assertEquals(mapOf("Road trip" to listOf(VIDEO_A, VIDEO_B)), file.content.lists())
        assertEquals(Instant.parse("2026-05-04T10:00:00Z").toEpochMilli(), file.content.playlistItems.first().addedAt)
        assertTrue(file.lacksTitles)
    }

    @Test
    fun `reads the whole zip from Google Takeout`() {
        val history = "[${watched(VIDEO_A, "Watched Big Buck Bunny", "2026-05-04T12:34:56.789Z")}]"
        val file = read(
            zip(
                "Takeout/archive_browser.html" to "<html><body>Your files</body></html>",
                "Takeout/YouTube and YouTube Music/subscriptions/subscriptions.csv" to subscriptionsCsv,
                "Takeout/YouTube and YouTube Music/playlists/Watch later-videos.csv" to playlistCsv,
                "Takeout/YouTube and YouTube Music/playlists/playlists.csv" to "Playlist ID,Add new videos to top,Title\nPL1,False,Road trip\n",
                "Takeout/YouTube and YouTube Music/history/watch-history.json" to history,
                "Takeout/YouTube and YouTube Music/videos/holiday.mp4" to "not a text",
                "Takeout/YouTube and YouTube Music/channels/broken.json" to "{\"a\":",
            ),
        )
        assertEquals(ImportSource.TAKEOUT, file.source)
        assertEquals(2, file.content.subscriptions.size)
        assertEquals(listOf(PlaylistEntity.WATCH_LATER_ID), file.content.playlists.map { it.id })
        assertEquals(1, file.content.history.size)
        // The playlist has no titles, but the history knows one of them.
        assertEquals("Big Buck Bunny", file.content.videos.single { it.id == VIDEO_A }.title)
    }

    @Test
    fun `reads the watch history from Google Takeout`() {
        val file = read(
            listOf(
                watched(VIDEO_A, "Watched Big Buck Bunny", "2026-05-04T12:00:00Z"),
                watched(VIDEO_A, "Watched Big Buck Bunny", "2026-05-01T12:00:00Z"),
                watched(VIDEO_B, "Watched https://www.youtube.com/watch?v\\u003d$VIDEO_B", "2026-05-03T12:00:00Z"),
                watched("ccccccccccc", "Watched An advertisement", "2026-05-02T12:00:00Z", ""","details":[{"name":"From Google Ads"}]"""),
            ).joinToString(",", "[", "]"),
        )
        // Seen twice, deleted since, and an advertisement.
        assertEquals(listOf(VIDEO_A), file.content.history.map { it.videoId })
        assertEquals(Instant.parse("2026-05-04T12:00:00Z").toEpochMilli(), file.content.history.single().watchedAt)
        assertEquals("Big Buck Bunny", file.content.videos.single().title)
        assertEquals(CHANNEL_A, file.content.videos.single().channelId)
    }

    @Test
    fun `finds the titles in other languages`() {
        val names = listOf("Alpen", "Brot", "Chor", "Dorf")
        val entries = (10..49).map { watched("video0000$it", "${names[it % 4]} $it angesehen", "2026-05-04T12:00:$it.000Z") }
        val file = read(entries.joinToString(",", "[", "]"))
        assertEquals("Chor 10", file.content.videos.single { it.id == "video000010" }.title)
    }

    @Test
    fun `keeps only the newest part of a long history`() {
        val count = 2 * MAX_IMPORTED_HISTORY + 500
        val entries = (1..count).joinToString(",", "[", "]") {
            watched("v%010d".format(it), "Watched $it", Instant.ofEpochSecond(1_700_000_000L + it).toString())
        }
        val file = read(entries)
        assertEquals(count, file.watched)
        assertEquals(MAX_IMPORTED_HISTORY, file.content.history.size)
        assertEquals("v%010d".format(count), file.content.history.first().videoId)
        assertTrue(file.isLimited)
    }

    @Test
    fun `reads NewPipe and skips other services`() {
        val file = read(
            """{"app_version":"0.27.6","app_version_int":1000,"subscriptions":[
                {"service_id":0,"url":"https://www.youtube.com/channel/$CHANNEL_A","name":"Blender"},
                {"service_id":1,"url":"https://soundcloud.com/someone","name":"Someone"}]}""",
        )
        assertEquals(ImportSource.NEWPIPE, file.source)
        assertEquals(listOf(CHANNEL_A to "Blender"), file.content.channels())
    }

    @Test
    fun `reads FreeTube`() {
        val profiles = read(
            """{"_id":"allChannels","name":"All Channels","subscriptions":[{"id":"$CHANNEL_A","name":"Blender","thumbnail":"https://yt3.ggpht.com/a"},{"id":"$CHANNEL_B","name":"Cooking"}]}
            {"_id":"x1","name":"Films","subscriptions":[{"id":"$CHANNEL_A","name":"Blender"}]}
            {"_id":"x2","name":"Open","subscriptions":[{"id":"$CHANNEL_A","name":"Blender"}]}""",
        )
        assertEquals(ImportSource.FREETUBE, profiles.source)
        assertEquals(listOf(listOf("Films", "Open"), emptyList()), profiles.content.subscriptions.map { it.groups })

        val history = read(
            """{"videoId":"$VIDEO_A","title":"Big Buck Bunny","author":"Blender","authorId":"$CHANNEL_A","lengthSeconds":596,"watchProgress":61.5,"timeWatched":1767225600000}""",
        ).content
        assertEquals(61_000L to 596_000L, history.history.single().let { it.positionMs to it.durationMs })

        val playlists = read(
            """{"playlistName":"Favorites","videos":[{"videoId":"$VIDEO_A","title":"Big Buck Bunny","timeAdded":1767225600000}]}
            {"playlistName":"Road trip","videos":[{"videoId":"$VIDEO_B","title":"Sintel"},{"videoId":"$VIDEO_A","title":"Big Buck Bunny"}]}""",
        ).content
        assertEquals(mapOf("Favorites" to listOf(VIDEO_A), "Road trip" to listOf(VIDEO_B, VIDEO_A)), playlists.lists())
        assertEquals(PlaylistEntity.FAVORITES_ID, playlists.playlists.first().id)
    }

    @Test
    fun `reads LibreTube`() {
        val file = read(
            """{"watchHistory":[{"videoId":"$VIDEO_A","title":"Big Buck Bunny","uploader":"Blender","duration":596},{"videoId":"$VIDEO_B","title":"Sintel","duration":888}],
                "watchPositions":[{"videoId":"$VIDEO_A","position":30000}],
                "searchHistory":[{"query":"sintel"}],
                "localSubscriptions":[{"channelId":"$CHANNEL_A","name":"Blender"}],
                "groups":[{"name":"Films","channels":["$CHANNEL_A"],"index":0},{"name":"Open","channels":["$CHANNEL_A"],"index":1}],
                "localPlaylists":[{"playlist":{"id":1,"name":"Road trip"},"videos":[{"id":5,"videoId":"$VIDEO_B","title":"Sintel"}]}],
                "playlistBookmarks":[{"playlistId":"PL123","playlistName":"Open films","videos":8}]}""",
        )
        assertEquals(ImportSource.LIBRETUBE, file.source)
        val content = file.content
        assertEquals(listOf("Films", "Open"), content.subscriptions.single().groups)
        // The newest is at the end of the file.
        assertEquals(listOf(VIDEO_B, VIDEO_A), content.history.map { it.videoId })
        assertEquals(30_000L, content.history.last().positionMs)
        assertTrue("without dates nothing may look new", content.history.all { it.watchedAt < NOW })
        assertEquals(listOf("sintel"), content.searches.map { it.query })
        assertEquals("PL123", content.savedPlaylists.single().id)
        assertEquals(mapOf("Road trip" to listOf(VIDEO_B)), content.lists())
    }

    @Test
    fun `reads both forms of subscriptions in files of LibreTube`() {
        val file = read(
            """{"format":"Piped","version":1,"watchHistory":[],"groups":[{"name":"Films","channels":["$CHANNEL_A"],"index":0}],
                "subscriptions":[{"channelId":"$CHANNEL_A","name":"Blender","avatar":"https://yt3.ggpht.com/a","verified":true},
                    {"url":"https://www.youtube.com/channel/$CHANNEL_B","name":"Cooking","service_id":0}],
                "playlists":[{"name":"Road trip","type":"playlist","visibility":"private","videos":["https://www.youtube.com/watch?v=$VIDEO_A"]}]}""",
        )
        assertEquals(ImportSource.LIBRETUBE, file.source)
        assertEquals(listOf(CHANNEL_A to "Blender", CHANNEL_B to "Cooking"), file.content.channels())
        assertEquals(listOf(listOf("Films"), emptyList()), file.content.subscriptions.map { it.groups })
        assertEquals(mapOf("Road trip" to listOf(VIDEO_A)), file.content.lists())
    }

    @Test
    fun `reads OPML`() {
        val file = read(
            """<?xml version="1.0"?><!DOCTYPE opml SYSTEM "http://example.org/opml.dtd"><opml version="1.1"><body><outline text="YouTube">
                <outline text="Salt &amp; Pepper" type="rss" xmlUrl="https://www.youtube.com/feeds/videos.xml?channel_id=$CHANNEL_A"/>
                <outline text="A blog" type="rss" xmlUrl="https://example.org/feed"/></outline></body></opml>""",
        )
        assertEquals(ImportSource.OPML, file.source)
        assertEquals(listOf(CHANNEL_A to "Salt & Pepper"), file.content.channels())
    }

    @Test
    fun `reads a list of links`() {
        val file = read("Road trip\n\nBig Buck Bunny\nhttps://www.youtube.com/watch?v=$VIDEO_A\nhttps://youtu.be/$VIDEO_B\n", "Road trip.txt")
        assertEquals(mapOf("Road trip" to listOf(VIDEO_A, VIDEO_B)), file.content.lists())
    }

    @Test
    fun `explains what is wrong with a file`() {
        assertEquals(ImportProblem.UNKNOWN_FILE, problem("Name,Price\nApple,1\n"))
        assertEquals(ImportProblem.UNKNOWN_FILE, problem(""))
        assertEquals(ImportProblem.UNKNOWN_FILE, problem("{\"a\":1}"))
        assertEquals(ImportProblem.BROKEN, problem("{\"app_version\":\"1\",\"subscriptions\":[{\"serv"))
        assertEquals(ImportProblem.NOTHING_INSIDE, problem("{\"app_version\":\"1\",\"subscriptions\":[]}"))
        assertEquals(ImportProblem.HTML_HISTORY, problem("<html><body>Watched <a href=\"https://www.youtube.com/watch?v=$VIDEO_A\">x</a></body></html>"))
        assertEquals(ImportProblem.NEWER_VERSION, problem("{\"version\":99,\"createdAt\":1,\"somethingNew\":[]}"))
        // Also when this version could not read the rest of it.
        assertEquals(ImportProblem.NEWER_VERSION, problem("{\"version\":99,\"createdAt\":1,\"history\":{\"in\":\"another form\"}}"))
    }

    @Test
    fun `a link inside a picture or a video means nothing`() {
        assertEquals(ImportProblem.UNKNOWN_FILE, problem("\u0000\u0000\u0000\u0018ftypmp42\nhttps://www.youtube.com/watch?v=$VIDEO_A\n"))
    }

    @Test
    fun `finds a backup of this app inside a zip`() {
        val file = read(zip("mytube-backup-2026-05-04.json" to "{\"version\":2,\"createdAt\":5,\"searches\":[{\"query\":\"sintel\",\"searchedAt\":1}]}"))
        assertEquals(ImportSource.MYTUBE, file.source)
        assertEquals(listOf("sintel"), file.content.searches.map { it.query })
    }

    @Test
    fun `a broken zip gives a plain message`() {
        val whole = zip("subscriptions.csv" to subscriptionsCsv.repeat(50))
        val error = assertThrows(ImportException::class.java) { read(whole.copyOf(whole.size / 3)) }
        assertEquals(ImportProblem.BROKEN, error.problem)
    }

    @Test
    fun `a zip cannot hide others in itself, or more than fits on the device`() {
        val inner = zip("subscriptions.csv" to subscriptionsCsv)
        val nested = assertThrows(ImportException::class.java) { read(zip(mapOf("subscriptions.csv" to inner))) }
        assertEquals(ImportProblem.UNKNOWN_FILE, nested.problem)

        val large = zip("subscriptions.csv" to subscriptionsCsv + "\n".repeat(200_000))
        val error = assertThrows(ImportException::class.java) {
            Importer(File(System.getProperty("java.io.tmpdir")!!), NOW, maxUnpacked = 100_000).read(large.inputStream(), "takeout.zip")
        }
        assertEquals(ImportProblem.BROKEN, error.problem)
        assertEquals(2, read(large).content.subscriptions.size)
    }

    @Test
    fun `tells when the history in a zip cannot be read`() {
        val file = read(
            zip(
                "subscriptions.csv" to subscriptionsCsv,
                "watch-history.html" to "<html>${" ".repeat(9000)}<a href=\"https://www.youtube.com/watch?v=$VIDEO_A\">x</a></html>",
            ),
        )
        assertTrue(file.hasHtmlHistory)
        assertEquals(0, file.content.count(BackupPart.HISTORY))
        assertFalse(file.lacksTitles)
    }

    @Test
    fun `reads the title YouTube gives for a link`() {
        val info = TitleLookup.parse("""{"title":"Big Buck Bunny","author_name":"Blender","author_url":"https://www.youtube.com/@blender","type":"video"}""")
        assertEquals("Big Buck Bunny", info.title)
        assertEquals("Blender", info.channelName)
    }
}
