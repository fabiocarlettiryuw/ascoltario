// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.github.fabiocarlettiryuw.ascoltario.core.Cue
import io.github.fabiocarlettiryuw.ascoltario.core.InvalidFileException
import io.github.fabiocarlettiryuw.ascoltario.core.Lesson
import io.github.fabiocarlettiryuw.ascoltario.core.Library
import io.github.fabiocarlettiryuw.ascoltario.core.LibraryJson
import io.github.fabiocarlettiryuw.ascoltario.core.Note
import io.github.fabiocarlettiryuw.ascoltario.core.OfflineItem
import io.github.fabiocarlettiryuw.ascoltario.core.Progress
import io.github.fabiocarlettiryuw.ascoltario.core.RadioJson
import io.github.fabiocarlettiryuw.ascoltario.core.SearchResult
import io.github.fabiocarlettiryuw.ascoltario.core.Station
import io.github.fabiocarlettiryuw.ascoltario.core.StudyPath
import io.github.fabiocarlettiryuw.ascoltario.core.TranscriptIndex
import io.github.fabiocarlettiryuw.ascoltario.core.formatSize
import io.github.fabiocarlettiryuw.ascoltario.data.LibraryStore
import io.github.fabiocarlettiryuw.ascoltario.data.OfflineRequest
import io.github.fabiocarlettiryuw.ascoltario.data.OfflineStore
import io.github.fabiocarlettiryuw.ascoltario.media.OfflineOption
import io.github.fabiocarlettiryuw.ascoltario.media.PlaybackService
import io.github.fabiocarlettiryuw.ascoltario.media.SearchPage
import io.github.fabiocarlettiryuw.ascoltario.media.Source
import io.github.fabiocarlettiryuw.ascoltario.media.SourceBuilder
import io.github.fabiocarlettiryuw.ascoltario.media.USER_AGENT
import io.github.fabiocarlettiryuw.ascoltario.media.VideoRepository
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.SubtitlesStream

/** Domanda aperta su come salvare il video; senza [options] si sta ancora controllando. */
class OfflineQuestion(val options: List<OfflineChoice>? = null)

class OfflineChoice(val option: OfflineOption, val bytes: Long)

enum class TranscriptState { LOADING, READY, MISSING, FAILED }

@OptIn(UnstableApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = LibraryStore(app)
    private val repository = VideoRepository()
    private val sources = SourceBuilder()
    private val offline = OfflineStore(app, USER_AGENT)
    private val settings = app.getSharedPreferences("impostazioni", 0)
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val library = store.library
    val player = PlaybackService.player
    private val controller = MediaController.Builder(
        app, SessionToken(app, ComponentName(app, PlaybackService::class.java))
    ).buildAsync()

    // Radio
    val radio = RadioControl(viewModelScope) { message = it }
    var stations by mutableStateOf<List<Station>>(emptyList())
        private set

    // Video salvati
    val saved = offline.entries
    var offlineQuestion by mutableStateOf<OfflineQuestion?>(null)
        private set
    /** Il video aperto viene letto dal telefono. */
    var playingSaved by mutableStateOf(false)
        private set
    private var offlineJob: Job? = null

    // Ricerca dei video
    var query by mutableStateOf("")
    var source by mutableStateOf(Source.YOUTUBE)
        private set
    var results by mutableStateOf<SearchPage?>(null)
        private set
    var searching by mutableStateOf(false)
        private set
    private var searchJob: Job? = null

    // Video aperto
    var open by mutableStateOf<Lesson?>(null)
        private set
    var info by mutableStateOf<StreamInfo?>(null)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var audioOnly by mutableStateOf(false)
        private set
    var maxHeight by mutableIntStateOf(settings.getInt("altezza", 480))
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    private var videoJob: Job? = null
    private var preferHls = true
    private var otherWayTried = false

    // Parlato
    var subtitles by mutableStateOf<List<SubtitlesStream>>(emptyList())
        private set
    var chosenSubtitles by mutableStateOf<SubtitlesStream?>(null)
        private set
    var cues by mutableStateOf<List<Cue>>(emptyList())
        private set
    var transcriptState by mutableStateOf(TranscriptState.LOADING)
        private set
    var speechQuery by mutableStateOf("")
        private set
    var speechResult by mutableStateOf(SearchResult.EMPTY)
        private set
    var hitIndex by mutableIntStateOf(-1)
        private set
    private var index = TranscriptIndex(emptyList())
    private var transcriptJob: Job? = null

    /** Messaggio breve da mostrare in basso. */
    var message by mutableStateOf<String?>(null)

    val currentCue: Int get() = index.cueAt(positionMs)

    private val listener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            if (open == null) return
            Log.e(TAG, "Errore di riproduzione (HLS: $preferHls)", error)
            if (tryOtherWay()) return
            loadError = "La riproduzione si è interrotta. Riprova: se continua, il sito potrebbe aver cambiato qualcosa."
        }
    }

    init {
        viewModelScope.launch {
            try {
                stations = withContext(Dispatchers.IO) {
                    RadioJson.builtIn(app.assets.open("radio.json").bufferedReader().use { it.readText() })
                }
            } catch (e: IOException) {
                Log.e(TAG, "Elenco delle radio non leggibile", e)
            }
        }
        viewModelScope.launch {
            try {
                store.load()
            } catch (e: IOException) {
                Log.e(TAG, "Libreria non leggibile", e)
                message = "Non riesco a leggere appunti e percorsi."
            }
        }
        viewModelScope.launch {
            while (true) {
                refreshSaved()
                delay(1_000)
            }
        }
        viewModelScope.launch {
            var attached: ExoPlayer? = null
            player.collect { next ->
                attached?.removeListener(listener)
                next?.addListener(listener)
                attached = next
                if (next != null) rejoin(next)
            }
        }
        viewModelScope.launch {
            var ticks = 0
            while (true) {
                delay(400)
                val current = playing()
                isPlaying = current?.isPlaying == true
                if (current == null) continue
                positionMs = current.currentPosition
                if (current.isPlaying && ++ticks % 25 == 0) saveProgress()
            }
        }
    }

    /** L'app è stata riaperta mentre l'ascolto continuava in secondo piano: si torna a quel video. */
    private fun rejoin(running: ExoPlayer) {
        val item = running.currentMediaItem ?: return
        if (RadioControl.isRadio(item)) return
        if (open != null || running.playbackState !in listOf(Player.STATE_READY, Player.STATE_BUFFERING)) return
        val title = item.mediaMetadata.title?.toString().orEmpty()
        openVideo(Lesson(item.mediaId, title, item.mediaMetadata.artist?.toString().orEmpty(), 0), running.currentPosition)
    }

    // region Ricerca

    fun chooseSource(value: Source) {
        if (source == value) return
        source = value
        results = null
        if (query.isNotBlank() && !looksLikeLink(query)) search()
    }

    fun search() {
        val text = query.trim()
        if (text.isEmpty()) return
        if (looksLikeLink(text)) {
            openVideo(Lesson(text, "", "", 0))
            return
        }
        runSearch { repository.search(source, text) }
    }

    /** Torna alla schermata iniziale, con i video salvati. */
    fun clearSearch() {
        searchJob?.cancel()
        searching = false
        query = ""
        results = null
    }

    fun searchMore() {
        val page = results ?: return
        if (page.hasMore && !searching) runSearch { repository.more(page) }
    }

    private fun runSearch(block: suspend () -> SearchPage) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            searching = true
            try {
                results = block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = explain(e)
            }
            searching = false
        }
    }

    // endregion

    // region Video

    fun openVideo(lesson: Lesson, atMs: Long? = null) {
        if (open?.url == lesson.url && info != null && loadError == null) {
            if (atMs != null) seek(atMs)
            return
        }
        saveProgress()
        radio.release()
        videoJob?.cancel()
        transcriptJob?.cancel()
        player.value?.run {
            stop()
            clearMediaItems()
        }
        open = lesson
        info = null
        playingSaved = false
        closeOfflineQuestion()
        loadError = null
        preferHls = true
        otherWayTried = false
        subtitles = emptyList()
        chosenSubtitles = null
        showCues(emptyList(), TranscriptState.LOADING)
        val saved = library.value.progress[lesson.url]?.takeUnless { it.done }?.positionMs
        positionMs = atMs ?: saved ?: 0L
        videoJob = viewModelScope.launch {
            try {
                offline.ready(lesson.url)?.let { item ->
                    openSaved(item, atMs ?: saved ?: 0L)
                    return@launch
                }
                val loaded = repository.load(lesson.url)
                // Il link incollato può avere una forma diversa: si usa quella definitiva del sito.
                val resume = atMs ?: saved ?: library.value.progress[loaded.url]?.takeUnless { it.done }?.positionMs ?: 0L
                open = Lesson(loaded.url, loaded.name, loaded.uploaderName.orEmpty(), maxOf(0L, loaded.duration))
                info = loaded
                subtitles = repository.orderedSubtitles(loaded)
                subtitles.firstOrNull()?.let(::chooseSubtitles) ?: showCues(emptyList(), TranscriptState.MISSING)
                play(loaded, resume, true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loadError = explain(e)
            }
        }
    }

    private suspend fun openSaved(item: OfflineItem, atMs: Long) {
        val loaded = repository.offlineInfo(item.lesson)
        open = item.lesson
        info = loaded
        val speech = offline.cues(item)
        showCues(speech, if (speech.isEmpty()) TranscriptState.MISSING else TranscriptState.READY)
        play(loaded, atMs, true)
    }

    fun retry() {
        val lesson = open ?: return
        val at = positionMs
        info = null
        openVideo(lesson, at)
    }

    fun closeVideo() {
        saveProgress()
        videoJob?.cancel()
        transcriptJob?.cancel()
        player.value?.run {
            stop()
            clearMediaItems()
        }
        open = null
        info = null
        playingSaved = false
        closeOfflineQuestion()
        loadError = null
        speechQuery = ""
        showCues(emptyList(), TranscriptState.LOADING)
    }

    fun toggleAudioOnly() {
        audioOnly = !audioOnly
        reload()
    }

    fun chooseHeight(value: Int) {
        maxHeight = value
        settings.edit().putInt("altezza", value).apply()
        if (!audioOnly) reload()
    }

    fun seek(ms: Long) {
        positionMs = ms
        player.value?.run {
            seekTo(ms)
            play()
        }
    }

    /** Se il sito rifiuta un tipo di flusso si passa una volta all'altro, dallo stesso punto. */
    private fun tryOtherWay(): Boolean {
        val loaded = info ?: return false
        if (otherWayTried || !sources.hasTwoWays(loaded)) return false
        otherWayTried = true
        preferHls = !preferHls
        reload()
        return true
    }

    private fun reload() {
        val loaded = info ?: return
        val current = player.value ?: return
        val at = current.currentPosition
        val wasPlaying = current.playWhenReady
        videoJob?.cancel()
        videoJob = viewModelScope.launch {
            try {
                play(loaded, at, wasPlaying)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loadError = explain(e)
            }
        }
    }

    private suspend fun play(loaded: StreamInfo, atMs: Long, start: Boolean) {
        val height = maxHeight
        val onlyAudio = audioOnly
        val hls = preferHls
        val local = offline.ready(loaded.url)?.let { offline.media(it) }
        val media = withContext(Dispatchers.IO) {
            if (local != null) sources.local(loaded, local) else sources.build(loaded, height, onlyAudio, hls)
        }
        playingSaved = local != null
        val way = if (local != null) "file salvato" else if (hls && sources.hasTwoWays(loaded)) "HLS" else "flussi separati"
        Log.i(TAG, "Riproduzione: $way")
        val target = player.filterNotNull().first()
        target.trackSelectionParameters = target.trackSelectionParameters.buildUpon()
            .setMaxVideoSize(Int.MAX_VALUE, height)
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, onlyAudio)
            .build()
        target.setMediaSource(media, atMs)
        target.prepare()
        target.playWhenReady = start
    }

    /** Il lettore, solo se ha davvero caricato il video aperto. */
    private fun playing(): ExoPlayer? = player.value?.takeIf {
        info != null && it.currentMediaItem?.mediaId == info?.url && it.playbackState != Player.STATE_IDLE
    }

    fun saveProgress() {
        val url = info?.url ?: return
        val current = playing() ?: return
        val at = current.currentPosition
        val total = current.duration
        val ended = current.playbackState == Player.STATE_ENDED || total > 0 && at >= total * 95 / 100
        if (at < 5_000 && !ended) return
        change { library ->
            val done = ended || library.progress[url]?.done == true
            library.copy(progress = library.progress + (url to Progress(at, done)))
        }
    }

    // endregion

    // region Video salvati

    private suspend fun refreshSaved() {
        try {
            offline.refresh()
        } catch (e: IOException) {
            Log.w(TAG, "Video salvati non leggibili", e)
        }
    }

    fun canSaveOpenVideo(): Boolean = info?.let { sources.canBeSaved(it) } == true

    /** Controlla se chi pubblica lo permette, poi propone le qualità con il loro peso. */
    fun askOffline() {
        val video = info ?: return
        offlineJob?.cancel()
        offlineQuestion = OfflineQuestion()
        offlineJob = viewModelScope.launch {
            try {
                val options = sources.offlineOptions(video)
                val refusal = when {
                    !repository.downloadAllowed(video) -> "Chi ha pubblicato questo video non permette di scaricarlo."
                    options.isEmpty() -> "Il sito non offre un file da scaricare per questo video."
                    else -> null
                }
                if (refusal != null) {
                    offlineQuestion = null
                    message = refusal
                    return@launch
                }
                val choices = options.map { option ->
                    async {
                        val sizes = option.urls.map { repository.size(it) }
                        OfflineChoice(option, if (sizes.all { it > 0 }) sizes.sum() else 0)
                    }
                }.awaitAll()
                offlineQuestion = OfflineQuestion(choices)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                offlineQuestion = null
                message = explain(e)
            }
        }
    }

    fun closeOfflineQuestion() {
        offlineJob?.cancel()
        offlineQuestion = null
    }

    fun saveOffline(choice: OfflineChoice, metered: Boolean) {
        closeOfflineQuestion()
        val lesson = open ?: return
        val subtitle = subtitles.firstOrNull()
        val shown = cues
        if (choice.bytes > 0 && choice.bytes + SPARE_BYTES > offline.freeBytes()) {
            message = "Spazio insufficiente: servono ${formatSize(choice.bytes)}."
            return
        }
        val requests = listOfNotNull(
            choice.option.video?.let { OfflineRequest(it, audio = false) },
            choice.option.audio?.let { OfflineRequest(it, audio = true) },
        )
        // Prosegue anche se intanto si chiude il video.
        writes.launch {
            val speech = shown.ifEmpty {
                try {
                    subtitle?.let { repository.transcript(it) }.orEmpty()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Salvo il video senza parlato", e)
                    emptyList()
                }
            }
            try {
                offline.add(lesson, requests, speech, metered)
                message = "Scarico il video: lo trovi nella scheda Cerca."
            } catch (e: IOException) {
                Log.e(TAG, "Video non salvato", e)
                message = "Non riesco a salvare il video: controlla la memoria del telefono."
            } catch (e: RuntimeException) {
                // Il gestore degli scaricamenti di Android può essere disattivato o rifiutare la cartella.
                Log.e(TAG, "Scaricamento rifiutato da Android", e)
                message = "Android non permette lo scaricamento. Controlla che \"Gestione download\" sia attiva."
            }
        }
    }

    fun removeSaved(item: OfflineItem) {
        val reopen = open?.url == item.lesson.url && playingSaved
        val at = positionMs
        writes.launch {
            offline.remove(item)
            // Il file che si stava guardando non c'è più: si continua dal sito.
            if (reopen && open?.url == item.lesson.url) {
                info = null
                openVideo(item.lesson, at)
            }
        }
    }

    // endregion

    // region Parlato

    fun chooseSubtitles(value: SubtitlesStream) {
        chosenSubtitles = value
        showCues(emptyList(), TranscriptState.LOADING)
        transcriptJob?.cancel()
        transcriptJob = viewModelScope.launch {
            try {
                val loaded = repository.transcript(value)
                showCues(loaded, if (loaded.isEmpty()) TranscriptState.FAILED else TranscriptState.READY)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Sottotitoli non caricati", e)
                showCues(emptyList(), TranscriptState.FAILED)
            }
        }
    }

    private fun showCues(value: List<Cue>, state: TranscriptState) {
        cues = value
        index = TranscriptIndex(value)
        transcriptState = state
        searchSpeech(speechQuery)
    }

    fun searchSpeech(value: String) {
        speechQuery = value
        speechResult = index.search(value)
        hitIndex = if (speechResult.hits.isEmpty()) -1 else 0
    }

    /** Passa al punto trovato precedente o successivo e fa partire il video da lì. */
    fun goToHit(step: Int) {
        val hits = speechResult.hits
        if (hits.isEmpty()) return
        hitIndex = Math.floorMod(hitIndex + step, hits.size)
        seek(hits[hitIndex].startMs)
    }

    // endregion

    // region Appunti e percorsi

    fun addNote(atMs: Long, text: String) {
        val video = open ?: return
        if (text.isBlank()) return
        val note = Note(UUID.randomUUID().toString(), video.url, video.title, video.channel, atMs, text.trim())
        change { it.copy(notes = it.notes + note) }
    }

    fun addRadioNote(station: Station, text: String) {
        if (text.isBlank()) return
        val note = Note(
            UUID.randomUUID().toString(), station.url, station.name, "Radio", System.currentTimeMillis(), text.trim(),
            radio = true,
        )
        change { it.copy(notes = it.notes + note) }
    }

    /** Riapre la radio di un appunto, con i dati dell'elenco se c'è ancora. */
    fun playFromNote(note: Note) {
        val known = (library.value.stations + stations).firstOrNull { it.url == note.url }
        radio.play(known ?: Station(note.url, note.videoTitle))
    }

    fun toggleStation(station: Station) = change { library ->
        val others = library.stations.filterNot { it.url == station.url }
        library.copy(stations = if (others.size < library.stations.size) others else others + station.copy(group = ""))
    }

    fun deleteNote(note: Note) = change { library -> library.copy(notes = library.notes.filterNot { it.id == note.id }) }

    fun addPath(title: String, first: Lesson? = null) {
        if (title.isBlank()) return
        val path = StudyPath(UUID.randomUUID().toString(), title.trim(), listOfNotNull(first))
        change { it.copy(paths = it.paths + path) }
    }

    fun addToPath(id: String, lesson: Lesson) = change { library ->
        library.copy(paths = library.paths.map { path ->
            if (path.id != id || path.lessons.any { it.url == lesson.url }) path
            else path.copy(lessons = path.lessons + lesson)
        })
    }

    fun removeFromPath(id: String, lesson: Lesson) = change { library ->
        library.copy(paths = library.paths.map { path ->
            if (path.id == id) path.copy(lessons = path.lessons.filterNot { it.url == lesson.url }) else path
        })
    }

    fun deletePath(id: String) = change { library -> library.copy(paths = library.paths.filterNot { it.id == id }) }

    fun setDone(url: String, done: Boolean) = change { library ->
        val before = library.progress[url] ?: Progress(0, false)
        library.copy(progress = library.progress + (url to before.copy(done = done)))
    }

    fun importPath(uri: Uri) {
        viewModelScope.launch {
            try {
                val text = withContext(Dispatchers.IO) { readLimited(uri) }
                val path = LibraryJson.decodePath(text, UUID.randomUUID().toString())
                store.update { it.copy(paths = it.paths + path) }
                message = "Percorso aggiunto: ${path.title}"
            } catch (e: InvalidFileException) {
                message = e.message
            } catch (e: IOException) {
                message = "Non riesco a leggere il file."
            } catch (e: SecurityException) {
                message = "Non riesco a leggere il file."
            }
        }
    }

    private fun readLimited(uri: Uri): String {
        val stream = getApplication<Application>().contentResolver.openInputStream(uri)
            ?: throw IOException("File non apribile")
        return stream.bufferedReader().use { reader ->
            val out = StringBuilder()
            val buffer = CharArray(8192)
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                out.append(buffer, 0, count)
                if (out.length > LibraryJson.MAX_FILE_CHARS) throw InvalidFileException("Il file è troppo grande.")
            }
            out.toString()
        }
    }

    /** I salvataggi proseguono anche se la schermata si chiude. */
    private fun change(block: (Library) -> Library) {
        writes.launch {
            try {
                store.update(block)
            } catch (e: IOException) {
                Log.e(TAG, "Salvataggio non riuscito", e)
                message = "Salvataggio non riuscito: controlla lo spazio libero."
            }
        }
    }

    // endregion

    private fun looksLikeLink(text: String) = text.startsWith("https://") && ' ' !in text

    private fun explain(error: Exception): String {
        Log.w(TAG, "Operazione non riuscita", error)
        return when (error) {
            is ReCaptchaException -> "Il sito sta limitando le richieste da questa rete. Riprova più tardi."
            is ExtractionException -> "Il sito non ha fornito questo contenuto. Se succede con tutti i video, serve una versione aggiornata dell'app."
            is IOException -> "Connessione non riuscita. Controlla la rete e riprova."
            else -> "Qualcosa non ha funzionato. Riprova."
        }
    }

    override fun onCleared() {
        saveProgress()
        player.value?.removeListener(listener)
        radio.detach()
        MediaController.releaseFuture(controller)
    }

    private companion object {
        const val TAG = "Ascoltario"
        /** Margine per non riempire il telefono fino all'ultimo. */
        const val SPARE_BYTES = 200_000_000L
    }
}
