// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.github.fabiocarlettiryuw.ascoltario.core.Lesson
import io.github.fabiocarlettiryuw.ascoltario.core.LibraryJson
import io.github.fabiocarlettiryuw.ascoltario.core.MarkdownExport
import io.github.fabiocarlettiryuw.ascoltario.ui.AscoltarioTheme
import io.github.fabiocarlettiryuw.ascoltario.ui.NotesScreen
import io.github.fabiocarlettiryuw.ascoltario.ui.PathsScreen
import io.github.fabiocarlettiryuw.ascoltario.ui.PlayerScreen
import io.github.fabiocarlettiryuw.ascoltario.ui.RadioBar
import io.github.fabiocarlettiryuw.ascoltario.ui.RadioScreen
import io.github.fabiocarlettiryuw.ascoltario.ui.SearchScreen
import java.io.File
import java.io.IOException

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openShared(intent)
        setContent { AscoltarioTheme { App() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openShared(intent)
    }

    override fun onStop() {
        super.onStop()
        model.saveProgress()
    }

    /** "Condividi" da un'altra app: si prende il primo link nel testo. */
    private fun openShared(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        val link = Regex("""https://\S+""").find(text)?.value
        if (link != null && LibraryJson.isSafeUrl(link)) model.openVideo(Lesson(link, "", "", 0))
        else model.message = "Nel testo condiviso non c'è un link."
    }

    @Composable
    private fun App() {
        var tab by rememberSaveable { mutableIntStateOf(0) }
        var fullscreen by rememberSaveable { mutableStateOf(false) }
        val watching = model.open != null
        val dark = isSystemInDarkTheme()
        val snackbar = remember { SnackbarHostState() }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) model.importPath(uri)
        }

        LaunchedEffect(watching) { if (!watching) fullscreen = false }
        LaunchedEffect(fullscreen, watching, tab, dark) {
            showBars(!fullscreen, lightStatusBar = !dark && !watching && tab > 1)
        }
        LaunchedEffect(model.message) {
            model.message?.let {
                snackbar.showSnackbar(it)
                model.message = null
            }
        }
        BackHandler(watching) { if (fullscreen) fullscreen = false else model.closeVideo() }

        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box {
                if (watching) {
                    PlayerScreen(model, fullscreen) { fullscreen = it }
                } else {
                    Scaffold(
                        bottomBar = {
                            Column {
                                RadioBar(model)
                                Tabs(tab) { tab = it }
                            }
                        },
                        containerColor = MaterialTheme.colorScheme.background,
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    ) { padding ->
                        Box(Modifier.padding(padding)) {
                            when (tab) {
                                0 -> SearchScreen(model)
                                1 -> RadioScreen(model)
                                2 -> PathsScreen(model, { picker.launch(arrayOf("*/*")) }) { path ->
                                    share("percorso.json", "application/json", LibraryJson.encodePath(path))
                                }
                                else -> NotesScreen(model) { notes ->
                                    share("appunti.md", "text/markdown", MarkdownExport.notes(notes))
                                }
                            }
                        }
                    }
                }
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
            }
        }
    }

    @Composable
    private fun Tabs(selected: Int, onSelect: (Int) -> Unit) {
        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
            listOf(
                "Cerca" to R.drawable.ic_search,
                "Radio" to R.drawable.ic_radio,
                "Percorsi" to R.drawable.ic_paths,
                "Appunti" to R.drawable.ic_notes,
            ).forEachIndexed { position, (label, icon) ->
                NavigationBarItem(
                    selected = selected == position,
                    onClick = { onSelect(position) },
                    icon = { Icon(painterResource(icon), null) },
                    label = { Text(label) },
                )
            }
        }
    }

    private fun showBars(visible: Boolean, lightStatusBar: Boolean) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.isAppearanceLightStatusBars = lightStatusBar
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (visible) bars.show(WindowInsetsCompat.Type.systemBars()) else bars.hide(WindowInsetsCompat.Type.systemBars())
        requestedOrientation = if (visible) {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    private fun share(name: String, type: String, text: String) {
        try {
            val folder = File(cacheDir, "condivisi").apply { mkdirs() }
            val file = File(folder, name).apply { writeText(text) }
            val uri = FileProvider.getUriForFile(this, "$packageName.file", file)
            val send = Intent(Intent.ACTION_SEND).setType(type)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(send, null))
        } catch (e: IOException) {
            model.message = "Non riesco a preparare il file."
        } catch (e: ActivityNotFoundException) {
            model.message = "Nessuna app può ricevere il file."
        }
    }
}
