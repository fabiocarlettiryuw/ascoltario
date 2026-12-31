// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario.core

import java.util.Locale
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Un file di un video salvato. [downloadId] è quello di Android finché scarica, poi [DONE]. */
data class OfflineFile(val name: String, val audio: Boolean, val downloadId: Long) {
    companion object {
        const val DONE = -1L
    }
}

/** Ciò che si conserva di un video salvato; [folder] è il nome della sua cartella. */
data class OfflineItem(
    val folder: String,
    val lesson: Lesson,
    val audioOnly: Boolean,
    val files: List<OfflineFile>,
) {
    val complete: Boolean get() = files.isNotEmpty() && files.all { it.downloadId == OfflineFile.DONE }
}

enum class OfflineState { WAITING, DOWNLOADING, READY, FAILED }

data class OfflineEntry(
    val item: OfflineItem,
    val state: OfflineState,
    val bytes: Long = 0,
    /** Zero finché il sito non dichiara quanto pesa. */
    val total: Long = 0,
    val problem: String = "",
) {
    val percent: Int get() = if (total > 0) (bytes * 100 / total).toInt().coerceIn(0, 100) else 0

    fun describe(): String {
        val kind = if (item.audioOnly) "Solo audio" else "Video"
        return when (state) {
            OfflineState.READY -> "$kind, ${formatSize(bytes)}"
            OfflineState.WAITING -> "In attesa del Wi-Fi o della rete"
            OfflineState.DOWNLOADING -> if (total > 0) "$percent% di ${formatSize(total)}" else formatSize(bytes)
            OfflineState.FAILED -> problem.ifEmpty { "Scaricamento non riuscito" }
        }
    }
}

/** Stato di un singolo file mentre scarica. */
data class OfflinePart(val state: OfflineState, val bytes: Long, val total: Long, val problem: String = "")

object Offline {
    /** Un video può avere audio e immagini in due file: conta quello messo peggio. */
    fun combine(item: OfflineItem, parts: List<OfflinePart>): OfflineEntry {
        val failed = parts.firstOrNull { it.state == OfflineState.FAILED }
        val state = when {
            failed != null || parts.isEmpty() -> OfflineState.FAILED
            parts.all { it.state == OfflineState.READY } -> OfflineState.READY
            parts.any { it.state == OfflineState.DOWNLOADING } -> OfflineState.DOWNLOADING
            else -> OfflineState.WAITING
        }
        val total = if (parts.all { it.total > 0 }) parts.sumOf { it.total } else 0
        return OfflineEntry(item, state, parts.sumOf { it.bytes }, total, failed?.problem.orEmpty())
    }
}

object OfflineJson {
    private val safeName = Regex("[A-Za-z0-9._-]{1,80}")

    fun encode(item: OfflineItem): String = JSONObject()
        .put("version", 1)
        .put("url", item.lesson.url).put("title", item.lesson.title)
        .put("channel", item.lesson.channel).put("durationSec", item.lesson.durationSec)
        .put("audioOnly", item.audioOnly)
        .put("files", JSONArray().apply {
            item.files.forEach {
                put(JSONObject().put("name", it.name).put("audio", it.audio).put("downloadId", it.downloadId))
            }
        })
        .toString()

    fun decode(folder: String, json: String): OfflineItem = checked {
        val root = JSONObject(json)
        val files = root.getJSONArray("files")
        OfflineItem(
            folder,
            Lesson(root.getString("url"), root.getString("title"), root.optString("channel"), root.optLong("durationSec")),
            root.getBoolean("audioOnly"),
            List(files.length()) { position ->
                val file = files.getJSONObject(position)
                val name = file.getString("name")
                if (!safeName.matches(name) || name.startsWith(".")) throw InvalidFileException("Nome di file non valido.")
                OfflineFile(name, file.getBoolean("audio"), file.getLong("downloadId"))
            },
        )
    }

    fun encodeCues(cues: List<Cue>): String = JSONArray().apply {
        cues.forEach { put(JSONArray().put(it.startMs).put(it.endMs).put(it.text)) }
    }.toString()

    fun decodeCues(json: String): List<Cue> = checked {
        val all = JSONArray(json)
        List(all.length()) { all.getJSONArray(it).let { cue -> Cue(cue.getLong(0), cue.getLong(1), cue.getString(2)) } }
    }

    private fun <T> checked(block: () -> T): T = try {
        block()
    } catch (e: JSONException) {
        throw InvalidFileException("Il video salvato è incompleto.")
    }
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> String.format(Locale.ITALIAN, "%.1f GB", bytes / 1e9)
    bytes >= 1_000_000 -> "${bytes / 1_000_000} MB"
    else -> "${maxOf(0L, bytes) / 1_000} kB"
}
