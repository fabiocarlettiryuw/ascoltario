// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario.media

import io.github.fabiocarlettiryuw.ascoltario.core.Cue
import io.github.fabiocarlettiryuw.ascoltario.core.Lesson
import io.github.fabiocarlettiryuw.ascoltario.core.LibraryJson
import io.github.fabiocarlettiryuw.ascoltario.core.SubtitleParser
import java.io.IOException
import java.net.URI
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.SubtitlesStream

data class VideoItem(
    val url: String,
    val title: String,
    val channel: String,
    val durationSec: Long,
    val thumbnail: String?,
)

enum class Source(val label: String, val filter: String) {
    YOUTUBE("YouTube", "videos"),
    PEERTUBE("PeerTube", "sepia_videos"),
    MEDIA_CCC("media.ccc.de", "events");

    val service: StreamingService
        get() = when (this) {
            YOUTUBE -> ServiceList.YouTube
            PEERTUBE -> ServiceList.PeerTube
            MEDIA_CCC -> ServiceList.MediaCCC
        }
}

/** Pagina di risultati; [more] carica la successiva. */
class SearchPage(
    val items: List<VideoItem>,
    internal val source: Source,
    internal val handler: SearchQueryHandler,
    internal val next: Page?,
) {
    val hasMore: Boolean get() = Page.isValid(next)
}

class VideoRepository {
    init {
        val locale = Locale.getDefault()
        NewPipe.init(
            HttpDownloader(),
            Localization(locale.language, locale.country.ifEmpty { "IT" }),
            ContentCountry(locale.country.ifEmpty { "IT" }),
        )
    }

    suspend fun search(source: Source, query: String): SearchPage = io {
        val service = source.service
        val handler = service.searchQHFactory.fromQuery(query, listOf(source.filter), "")
        val info = SearchInfo.getInfo(service, handler)
        SearchPage(videos(info.relatedItems), source, handler, info.nextPage)
    }

    suspend fun more(page: SearchPage): SearchPage = io {
        val result = SearchInfo.getMoreItems(page.source.service, page.handler, page.next!!)
        val items = (page.items + videos(result.items)).distinctBy { it.url }
        SearchPage(items, page.source, page.handler, result.nextPage)
    }

    suspend fun load(url: String): StreamInfo = io {
        if (!LibraryJson.isSafeUrl(url)) throw IOException("Link non valido")
        StreamInfo.getInfo(serviceFor(url), url)
    }

    suspend fun transcript(subtitles: SubtitlesStream): List<Cue> = io {
        if (!subtitles.isUrl) return@io SubtitleParser.parse(subtitles.content)
        val response = NewPipe.getDownloader().get(subtitles.content)
        if (response.responseCode() !in 200..299) throw IOException("HTTP ${response.responseCode()}")
        SubtitleParser.parse(response.responseBody())
    }

    /** Su PeerTube decide chi pubblica, video per video; media.ccc.de offre tutti i file da scaricare. */
    suspend fun downloadAllowed(info: StreamInfo): Boolean = io {
        when (info.serviceId) {
            ServiceList.MediaCCC.serviceId -> true
            ServiceList.PeerTube.serviceId -> {
                val answer = NewPipe.getDownloader()
                    .get("https://${URI(info.url).authority}/api/v1/videos/${info.id}")
                if (answer.responseCode() !in 200..299) throw IOException("HTTP ${answer.responseCode()}")
                try {
                    JSONObject(answer.responseBody()).optBoolean("downloadEnabled", false)
                } catch (e: JSONException) {
                    throw IOException("Risposta non valida", e)
                }
            }
            else -> false
        }
    }

    /** Peso del file, oppure zero se il sito non lo dichiara. */
    suspend fun size(url: String): Long = io {
        try {
            val headers = NewPipe.getDownloader().head(url).responseHeaders()
            headers.entries.firstOrNull { it.key.equals("Content-Length", ignoreCase = true) }
                ?.value?.firstOrNull()?.toLongOrNull() ?: 0L
        } catch (e: IOException) {
            0L
        }
    }

    /** Descrizione di un video salvato, senza passare dalla rete. */
    fun offlineInfo(lesson: Lesson): StreamInfo =
        StreamInfo(serviceFor(lesson.url).serviceId, lesson.url, lesson.url, StreamType.VIDEO_STREAM, lesson.url, lesson.title, 0)
            .apply {
                uploaderName = lesson.channel
                duration = lesson.durationSec
            }

    /** Prima la lingua del telefono; a parità di lingua, i sottotitoli scritti a mano. */
    fun orderedSubtitles(info: StreamInfo): List<SubtitlesStream> {
        val language = Locale.getDefault().language
        return info.subtitles.sortedWith(
            compareBy({ it.locale?.language != language }, { it.isAutoGenerated })
        )
    }

    private fun serviceFor(url: String): StreamingService = try {
        NewPipe.getServiceByUrl(url)
    } catch (e: ExtractionException) {
        // PeerTube è fatto di molti siti indipendenti: si riconoscono dalla forma del link.
        if (ServiceList.PeerTube.streamLHFactory.acceptUrl(url)) ServiceList.PeerTube else throw e
    }

    /** Gli Shorts restano fuori: l'app serve a studiare. */
    private fun videos(items: List<InfoItem>): List<VideoItem> = items
        .filterIsInstance<StreamInfoItem>()
        .filterNot { it.isShortFormContent }
        .map { item ->
            VideoItem(
                item.url, item.name, item.uploaderName.orEmpty(), maxOf(0L, item.duration),
                item.thumbnails.let { all ->
                    all.filter { it.width >= 300 }.minByOrNull { it.width } ?: all.maxByOrNull { it.width }
                }?.url,
            )
        }
        .distinctBy { it.url }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }
}
