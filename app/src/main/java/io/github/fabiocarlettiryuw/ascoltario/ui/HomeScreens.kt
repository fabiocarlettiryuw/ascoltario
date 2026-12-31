// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.fabiocarlettiryuw.ascoltario.MainViewModel
import io.github.fabiocarlettiryuw.ascoltario.R
import io.github.fabiocarlettiryuw.ascoltario.core.Lesson
import io.github.fabiocarlettiryuw.ascoltario.core.Note
import io.github.fabiocarlettiryuw.ascoltario.core.OfflineEntry
import io.github.fabiocarlettiryuw.ascoltario.core.OfflineState
import io.github.fabiocarlettiryuw.ascoltario.core.Progress
import io.github.fabiocarlettiryuw.ascoltario.core.StudyPath
import io.github.fabiocarlettiryuw.ascoltario.core.formatDate
import io.github.fabiocarlettiryuw.ascoltario.core.formatTime
import io.github.fabiocarlettiryuw.ascoltario.media.Source
import io.github.fabiocarlettiryuw.ascoltario.media.VideoItem

@Composable
fun SearchScreen(model: MainViewModel) {
    val saved by model.saved.collectAsState()
    var removing by remember { mutableStateOf<OfflineEntry?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().background(Ink).statusBarsPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(HeaderGap),
        ) {
            HeaderTitle("Cosa vuoi ascoltare?")
            OutlinedTextField(
                value = model.query,
                onValueChange = { model.query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Cerca un video o incolla un link") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                trailingIcon = {
                    if (model.query.isNotEmpty() || model.results != null) {
                        IconButton(onClick = { model.clearSearch() }) {
                            Icon(painterResource(R.drawable.ic_close), "Cancella la ricerca")
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    keyboard?.hide()
                    model.search()
                }),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                ),
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Source.entries.forEach { source ->
                    FilterChip(
                        selected = model.source == source,
                        onClick = { model.chooseSource(source) },
                        label = { Text(source.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            labelColor = Color.White,
                            selectedContainerColor = Marker,
                            selectedLabelColor = Ink,
                        ),
                    )
                }
            }
        }
        val page = model.results
        LazyColumn(Modifier.fillMaxSize()) {
            if (page != null) {
                items(page.items, key = { it.url }) { VideoRow(it) { model.openVideo(it.lesson()) } }
                if (page.items.isEmpty() && !model.searching) {
                    item { Hint("Nessun video trovato. Prova con altre parole o cambia sito.") }
                }
            } else if (!model.searching) {
                item { Hint("Apri un video e cerca una parola: Ascoltario ti porta al punto in cui viene detta.") }
                if (saved.isNotEmpty()) {
                    item {
                        Text(
                            "Offline", Modifier.padding(16.dp, 12.dp, 16.dp, 8.dp),
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                    items(saved.asReversed(), key = { it.item.folder }) { entry ->
                        SavedRow(entry, { model.openVideo(entry.item.lesson) }) { removing = entry }
                    }
                }
            }
            item {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    if (model.searching) {
                        CircularProgressIndicator()
                    } else if (page?.hasMore == true) {
                        PlainButton("Altri risultati") { model.searchMore() }
                    }
                }
            }
        }
    }
    removing?.let { RemoveSavedDialog(model, it) { removing = null } }
}

private fun VideoItem.lesson() = Lesson(url, title, channel, durationSec)

@Composable
private fun VideoRow(video: VideoItem, onClick: () -> Unit) {
    Column(Modifier.background(MaterialTheme.colorScheme.surface).clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(16.dp, 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            AsyncImage(
                model = video.thumbnail,
                contentDescription = null,
                modifier = Modifier.width(136.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Ink),
                contentScale = ContentScale.Crop,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    video.title, style = MaterialTheme.typography.titleMedium, maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                val length = if (video.durationSec > 0) formatTime(video.durationSec * 1000) else ""
                Text(
                    listOf(video.channel, length).filter { it.isNotEmpty() }.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun SavedRow(entry: OfflineEntry, onOpen: () -> Unit, onRemove: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.background(colors.surface).clickable(onClick = onOpen)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    entry.item.lesson.title, style = MaterialTheme.typography.titleMedium, maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(entry.describe(), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                if (entry.state == OfflineState.DOWNLOADING && entry.total > 0) ProgressTrack(entry.percent, 100)
            }
            IconButton(onClick = onRemove) {
                Icon(
                    painterResource(R.drawable.ic_close),
                    if (entry.state == OfflineState.READY) "Elimina la copia" else "Interrompi",
                )
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
    }
}

@Composable
fun PathsScreen(model: MainViewModel, onImport: () -> Unit, onShare: (StudyPath) -> Unit) {
    val library by model.library.collectAsState()
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<StudyPath?>(null) }
    Column(Modifier.fillMaxSize()) {
        PlainHeader("Percorsi")
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { creating = true }) { Text("Nuovo percorso") }
                    PlainButton("Importa", onClick = onImport)
                }
            }
            if (library.paths.isEmpty()) {
                item { Hint("Un percorso è una serie di lezioni in ordine. Creane uno, poi aggiungi i video mentre li guardi.") }
            }
            items(library.paths, key = { it.id }) { path ->
                PathCard(path, library.progress, model, { onShare(path) }, { deleting = path })
            }
        }
    }
    if (creating) {
        NewPathDialog({ creating = false }) { title ->
            model.addPath(title)
            creating = false
        }
    }
    deleting?.let { path ->
        ConfirmDialog(
            "Eliminare ${path.title}?", "I video e gli appunti restano. Il percorso non si può recuperare.",
            "Elimina", { deleting = null },
        ) { model.deletePath(path.id) }
    }
}

@Composable
private fun PathCard(
    path: StudyPath, progress: Map<String, Progress>, model: MainViewModel, onShare: () -> Unit, onDelete: () -> Unit,
) {
    val done = path.lessons.count { progress[it.url]?.done == true }
    val next = path.lessons.firstOrNull { progress[it.url]?.done != true }
    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(path.title, style = MaterialTheme.typography.titleLarge)
            Text(
                when {
                    path.lessons.isEmpty() -> "Ancora nessuna lezione"
                    done == 0 -> "Nessuna lezione completata su ${path.lessons.size}"
                    done == 1 -> "1 lezione completata su ${path.lessons.size}"
                    else -> "$done lezioni completate su ${path.lessons.size}"
                },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (path.lessons.isNotEmpty()) ProgressTrack(done, path.lessons.size)
            path.lessons.forEach { lesson ->
                LessonRow(lesson, progress[lesson.url], lesson == next, model) { model.removeFromPath(path.id, lesson) }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onShare, enabled = path.lessons.isNotEmpty()) { Text("Condividi con la classe") }
                TextButton(onClick = onDelete) { Text("Elimina") }
            }
        }
    }
}

/** Una tacca per lezione finché si distinguono, altrimenti due tratti in proporzione. */
@Composable
private fun ProgressTrack(done: Int, total: Int) {
    val parts = if (total <= 20) List(total) { 1f to (it < done) }
    else listOf(done.toFloat() to true, (total - done).toFloat() to false).filter { it.first > 0f }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        parts.forEach { (weight, full) ->
            val color = if (full) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            Box(Modifier.weight(weight).height(8.dp).clip(RoundedCornerShape(4.dp)).background(color))
        }
    }
}

@Composable
private fun LessonRow(lesson: Lesson, progress: Progress?, next: Boolean, model: MainViewModel, onRemove: () -> Unit) {
    val done = progress?.done == true
    val text = if (next) Ink else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(if (next) Marker.copy(alpha = 0.55f).compositeOnWhite() else Color.Transparent)
            .clickable { model.openVideo(lesson) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = done, onCheckedChange = { model.setDone(lesson.url, it) })
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(
                lesson.title.ifEmpty { lesson.url }, style = MaterialTheme.typography.titleMedium,
                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else text,
                fontWeight = if (next) FontWeight.Bold else FontWeight.Normal,
            )
            if (next && progress != null && progress.positionMs > 0) {
                Text("Riprendi da ${formatTime(progress.positionMs)}", style = MaterialTheme.typography.bodySmall, color = text)
            }
        }
        IconButton(onClick = onRemove) {
            Icon(painterResource(R.drawable.ic_close), "Togli dal percorso", tint = text)
        }
    }
}

private fun Color.compositeOnWhite() = Color(
    red = red * alpha + 1 - alpha, green = green * alpha + 1 - alpha, blue = blue * alpha + 1 - alpha,
)

@Composable
fun NotesScreen(model: MainViewModel, onExport: (List<Note>) -> Unit) {
    val library by model.library.collectAsState()
    val videos = remember(library.notes) { library.notes.groupBy { it.url }.values.toList().asReversed() }
    var deleting by remember { mutableStateOf<Note?>(null) }
    Column(Modifier.fillMaxSize()) {
        PlainHeader("Appunti")
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (videos.isEmpty()) {
                item { Hint("Mentre ascolti, tocca Annota: l'appunto ricorda il minuto e ti riporta lì.") }
            } else {
                item { Button(onClick = { onExport(library.notes) }) { Text("Esporta in Markdown") } }
            }
            items(videos, key = { it.first().url }) { notes ->
                val first = notes.first()
                val lesson = Lesson(first.url, first.videoTitle, first.channel, 0)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(first.videoTitle, style = MaterialTheme.typography.titleLarge)
                    if (first.channel.isNotEmpty()) {
                        Text(
                            first.channel, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Surface(
                        modifier = Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(8.dp)) {
                            notes.sortedBy { it.timeMs }.forEach { note ->
                                Row(verticalAlignment = Alignment.Top) {
                                    TextButton(onClick = {
                                        if (note.radio) model.playFromNote(note) else model.openVideo(lesson, note.timeMs)
                                    }) {
                                        val time = if (note.radio) formatDate(note.timeMs).replace(' ', '\n') else formatTime(note.timeMs)
                                        Text(time, fontWeight = FontWeight.Bold)
                                    }
                                    Text(note.text, Modifier.weight(1f).padding(vertical = 11.dp), style = Reading)
                                    IconButton(onClick = { deleting = note }) {
                                        Icon(painterResource(R.drawable.ic_close), "Elimina l'appunto")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    deleting?.let { note ->
        ConfirmDialog("Eliminare l'appunto?", note.text, "Elimina", { deleting = null }) { model.deleteNote(note) }
    }
}
