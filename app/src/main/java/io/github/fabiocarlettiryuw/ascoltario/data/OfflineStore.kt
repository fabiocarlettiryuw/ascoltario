// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.util.Log
import io.github.fabiocarlettiryuw.ascoltario.core.Cue
import io.github.fabiocarlettiryuw.ascoltario.core.InvalidFileException
import io.github.fabiocarlettiryuw.ascoltario.core.Lesson
import io.github.fabiocarlettiryuw.ascoltario.core.Offline
import io.github.fabiocarlettiryuw.ascoltario.core.OfflineEntry
import io.github.fabiocarlettiryuw.ascoltario.core.OfflineFile
import io.github.fabiocarlettiryuw.ascoltario.core.OfflineItem
import io.github.fabiocarlettiryuw.ascoltario.core.OfflineJson
import io.github.fabiocarlettiryuw.ascoltario.core.OfflinePart
import io.github.fabiocarlettiryuw.ascoltario.core.OfflineState
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class OfflineRequest(val url: String, val audio: Boolean)

/** File pronti da riprodurre; [audio] c'è solo quando il sito separa audio e immagini. */
class LocalMedia(val main: File, val audio: File?)

/**
 * I video salvati, ognuno in una cartella privata dell'app. Scarica il gestore di Android: riprende da solo
 * se cade la rete e continua ad app chiusa.
 */
class OfflineStore(private val context: Context, private val userAgent: String) {
    private val downloads = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private val lock = Mutex()
    private val state = MutableStateFlow<List<OfflineEntry>>(emptyList())
    private var loaded = false

    val entries: StateFlow<List<OfflineEntry>> = state.asStateFlow()

    fun freeBytes(): Long = root()?.usableSpace ?: 0L

    /** Rilegge le cartelle la prima volta, poi aggiorna solo ciò che sta scaricando. */
    suspend fun refresh() = lock.withLock { refreshLocked() }

    private suspend fun refreshLocked() {
        state.value = withContext(Dispatchers.IO) {
            val known = if (loaded) state.value else readAll().map { OfflineEntry(it, OfflineState.WAITING) }
            known.map { if (loaded && it.state in settled) it else check(it.item) }
        }
        loaded = true
    }

    suspend fun ready(url: String): OfflineItem? = lock.withLock {
        if (!loaded) refreshLocked()
        state.value.firstOrNull { it.item.lesson.url == url && it.state == OfflineState.READY }?.item
    }

    suspend fun media(item: OfflineItem): LocalMedia? = withContext(Dispatchers.IO) {
        val folder = folder(item) ?: return@withContext null
        val files = item.files.map { it to File(folder, it.name) }
        if (files.isEmpty() || files.any { !it.second.isFile }) return@withContext null
        val main = files.firstOrNull { !it.first.audio } ?: files.first()
        LocalMedia(main.second, files.firstOrNull { it.first.audio && it != main }?.second)
    }

    suspend fun cues(item: OfflineItem): List<Cue> = withContext(Dispatchers.IO) {
        val file = File(folder(item) ?: return@withContext emptyList(), CUES)
        if (!file.isFile) return@withContext emptyList()
        try {
            OfflineJson.decodeCues(file.readText())
        } catch (e: InvalidFileException) {
            Log.w(TAG, "Parlato salvato non leggibile", e)
            emptyList()
        }
    }

    suspend fun add(lesson: Lesson, requests: List<OfflineRequest>, cues: List<Cue>, metered: Boolean) = lock.withLock {
        if (!loaded) refreshLocked()
        state.value.filter { it.item.lesson.url == lesson.url }.forEach { removeLocked(it.item) }
        val item = withContext(Dispatchers.IO) { start(lesson, requests, cues, metered) }
        state.value = state.value + OfflineEntry(item, OfflineState.WAITING)
    }

    suspend fun remove(item: OfflineItem) = lock.withLock { removeLocked(item) }

    private suspend fun removeLocked(item: OfflineItem) {
        withContext(Dispatchers.IO) { erase(item.files, folder(item)) }
        state.value = state.value.filterNot { it.item.folder == item.folder }
    }

    private fun start(lesson: Lesson, requests: List<OfflineRequest>, cues: List<Cue>, metered: Boolean): OfflineItem {
        val root = root() ?: throw IOException("Memoria non disponibile")
        val name = UUID.randomUUID().toString()
        val folder = File(root, name)
        if (!folder.mkdirs()) throw IOException("Cartella non creata")
        val files = ArrayList<OfflineFile>()
        try {
            if (cues.isNotEmpty()) File(folder, CUES).writeText(OfflineJson.encodeCues(cues))
            requests.forEach { wanted ->
                val target = if (wanted.audio) "audio" else "video"
                val request = DownloadManager.Request(Uri.parse(wanted.url))
                    .setTitle(lesson.title)
                    .setDescription("Ascoltario")
                    .setDestinationUri(Uri.fromFile(File(folder, target + PART)))
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                    .setAllowedOverMetered(metered)
                    .setAllowedOverRoaming(false)
                    .addRequestHeader("User-Agent", userAgent)
                files += OfflineFile(target, wanted.audio, downloads.enqueue(request))
            }
            val item = OfflineItem(name, lesson, requests.all { it.audio }, files)
            save(folder, item)
            return item
        } catch (e: Exception) {
            // Senza il file di descrizione la cartella resterebbe orfana.
            erase(files, folder)
            throw e
        }
    }

    private fun erase(files: List<OfflineFile>, folder: File?) {
        val running = files.map { it.downloadId }.filter { it != OfflineFile.DONE }
        if (running.isNotEmpty()) downloads.remove(*running.toLongArray())
        folder?.deleteRecursively()
    }

    private fun check(item: OfflineItem): OfflineEntry {
        val folder = folder(item) ?: return OfflineEntry(item, OfflineState.FAILED, problem = "Memoria non disponibile")
        val checked = item.files.map { file ->
            if (file.downloadId == OfflineFile.DONE) file to finished(File(folder, file.name)) else follow(folder, file)
        }
        val next = item.copy(files = checked.map { it.first })
        if (next != item) save(folder, next)
        return Offline.combine(next, checked.map { it.second })
    }

    private fun follow(folder: File, file: OfflineFile): Pair<OfflineFile, OfflinePart> {
        val target = File(folder, file.name)
        downloads.query(DownloadManager.Query().setFilterById(file.downloadId))?.use { row ->
            if (row.moveToFirst()) {
                fun number(column: String) = row.getLong(row.getColumnIndexOrThrow(column))
                val bytes = maxOf(0L, number(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                val total = maxOf(0L, number(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                return when (number(DownloadManager.COLUMN_STATUS).toInt()) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        // Col nome definitivo il file non dipende più dal gestore, che altrimenti potrebbe cancellarlo.
                        if (!File(folder, file.name + PART).renameTo(target)) {
                            return file to OfflinePart(OfflineState.FAILED, bytes, total, "File non salvato")
                        }
                        downloads.remove(file.downloadId)
                        file.copy(downloadId = OfflineFile.DONE) to finished(target)
                    }
                    DownloadManager.STATUS_FAILED -> file to OfflinePart(
                        OfflineState.FAILED, bytes, total, explain(number(DownloadManager.COLUMN_REASON).toInt()),
                    )
                    DownloadManager.STATUS_RUNNING -> file to OfflinePart(OfflineState.DOWNLOADING, bytes, total)
                    else -> file to OfflinePart(OfflineState.WAITING, bytes, total)
                }
            }
        }
        // Rinominato ma non ancora annotato: l'app si era chiusa nel mezzo.
        if (target.isFile) return file.copy(downloadId = OfflineFile.DONE) to finished(target)
        return file to OfflinePart(OfflineState.FAILED, 0, 0, "Scaricamento annullato")
    }

    private fun finished(file: File) =
        if (file.isFile) OfflinePart(OfflineState.READY, file.length(), file.length())
        else OfflinePart(OfflineState.FAILED, 0, 0, "Il file non c'è più")

    private fun explain(reason: Int) = when (reason) {
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Spazio insufficiente"
        403, 404, 410 -> "Il sito non offre più questo file"
        else -> "Scaricamento non riuscito"
    }

    private fun readAll(): List<OfflineItem> = root()?.listFiles().orEmpty()
        .filter { it.isDirectory }.sortedBy { it.lastModified() }
        .mapNotNull { folder ->
            try {
                OfflineJson.decode(folder.name, File(folder, INFO).readText())
            } catch (e: IOException) {
                Log.w(TAG, "Video salvato senza descrizione", e)
                null
            } catch (e: InvalidFileException) {
                Log.w(TAG, "Descrizione non leggibile", e)
                null
            }
        }

    private fun save(folder: File, item: OfflineItem) {
        val draft = File(folder, "$INFO.nuovo")
        draft.writeText(OfflineJson.encode(item))
        if (!draft.renameTo(File(folder, INFO))) throw IOException("Descrizione non salvata")
    }

    private fun folder(item: OfflineItem): File? = root()?.let { File(it, item.folder) }

    /** Il gestore di Android può scrivere solo nella memoria condivisa, qui nella parte riservata all'app. */
    private fun root(): File? = context.getExternalFilesDir(null)?.let { base ->
        File(base, "offline").apply {
            // Tiene i video fuori dalla galleria; se non riesce, si scarica lo stesso.
            if (mkdirs()) runCatching { File(this, ".nomedia").createNewFile() }
        }
    }

    private companion object {
        const val TAG = "Ascoltario"
        const val INFO = "info.json"
        const val CUES = "parlato.json"
        const val PART = ".parte"
        val settled = setOf(OfflineState.READY, OfflineState.FAILED)
    }
}
