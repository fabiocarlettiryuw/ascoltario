// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario.core

import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class Lesson(val url: String, val title: String, val channel: String, val durationSec: Long)

/** Per un video [timeMs] è il punto del video; per una radio è il momento in cui si è preso l'appunto. */
data class Note(
    val id: String,
    val url: String,
    val videoTitle: String,
    val channel: String,
    val timeMs: Long,
    val text: String,
    val radio: Boolean = false,
)

data class StudyPath(val id: String, val title: String, val lessons: List<Lesson>)

data class Progress(val positionMs: Long, val done: Boolean)

data class Library(
    val notes: List<Note> = emptyList(),
    val paths: List<StudyPath> = emptyList(),
    val progress: Map<String, Progress> = emptyMap(),
    val stations: List<Station> = emptyList(),
)

class InvalidFileException(message: String) : Exception(message)

fun formatTime(ms: Long): String {
    val total = maxOf(0L, ms) / 1000
    val hours = total / 3600
    val minutes = total / 60 % 60
    val seconds = total % 60
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
    }
}

fun formatDate(ms: Long, zone: TimeZone = TimeZone.getDefault()): String =
    SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ROOT).apply { timeZone = zone }.format(Date(ms))

/** Link che riapre il video nel punto indicato, dove il sito lo permette. */
fun linkAt(url: String, ms: Long): String {
    val seconds = maxOf(0L, ms) / 1000
    val host = runCatching { URI(url).host.orEmpty().lowercase(Locale.ROOT) }.getOrDefault("")
    val join = if ('?' in url) '&' else '?'
    return when {
        host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com") -> "$url${join}t=${seconds}s"
        "/videos/watch/" in url || "/w/" in url -> "$url${join}start=${seconds}s"
        host == "media.ccc.de" -> "$url#t=$seconds"
        else -> url
    }
}

object MarkdownExport {
    fun notes(notes: List<Note>): String = buildString {
        append("# Appunti\n")
        notes.groupBy { it.url }.forEach { (_, ofVideo) ->
            val first = ofVideo.first()
            append("\n## ").append(escape(first.videoTitle)).append('\n')
            if (first.channel.isNotBlank()) append('\n').append(escape(first.channel)).append('\n')
            append('\n')
            ofVideo.sortedBy { it.timeMs }.forEach { note ->
                append("- [").append(if (note.radio) formatDate(note.timeMs) else formatTime(note.timeMs)).append("](<")
                    .append((if (note.radio) note.url else linkAt(note.url, note.timeMs)).replace(">", "%3E")).append(">) ")
                    .append(escape(note.text).replace("\n", "\n  ")).append('\n')
            }
        }
    }

    private fun escape(value: String): String =
        value.trim().replace(Regex("""([\\`*_\[\]<>#|])"""), """\\$1""")
}

/** Formato dell'archivio interno e dei percorsi da condividere. */
object LibraryJson {
    const val PATH_FORMAT = "ascoltario-percorso"
    const val MAX_FILE_CHARS = 2_000_000
    private const val MAX_LESSONS = 500
    private const val MAX_TEXT = 300

    fun encode(library: Library): String = JSONObject()
        .put("version", 1)
        .put("notes", JSONArray().apply {
            library.notes.forEach {
                put(
                    JSONObject().put("id", it.id).put("url", it.url).put("videoTitle", it.videoTitle)
                        .put("channel", it.channel).put("timeMs", it.timeMs).put("text", it.text)
                        .put("radio", it.radio)
                )
            }
        })
        .put("paths", JSONArray().apply {
            library.paths.forEach {
                put(JSONObject().put("id", it.id).put("title", it.title).put("lessons", lessons(it.lessons)))
            }
        })
        .put("stations", JSONArray().apply {
            library.stations.forEach {
                put(JSONObject().put("url", it.url).put("name", it.name).put("about", it.about).put("hls", it.hls))
            }
        })
        .put("progress", JSONObject().apply {
            library.progress.forEach { (url, p) ->
                put(url, JSONObject().put("positionMs", p.positionMs).put("done", p.done))
            }
        })
        .toString()

    fun decode(json: String): Library {
        val root = JSONObject(json)
        val progress = root.getJSONObject("progress")
        return Library(
            notes = root.getJSONArray("notes").objects().map {
                Note(
                    it.getString("id"), it.getString("url"), it.getString("videoTitle"),
                    it.getString("channel"), it.getLong("timeMs"), it.getString("text"),
                    it.optBoolean("radio"),
                )
            },
            paths = root.getJSONArray("paths").objects().map {
                StudyPath(
                    it.getString("id"), it.getString("title"),
                    it.getJSONArray("lessons").objects().map(::lesson),
                )
            },
            progress = progress.keys().asSequence().associateWith { url ->
                progress.getJSONObject(url).let { Progress(it.getLong("positionMs"), it.getBoolean("done")) }
            },
            // Manca negli archivi creati con la 0.1.0.
            stations = root.optJSONArray("stations")?.objects().orEmpty().map {
                Station(it.getString("url"), it.getString("name"), it.optString("about"), hls = it.optBoolean("hls"))
            },
        )
    }

    /** Un percorso condiviso contiene solo titolo e lezioni: né appunti né avanzamento. */
    fun encodePath(path: StudyPath): String = JSONObject()
        .put("format", PATH_FORMAT)
        .put("version", 1)
        .put("title", path.title)
        .put("lessons", lessons(path.lessons))
        .toString(2)

    /** Il file arriva da altri, quindi ogni campo viene controllato. */
    fun decodePath(json: String, newId: String): StudyPath {
        if (json.length > MAX_FILE_CHARS) throw InvalidFileException("Il file è troppo grande.")
        try {
            val root = JSONObject(json)
            if (root.optString("format") != PATH_FORMAT) {
                throw InvalidFileException("Questo file non è un percorso di Ascoltario.")
            }
            if (root.optInt("version") != 1) {
                throw InvalidFileException("Il percorso è stato creato con una versione più recente dell'app.")
            }
            val lessons = root.getJSONArray("lessons").objects().map(::lesson)
            if (lessons.isEmpty()) throw InvalidFileException("Il percorso non contiene lezioni.")
            if (lessons.size > MAX_LESSONS) throw InvalidFileException("Il percorso ha più di $MAX_LESSONS lezioni.")
            if (lessons.any { !isSafeUrl(it.url) }) {
                throw InvalidFileException("Il percorso contiene un link non valido.")
            }
            val title = root.getString("title").trim().take(MAX_TEXT).ifEmpty { "Percorso importato" }
            return StudyPath(
                newId, title,
                lessons.distinctBy { it.url }.map {
                    it.copy(title = it.title.take(MAX_TEXT), channel = it.channel.take(MAX_TEXT))
                },
            )
        } catch (e: JSONException) {
            throw InvalidFileException("Il file è danneggiato o incompleto.")
        }
    }

    fun isSafeUrl(url: String): Boolean = url.length <= 2048 && runCatching {
        val uri = URI(url)
        uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrEmpty() && uri.userInfo == null
    }.getOrDefault(false)

    private fun lessons(lessons: List<Lesson>) = JSONArray().apply {
        lessons.forEach {
            put(
                JSONObject().put("url", it.url).put("title", it.title)
                    .put("channel", it.channel).put("durationSec", it.durationSec)
            )
        }
    }

    private fun lesson(o: JSONObject) =
        Lesson(o.getString("url"), o.getString("title"), o.optString("channel"), o.optLong("durationSec"))

    private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }
}
