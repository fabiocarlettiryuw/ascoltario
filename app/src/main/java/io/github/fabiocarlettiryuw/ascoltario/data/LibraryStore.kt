// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import io.github.fabiocarlettiryuw.ascoltario.core.Library
import io.github.fabiocarlettiryuw.ascoltario.core.LibraryJson
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Appunti, percorsi e avanzamento in un solo file privato, scritto in modo atomico. */
class LibraryStore(private val context: Context) {
    private val target = File(context.filesDir, "libreria.json")
    private val file = AtomicFile(target)
    private val lock = Mutex()
    private val state = MutableStateFlow(Library())
    private var loaded = false

    val library: StateFlow<Library> = state.asStateFlow()

    suspend fun load() = lock.withLock { loadLocked() }

    suspend fun update(change: (Library) -> Library) = lock.withLock {
        loadLocked()
        val next = change(state.value)
        if (next != state.value) {
            withContext(Dispatchers.IO) { write(LibraryJson.encode(next)) }
            state.value = next
        }
    }

    private suspend fun loadLocked() {
        if (loaded) return
        state.value = withContext(Dispatchers.IO) { read() }
        loaded = true
    }

    private fun read(): Library {
        if (!target.exists() && !File(target.path + ".bak").exists()) return Library()
        val bytes = file.readFully()
        return try {
            LibraryJson.decode(String(bytes, Charsets.UTF_8))
        } catch (e: org.json.JSONException) {
            // Il file illeggibile viene messo da parte, mai sovrascritto.
            Log.e("LibraryStore", "Archivio illeggibile", e)
            File(context.filesDir, "libreria-illeggibile-${System.currentTimeMillis()}.json").writeBytes(bytes)
            Library()
        }
    }

    private fun write(json: String) {
        val out = file.startWrite()
        try {
            out.write(json.toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
        } catch (e: java.io.IOException) {
            file.failWrite(out)
            throw e
        }
    }
}
