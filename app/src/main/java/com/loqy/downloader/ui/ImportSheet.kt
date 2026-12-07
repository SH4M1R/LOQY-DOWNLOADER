package com.loqy.downloader.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loqy.downloader.AudioOption
import com.loqy.downloader.ImportState
import com.loqy.downloader.ImportedList
import com.loqy.downloader.MediaAnalyzer

/** Importar una lista de Spotify (CSV/JSON): vista previa de coincidencias antes de descargar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportSheet(
    state: ImportState?,
    onDismiss: () -> Unit,
    onChoose: (Int) -> Unit,
    onToggle: (Int) -> Unit,
    onAll: (Boolean) -> Unit,
    onDownload: (AudioOption, Boolean) -> Unit
) {
    if (state == null) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Loqy.Panel,
        contentColor = Loqy.White,
        dragHandle = { BottomSheetDefaults.DragHandle(color = Loqy.Outline) }
    ) {
        val kind = when {
            state.error != null -> 0
            state.loading -> 1
            state.choices != null -> 2
            else -> 3
        }
        AnimatedContent(
            targetState = kind,
            transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(120)) },
            label = "import"
        ) { k ->
            when (k) {
                0 -> MessageBody(state.error.orEmpty(), onDismiss)
                1 -> LoadingBody()
                2 -> ChoiceBody(state.choices.orEmpty(), onChoose)
                else -> TracksBody(state, onToggle, onAll, onDownload)
            }
        }
    }
}

@Composable
private fun LoadingBody() {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 32.dp).navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(color = Loqy.Teal, strokeWidth = 3.dp, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(14.dp))
        Text("Leyendo archivo…", color = Loqy.White, fontSize = 15.sp)
    }
}

@Composable
private fun MessageBody(message: String, onClose: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp).navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Rounded.ErrorOutline, null, tint = Loqy.Danger, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(12.dp))
        Text(message, color = Loqy.Muted, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 18.sp)
        Spacer(Modifier.height(16.dp))
        GradientButton("Cerrar", onClose)
    }
}

@Composable
private fun ChoiceBody(lists: List<ImportedList>, onChoose: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).navigationBarsPadding()) {
        Text("Elige una lista", color = Loqy.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text("El archivo trae ${lists.size} listas", color = Loqy.Muted, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
            itemsIndexed(lists) { i, l ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp))
                        .background(Loqy.Elevated.copy(alpha = 0.55f)).clickable { onChoose(i) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.LibraryMusic, null, tint = Loqy.Teal, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        l.name, color = Loqy.White, fontSize = 14.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                    Text("${l.tracks.size}", color = Loqy.Muted, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun TracksBody(
    state: ImportState,
    onToggle: (Int) -> Unit,
    onAll: (Boolean) -> Unit,
    onDownload: (AudioOption, Boolean) -> Unit
) {
    val audioOptions = remember { MediaAnalyzer.audioOptions(0) }
    var audioIdx by remember { mutableStateOf(0) }
    var numbered by remember { mutableStateOf(true) }

    val total = state.tracks.size
    val found = state.tracks.count { it.match != null }
    val selected = state.tracks.count { it.checked && it.match != null }
    val searching = state.resolved < total

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.LibraryMusic, null, tint = Loqy.Teal, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    state.name, color = Loqy.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                Text("$total canciones · $found con coincidencia", color = Loqy.Muted, fontSize = 12.sp)
            }
        }
        if (searching) {
            Spacer(Modifier.height(12.dp))
            GradientProgressBar(state.resolved / total.toFloat().coerceAtLeast(1f), Modifier.fillMaxWidth())
            Spacer(Modifier.height(4.dp))
            Text(
                "Buscando en YouTube… ${state.resolved}/$total (puedes ir revisando)",
                color = Loqy.Teal, fontSize = 11.sp
            )
        }
        Spacer(Modifier.height(12.dp))

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            audioOptions.forEachIndexed { i, o -> LoqyChip(o.title, i == audioIdx, { audioIdx = i }) }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Numerar archivos", color = Loqy.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text("Respeta el orden de la lista", color = Loqy.Muted, fontSize = 11.sp)
            }
            Switch(
                checked = numbered, onCheckedChange = { numbered = it },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Loqy.Bg, checkedTrackColor = Loqy.Teal,
                    uncheckedThumbColor = Loqy.Muted, uncheckedTrackColor = Loqy.Elevated,
                    uncheckedBorderColor = Loqy.Outline
                )
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("$selected seleccionadas", color = Loqy.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { onAll(selected < found) }) {
                Text(if (selected < found) "Todas" else "Ninguna", color = Loqy.Teal, fontSize = 13.sp)
            }
        }

        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
            itemsIndexed(state.tracks) { i, ts ->
                val m = ts.match
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = m != null) { onToggle(i) }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        if (ts.checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                        tint = if (ts.checked) Loqy.Teal else Loqy.Muted,
                        modifier = Modifier.padding(top = 2.dp).size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (ts.track.artist.isNotBlank()) "${ts.track.artist} — ${ts.track.title}" else ts.track.title,
                            color = Loqy.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        when {
                            ts.searching -> Text("Buscando…", color = Loqy.Muted, fontSize = 11.sp)
                            m == null -> Text("No se encontró en YouTube", color = Loqy.Danger, fontSize = 11.sp)
                            else -> Text(
                                (if (m.confident) "→ " else "⚠ Revisa: ") + m.title +
                                    (if (m.channel.isNotBlank()) " · ${m.channel}" else "") +
                                    (if (m.durationSec > 0) " · ${clockText(m.durationSec)}" else ""),
                                color = if (m.confident) Loqy.Soft else Loqy.Danger,
                                fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        GradientButton(
            text = if (selected == 0) "Selecciona canciones" else "Descargar $selected",
            onClick = { onDownload(audioOptions[audioIdx], numbered) },
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Rounded.FileDownload
        )
        Spacer(Modifier.height(20.dp))
    }
}
