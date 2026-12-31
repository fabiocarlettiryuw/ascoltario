// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario.media

import io.github.fabiocarlettiryuw.ascoltario.core.FoundPage
import io.github.fabiocarlettiryuw.ascoltario.core.RadioFilter
import io.github.fabiocarlettiryuw.ascoltario.core.RadioJson
import io.github.fabiocarlettiryuw.ascoltario.core.RadioPage
import io.github.fabiocarlettiryuw.ascoltario.core.RadioPlaylist
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

const val RADIO_USER_AGENT = "Ascoltario (+https://github.com/fabiocarlettiryuw/ascoltario)"

/** Cerca le radio su Radio Browser, elenco libero e senza account, e trova l'indirizzo dei flussi. */
class RadioRepository {
    private val client = OkHttpClient.Builder()
        .callTimeout(20, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .build()

    /** Una pagina di risultati, a partire da zero. */
    suspend fun search(filter: RadioFilter, page: Int): RadioPage = withContext(Dispatchers.IO) {
        var failure: IOException? = null
        for (host in HOSTS) {
            try {
                val pages = coroutineScope {
                    filter.requests().map { async { ask(host, it, page) } }.awaitAll()
                }
                return@withContext RadioPage.merge(filter, pages, PAGE_SIZE)
            } catch (e: IOException) {
                failure = e
            }
        }
        throw failure ?: IOException("Nessun server disponibile")
    }

    suspend fun resolve(url: String): String {
        if (!RadioPlaylist.isPlaylist(url)) return url
        return withContext(Dispatchers.IO) {
            RadioPlaylist.firstStream(get(url, 64 * 1024L)) ?: throw IOException("Nessun flusso nella playlist")
        }
    }

    private fun ask(host: String, criteria: Map<String, String>, page: Int): FoundPage {
        val url = HttpUrl.Builder().scheme("https").host(host).addPathSegments("json/stations/search")
        criteria.forEach { (name, value) -> url.addQueryParameter(name, value) }
        url.addQueryParameter("hidebroken", "true")
            .addQueryParameter("is_https", "true")
            .addQueryParameter("order", "clickcount")
            .addQueryParameter("reverse", "true")
            .addQueryParameter("offset", (page * PAGE_SIZE).toString())
            .addQueryParameter("limit", PAGE_SIZE.toString())
        return RadioJson.search(get(url.build().toString(), 2_000_000L))
    }

    private fun get(url: String, limit: Long): String {
        val request = okhttp3.Request.Builder().url(url).header("User-Agent", RADIO_USER_AGENT).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Risposta ${response.code}")
            return response.peekBody(limit).string()
        }
    }

    private companion object {
        const val PAGE_SIZE = 40
        val HOSTS = listOf("de1.api.radio-browser.info", "fi1.api.radio-browser.info", "all.api.radio-browser.info")
    }
}
