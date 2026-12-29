// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario.core

import java.text.Normalizer
import java.util.Locale

/** Una riga del parlato, con inizio e fine in millisecondi. */
data class Cue(val startMs: Long, val endMs: Long, val text: String)

/** Legge i sottotitoli nei formati WebVTT, SubRip e TTML. */
object SubtitleParser {
    private val timing = Regex(
        """((?:\d+:)?\d{1,2}:\d{2}[.,]\d{1,3})\s*-->\s*((?:\d+:)?\d{1,2}:\d{2}[.,]\d{1,3})"""
    )
    private val paragraph = Regex("""<p\b([^>]*)>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
    private val lineBreak = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val tag = Regex("""<[^>]*>""")
    private val spaces = Regex("""\s+""")
    private val entity = Regex("""&(#x?[0-9a-fA-F]+|[a-zA-Z]+);""")

    fun parse(raw: String): List<Cue> {
        val text = raw.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val cues = if (timing.containsMatchIn(text)) parseTimed(text) else parseTtml(text)
        return removeRepeats(cues.filter { it.text.isNotEmpty() }.sortedBy { it.startMs })
    }

    private fun parseTimed(text: String): List<Cue> {
        val out = ArrayList<Cue>()
        for (block in text.split(Regex("""\n[ \t]*\n"""))) {
            val lines = block.lines()
            val at = lines.indexOfFirst { timing.containsMatchIn(it) }
            if (at < 0) continue
            val match = timing.find(lines[at]) ?: continue
            val start = clock(match.groupValues[1]) ?: continue
            val end = clock(match.groupValues[2]) ?: continue
            out += Cue(start, end, clean(lines.drop(at + 1).joinToString(" ")))
        }
        return out
    }

    private fun parseTtml(text: String): List<Cue> = paragraph.findAll(text).mapNotNull { m ->
        val start = attribute(m.groupValues[1], "begin")?.let(::ttmlTime) ?: return@mapNotNull null
        val end = attribute(m.groupValues[1], "end")?.let(::ttmlTime)
            ?: attribute(m.groupValues[1], "dur")?.let(::ttmlTime)?.plus(start)
            ?: start
        Cue(start, end, clean(m.groupValues[2]))
    }.toList()

    private fun attribute(attributes: String, name: String): String? =
        Regex("""\b$name\s*=\s*["']([^"']*)["']""").find(attributes)?.groupValues?.get(1)

    private fun ttmlTime(value: String): Long? = when {
        value.endsWith("ms") -> value.dropLast(2).toDoubleOrNull()?.toLong()
        value.endsWith("s") -> value.dropLast(1).toDoubleOrNull()?.times(1000)?.toLong()
        else -> clock(value)
    }

    private fun clock(value: String): Long? {
        val parts = value.replace(',', '.').split(':')
        if (parts.size !in 2..3) return null
        val seconds = parts.last().toBigDecimalOrNull() ?: return null
        val minutes = parts[parts.size - 2].toLongOrNull() ?: return null
        val hours = if (parts.size == 3) parts[0].toLongOrNull() ?: return null else 0L
        return (hours * 60 + minutes) * 60_000 + seconds.movePointRight(3).toLong()
    }

    private fun clean(value: String): String = decode(value.replace(lineBreak, " ").replace(tag, ""))
        .replace(spaces, " ").trim()

    private fun decode(value: String): String = entity.replace(value) { m ->
        val name = m.groupValues[1]
        when {
            name.startsWith("#x") -> codePoint(name.drop(2).toIntOrNull(16)) ?: m.value
            name.startsWith("#") -> codePoint(name.drop(1).toIntOrNull()) ?: m.value
            else -> when (name) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                "nbsp" -> " "
                "lrm", "rlm" -> ""
                else -> m.value
            }
        }
    }

    private fun codePoint(code: Int?): String? =
        code?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) }

    /** I sottotitoli automatici a scorrimento ripetono la riga precedente: qui se ne tiene una. */
    private fun removeRepeats(cues: List<Cue>): List<Cue> {
        val out = ArrayList<Cue>(cues.size)
        for (cue in cues) {
            val last = out.lastOrNull()
            if (last != null && cue.startMs <= last.endMs + 50) {
                if (cue.text == last.text) {
                    out[out.lastIndex] = last.copy(endMs = maxOf(last.endMs, cue.endMs))
                    continue
                }
                if (cue.text.startsWith(last.text + " ")) {
                    out += cue.copy(text = cue.text.removePrefix(last.text).trim())
                    continue
                }
            }
            out += cue
        }
        return out
    }
}

/** Un punto in cui la frase cercata viene pronunciata. */
data class Hit(val cueIndex: Int, val startMs: Long)

data class SearchResult(
    val hits: List<Hit>,
    /** Per ogni riga, gli intervalli di caratteri da evidenziare. */
    val highlights: Map<Int, List<IntRange>>,
) {
    companion object {
        val EMPTY = SearchResult(emptyList(), emptyMap())
    }
}

/** Indice del parlato: trova frasi anche a cavallo di due righe, ignorando accenti e maiuscole. */
class TranscriptIndex(private val cues: List<Cue>) {
    private class Word(val cue: Int, val range: IntRange, val key: String)

    private val words: List<Word> = cues.flatMapIndexed { index, cue ->
        token.findAll(cue.text).map { Word(index, it.range, fold(it.value)) }.toList()
    }

    /** L'ultima parola della ricerca vale anche come inizio di parola ("port" trova "porte"). */
    fun search(query: String): SearchResult {
        val wanted = token.findAll(query).map { fold(it.value) }.toList()
        if (wanted.isEmpty() || wanted.size == 1 && wanted[0].length < 2) return SearchResult.EMPTY
        val hits = ArrayList<Hit>()
        val marks = HashMap<Int, MutableList<IntRange>>()
        var i = 0
        while (i + wanted.size <= words.size) {
            if (!matchesAt(i, wanted)) {
                i++
                continue
            }
            val found = words.subList(i, i + wanted.size)
            hits += Hit(found[0].cue, cues[found[0].cue].startMs)
            found.groupBy { it.cue }.forEach { (cue, inCue) ->
                marks.getOrPut(cue) { ArrayList() } += inCue.first().range.first..inCue.last().range.last
            }
            i += wanted.size
        }
        return SearchResult(hits, marks)
    }

    private fun matchesAt(at: Int, wanted: List<String>): Boolean = wanted.indices.all { k ->
        val key = words[at + k].key
        if (k == wanted.lastIndex) key.startsWith(wanted[k]) else key == wanted[k]
    }

    /** Riga pronunciata in un certo istante, oppure -1 prima dell'inizio. */
    fun cueAt(positionMs: Long): Int {
        var low = 0
        var high = cues.size - 1
        var result = -1
        while (low <= high) {
            val middle = (low + high) ushr 1
            if (cues[middle].startMs <= positionMs) {
                result = middle
                low = middle + 1
            } else {
                high = middle - 1
            }
        }
        return result
    }

    private companion object {
        val token = Regex("""[\p{L}\p{M}\p{N}]+""")
        val marks = Regex("""\p{M}+""")

        fun fold(value: String): String =
            Normalizer.normalize(value, Normalizer.Form.NFD).replace(marks, "").lowercase(Locale.ROOT)
    }
}
