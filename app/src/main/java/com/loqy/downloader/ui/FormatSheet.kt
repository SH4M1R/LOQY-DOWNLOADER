package com.loqy.downloader.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loqy.downloader.AnalysisState
import com.loqy.downloader.AudioOption
import com.loqy.downloader.LinkGuard
import com.loqy.downloader.MediaAnalyzer
import com.loqy.downloader.MediaInfo
import com.loqy.downloader.PlaylistEntry
import com.loqy.downloader.PlaylistInfo
import com.loqy.downloader.TrimRange
import com.loqy.downloader.VideoOption

/** Hoja inferior estilo SnapTube: miniatura + lista de formatos con tamaño. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormatSheet(
    state: AnalysisState,
    onDismiss: () -> Unit,
    onRetry: (String) -> Unit,
    onVideo: (MediaInfo, VideoOption, TrimRange?) -> Unit,
    onAudio: (MediaInfo, AudioOption, TrimRange?) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onDownloadPlaylist: (PlaylistInfo, List<PlaylistEntry>, Boolean, VideoOption, AudioOption, Boolean) -> Unit
) {
    if (state is AnalysisState.Hidden) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Loqy.Panel,
        contentColor = Loqy.White,
        dragHandle = { BottomSheetDefaults.DragHandle(color = Loqy.Outline) }
    ) {
        // Transición suave entre analizando → resultado / error (la altura también se anima).
        AnimatedContent(
            targetState = state,
            contentKey = { it::class },
            transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(120)) },
            label = "sheet"
        ) { s ->
            when (s) {
                is AnalysisState.Loading -> LoadingBody(s.url, onDismiss)
                is AnalysisState.Failed -> FailedBody(s, onRetry, onDismiss)
                is AnalysisState.Ready -> ReadyBody(s.info, onVideo, onAudio, onOpenPlaylist)
                is AnalysisState.PlaylistReady -> PlaylistBody(s.info, onDownloadPlaylist)
                AnalysisState.Hidden -> Unit
            }
        }
    }
}

@Composable
private fun LoadingBody(url: String, onCancel: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp).navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(color = Loqy.Teal, strokeWidth = 3.dp, modifier = Modifier.size(42.dp))
        Spacer(Modifier.height(18.dp))
        Text("Analizando enlace…", color = Loqy.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(LinkGuard.siteLabel(url), color = Loqy.Muted, fontSize = 12.sp)
        Spacer(Modifier.height(14.dp))
        TextButton(onClick = onCancel) { Text("Cancelar", color = Loqy.Muted) }
    }
}

@Composable
private fun FailedBody(state: AnalysisState.Failed, onRetry: (String) -> Unit, onClose: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp).navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Rounded.ErrorOutline, null, tint = Loqy.Danger, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(14.dp))
        Text("No se pudo analizar", color = Loqy.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(state.message, color = Loqy.Muted, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 18.sp)
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("Cerrar", color = Loqy.Muted) }
            GradientButton("Reintentar", { onRetry(state.url) })
        }
    }
}

// ------------------------------------------------------------------ un video

@Composable
private fun ReadyBody(
    info: MediaInfo,
    onVideo: (MediaInfo, VideoOption, TrimRange?) -> Unit,
    onAudio: (MediaInfo, AudioOption, TrimRange?) -> Unit,
    onOpenPlaylist: (String) -> Unit
) {
    var audioTab by remember { mutableStateOf(LinkGuard.isMusicSite(info.url)) }
    var trimOn by remember { mutableStateOf(false) }
    var startText by remember { mutableStateOf("0:00") }
    var endText by remember { mutableStateOf(clockText(info.durationSec.toInt())) }
    var trimError by remember { mutableStateOf<String?>(null) }

    /** Devuelve (válido, recorte). Si el recorte está activo pero mal escrito, no se descarga. */
    fun validate(): Pair<Boolean, TrimRange?> {
        if (!trimOn) return true to null
        val s = parseClock(startText)
        val e = parseClock(endText)
        val total = info.durationSec.toInt()
        return when {
            s == null || e == null -> { trimError = "Usa el formato mm:ss (por ejemplo 1:20)"; false to null }
            e <= s -> { trimError = "El final debe ser mayor que el inicio"; false to null }
            total > 0 && e > total -> { trimError = "El final supera la duración (${clockText(total)})"; false to null }
            else -> { trimError = null; true to TrimRange(s, e) }
        }
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).navigationBarsPadding()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(info.thumbnail, false, info.durationSec, Modifier.width(128.dp).height(76.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    info.title, color = Loqy.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 3, overflow = TextOverflow.Ellipsis, lineHeight = 19.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    listOf(info.uploader, info.site).filter { it.isNotBlank() }.joinToString(" · "),
                    color = Loqy.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Este video pertenece a una lista
        val playlistUrl = info.playlistUrl
        if (playlistUrl != null) {
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Loqy.Elevated)
                    .clickable { onOpenPlaylist(playlistUrl) }.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.VideoLibrary, null, tint = Loqy.Teal, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    "Este video está en una lista", color = Loqy.White, fontSize = 13.sp,
                    modifier = Modifier.weight(1f)
                )
                Text("Ver lista completa", color = Loqy.Teal, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(16.dp))

        // Selector Video / Audio
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Loqy.Bg).padding(4.dp)
        ) {
            ModeTab("Video", Icons.Rounded.Movie, !audioTab, Modifier.weight(1f)) { audioTab = false }
            ModeTab("Audio", Icons.Rounded.Headphones, audioTab, Modifier.weight(1f)) { audioTab = true }
        }
        Spacer(Modifier.height(10.dp))

        // Recorte
        Row(
            Modifier.fillMaxWidth().padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.ContentCut, null, tint = if (trimOn) Loqy.Teal else Loqy.Muted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Recortar fragmento", color = Loqy.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text("Descarga sólo una parte", color = Loqy.Muted, fontSize = 11.sp)
            }
            Switch(
                checked = trimOn, onCheckedChange = { trimOn = it; trimError = null },
                colors = loqySwitchColors()
            )
        }
        AnimatedVisibility(visible = trimOn) {
            Column {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TimeField("Inicio", startText, { startText = it; trimError = null }, Modifier.weight(1f))
                    TimeField("Fin", endText, { endText = it; trimError = null }, Modifier.weight(1f))
                }
                trimError?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = Loqy.Danger, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        if (!audioTab) {
            info.videoOptions.forEachIndexed { i, opt ->
                OptionRow(
                    badge = opt.label, title = opt.detail,
                    size = formatSize(opt.sizeBytes).let { if (it.isEmpty()) "" else "≈ $it" },
                    onClick = { val (ok, trim) = validate(); if (ok) onVideo(info, opt, trim) },
                    modifier = Modifier.appear(i)
                )
            }
        } else {
            info.audioOptions.forEachIndexed { i, opt ->
                OptionRow(
                    badge = opt.format.uppercase(), title = opt.title, subtitle = opt.detail,
                    size = formatSize(opt.sizeBytes).let { if (it.isEmpty()) "" else "≈ $it" },
                    onClick = { val (ok, trim) = validate(); if (ok) onAudio(info, opt, trim) },
                    modifier = Modifier.appear(i)
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "El MP3 incluye carátula, título y artista.",
                color = Loqy.Muted, fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp)
            )
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun TimeField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier) {
    TextField(
        value = value, onValueChange = onChange, modifier = modifier,
        label = { Text(label, fontSize = 12.sp) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Loqy.Elevated, unfocusedContainerColor = Loqy.Elevated,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            cursorColor = Loqy.Teal, focusedTextColor = Loqy.White, unfocusedTextColor = Loqy.White,
            focusedLabelColor = Loqy.Teal, unfocusedLabelColor = Loqy.Muted
        )
    )
}

// -------------------------------------------------------------------- listas

@Composable
private fun PlaylistBody(
    info: PlaylistInfo,
    onDownload: (PlaylistInfo, List<PlaylistEntry>, Boolean, VideoOption, AudioOption, Boolean) -> Unit
) {
    val videoPresets = remember { MediaAnalyzer.videoPresets() }
    val audioPresets = remember { MediaAnalyzer.audioOptions(0) }
    var audioTab by remember { mutableStateOf(LinkGuard.isMusicSite(info.url)) }
    var videoIdx by remember { mutableStateOf(2) }   // 720p
    var audioIdx by remember { mutableStateOf(0) }   // MP3 320
    var numbered by remember { mutableStateOf(true) }
    val checks = remember(info) { mutableStateListOf<Boolean>().apply { repeat(info.entries.size) { add(true) } } }
    val count = checks.count { it }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.VideoLibrary, null, tint = Loqy.Teal, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    info.title, color = Loqy.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                Text(
                    listOf("${info.entries.size} videos", info.uploader).filter { it.isNotBlank() }.joinToString(" · "),
                    color = Loqy.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(14.dp))

        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Loqy.Bg).padding(4.dp)) {
            ModeTab("Video", Icons.Rounded.Movie, !audioTab, Modifier.weight(1f)) { audioTab = false }
            ModeTab("Audio", Icons.Rounded.Headphones, audioTab, Modifier.weight(1f)) { audioTab = true }
        }
        Spacer(Modifier.height(10.dp))

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!audioTab) {
                videoPresets.forEachIndexed { i, o -> LoqyChip(o.label, i == videoIdx, { videoIdx = i }) }
            } else {
                audioPresets.forEachIndexed { i, o -> LoqyChip(o.title, i == audioIdx, { audioIdx = i }) }
            }
        }
        Spacer(Modifier.height(6.dp))

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Numerar archivos", color = Loqy.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text("01 - Título, 02 - Título…", color = Loqy.Muted, fontSize = 11.sp)
            }
            Switch(checked = numbered, onCheckedChange = { numbered = it }, colors = loqySwitchColors())
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "$count de ${checks.size} seleccionados", color = Loqy.Muted, fontSize = 12.sp,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { val all = count < checks.size; for (i in checks.indices) checks[i] = all }) {
                Text(if (count < checks.size) "Todos" else "Ninguno", color = Loqy.Teal, fontSize = 13.sp)
            }
        }

        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
            itemsIndexed(info.entries) { i, e ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .clickable { checks[i] = !checks[i] }.padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (checks[i]) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                        tint = if (checks[i]) Loqy.Teal else Loqy.Muted, modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Thumb(e.thumbnail, false, e.durationSec, Modifier.width(76.dp).height(46.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "${e.index}. ${e.title}", color = Loqy.White, fontSize = 12.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        GradientButton(
            text = if (count == 0) "Selecciona videos" else "Descargar $count",
            onClick = {
                val chosen = info.entries.filterIndexed { i, _ -> checks[i] }
                onDownload(info, chosen, audioTab, videoPresets[videoIdx], audioPresets[audioIdx], numbered)
            },
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Rounded.FileDownload
        )
        Spacer(Modifier.height(20.dp))
    }
}

// ------------------------------------------------------------------- piezas

@Composable
private fun loqySwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = Loqy.Bg, checkedTrackColor = Loqy.Teal,
    uncheckedThumbColor = Loqy.Muted, uncheckedTrackColor = Loqy.Elevated,
    uncheckedBorderColor = Loqy.Outline
)

@Composable
private fun ModeTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier.clip(RoundedCornerShape(11.dp))
            .background(if (selected) Loqy.Elevated else Color.Transparent)
            .clickable(onClick = onClick).padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = if (selected) Loqy.Teal else Loqy.Muted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                color = if (selected) Loqy.White else Loqy.Muted
            )
        }
    }
}

@Composable
private fun OptionRow(
    badge: String,
    title: String,
    size: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    Row(
        modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp))
            .background(Loqy.Elevated.copy(alpha = 0.55f)).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.width(62.dp).clip(RoundedCornerShape(10.dp)).background(Loqy.Bg).padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(badge, color = Loqy.Teal, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Loqy.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(subtitle, color = Loqy.Muted, fontSize = 11.sp)
            }
        }
        if (size.isNotEmpty()) {
            Text(size, color = Loqy.Muted, fontSize = 12.sp)
            Spacer(Modifier.width(10.dp))
        }
        GradientCircleButton(Icons.Rounded.FileDownload, "Descargar", onClick, size = 38.dp)
    }
}
