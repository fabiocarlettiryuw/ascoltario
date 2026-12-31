// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario.ui

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import io.github.fabiocarlettiryuw.ascoltario.MainViewModel
import io.github.fabiocarlettiryuw.ascoltario.R
import io.github.fabiocarlettiryuw.ascoltario.TranscriptState
import io.github.fabiocarlettiryuw.ascoltario.core.Cue
import io.github.fabiocarlettiryuw.ascoltario.core.OfflineEntry
import io.github.fabiocarlettiryuw.ascoltario.core.OfflineState
import io.github.fabiocarlettiryuw.ascoltario.core.formatTime
import org.schabi.newpipe.extractor.stream.SubtitlesStream

@Composable
fun PlayerScreen(model: MainViewModel, fullscreen: Boolean, onFullscreen: (Boolean) -> Unit) {
    val player by model.player.collectAsState()
    var noteAt by remember { mutableStateOf<Long?>(null) }
    var choosingPath by remember { mutableStateOf(false) }

    if (fullscreen) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            VideoSurface(player, model.isPlaying, true, onFullscreen, Modifier.fillMaxSize())
        }
        return
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()) {
        Box(Modifier.fillMaxWidth().background(Ink).statusBarsPadding()) {
            VideoSurface(player, model.isPlaying, false, onFullscreen, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            if (model.info == null && model.loadError == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center), color = Marker)
            }
            IconButton(onClick = { model.closeVideo() }, modifier = Modifier.align(Alignment.TopStart)) {
                Icon(painterResource(R.drawable.ic_back), "Chiudi il video", tint = Color.White)
            }
        }
        model.loadError?.let { error ->
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(error, style = MaterialTheme.typography.bodyMedium)
                Button(onClick = { model.retry() }) { Text("Riprova") }
            }
        }
        Header(model, onNote = { noteAt = model.positionMs }, onPath = { choosingPath = true })
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Transcript(model, Modifier.weight(1f))
    }

    noteAt?.let { at ->
        NoteDialog(at, onDismiss = { noteAt = null }) { text ->
            model.addNote(at, text)
            noteAt = null
        }
    }
    OfflineDialog(model)
    val video = model.open
    if (choosingPath && video != null) {
        PathPicker(model, video) { choosingPath = false }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoSurface(
    player: ExoPlayer?, keepAwake: Boolean, fullscreen: Boolean, onFullscreen: (Boolean) -> Unit, modifier: Modifier,
) {
    AndroidView(
        factory = { context ->
            PlayerView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                )
                setShowPreviousButton(false)
                setShowNextButton(false)
                setFullscreenButtonState(fullscreen)
                setFullscreenButtonClickListener { onFullscreen(it) }
            }
        },
        modifier = modifier,
        onRelease = { it.player = null },
        update = {
            it.player = player
            it.keepScreenOn = keepAwake
        },
    )
}

@Composable
private fun Header(model: MainViewModel, onNote: () -> Unit, onPath: () -> Unit) {
    val video = model.open ?: return
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(
                video.title.ifEmpty { "Apro il video" }, style = MaterialTheme.typography.titleLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (video.channel.isNotEmpty()) {
                Text(
                    video.channel, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val ready = model.info != null
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = onNote, enabled = ready) { Text("Annota ${formatTime(model.positionMs)}") }
            PlainButton("Percorso", ready, onPath)
            PlainButton(if (model.audioOnly) "Mostra video" else "Solo audio", ready) { model.toggleAudioOnly() }
            OfflineButton(model, ready)
            if (!model.playingSaved) {
                Choice("Fino a ${model.maxHeight}p", listOf(360, 480, 720, 1080), { "${it}p" }) { model.chooseHeight(it) }
            }
            if (model.subtitles.size > 1) {
                Choice(
                    model.chosenSubtitles?.let(::subtitleName) ?: "Sottotitoli", model.subtitles, ::subtitleName,
                ) { model.chooseSubtitles(it) }
            }
        }
    }
}

/** "Tieni offline", poi l'avanzamento, poi il modo per eliminare la copia. */
@Composable
private fun OfflineButton(model: MainViewModel, ready: Boolean) {
    val url = model.open?.url ?: return
    val all by model.saved.collectAsState()
    val entry = all.firstOrNull { it.item.lesson.url == url }
    var removing by remember { mutableStateOf<OfflineEntry?>(null) }
    when {
        entry == null || entry.state == OfflineState.FAILED ->
            if (model.canSaveOpenVideo()) PlainButton("Tieni offline", ready) { model.askOffline() }
        entry.state == OfflineState.READY -> PlainButton("Salvato") { removing = entry }
        else -> PlainButton(if (entry.total > 0) "Scarico ${entry.percent}%" else "In attesa") { removing = entry }
    }
    removing?.let { RemoveSavedDialog(model, it) { removing = null } }
}

private fun subtitleName(subtitles: SubtitlesStream): String =
    subtitles.name?.takeIf { it.isNotBlank() } ?: subtitles.displayLanguageName ?: subtitles.languageTag

@Composable
fun <T> Choice(
    label: String, options: List<T>, name: (T) -> String, enabled: Boolean = true, onChoose: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        PlainButton(label, enabled) { expanded = true }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(name(option)) }, onClick = {
                    expanded = false
                    onChoose(option)
                })
            }
        }
    }
}

@Composable
private fun Transcript(model: MainViewModel, modifier: Modifier) {
    val list = rememberLazyListState()
    var following by remember { mutableStateOf(true) }
    val current by remember { derivedStateOf { model.currentCue } }

    // Chi scorre a mano sta leggendo: la lista smette di seguire il video finché non lo si chiede.
    LaunchedEffect(list) {
        list.interactionSource.interactions.collect { if (it is DragInteraction.Start) following = false }
    }
    LaunchedEffect(current, following, model.cues) {
        if (following && current in model.cues.indices) list.animateScrollToItem(maxOf(0, current - 1))
    }

    Column(modifier) {
        SpeechSearch(model) { step ->
            following = true
            model.goToHit(step)
        }
        when (model.transcriptState) {
            TranscriptState.LOADING -> if (model.loadError == null) Hint("Carico il parlato")
            TranscriptState.MISSING -> Hint("Questo video non ha sottotitoli, quindi non si può cercare nel parlato. Puoi comunque prendere appunti.")
            TranscriptState.FAILED -> Column(Modifier.padding(16.dp)) {
                Text("Il sito non ha fornito i sottotitoli.", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { model.chosenSubtitles?.let(model::chooseSubtitles) }) { Text("Riprova") }
            }
            TranscriptState.READY -> Box(Modifier.weight(1f)) {
                LazyColumn(Modifier.fillMaxSize(), state = list) {
                    itemsIndexed(model.cues) { position, cue ->
                        CueRow(cue, position == current, model.speechResult.highlights[position].orEmpty()) {
                            following = true
                            model.seek(cue.startMs)
                        }
                    }
                }
                if (!following) {
                    Button(
                        onClick = { following = true },
                        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp),
                    ) { Text("Torna al punto attuale") }
                }
            }
        }
    }
}

@Composable
private fun SpeechSearch(model: MainViewModel, onStep: (Int) -> Unit) {
    val hits = model.speechResult.hits.size
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(16.dp, 8.dp, 4.dp, 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = model.speechQuery,
            onValueChange = { model.searchSpeech(it) },
            modifier = Modifier.weight(1f),
            enabled = model.transcriptState == TranscriptState.READY,
            placeholder = { Text("Cerca nel parlato") },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
            suffix = {
                if (model.speechQuery.isNotBlank()) {
                    Text(if (hits == 0) "Nessuno" else "${model.hitIndex + 1} di $hits")
                }
            },
            singleLine = true,
        )
        IconButton(onClick = { onStep(-1) }, enabled = hits > 0) {
            Icon(painterResource(R.drawable.ic_up), "Punto precedente")
        }
        IconButton(onClick = { onStep(1) }, enabled = hits > 0) {
            Icon(painterResource(R.drawable.ic_down), "Punto successivo")
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun CueRow(cue: Cue, active: Boolean, marks: List<IntRange>, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .background(if (active) colors.primaryContainer else Color.Transparent)
            .clickable(onClickLabel = "Vai a questo punto", onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(
            formatTime(cue.startMs), Modifier.width(56.dp).padding(top = 3.dp),
            style = MaterialTheme.typography.bodySmall,
            color = if (active) colors.primary else colors.onSurfaceVariant,
        )
        Text(
            highlighted(cue.text, marks), Modifier.weight(1f), style = Reading, color = colors.onBackground,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

private fun highlighted(text: String, marks: List<IntRange>): AnnotatedString = buildAnnotatedString {
    append(text)
    marks.forEach { addStyle(SpanStyle(background = Marker, color = Ink), it.first, it.last + 1) }
}

@Composable
fun Hint(text: String) {
    Text(
        text, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
