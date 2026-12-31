// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario.media

import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import io.github.fabiocarlettiryuw.ascoltario.core.LibraryJson
import io.github.fabiocarlettiryuw.ascoltario.data.LocalMedia
import java.io.File
import java.io.IOException
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.services.youtube.ItagItem
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.CreationException
import org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubeOtfDashManifestCreator
import org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubeProgressiveDashManifestCreator
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.Stream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream

/** Un modo di salvare un video: con le immagini, in uno o due file, oppure solo l'audio. */
class OfflineOption(val label: String, val height: Int, val video: String?, val audio: String?) {
    val urls: List<String> get() = listOfNotNull(video, audio)
}

/** Sceglie i flussi di un video e li trasforma in una sorgente per il lettore. */
@OptIn(UnstableApi::class)
class SourceBuilder {
    private val data = ResolvingDataSource.Factory(DefaultHttpDataSource.Factory()) { spec -> withHeaders(spec) }

    /**
     * YouTube offre lo stesso video in due modi: flussi separati, che in certe sessioni rifiuta dopo
     * il primo minuto con un errore 403, e HLS, che arriva fino in fondo. Con [preferHls] si parte da HLS.
     * In quel caso qualità massima e solo audio si impostano nel lettore, che sceglie le tracce.
     */
    fun build(info: StreamInfo, maxHeight: Int, audioOnly: Boolean, preferHls: Boolean): MediaSource {
        val item = describe(info)

        if (info.streamType == StreamType.LIVE_STREAM || info.streamType == StreamType.AUDIO_LIVE_STREAM) {
            return when {
                info.hlsUrl.isNotEmpty() -> hls(info.hlsUrl, item)
                info.dashMpdUrl.isNotEmpty() -> dash(info.dashMpdUrl, item)
                else -> throw IOException("Questa diretta non è riproducibile")
            }
        }

        if (preferHls && hasTwoWays(info)) return hls(info.hlsUrl, item)

        val audio = pickAudio(info.audioStreams.filter(::playable))
        if (audioOnly && audio != null) return source(audio, info, item)

        // PeerTube mette tra i video completi anche quelli senza audio: vanno riconosciuti uno per uno.
        val (silent, complete) = info.videoStreams.partition { it.isVideoOnly() }
        val video = if (audio == null) null else pick(info.videoOnlyStreams + silent, maxHeight)
        val muxed = pick(complete, maxHeight) ?: if (audio == null) pick(silent, maxHeight) else null
        return when {
            video != null && audio != null && (muxed == null || height(video) > height(muxed)) ->
                MergingMediaSource(source(video, info, item), source(audio, info, item))
            muxed != null -> source(muxed, info, item)
            info.hlsUrl.isNotEmpty() -> hls(info.hlsUrl, item)
            info.dashMpdUrl.isNotEmpty() -> dash(info.dashMpdUrl, item)
            audio != null -> source(audio, info, item)
            else -> throw IOException("Nessun flusso riproducibile per questo video")
        }
    }

    /** Il video salvato nel telefono. */
    fun local(info: StreamInfo, media: LocalMedia): MediaSource {
        val item = describe(info)
        val files = ProgressiveMediaSource.Factory(FileDataSource.Factory())
        fun open(file: File) = files.createMediaSource(item.at(Uri.fromFile(file).toString()))
        val main = open(media.main)
        return if (media.audio == null) main else MergingMediaSource(main, open(media.audio))
    }

    /**
     * Le scelte per salvare il video, dalla qualità più alta. Solo PeerTube e media.ccc.de: danno file
     * completi e prevedono che si scarichino.
     */
    fun offlineOptions(info: StreamInfo): List<OfflineOption> {
        if (!canBeSaved(info)) return emptyList()
        val audio = pickAudio(info.audioStreams.filter(::downloadable))
        val videos = (info.videoStreams + info.videoOnlyStreams).filter(::downloadable)
            .filter { audio != null || !it.isVideoOnly() }.groupBy(::height)
        val heights = videos.keys.filter { it in 1..1080 }.ifEmpty { videos.keys.toList() }.sortedDescending().take(4)
        val choices = heights.map { height ->
            val best = videos.getValue(height).maxBy { stream ->
                (if (stream.isVideoOnly()) 0 else 2) + (if (stream.format == MediaFormat.MPEG_4) 1 else 0)
            }
            OfflineOption(
                if (height > 0) "Video ${height}p" else "Video", height, best.content,
                if (best.isVideoOnly()) audio?.content else null,
            )
        }
        return choices + listOfNotNull(audio?.let { OfflineOption("Solo audio", 0, null, it.content) })
    }

    fun canBeSaved(info: StreamInfo): Boolean = info.streamType == StreamType.VIDEO_STREAM &&
        (info.serviceId == ServiceList.PeerTube.serviceId || info.serviceId == ServiceList.MediaCCC.serviceId)

    private fun downloadable(stream: Stream) = stream.isUrl && LibraryJson.isSafeUrl(stream.content) &&
        stream.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP

    private fun pickAudio(streams: List<AudioStream>): AudioStream? = streams.sortedWith(
        compareByDescending<AudioStream> { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }
            .thenByDescending { it.averageBitrate }
    ).firstOrNull()

    private fun describe(info: StreamInfo): MediaItem = MediaItem.Builder()
        .setMediaId(info.url)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(info.name)
                .setArtist(info.uploaderName)
                .setArtworkUri(info.thumbnails.maxByOrNull { it.width }?.url?.let(Uri::parse))
                .build()
        )
        .build()

    fun hasTwoWays(info: StreamInfo): Boolean =
        info.serviceId == ServiceList.YouTube.serviceId && info.streamType == StreamType.VIDEO_STREAM &&
            info.hlsUrl.isNotEmpty() && info.audioStreams.any(::playable)

    /** La qualità più alta entro il limite; a parità, H.264, che anche i telefoni vecchi decodificano. */
    private fun pick(streams: List<VideoStream>, maxHeight: Int): VideoStream? {
        val usable = streams.filter(::playable)
        val within = usable.filter { height(it) in 1..maxHeight }
        val best = if (within.isEmpty()) {
            usable.minOfOrNull(::height)
        } else {
            within.maxOf(::height)
        }
        return usable.filter { height(it) == best }.maxByOrNull { stream ->
            if (stream.codec.orEmpty().startsWith("avc1")) 1 else 0
        }
    }

    private fun height(stream: VideoStream): Int =
        if (stream.height > 0) stream.height else stream.getResolution().substringBefore('p').toIntOrNull() ?: 0

    private fun playable(stream: Stream): Boolean = stream.content.isNotEmpty() && when (stream.deliveryMethod) {
        DeliveryMethod.PROGRESSIVE_HTTP, DeliveryMethod.HLS -> stream.isUrl
        DeliveryMethod.DASH -> true
        else -> false
    }

    private fun source(stream: Stream, info: StreamInfo, item: MediaItem): MediaSource {
        val youtube = info.serviceId == ServiceList.YouTube.serviceId
        val split = stream is AudioStream || stream is VideoStream && stream.isVideoOnly()
        val itag = stream.itagItem
        return when (stream.deliveryMethod) {
            DeliveryMethod.HLS -> hls(stream.content, item)
            DeliveryMethod.DASH -> when {
                youtube && itag != null -> manifest(
                    YoutubeOtfDashManifestCreator.fromOtfStreamingUrl(stream.content, itag, info.duration), "", item
                )
                stream.isUrl -> dash(stream.content, item)
                else -> manifest(stream.content, stream.manifestUrl.orEmpty(), item)
            }
            else -> (if (youtube && split && itag != null) youtubeProgressive(stream, itag, info, item) else null)
                ?: ProgressiveMediaSource.Factory(data).createMediaSource(item.at(stream.content))
        }
    }

    private fun youtubeProgressive(stream: Stream, itag: ItagItem, info: StreamInfo, item: MediaItem): MediaSource? =
        try {
            manifest(
                YoutubeProgressiveDashManifestCreator.fromProgressiveStreamingUrl(stream.content, itag, info.duration),
                "", item,
            )
        } catch (e: CreationException) {
            Log.w("SourceBuilder", "Manifest non creato, uso il flusso diretto", e)
            null
        }

    private fun manifest(text: String, baseUrl: String, item: MediaItem): MediaSource {
        val parsed = DashManifestParser().parse(Uri.parse(baseUrl), text.byteInputStream())
        return DashMediaSource.Factory(data).createMediaSource(parsed, item)
    }

    private fun dash(url: String, item: MediaItem): MediaSource =
        DashMediaSource.Factory(data).createMediaSource(item.at(url))

    private fun hls(url: String, item: MediaItem): MediaSource =
        HlsMediaSource.Factory(data).createMediaSource(item.at(url))

    private fun MediaItem.at(url: String): MediaItem = buildUpon().setUri(url).build()

    private fun withHeaders(spec: DataSpec): DataSpec {
        val url = spec.uri.toString()
        val headers = HashMap<String, String>()
        if (YoutubeParsingHelper.isVisionOsStreamingUrl(url)) {
            headers["User-Agent"] = YoutubeParsingHelper.getVisionOsUserAgent(null)
        } else {
            headers["User-Agent"] = USER_AGENT
        }
        if (YoutubeParsingHelper.isWebStreamingUrl(url)) {
            headers["Origin"] = "https://www.youtube.com"
            headers["Referer"] = "https://www.youtube.com"
        }
        return spec.withAdditionalHeaders(headers)
    }
}
