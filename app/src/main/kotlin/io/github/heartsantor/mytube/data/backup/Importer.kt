package io.github.heartsantor.mytube.data.backup

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import io.github.heartsantor.mytube.model.YouTubeIds
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeToSequence
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import java.io.BufferedInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.StringReader
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

enum class ImportSource { MYTUBE, TAKEOUT, NEWPIPE, FREETUBE, LIBRETUBE, OPML, LINKS }

/** @param watched how many entries the history in the file had; only the newest are in [content] */
class ImportFile(val source: ImportSource, val content: Backup, val watched: Int, val hasHtmlHistory: Boolean) {
    val lacksTitles = content.videos.any { it.lacksTitle }

    /** True when only the newest part of a long history is brought over. */
    val isLimited = source != ImportSource.MYTUBE && content.history.size == MAX_IMPORTED_HISTORY && watched > content.history.size
}

enum class ImportProblem { UNKNOWN_FILE, NOTHING_INSIDE, HTML_HISTORY, NEWER_VERSION, BROKEN }

class ImportException(val problem: ImportProblem, cause: Throwable? = null) : Exception(problem.name, cause)

/**
 * Reads files of this app, Google Takeout, NewPipe, Tubular, FreeTube, LibreTube and feed readers. What
 * a file is shows in its content, because names get lost on the way through mail and messengers.
 *
 * @param tempDir for the database inside a NewPipe export, which Android can only open as a file
 * @param maxUnpacked how many bytes a ZIP file may hold
 */
@OptIn(ExperimentalSerializationApi::class)
internal class Importer(
    private val tempDir: File,
    now: Long = System.currentTimeMillis(),
    private val maxUnpacked: Long = 1L shl 30,
) {
    private val found = Findings(now)

    fun read(input: InputStream, name: String): ImportFile {
        val backup = try {
            readAny(BufferedInputStream(input), name)
        } catch (e: Exception) {
            // The third one stands for broken JSON, and for ZIP files with names in a strange encoding.
            if (e is IOException || e is SAXException || e is IllegalArgumentException || e is SQLiteException) {
                throw ImportException(ImportProblem.BROKEN, e)
            }
            throw e
        } catch (e: OutOfMemoryError) {
            // One text without an end is enough for that, and nothing of it is kept.
            throw ImportException(ImportProblem.BROKEN, e)
        }
        if (backup != null) return ImportFile(ImportSource.MYTUBE, backup, backup.history.size, hasHtmlHistory = false)

        val content = found.toBackup()
        val source = found.source
        if (source == null || BackupPart.entries.all { content.count(it) == 0 }) {
            throw ImportException(
                when {
                    found.hasHtmlHistory -> ImportProblem.HTML_HISTORY
                    source == null -> ImportProblem.UNKNOWN_FILE
                    else -> ImportProblem.NOTHING_INSIDE
                },
            )
        }
        return ImportFile(source, content, found.watched, found.hasHtmlHistory)
    }

    /** Returns a backup of this app as it is. Everything else ends up in [found]. */
    private fun readAny(input: BufferedInputStream, name: String, inZip: Boolean = false): Backup? {
        if (input.peek(3) == BYTE_ORDER_MARK) repeat(3) { input.read() }
        val start = input.peek(4096)
        val text = start.trimStart()
        when {
            start.startsWith("PK\u0003\u0004") -> return if (inZip) null else readZip(input)
            start.startsWith("SQLite format 3") -> readDatabase(input)
            // A picture or a video. It may be huge, and a link somewhere in it means nothing.
            '\u0000' in start -> Unit
            OWN_BACKUP.containsMatchIn(text) -> {
                // Asked first, because the rest of it may not be readable here.
                val version = OWN_BACKUP.find(text)?.groupValues?.get(1)?.toIntOrNull()
                if (version == null || version > Backup.VERSION) throw ImportException(ImportProblem.NEWER_VERSION)
                return Backup.read(input)
            }
            text.startsWith("{") -> readObjects(input, DecodeSequenceMode.WHITESPACE_SEPARATED)
            text.startsWith("[") -> readObjects(input, DecodeSequenceMode.ARRAY_WRAPPED)
            text.startsWith("<") && "<opml" in text -> readOpml(input)
            // Google's page begins with a lot of styling, so the videos come late.
            text.startsWith("<") -> if ("youtube.com/watch" in input.peek(1 shl 20)) found.hasHtmlHistory = true
            name.endsWith(".txt", ignoreCase = true) || ',' !in text.lineSequence().first() -> readLinks(input, name)
            else -> readCsv(input, name)
        }
        return null
    }

    private fun readZip(input: InputStream): Backup? {
        val zip = ZipInputStream(input)
        val content = object : FilterInputStream(zip) {
            private var total = 0L

            /** A small file can hold so much of the same that it would fill the whole storage. */
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = super.read(buffer, offset, length).also {
                total += it.coerceAtLeast(0)
                if (total > maxUnpacked) throw IOException("Too much in this file")
            }

            /** Some parsers close what they have read, but there are more files to come. */
            override fun close() = Unit
        }
        generateSequence { zip.nextEntry }.filterNot { it.isDirectory }.forEach { entry ->
            val name = entry.name.substringAfterLast('/')
            // A Takeout can contain the user's own videos, which are large and of no use here.
            if (name.substringAfterLast('.').lowercase() !in TEXT_FILES) return@forEach
            try {
                readAny(BufferedInputStream(content), name, inZip = true)?.let { return it }
            } catch (_: IllegalArgumentException) {
                // No usable JSON: one of the many other files in there.
            }
        }
        return null
    }

    private fun readDatabase(input: InputStream) {
        val file = File.createTempFile("import", ".db", tempDir)
        try {
            file.outputStream().use(input::copyTo)
            readNewPipeDatabase(file, found)
        } finally {
            SQLiteDatabase.deleteDatabase(file)
        }
    }

    // CSV from Google Takeout

    private fun readCsv(input: InputStream, name: String) = csvRows(input.bufferedReader()).forEach { row ->
        val id = row[0].trim()
        when {
            row.size < 2 -> Unit
            CHANNEL_ID.matches(id) && row.size > 2 && "channel/" in row[1] -> {
                found.source = ImportSource.TAKEOUT
                found.channel(id, row[2])
            }
            // Other tables also begin with the id of a video, but only playlists go on with a time.
            VIDEO_ID.matches(id) -> parseTime(row[1])?.let { added ->
                found.source = ImportSource.TAKEOUT
                found.listed(listName(name), found.video(id, row.getOrNull(2), row.getOrNull(4), row.getOrNull(3)), added)
            }
        }
    }

    private fun listName(file: String) =
        file.substringBeforeLast('.').replace(Regex("[- ]videos$", RegexOption.IGNORE_CASE), "").trim().ifEmpty { file }

    private fun readLinks(input: InputStream, name: String) = input.bufferedReader().forEachLine { line ->
        val link = YouTubeIds.parse(line) as? YouTubeIds.Link.Video ?: return@forEachLine
        found.source = ImportSource.LINKS
        found.listed(listName(name), found.video(link.id))
    }

    // JSON

    private fun readObjects(input: InputStream, mode: DecodeSequenceMode) {
        val titles = TakeoutTitles()
        Json.decodeToSequence<JsonObject>(input, mode).forEach { o ->
            when {
                "titleUrl" in o -> takeoutActivity(o, titles)
                "snippet" in o -> takeoutSubscription(o)
                "videoId" in o -> freeTubeHistory(o)
                "playlistName" in o -> freeTubePlaylist(o)
                "_id" in o && "subscriptions" in o -> freeTubeProfile(o)
                LIBRETUBE_KEYS.any { it in o } -> libreTube(o)
                "subscriptions" in o -> newPipe(o)
            }
        }
        found.cleanTitles(titles.cleaner())
    }

    private fun takeoutActivity(o: JsonObject, titles: TakeoutTitles) {
        found.source = ImportSource.TAKEOUT
        val url = o.text("titleUrl").orEmpty()
        val title = o.text("title").orEmpty()
        val id = (YouTubeIds.parse(url) as? YouTubeIds.Link.Video)?.id ?: return
        // Only advertisements have details. Without a title the video has been deleted since.
        if (o.objects("details").isNotEmpty() || "youtube.com/" in title) return
        val channel = o.objects("subtitles").firstOrNull()
        titles.add(title)
        found.watched(found.video(id, title, channel?.text("url"), channel?.text("name")), parseTime(o.text("time")) ?: return)
    }

    private fun takeoutSubscription(o: JsonObject) {
        val snippet = o["snippet"] as? JsonObject ?: return
        found.source = ImportSource.TAKEOUT
        found.channel((snippet["resourceId"] as? JsonObject)?.text("channelId"), snippet.text("title"))
    }

    private fun newPipe(o: JsonObject) {
        found.source = ImportSource.NEWPIPE
        o.objects("subscriptions").filter { (it.number("service_id") ?: 0) == 0L }.forEach { found.channel(it.text("url"), it.text("name")) }
    }

    private fun freeTubeProfile(o: JsonObject) {
        found.source = ImportSource.FREETUBE
        val group = o.text("name").takeIf { o.text("_id") != "allChannels" }
        o.objects("subscriptions").forEach { found.channel(it.text("id"), it.text("name"), it.text("thumbnail"), group) }
    }

    private fun freeTubePlaylist(o: JsonObject) {
        found.source = ImportSource.FREETUBE
        val list = o.text("playlistName") ?: return
        o.objects("videos").forEach { found.listed(list, freeTubeVideo(it) ?: return@forEach, it.number("timeAdded") ?: 0) }
    }

    private fun freeTubeHistory(o: JsonObject) {
        found.source = ImportSource.FREETUBE
        val video = freeTubeVideo(o) ?: return
        found.watched(video, o.number("timeWatched") ?: return, o.number("watchProgress")?.times(1000), video.durationSec * 1000)
    }

    private fun freeTubeVideo(o: JsonObject) = o.text("videoId")?.let { id ->
        found.video(
            id, o.text("title"), o.text("authorId"), o.text("author"),
            durationSec = o.number("lengthSeconds") ?: 0,
            publishedAt = o.number("published"),
        )
    }

    /** Also understands the playlists of Piped, which have the same form but only hold links. */
    private fun libreTube(o: JsonObject) {
        found.source = ImportSource.LIBRETUBE
        val groups = (o.objects("groups") + o.objects("channelGroups")).flatMap { group ->
            (group["channels"] as? JsonArray).orEmpty().map { (it as? JsonPrimitive)?.contentOrNull to group.text("name") }
        }.groupBy({ (address, _) -> address }, { (_, name) -> name })
        // Older versions used the first name, and the entries of Piped have a link instead of the id.
        (o.objects("localSubscriptions") + o.objects("subscriptions")).forEach {
            val address = it.text("channelId") ?: it.text("url")
            (groups[address] ?: listOf(null)).forEach { group -> found.channel(address, it.text("name"), it.text("avatar"), group) }
        }
        o.objects("localPlaylists").forEach { entry ->
            val list = (entry["playlist"] as? JsonObject)?.text("name") ?: return@forEach
            entry.objects("videos").forEach { found.listed(list, libreTubeVideo(it) ?: return@forEach) }
        }
        o.objects("playlists").forEach { entry ->
            val list = entry.text("name") ?: return@forEach
            (entry["videos"] as? JsonArray).orEmpty().forEach { link ->
                val id = (link as? JsonPrimitive)?.contentOrNull?.let { YouTubeIds.parse(it) as? YouTubeIds.Link.Video }?.id
                if (id != null) found.listed(list, found.video(id))
            }
        }
        o.objects("playlistBookmarks").forEach {
            found.savedPlaylist(it.text("playlistId"), it.text("playlistName"), it.text("thumbnailUrl"), it.text("uploader"), it.number("videos"))
        }
        // The file has no dates, only the order, with the newest at the end.
        val positions = o.objects("watchPositions").associate { it.text("videoId") to it.number("position") }
        o.objects("watchHistory").asReversed().forEachIndexed { i, it ->
            val video = libreTubeVideo(it) ?: return@forEachIndexed
            found.watched(video, found.undated - i, positions[video.id])
        }
        o.objects("searchHistory").asReversed().forEachIndexed { i, it -> found.search(it.text("query"), found.undated - i) }
    }

    private fun libreTubeVideo(o: JsonObject) = (o.text("videoId") ?: o.text("id"))?.let { id ->
        found.video(
            id, o.text("title"), o.text("uploaderUrl"), o.text("uploader"),
            durationSec = o.number("duration") ?: 0,
            avatar = o.text("uploaderAvatar"),
            isShort = o.text("isShort") == "true",
        )
    }

    // OPML

    private fun readOpml(input: InputStream) {
        found.source = ImportSource.OPML
        SAXParserFactory.newInstance().newSAXParser().parse(input, object : DefaultHandler() {
            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
                found.channel(attributes.getValue("xmlUrl"), attributes.getValue("title") ?: attributes.getValue("text"))
            }

            /** A file must not be able to load anything else. */
            override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))
        })
    }

    private companion object {
        const val BYTE_ORDER_MARK = "\uFEFF"
        val OWN_BACKUP = Regex("""^\{\s*"version"\s*:\s*(\d+)\s*,\s*"(?:createdAt|settings)"""")
        val TEXT_FILES = setOf("csv", "json", "db", "opml", "xml", "html", "htm", "txt")
        val LIBRETUBE_KEYS = listOf("localSubscriptions", "localPlaylists", "watchHistory", "playlistBookmarks", "playlists")
        val CHANNEL_ID = Regex("UC[A-Za-z0-9_-]{22}")
        val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

        /** Reads the beginning as text and goes back to where it was. */
        fun BufferedInputStream.peek(bytes: Int): String {
            mark(bytes)
            val buffer = ByteArray(bytes)
            var size = 0
            while (size < bytes) {
                val read = read(buffer, size, bytes - size)
                if (read < 0) break
                size += read
            }
            reset()
            return String(buffer, 0, size)
        }

        /** "2026-05-04T12:34:56+00:00" and the older "2026-05-04 12:34:56 UTC". */
        fun parseTime(text: String?): Long? = try {
            text?.trim()?.replace(" UTC", "Z")?.replace(' ', 'T')?.let { OffsetDateTime.parse(it).toInstant().toEpochMilli() }
        } catch (_: DateTimeParseException) {
            null
        }

        fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

        fun JsonObject.number(name: String): Long? = text(name)?.toDoubleOrNull()?.toLong()

        fun JsonObject.objects(name: String): List<JsonObject> = (this[name] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    }
}

/** Google writes "Watched …" in front of every title, or whatever that is in the language of the account. */
internal class TakeoutTitles {
    private var count = 0
    private var english = false
    private var prefix: String? = null
    private var suffix: String? = null

    fun add(title: String) {
        count++
        if (title.startsWith(ENGLISH)) english = true
        prefix = prefix?.commonPrefixWith(title) ?: title
        suffix = suffix?.commonSuffixWith(title) ?: title
    }

    fun cleaner(): (String) -> String {
        val before = prefix.orEmpty()
        val after = suffix.orEmpty()
        return when {
            english -> { title -> title.removePrefix(ENGLISH) }
            // A few videos may have more in common than these words, many do not.
            count >= 20 -> { title -> title.removePrefix(before).removeSuffix(after) }
            else -> { title -> title }
        }
    }

    private companion object {
        const val ENGLISH = "Watched "
    }
}
