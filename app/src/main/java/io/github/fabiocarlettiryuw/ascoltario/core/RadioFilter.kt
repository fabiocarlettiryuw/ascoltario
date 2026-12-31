// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario.core

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/**
 * Su Radio Browser gli argomenti li scrive chi aggiunge la radio, in lingue diverse. Basta una parte
 * della parola: "cultur" trova culture, cultura e cultural.
 */
enum class RadioGenre(val label: String, val tags: List<String>) {
    NEWS("Notizie", listOf("news", "info", "noticias", "nachrichten")),
    TALK("Programmi parlati", listOf("talk")),
    CULTURE("Cultura", listOf("cultur", "kultur")),
    TECHNOLOGY("Tecnologia", listOf("technology", "tecnolog")),
    SPORT("Sport", listOf("sport", "deporte")),
    CLASSICAL("Musica classica", listOf("classica", "klassik", "classique")),
    JAZZ("Jazz", listOf("jazz")),
    BLUES("Blues e soul", listOf("blues", "soul")),
    ROCK("Rock", listOf("rock")),
    METAL("Metal", listOf("metal")),
    POP("Pop", listOf("pop")),
    ELECTRONIC("Elettronica", listOf("electronic", "techno")),
    LOUNGE("Rilassante", listOf("lounge", "chillout", "ambient")),
    EIGHTIES("Anni 80", listOf("80s")),
    NINETIES("Anni 90", listOf("90s")),
    KIDS("Bambini", listOf("kids", "children")),
}

object Countries {
    private val code = Regex("[A-Z]{2}")
    private val first = listOf("IT", "CH", "SM", "VA", "FR", "ES", "PT", "DE", "AT", "GB", "IE", "US", "CA", "AU")

    /** I più probabili per chi legge in italiano, poi tutti gli altri in ordine alfabetico. */
    val all: List<String> by lazy {
        val collator = Collator.getInstance(Locale.ITALIAN)
        first + (Locale.getISOCountries().toList() - first.toSet())
            .map { it to name(it) }.sortedWith(compareBy(collator) { it.second }).map { it.first }
    }

    fun name(value: String): String {
        val upper = value.trim().uppercase(Locale.ROOT)
        if (!code.matches(upper)) return ""
        return Locale.Builder().setRegion(upper).build().getDisplayCountry(Locale.ITALIAN)
    }

    fun matches(value: String, typed: String) = plain(name(value)).contains(plain(typed.trim()))

    private fun plain(value: String) =
        Normalizer.normalize(value, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)
}

data class RadioFilter(val text: String = "", val country: String? = null, val genre: RadioGenre? = null) {
    val isEmpty get() = text.isEmpty() && country == null && genre == null

    val title: String
        get() = listOfNotNull(
            text.ifEmpty { null }?.let { "“$it”" }, genre?.label, country?.let { Countries.name(it) },
        ).joinToString(", ")

    /** Il servizio unisce i criteri di una domanda con "e": per avere "o" servono più domande. */
    fun requests(): List<Map<String, String>> {
        val place = if (country == null) emptyMap() else mapOf("countrycode" to country)
        val name = if (text.isEmpty()) emptyMap() else mapOf("name" to text)
        return when {
            genre != null -> genre.tags.map { place + name + ("tag" to it) }
            text.isNotEmpty() -> listOf(place + name, place + ("tag" to text))
            else -> listOf(place)
        }
    }
}

class FoundStation(val station: Station, val clicks: Int)

/** [received] conta anche le voci scartate: serve a capire se il servizio ne ha altre. */
class FoundPage(val items: List<FoundStation>, val received: Int)

data class RadioPage(val stations: List<Station>, val hasMore: Boolean) {
    companion object {
        /** Con un testo restano prime le radio che lo hanno nel nome, altrimenti vincono le più ascoltate. */
        fun merge(filter: RadioFilter, pages: List<FoundPage>, limit: Int): RadioPage {
            val items = pages.flatMap { it.items }
            val sorted = if (filter.text.isEmpty()) items.sortedByDescending { it.clicks } else items
            return RadioPage(sorted.map { it.station }.distinctBy { it.url }, pages.any { it.received >= limit })
        }
    }
}
