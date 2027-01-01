package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.data.backup.Backup
import io.github.heartsantor.mytube.data.backup.BackupPart
import io.github.heartsantor.mytube.data.backup.ChannelFormat
import io.github.heartsantor.mytube.data.backup.ImportSource
import io.github.heartsantor.mytube.data.backup.Importer
import io.github.heartsantor.mytube.data.backup.LINK_TITLE
import io.github.heartsantor.mytube.data.backup.ListedVideo
import io.github.heartsantor.mytube.data.backup.VideoFormat
import io.github.heartsantor.mytube.data.local.Bell
import io.github.heartsantor.mytube.data.local.ChannelSettingsEntity
import io.github.heartsantor.mytube.data.local.HiddenChannelEntity
import io.github.heartsantor.mytube.data.local.HistoryEntity
import io.github.heartsantor.mytube.data.local.MomentEntity
import io.github.heartsantor.mytube.data.local.NotInterestedEntity
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import io.github.heartsantor.mytube.data.local.PlaylistItemEntity
import io.github.heartsantor.mytube.data.local.RatingEntity
import io.github.heartsantor.mytube.data.local.SavedPlaylistEntity
import io.github.heartsantor.mytube.data.local.SearchEntity
import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import io.github.heartsantor.mytube.data.local.SuggestionEntity
import io.github.heartsantor.mytube.data.local.WatchTimeEntity
import io.github.heartsantor.mytube.data.local.toEntity
import io.github.heartsantor.mytube.data.remote.Topic
import io.github.heartsantor.mytube.data.settings.SegmentAction
import io.github.heartsantor.mytube.data.settings.SegmentCategory
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.data.settings.ThemeMode
import io.github.heartsantor.mytube.model.Video
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupTest {
    private val watchLater = PlaylistEntity(PlaylistEntity.WATCH_LATER_ID, "Watch later", createdAt = 1)
    private val channel = SubscriptionEntity("UCaaaaaaaaaaaaaaaaaaaaaa", "Blender", null, subscribedAt = 1)

    private fun video(id: String) = Video(id, "Title $id").toEntity()

    private fun Backup.list(name: String): List<String> {
        val id = playlists.single { it.name == name }.id
        return playlistItems.filter { it.playlistId == id }.sortedByDescending { it.position }.map { it.videoId }
    }

    private fun readFile(text: String) =
        Importer(File(System.getProperty("java.io.tmpdir")!!)).read(text.byteInputStream(), "backup.json")

    @Test
    fun `a backup comes back as it was`() {
        val backup = Backup(
            createdAt = 5,
            settings = Settings(theme = ThemeMode.BLACK, blockedWords = listOf("prank"), bedtimeStartMin = 1380, bedtimeEndMin = 360),
            videos = listOf(video("a"), video("b")),
            history = listOf(HistoryEntity("a", 10, 20, 30)),
            subscriptions = listOf(channel.copy(groupNames = "Films\nOpen", bell = Bell.LONG)),
            playlists = listOf(watchLater, PlaylistEntity(3, "Music", 1, description = "For the road", cover = "b")),
            playlistItems = listOf(PlaylistItemEntity(1, "b", 1, 7)),
            savedPlaylists = listOf(SavedPlaylistEntity("PL1", "Open films", null, "Blender", 8, 9)),
            searches = listOf(SearchEntity("sintel", 3)),
            hiddenChannels = listOf(HiddenChannelEntity("UC2", "Loud", 4)),
            ratings = listOf(RatingEntity("a", true, 5)),
            watchTime = listOf(WatchTimeEntity(20_000, "a", false, 60_000, 6)),
            channelSettings = listOf(ChannelSettingsEntity("UC1", "Blender", speed = 1.5f)),
            notInterested = listOf(NotInterestedEntity("c", "Title c", 8)),
            moments = listOf(MomentEntity(1, "a", 5_000, "the rabbit", 9)),
            suggestions = listOf(SuggestionEntity("d", 3, 10)),
        )
        val out = ByteArrayOutputStream()
        Backup.write(backup, out)
        val file = readFile(out.toString(Charsets.UTF_8.name()))
        assertEquals(ImportSource.MYTUBE, file.source)
        assertEquals(backup, file.content)
        // And nothing changes when it is restored on top of itself.
        assertEquals(Backup(), (backup + file.content - backup).copy(createdAt = 0))
    }

    @Test
    fun `reads a backup of the first version`() {
        val file = readFile(
            """{"version":1,"settings":{"theme":"DARK","maxHeightWifi":720},
                "videos":[{"id":"a","title":"Title a","channelId":"","channelName":"","channelAvatar":null,"thumbnail":null,"durationSec":0,"views":-1,
                    "publishedText":null,"publishedAt":null,"isLive":false,"isShort":false}],
                "history":[{"videoId":"a","positionMs":1,"durationMs":2,"watchedAt":3}],
                "subscriptions":[{"channelId":"UC1","name":"Blender","avatar":null,"subscribedAt":1,"groupName":null},
                    {"channelId":"UC2","name":"Cooking","avatar":null,"subscribedAt":1,"groupName":"Home","notify":true}],
                "playlists":[{"id":1,"name":"Watch later","createdAt":1}],
                "playlistItems":[{"playlistId":1,"videoId":"a","position":1}],
                "savedPlaylists":[],"searches":[],"hiddenChannels":[]}""",
        )
        assertEquals(ImportSource.MYTUBE, file.source)
        assertEquals(ThemeMode.DARK, file.content.settings?.theme)
        assertEquals(listOf("a"), file.content.list("Watch later"))
        assertEquals(1, file.content.count(BackupPart.HISTORY))
        assertEquals(listOf(emptyList(), listOf("Home")), file.content.subscriptions.map { it.groups })
        assertEquals(listOf(Bell.OFF, Bell.ALL), file.content.subscriptions.map { it.bell })
    }

    @Test
    fun `keeps what is newer and adds what is missing`() {
        val mine = Backup(
            videos = listOf(video("a"), video("b")),
            history = listOf(HistoryEntity("a", 5, 10, watchedAt = 100), HistoryEntity("b", 5, 10, watchedAt = 1)),
            subscriptions = listOf(channel.copy(groupNames = "Mine\nBoth")),
            ratings = listOf(RatingEntity("a", liked = false, ratedAt = 100)),
        )
        val file = Backup(
            videos = listOf(video("a"), video("b"), video("c")),
            history = listOf(HistoryEntity("a", 1, 10, watchedAt = 50), HistoryEntity("b", 9, 10, watchedAt = 50), HistoryEntity("c", 1, 1, 50)),
            subscriptions = listOf(channel.copy(groupNames = "Both\nFile", bell = Bell.ALL)),
            ratings = listOf(RatingEntity("a", liked = true, ratedAt = 50)),
        )
        val both = mine + file
        assertEquals(mapOf("a" to 100L, "b" to 50L, "c" to 50L), both.history.associate { it.videoId to it.watchedAt })
        assertEquals(listOf("Mine", "Both", "File") to Bell.ALL, both.subscriptions.single().let { it.groups to it.bell })
        assertEquals(false, both.ratings.single().liked)
        val changes = both - mine
        assertEquals(2, changes.count(BackupPart.HISTORY))
        assertEquals(0, changes.count(BackupPart.RATINGS))
    }

    @Test
    fun `an entry without a position does not take away the one that is known`() {
        val half = HistoryEntity("a", positionMs = 30_000, durationMs = 60_000, watchedAt = 5)
        // Google only tells that a video was opened.
        val opened = HistoryEntity("a", positionMs = 1, durationMs = 1, watchedAt = 9)
        val both = half.copy(watchedAt = 9)
        assertEquals(listOf(both), (Backup(history = listOf(half)) + Backup(history = listOf(opened))).history)
        assertEquals(listOf(both), (Backup(history = listOf(opened)) + Backup(history = listOf(half))).history)
        val finished = HistoryEntity("a", 60_000, 60_000, watchedAt = 9)
        assertEquals(listOf(finished), (Backup(history = listOf(half)) + Backup(history = listOf(finished))).history)
    }

    @Test
    fun `leaves out a history that would be deleted at once`() {
        val file = Backup(
            videos = listOf(video("a"), video("b"), video("c"), video("d")),
            history = listOf(HistoryEntity("a", 1, 2, watchedAt = 5), HistoryEntity("b", 1, 2, watchedAt = 10)),
            watchTime = listOf(WatchTimeEntity(1, "a", false, 9, lastAt = 5), WatchTimeEntity(2, "b", false, 9, lastAt = 10)),
            suggestions = listOf(SuggestionEntity("c", 1, updatedAt = 5)),
            ratings = listOf(RatingEntity("d", true, 1)),
        ).watchedSince(10)
        assertEquals(listOf("b"), file.history.map { it.videoId })
        assertEquals(listOf("b"), file.watchTime.map { it.videoId })
        assertEquals(listOf("b", "d"), file.videos.map { it.id })
    }

    @Test
    fun `settings survive what this version does not know`() {
        val settings = readFile(
            """{"version":2,"createdAt":1,"settings":{"theme":"BLACK","codec":"AV9","favoriteTopics":["MUSIC","FROM_TOMORROW"],
                "segmentActions":{"SPONSOR":"OFF","JOKES":"SKIP","INTRO":"DOUBLE"}}}""",
        ).content.settings!!
        assertEquals(ThemeMode.BLACK, settings.theme)
        assertEquals(listOf(Topic.MUSIC), settings.favoriteTopics)
        assertEquals(mapOf(SegmentCategory.SPONSOR to SegmentAction.OFF), settings.segmentActions)
    }

    @Test
    fun `playlists of another device do not mix with others`() {
        val mine = Backup(
            playlists = listOf(watchLater, PlaylistEntity(3, "Cooking", 1), PlaylistEntity(4, "Road trip", 1)),
            playlistItems = listOf(PlaylistItemEntity(1, "a", 1), PlaylistItemEntity(3, "b", 1), PlaylistItemEntity(4, "c", 1)),
        )
        val file = Backup(
            playlists = listOf(watchLater, PlaylistEntity(3, "Road trip", 1), PlaylistEntity(4, "Films", 1)),
            playlistItems = listOf(
                PlaylistItemEntity(1, "a", 1), PlaylistItemEntity(1, "x", 2),
                PlaylistItemEntity(3, "d", 1), PlaylistItemEntity(4, "e", 1),
            ),
        )
        val both = mine + file
        assertEquals(listOf("x", "a"), both.list("Watch later"))
        assertEquals(listOf("b"), both.list("Cooking"))
        assertEquals(listOf("d", "c"), both.list("Road trip"))
        assertEquals(listOf("e"), both.list("Films"))
    }

    @Test
    fun `two playlists with the same name stay two`() {
        val file = Backup(
            playlists = listOf(PlaylistEntity(3, "Music", 1), PlaylistEntity(4, "Music", 1)),
            playlistItems = listOf(PlaylistItemEntity(3, "a", 1), PlaylistItemEntity(4, "b", 1)),
        )
        fun Backup.contents() = playlists.map { list -> playlistItems.filter { it.playlistId == list.id }.map { it.videoId } }
        assertEquals("nothing changes on the same device", Backup(), file + file - file)
        assertEquals(listOf(listOf("a"), listOf("b")), (Backup() + file).contents())

        // The first of them was deleted since. The second one is still the same.
        val mine = Backup(playlists = file.playlists.drop(1), playlistItems = file.playlistItems.drop(1))
        assertEquals(listOf(listOf("b"), listOf("a")), (mine + file).contents())
    }

    @Test
    fun `a playlist without new videos does not count as changed`() {
        val mine = Backup(playlists = listOf(PlaylistEntity(3, "Music", 1, usedAt = 5)), playlistItems = listOf(PlaylistItemEntity(3, "a", 1)))
        val file = Backup(playlists = listOf(PlaylistEntity(3, "Music", 9, usedAt = 9)), playlistItems = listOf(PlaylistItemEntity(3, "a", 4)))
        assertEquals(0, (mine + file - mine).count(BackupPart.PLAYLISTS))
        val more = file.copy(playlistItems = file.playlistItems + PlaylistItemEntity(3, "b", 5))
        assertEquals(9L, (mine + more - mine).playlists.single().usedAt)
    }

    @Test
    fun `a playlist gets the description and cover it lacks`() {
        val mine = Backup(playlists = listOf(PlaylistEntity(3, "Music", 1), PlaylistEntity(4, "Films", 1, description = "Mine", cover = "a")))
        val file = Backup(
            playlists = listOf(PlaylistEntity(3, "Music", 1, description = "For the road", cover = "b"), PlaylistEntity(4, "Films", 1, description = "Theirs", cover = "b")),
        )
        assertEquals(listOf("For the road" to "b", "Mine" to "a"), (mine + file).playlists.map { it.description to it.cover })
    }

    @Test
    fun `hidden words survive the settings of a backup`() {
        val mine = Backup(settings = Settings(theme = ThemeMode.LIGHT, blockedWords = listOf("prank", "Spoiler")))
        val file = Backup(settings = Settings(theme = ThemeMode.DARK, blockedWords = listOf("spoiler", "gossip")))
        assertEquals(Settings(theme = ThemeMode.DARK, blockedWords = listOf("prank", "Spoiler", "gossip")), (mine + file).settings)
        // This is how settings are replaced.
        assertEquals(file.settings, (mine.copy(settings = null) + file).settings)
        assertEquals(mine.settings, (mine + Backup()).settings)
    }

    @Test
    fun `a title replaces a link, and nothing else`() {
        val mine = Backup(videos = listOf(video("a").copy(title = LINK_TITLE + "a"), video("b").copy(views = 7)))
        val file = Backup(videos = listOf(video("a"), video("b"), video("c").copy(title = LINK_TITLE + "c")))
        assertEquals(listOf("Title a", "${LINK_TITLE}c"), (mine + file - mine).videos.map { it.title })
    }

    @Test
    fun `suggestions belong to the history`() {
        val file = Backup(videos = listOf(video("a")), suggestions = listOf(SuggestionEntity("a", 3, 1)))
        assertEquals(file, file.only(setOf(BackupPart.HISTORY)))
        assertEquals(Backup(), file.only(setOf(BackupPart.PLAYLISTS)))
        val mine = Backup(suggestions = listOf(SuggestionEntity("a", 5, 1)))
        assertEquals(5, (mine + file).suggestions.single().score)
    }

    @Test
    fun `moments and watch time are not counted twice`() {
        val mine = Backup(
            watchTime = listOf(WatchTimeEntity(1, "a", false, 60_000, 1)),
            moments = listOf(MomentEntity(7, "a", 5_000, "", 1)),
        )
        val file = Backup(
            watchTime = listOf(WatchTimeEntity(1, "a", false, 60_000, 1), WatchTimeEntity(2, "a", false, 30_000, 2)),
            moments = listOf(MomentEntity(1, "a", 5_000, "", 1), MomentEntity(7, "b", 1_000, "", 2)),
        )
        val changes = mine + file - mine
        assertEquals(listOf(2L), changes.watchTime.map { it.day })
        // 0 lets the database choose an id that is free here.
        assertEquals(listOf(0L to "b"), changes.moments.map { it.id to it.videoId })
    }

    @Test
    fun `only the chosen parts are restored`() {
        val file = Backup(
            settings = Settings(),
            videos = listOf(video("a"), video("b")),
            history = listOf(HistoryEntity("a", 1, 2, 3)),
            playlists = listOf(watchLater),
            playlistItems = listOf(PlaylistItemEntity(1, "b", 1)),
        )
        val chosen = file.only(setOf(BackupPart.PLAYLISTS))
        assertNull(chosen.settings)
        assertEquals(listOf("b"), chosen.videos.map { it.id })
        assertEquals(0, chosen.count(BackupPart.HISTORY))
        assertEquals(1, chosen.count(BackupPart.PLAYLISTS))
    }

    @Test
    fun `exported subscriptions can be read again`() {
        val channels = listOf(channel.copy(name = "Salt & \"Pepper\" <3"))
        ChannelFormat.entries.forEach { format ->
            val file = readFile(format.write(channels))
            assertEquals(format.name, channels.map { it.channelId to it.name }, file.content.subscriptions.map { it.channelId to it.name })
        }
    }

    @Test
    fun `an exported playlist can be read again`() {
        val videos = listOf(
            ListedVideo(Video("aaaaaaaaaaa", "One, two", channelName = "Blender"), addedAt = 1_700_000_000_000),
            ListedVideo(Video("bbbbbbbbbbb", "Three \"four\""), addedAt = 1_700_000_001_000),
        )
        val file = readFile(VideoFormat.CSV.write("Road trip", videos)).content
        assertEquals(videos.map { it.video.id to it.video.title }, file.videos.map { it.id to it.title }.sortedBy { it.first })
        assertEquals(listOf("aaaaaaaaaaa", "bbbbbbbbbbb"), file.list("backup"))
        assertEquals(
            "Road trip\n\nOne, two\nhttps://www.youtube.com/watch?v=aaaaaaaaaaa\n\nThree \"four\"\nhttps://www.youtube.com/watch?v=bbbbbbbbbbb\n",
            VideoFormat.TEXT.write("Road trip", videos),
        )
    }
}
