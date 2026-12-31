// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.fabiocarlettiryuw.ascoltario.MainViewModel
import io.github.fabiocarlettiryuw.ascoltario.R
import io.github.fabiocarlettiryuw.ascoltario.RadioStatus
import io.github.fabiocarlettiryuw.ascoltario.core.Countries
import io.github.fabiocarlettiryuw.ascoltario.core.RadioFilter
import io.github.fabiocarlettiryuw.ascoltario.core.RadioGenre
import io.github.fabiocarlettiryuw.ascoltario.core.Station
import io.github.fabiocarlettiryuw.ascoltario.media.PlaybackService

@Composable
fun RadioScreen(model: MainViewModel) {
    val radio = model.radio
    val library by model.library.collectAsState()
    val keyboard = LocalSoftwareKeyboardController.current
    var choosingCountry by rememberSaveable { mutableStateOf(false) }
    var choosingGenre by rememberSaveable { mutableStateOf(false) }
    val saved = remember(library.stations) { library.stations.map { it.url }.toSet() }
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().background(Ink).statusBarsPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(HeaderGap),
        ) {
            HeaderTitle("Radio")
            OutlinedTextField(
                value = radio.query,
                onValueChange = { radio.changeQuery(it) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Nome, argomento o link") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                trailingIcon = {
                    if (radio.query.isNotEmpty()) {
                        IconButton(onClick = { radio.changeQuery("") }) {
                            Icon(painterResource(R.drawable.ic_close), "Cancella la ricerca")
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    keyboard?.hide()
                    radio.search()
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
                PickChip(radio.country?.let { Countries.name(it) }, "Paese") { choosingCountry = true }
                PickChip(radio.genre?.label, "Genere") { choosingGenre = true }
            }
        }
        val shown = radio.shown
        // Ogni ricerca riparte dall'inizio dell'elenco.
        key(shown) {
            LazyColumn(Modifier.fillMaxSize()) {
                if (shown == null) {
                    section("Preferite", library.stations, saved, model)
                    item { Hint("Consigliate, già provate. Per tutte le altre scegli un Paese o un genere.") }
                    model.stations.groupBy { it.group }.forEach { (group, stations) ->
                        section(group, stations, saved, model)
                    }
                } else {
                    results(shown, saved, model)
                }
            }
        }
    }
    BackHandler(radio.shown != null) { radio.closeResults() }
    if (choosingCountry) {
        PickDialog(
            "Paese", "Tutti i Paesi", Countries.all, radio.country, { Countries.name(it) }, Countries::matches,
            { choosingCountry = false },
        ) {
            choosingCountry = false
            radio.chooseCountry(it)
        }
    }
    if (choosingGenre) {
        PickDialog(
            "Genere", "Tutti i generi", RadioGenre.entries, radio.genre, { it.label },
            onDismiss = { choosingGenre = false },
        ) {
            choosingGenre = false
            radio.chooseGenre(it)
        }
    }
}

@Composable
private fun PickChip(value: String?, empty: String, onClick: () -> Unit) {
    FilterChip(
        selected = value != null,
        onClick = onClick,
        label = { Text(value ?: empty) },
        trailingIcon = {
            Icon(
                painterResource(R.drawable.ic_down), null, Modifier.size(18.dp),
                tint = if (value != null) Ink else Color.White,
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            labelColor = Color.White,
            selectedContainerColor = Marker,
            selectedLabelColor = Ink,
        ),
    )
}

private fun LazyListScope.results(shown: RadioFilter, saved: Set<String>, model: MainViewModel) {
    val radio = model.radio
    item {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(shown.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = { radio.closeResults() }) { Text("Chiudi") }
        }
    }
    rows("Risultati", radio.results, saved, model)
    item {
        Column(
            Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when {
                radio.searching || radio.loadingMore -> CircularProgressIndicator()
                radio.searchFailed -> {
                    Text("L'elenco delle radio non risponde. Controlla la rete.")
                    PlainButton("Riprova") { radio.load() }
                }
                radio.hasMore -> PlainButton("Altri risultati") { radio.loadMore() }
                radio.results.isEmpty() -> Text(
                    if (shown.country != null) "Nessuna radio trovata. Prova con un altro genere o senza il Paese."
                    else "Nessuna radio trovata. Prova con altre parole.",
                )
            }
        }
    }
}

private fun LazyListScope.section(title: String, stations: List<Station>, saved: Set<String>, model: MainViewModel) {
    if (stations.isEmpty()) return
    item(key = "titolo:$title") {
        Text(title, Modifier.padding(16.dp, 20.dp, 16.dp, 8.dp), style = MaterialTheme.typography.titleLarge)
    }
    rows(title, stations, saved, model)
}

private fun LazyListScope.rows(title: String, stations: List<Station>, saved: Set<String>, model: MainViewModel) {
    items(stations, key = { "$title:${it.url}" }) { station ->
        StationRow(
            station, station.url in saved, station.url == model.radio.current?.url,
            onPlay = { model.radio.play(station) }, onSave = { model.toggleStation(station) },
        )
    }
}

@Composable
private fun StationRow(station: Station, saved: Boolean, active: Boolean, onPlay: () -> Unit, onSave: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.background(if (active) colors.primaryContainer else colors.surface)
            .clickable(onClickLabel = "Ascolta", onClick = onPlay),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    station.name, style = MaterialTheme.typography.titleMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (station.about.isNotEmpty()) {
                    Text(station.about, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            IconButton(onClick = onSave) {
                Icon(
                    painterResource(if (saved) R.drawable.ic_star_full else R.drawable.ic_star),
                    if (saved) "Togli dalle preferite" else "Aggiungi alle preferite",
                    tint = if (saved) colors.primary else colors.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
    }
}

/** Resta visibile in tutte le schede finché una radio è scelta. */
@Composable
fun RadioBar(model: MainViewModel) {
    val radio = model.radio
    val station = radio.current ?: return
    val sleepAt by PlaybackService.sleepAt.collectAsState()
    var noting by remember { mutableStateOf(false) }
    val active = radio.status == RadioStatus.PLAYING || radio.status == RadioStatus.LOADING
    Column(Modifier.fillMaxWidth().background(Ink)) {
        Row(Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    station.name, style = MaterialTheme.typography.titleMedium, color = Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when (radio.status) {
                        RadioStatus.LOADING -> "Mi collego"
                        RadioStatus.FAILED -> "La radio non risponde"
                        RadioStatus.STOPPED -> "Ferma"
                        RadioStatus.PLAYING -> radio.onAir.ifEmpty { "In diretta" }
                    },
                    style = MaterialTheme.typography.bodySmall, color = Color(0xFFD5DBE6),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = { radio.close() }) {
                Icon(painterResource(R.drawable.ic_close), "Chiudi la radio", tint = Color.White)
            }
        }
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                .horizontalScroll(rememberScrollState()).padding(16.dp, 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = { if (active) radio.stop() else radio.play(station) }) {
                Text(if (active) "Ferma" else "Ascolta")
            }
            PlainButton("Annota") { noting = true }
            Choice(
                if (sleepAt == null) "Spegni tra" else "Spegnimento attivo", listOf(15, 30, 60, 90, 0),
                { if (it == 0) "Non spegnere" else "$it minuti" }, enabled = active,
            ) { radio.sleepAfter(it) }
        }
    }
    if (noting) {
        RadioNoteDialog(station.name, radio.onAir, { noting = false }) { text ->
            model.addRadioNote(station, text)
            noting = false
        }
    }
}
