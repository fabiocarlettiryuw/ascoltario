// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario.media

import io.github.fabiocarlettiryuw.ascoltario.core.RadioJson
import io.github.fabiocarlettiryuw.ascoltario.core.RadioPlaylist
import io.github.fabiocarlettiryuw.ascoltario.core.Station
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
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

    suspend fun search(text: String): List<Station> = withContext(Dispatchers.IO) {
        var failure: IOException? = null
        for (host in HOSTS) {
            try {
                return@withContext (ask(host, "name", text) + ask(host, "tag", text)).distinctBy { it.url }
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

    private fun ask(host: String, field: String, text: String): List<Station> {
        val url = HttpUrl.Builder().scheme("https").host(host)
            .addPathSegments("json/stations/search")
            .addQueryParameter(field, text)
            .addQueryParameter("hidebroken", "true")
            .addQueryParameter("is_https", "true")
            .addQueryParameter("order", "clickcount")
            .addQueryParameter("reverse", "true")
            .addQueryParameter("limit", "40")
            .build()
        return RadioJson.search(get(url.toString(), 2_000_000L))
    }

    private fun get(url: String, limit: Long): String {
        val request = okhttp3.Request.Builder().url(url).header("User-Agent", RADIO_USER_AGENT).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Risposta ${response.code}")
            return response.peekBody(limit).string()
        }
    }

    private companion object {
        val HOSTS = listOf("de1.api.radio-browser.info", "fi1.api.radio-browser.info", "all.api.radio-browser.info")
    }
}
