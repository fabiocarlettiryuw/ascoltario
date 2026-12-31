// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario

import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.metadata.icy.IcyInfo
import io.github.fabiocarlettiryuw.ascoltario.core.InvalidFileException
import io.github.fabiocarlettiryuw.ascoltario.core.LibraryJson
import io.github.fabiocarlettiryuw.ascoltario.core.RadioFilter
import io.github.fabiocarlettiryuw.ascoltario.core.RadioGenre
import io.github.fabiocarlettiryuw.ascoltario.core.RadioPage
import io.github.fabiocarlettiryuw.ascoltario.core.Station
import io.github.fabiocarlettiryuw.ascoltario.media.PlaybackService
import io.github.fabiocarlettiryuw.ascoltario.media.RADIO_USER_AGENT
import io.github.fabiocarlettiryuw.ascoltario.media.RadioRepository
import java.io.IOException
import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class RadioStatus { STOPPED, LOADING, PLAYING, FAILED }

/** Ricerca e ascolto delle radio, con lo stesso lettore dei video. */
@OptIn(UnstableApi::class)
class RadioControl(private val scope: CoroutineScope, private val say: (String) -> Unit) {
    private val repository = RadioRepository()
    private val player = PlaybackService.player
    private val media = DefaultMediaSourceFactory(DefaultHttpDataSource.Factory().setUserAgent(RADIO_USER_AGENT))

    var query by mutableStateOf("")
        private set
    var results by mutableStateOf<List<Station>>(emptyList())
        private set
    var country by mutableStateOf<String?>(null)
        private set
    var genre by mutableStateOf<RadioGenre?>(null)
        private set
    /** La ricerca a cui si riferiscono i risultati; senza, si vede l'elenco dell'app. */
    var shown by mutableStateOf<RadioFilter?>(null)
        private set
    var searching by mutableStateOf(false)
        private set
    var searchFailed by mutableStateOf(false)
        private set
    var hasMore by mutableStateOf(false)
        private set
    var loadingMore by mutableStateOf(false)
        private set
    private var page = 0
    private var searchJob: Job? = null

    var current by mutableStateOf<Station?>(null)
        private set
    var status by mutableStateOf(RadioStatus.STOPPED)
        private set
    /** Ciò che la radio dichiara in onda; vuoto se non lo trasmette. */
    var onAir by mutableStateOf("")
        private set
    private var startJob: Job? = null
    private var attached: ExoPlayer? = null
    private var retries = 0
    private var playingSince = 0L

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh(player)

        override fun onMetadata(metadata: Metadata) {
            if (current == null) return
            for (position in 0 until metadata.length()) {
                (metadata.get(position) as? IcyInfo)?.title?.let { onAir = it.trim() }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (current == null) return
            Log.w(TAG, "Radio interrotta", error)
            reconnect()
        }
    }

    init {
        scope.launch {
            player.collect { next ->
                attached?.removeListener(listener)
                next?.addListener(listener)
                attached = next
                if (next != null) rejoin(next)
            }
        }
    }

    // region Ricerca

    fun changeQuery(value: String) {
        val cleared = value.isBlank() && query.isNotBlank()
        query = value
        if (cleared) load()
    }

    fun search() {
        val text = query.trim()
        if ("://" in text) openLink(text) else if (text.isNotEmpty()) load()
    }

    fun chooseCountry(value: String?) {
        country = value
        load()
    }

    fun chooseGenre(value: RadioGenre?) {
        genre = value
        load()
    }

    /** Torna all'elenco dell'app. */
    fun closeResults() {
        query = ""
        country = null
        genre = null
        load()
    }

    fun load() {
        searchJob?.cancel()
        val filter = RadioFilter(query.trim().takeUnless { "://" in it }.orEmpty(), country, genre)
        shown = filter.takeUnless { it.isEmpty }
        results = emptyList()
        page = 0
        hasMore = false
        loadingMore = false
        searchFailed = false
        searching = !filter.isEmpty
        if (filter.isEmpty) return
        searchJob = scope.launch {
            val first = fetch(filter, 0)
            if (first == null) {
                searchFailed = true
            } else {
                results = first.stations
                hasMore = first.hasMore
            }
            searching = false
        }
    }

    fun loadMore() {
        val filter = shown ?: return
        if (searching || loadingMore) return
        loadingMore = true
        searchJob = scope.launch {
            val next = fetch(filter, page + 1)
            if (next == null) {
                say("L'elenco delle radio non risponde. Controlla la rete e riprova.")
            } else {
                page++
                // Tra una pagina e l'altra la classifica può cambiare e una radio tornare.
                results = (results + next.stations).distinctBy { it.url }
                hasMore = next.hasMore
            }
            loadingMore = false
        }
    }

    private suspend fun fetch(filter: RadioFilter, page: Int): RadioPage? = try {
        repository.search(filter, page)
    } catch (e: IOException) {
        Log.w(TAG, "Ricerca radio non riuscita", e)
        null
    } catch (e: InvalidFileException) {
        Log.w(TAG, "Risposta non valida dall'elenco delle radio", e)
        null
    }

    private fun openLink(link: String) {
        if (!LibraryJson.isSafeUrl(link)) {
            say("Serve un indirizzo che inizia con https://")
            return
        }
        play(Station(link, URI(link).host.removePrefix("www."), "Aggiunta da te"))
    }

    // endregion

    // region Ascolto

    fun play(station: Station) {
        retries = 0
        playingSince = 0L
        onAir = ""
        current = station
        attached?.run {
            stop()
            clearMediaItems()
        }
        start(station, 0)
    }

    private fun start(station: Station, waitMs: Long) {
        startJob?.cancel()
        status = RadioStatus.LOADING
        startJob = scope.launch {
            try {
                delay(waitMs)
                val stream = repository.resolve(station.url)
                val target = player.filterNotNull().first()
                target.setMediaSource(media.createMediaSource(item(station, stream)))
                target.prepare()
                target.play()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Log.w(TAG, "Radio non raggiungibile", e)
                status = RadioStatus.FAILED
            }
        }
    }

    private fun item(station: Station, stream: String): MediaItem = MediaItem.Builder()
        .setMediaId(ID_PREFIX + station.url)
        .setUri(stream)
        .setMimeType(if (station.hls) MimeTypes.APPLICATION_M3U8 else null)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(station.name).setArtist(station.about.ifEmpty { "Radio" }).build()
        )
        .build()

    /** Ferma del tutto: una diretta in pausa continuerebbe a scaricare e ripartirebbe in ritardo. */
    fun stop() {
        startJob?.cancel()
        PlaybackService.sleepAt.value = null
        attached?.stop()
        status = RadioStatus.STOPPED
    }

    fun close() {
        stop()
        attached?.clearMediaItems()
        current = null
        onAir = ""
    }

    /** Lascia il lettore a un video. */
    fun release() {
        if (current != null) close()
    }

    fun sleepAfter(minutes: Int) {
        PlaybackService.sleepAt.value =
            if (minutes > 0) SystemClock.elapsedRealtime() + minutes * 60_000L else null
    }

    private fun reconnect() {
        val station = current ?: return
        if (playingSince > 0 && SystemClock.elapsedRealtime() - playingSince > 30_000) retries = 0
        playingSince = 0L
        if (++retries > MAX_RETRIES) {
            startJob?.cancel()
            status = RadioStatus.FAILED
        } else {
            start(station, 3_000)
        }
    }

    private fun refresh(player: Player) {
        val station = current ?: return
        if (player.currentMediaItem?.mediaId != ID_PREFIX + station.url) return
        if (startJob?.isActive == true || player.playerError != null) return
        when {
            player.playbackState == Player.STATE_ENDED -> reconnect()
            player.playbackState == Player.STATE_IDLE || !player.playWhenReady -> status = RadioStatus.STOPPED
            player.playbackState == Player.STATE_BUFFERING -> status = RadioStatus.LOADING
            else -> {
                if (playingSince == 0L) playingSince = SystemClock.elapsedRealtime()
                status = RadioStatus.PLAYING
            }
        }
    }

    /** L'app è stata riaperta mentre la radio continuava in secondo piano. */
    private fun rejoin(running: ExoPlayer) {
        val item = running.currentMediaItem ?: return
        if (current != null || !isRadio(item)) return
        current = Station(
            url = item.mediaId.removePrefix(ID_PREFIX),
            name = item.mediaMetadata.title?.toString().orEmpty(),
            about = item.mediaMetadata.artist?.toString().orEmpty(),
            hls = item.localConfiguration?.mimeType == MimeTypes.APPLICATION_M3U8,
        )
        refresh(running)
    }

    // endregion

    fun detach() {
        attached?.removeListener(listener)
    }

    companion object {
        private const val TAG = "Ascoltario"
        private const val ID_PREFIX = "radio:"
        private const val MAX_RETRIES = 4

        fun isRadio(item: MediaItem) = item.mediaId.startsWith(ID_PREFIX)
    }
}
