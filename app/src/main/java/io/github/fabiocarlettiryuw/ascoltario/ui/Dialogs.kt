// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.fabiocarlettiryuw.ascoltario.MainViewModel
import io.github.fabiocarlettiryuw.ascoltario.core.Lesson
import io.github.fabiocarlettiryuw.ascoltario.core.OfflineEntry
import io.github.fabiocarlettiryuw.ascoltario.core.OfflineState
import io.github.fabiocarlettiryuw.ascoltario.core.formatSize
import io.github.fabiocarlettiryuw.ascoltario.core.formatTime

@Composable
fun NoteDialog(atMs: Long, onDismiss: () -> Unit, onSave: (String) -> Unit) =
    TextDialog("Appunto a ${formatTime(atMs)}", "Cosa vuoi ricordare?", "Salva", false, onDismiss, onSave)

@Composable
fun RadioNoteDialog(station: String, onAir: String, onDismiss: () -> Unit, onSave: (String) -> Unit) =
    TextDialog("Appunto da $station", "Cosa vuoi ricordare?", "Salva", false, onDismiss, onSave, onAir)

@Composable
fun NewPathDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) =
    TextDialog("Nuovo percorso", "Titolo, per esempio Reti da zero", "Crea", true, onDismiss, onCreate)

@Composable
private fun TextDialog(
    title: String, hint: String, action: String, singleLine: Boolean, onDismiss: () -> Unit, onDone: (String) -> Unit,
    initial: String = "",
) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onDone(text) }, enabled = text.isNotBlank()) { Text(action) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } },
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(hint) }, singleLine = singleLine,
            )
        },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(action) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } },
        title = { Text(title) },
        text = { Text(text) },
    )
}

@Composable
fun OfflineDialog(model: MainViewModel) {
    val question = model.offlineQuestion ?: return
    val options = question.options
    var touched by rememberSaveable { mutableIntStateOf(-1) }
    // Si parte dalla qualità scelta per guardare: la più alta può pesare più di un gigabyte.
    val usual = options?.indexOfFirst { it.option.height in 1..model.maxHeight } ?: -1
    val chosen = if (touched >= 0) touched else maxOf(0, usual)
    var metered by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { model.closeOfflineQuestion() },
        confirmButton = {
            TextButton(
                onClick = { options?.getOrNull(chosen)?.let { model.saveOffline(it, metered) } }, enabled = options != null,
            ) { Text("Scarica") }
        },
        dismissButton = { TextButton(onClick = { model.closeOfflineQuestion() }) { Text("Annulla") } },
        title = { Text("Tieni offline") },
        text = {
            if (options == null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CircularProgressIndicator()
                    Text("Controllo se si può scaricare")
                }
            } else {
                Column {
                    options.forEachIndexed { position, choice ->
                        val size = if (choice.bytes > 0) ", ${formatSize(choice.bytes)}" else ""
                        PickRow(choice.option.label + size, position == chosen) { touched = position }
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable { metered = !metered },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = metered, onCheckedChange = { metered = it })
                        Text("Anche con la rete mobile")
                    }
                }
            }
        },
    )
}

@Composable
fun RemoveSavedDialog(model: MainViewModel, entry: OfflineEntry, onDismiss: () -> Unit) {
    val ready = entry.state == OfflineState.READY
    ConfirmDialog(
        if (ready) "Eliminare la copia salvata?" else "Interrompere lo scaricamento?",
        "${entry.item.lesson.title}. Appunti e percorsi restano.",
        if (ready) "Elimina" else "Interrompi", onDismiss,
    ) { model.removeSaved(entry.item) }
}

/** Scelta da un elenco. Con [matches] compare un campo per trovare la voce scrivendo; null vuol dire "tutti". */
@Composable
fun <T : Any> PickDialog(
    title: String, all: String, options: List<T>, selected: T?, name: (T) -> String,
    matches: ((T, String) -> Boolean)? = null, onDismiss: () -> Unit, onPick: (T?) -> Unit,
) {
    var typed by rememberSaveable { mutableStateOf("") }
    val visible = if (matches == null || typed.isBlank()) options else options.filter { matches(it, typed) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (matches != null) {
                    OutlinedTextField(
                        value = typed, onValueChange = { typed = it }, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Scrivi per trovarlo") }, singleLine = true,
                    )
                }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    if (typed.isBlank()) item { PickRow(all, selected == null) { onPick(null) } }
                    items(visible) { option -> PickRow(name(option), option == selected) { onPick(option) } }
                }
            }
        },
    )
}

@Composable
private fun PickRow(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 14.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        fontWeight = if (selected) FontWeight.Bold else null, style = MaterialTheme.typography.titleMedium,
    )
}

@Composable
fun PathPicker(model: MainViewModel, lesson: Lesson, onDismiss: () -> Unit) {
    val library by model.library.collectAsState()
    var creating by rememberSaveable { mutableStateOf(false) }
    if (creating || library.paths.isEmpty()) {
        NewPathDialog(onDismiss) { title ->
            model.addPath(title, lesson)
            onDismiss()
        }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { creating = true }) { Text("Nuovo percorso") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } },
        title = { Text("Aggiungi a un percorso") },
        text = {
            Column {
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(library.paths, key = { it.id }) { path ->
                        val already = path.lessons.any { it.url == lesson.url }
                        TextButton(onClick = { model.addToPath(path.id, lesson); onDismiss() }, enabled = !already) {
                            Text(if (already) "${path.title}, già presente" else path.title)
                        }
                    }
                }
            }
        },
    )
}
