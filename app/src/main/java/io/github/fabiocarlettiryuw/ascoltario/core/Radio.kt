// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario.core

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class Station(
    val url: String,
    val name: String,
    val about: String = "",
    val group: String = "",
    val hls: Boolean = false,
)

object RadioJson {
    private const val MAX_TEXT = 120

    /** L'elenco compreso nell'app, in assets/radio.json. */
    fun builtIn(json: String): List<Station> = read(json) {
        Station(it.getString("url"), it.getString("name"), it.optString("about"), it.optString("group"))
    }

    /** Risposta di Radio Browser: la compilano gli utenti, quindi ogni campo viene controllato. */
    fun search(json: String): FoundPage {
        val found = read(json) {
            val bitrate = it.optInt("bitrate")
            val country = Countries.name(it.optString("countrycode")).ifEmpty { clean(it.optString("country")) }
            val station = Station(
                url = it.optString("url_resolved").trim(),
                name = clean(it.optString("name")),
                about = listOf(country, if (bitrate > 0) "$bitrate kbps" else "")
                    .filter(String::isNotEmpty).joinToString(", "),
                hls = it.optInt("hls") == 1,
            )
            FoundStation(station, it.optInt("clickcount"))
        }
        val valid = found.filter { it.station.name.isNotEmpty() && LibraryJson.isSafeUrl(it.station.url) }
        return FoundPage(valid.distinctBy { it.station.url }, found.size)
    }

    private fun clean(value: String) = value.replace(Regex("""\s+"""), " ").trim().take(MAX_TEXT)

    private fun <T> read(json: String, block: (JSONObject) -> T): List<T> = try {
        JSONArray(json).let { all -> List(all.length()) { block(all.getJSONObject(it)) } }
    } catch (e: JSONException) {
        throw InvalidFileException("L'elenco delle radio non è leggibile.")
    }
}

/** Alcune radio danno un piccolo file .pls o .m3u che contiene l'indirizzo vero. */
object RadioPlaylist {
    fun isPlaylist(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return path.endsWith(".pls") || path.endsWith(".m3u")
    }

    fun firstStream(text: String): String? = text.lineSequence()
        .map { it.trim().replace(Regex("""^File\d+\s*=\s*""", RegexOption.IGNORE_CASE), "") }
        .firstOrNull(LibraryJson::isSafeUrl)
}
