package io.github.heartsantor.mytube.data.remote

import java.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper

/** YouTube was reached, but its answer is of no use. */
class BadAnswerException(message: String) : IOException(message)

/**
 * Anonymous requests to the interface behind YouTube's website, for what NewPipeExtractor leaves out.
 *
 * Client version, headers and country come from the library, so both always look the same to YouTube.
 * The calls block and belong on a background thread.
 */
class InnerTube(private val downloader: HttpDownloader) {

    fun post(endpoint: String, fields: JsonObjectBuilder.() -> Unit): JsonElement {
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", "WEB")
                    put("clientVersion", YoutubeParsingHelper.getClientVersion())
                    // Dates and counts are read from the texts, which only works in this language.
                    put("hl", "en-GB")
                    put("gl", ServiceList.YouTube.contentCountry.countryCode)
                    put("platform", "DESKTOP")
                    put("utcOffsetMinutes", 0)
                }
            }
            fields()
        }
        val response = downloader.postWithContentTypeJson(
            "${YoutubeParsingHelper.YOUTUBEI_V1_URL}$endpoint?${YoutubeParsingHelper.DISABLE_PRETTY_PRINT_PARAMETER}",
            YoutubeParsingHelper.getYouTubeHeaders(),
            body.toString().encodeToByteArray(),
        )
        if (response.responseCode() == 404) throw ContentNotAvailableException("$endpoint found nothing")
        if (response.responseCode() >= 400) throw BadAnswerException("$endpoint answered ${response.responseCode()}")
        return Json.parseToJsonElement(response.responseBody())
    }

    fun browse(id: String, params: String? = null, query: String? = null): JsonElement = post("browse") {
        put("browseId", id)
        params?.let { put("params", it) }
        query?.let { put("query", it) }
    }

    /** The next page of a list that came from the same [endpoint]. */
    fun more(endpoint: String, token: String): JsonElement = post(endpoint) { put("continuation", token) }
}
