// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.fabiocarlettiryuw.ascoltario.R

/** Distanza tra gli elementi della testata: la mascotte la attraversa. */
val HeaderGap = 12.dp

/** Testata delle schede senza ricerca: la mascotte spunta dal bordo inferiore. */
@Composable
fun PlainHeader(text: String) {
    Box(
        Modifier.fillMaxWidth().background(Ink).statusBarsPadding()
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = HeaderGap),
    ) { HeaderTitle(text) }
}

/** Titolo con la mascotte, che scende di [HeaderGap] fino a toccare ciò che sta sotto. */
@Composable
fun HeaderTitle(text: String) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val narrow = maxWidth < 380.dp
        val width = if (narrow) 62.dp else 78.dp
        val style = MaterialTheme.typography.headlineMedium
        Text(
            text, Modifier.padding(end = width + 10.dp), color = Color.White,
            style = if (narrow) style.copy(fontSize = 24.sp) else style,
        )
        // Non conta nell'altezza della testata: sporge sopra il titolo.
        Image(
            painterResource(R.drawable.quaderno), null,
            Modifier.matchParentSize().wrapContentSize(Alignment.BottomEnd, unbounded = true)
                .offset(x = (-10).dp, y = HeaderGap).size(width, width * (60f / 78f)),
        )
    }
}
