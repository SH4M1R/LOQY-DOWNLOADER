package com.loqy.downloader.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loqy.downloader.DownloadItem
import com.loqy.downloader.DownloadStatus
import com.loqy.downloader.LinkGuard

private enum class DownloadFilter(val label: String) {
    ALL("Todo"), ACTIVE("En curso"), VIDEO("Video"), AUDIO("Audio")
}

private enum class SortOrder(val label: String) {
    DATE("Más recientes"), NAME("Nombre (A–Z)"), SIZE("Tamaño (mayor)")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadsScreen(
    downloads: List<DownloadItem>,
    onOpen: (DownloadItem) -> Unit,
    onShare: (DownloadItem) -> Unit,
    onShareMany: (List<DownloadItem>) -> Unit,
    onCancel: (DownloadItem) -> Unit,
    onPause: (DownloadItem) -> Unit,
    onRetry: (DownloadItem) -> Unit,
    onRemove: (DownloadItem) -> Unit,
    onDeleteFile: (DownloadItem) -> Unit,
    onDeleteMany: (List<DownloadItem>) -> Unit,
    onClearHistory: () -> Unit,
    onGoHome: () -> Unit
) {
    var filterName by rememberSaveable { mutableStateOf(DownloadFilter.ALL.name) }
    var sortName by rememberSaveable { mutableStateOf(SortOrder.DATE.name) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var confirmDelete by remember { mutableStateOf(false) }

    val filter = DownloadFilter.valueOf(filterName)
    val sort = SortOrder.valueOf(sortName)
    val selecting = selected.isNotEmpty()

    val byFilter = when (filter) {
        DownloadFilter.ALL -> downloads
        DownloadFilter.ACTIVE -> downloads.filter { it.status.isActive || it.status == DownloadStatus.PAUSED }
        DownloadFilter.VIDEO -> downloads.filter { !it.audio }
        DownloadFilter.AUDIO -> downloads.filter { it.audio }
    }
    val q = query.trim()
    val bySearch = if (q.isEmpty()) byFilter else byFilter.filter {
        it.title.contains(q, ignoreCase = true) || it.uploader.contains(q, ignoreCase = true) ||
            LinkGuard.siteLabel(it.url).contains(q, ignoreCase = true)
    }
    val secondary: Comparator<DownloadItem> = when (sort) {
        SortOrder.DATE -> compareByDescending<DownloadItem> { it.createdAt }
        SortOrder.NAME -> compareBy<DownloadItem> { it.title.lowercase() }
        SortOrder.SIZE -> compareByDescending<DownloadItem> { it.sizeBytes }
    }
    // Las descargas activas siempre arriba.
    val visible = bySearch.sortedWith(compareByDescending<DownloadItem> { it.status.isActive }.then(secondary))
    val selectedItems = downloads.filter { it.id in selected }

    BackHandler(enabled = selecting) { selected = emptySet() }
    BackHandler(enabled = searching && !selecting) { searching = false; query = "" }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        // ---- Barra superior
        if (selecting) {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { selected = emptySet() }) {
                    Icon(Icons.Rounded.Close, "Cancelar selección", tint = Loqy.White)
                }
                Text(
                    "${selected.size} seleccionada" + if (selected.size == 1) "" else "s",
                    color = Loqy.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { selected = visible.map { it.id }.toSet() }) {
                    Icon(Icons.Rounded.SelectAll, "Seleccionar todo", tint = Loqy.Teal)
                }
                IconButton(onClick = { onShareMany(selectedItems); selected = emptySet() }) {
                    Icon(Icons.Rounded.Share, "Compartir", tint = Loqy.Teal)
                }
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Rounded.DeleteOutline, "Eliminar", tint = Loqy.Danger)
                }
            }
        } else if (searching) {
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextField(
                    value = query, onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Buscar en descargas", fontSize = 14.sp) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Loqy.Muted) },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Loqy.Panel, unfocusedContainerColor = Loqy.Panel,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        cursorColor = Loqy.Teal, focusedTextColor = Loqy.White, unfocusedTextColor = Loqy.White,
                        focusedPlaceholderColor = Loqy.Muted, unfocusedPlaceholderColor = Loqy.Muted
                    )
                )
                TextButton(onClick = { searching = false; query = "" }) {
                    Text("Cerrar", color = Loqy.Teal, fontSize = 13.sp)
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Descargas", color = Loqy.White, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { searching = true }) {
                    Icon(Icons.Rounded.Search, "Buscar", tint = Loqy.White)
                }
                Box {
                    IconButton(onClick = { sortMenu = true }) {
                        Icon(Icons.Rounded.SwapVert, "Ordenar", tint = Loqy.White)
                    }
                    DropdownMenu(
                        expanded = sortMenu, onDismissRequest = { sortMenu = false },
                        modifier = Modifier.background(Loqy.Elevated)
                    ) {
                        SortOrder.entries.forEach { o ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        o.label,
                                        color = if (o == sort) Loqy.Teal else Loqy.White,
                                        fontWeight = if (o == sort) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = { sortName = o.name; sortMenu = false }
                            )
                        }
                    }
                }
                if (downloads.any { !it.status.isActive }) {
                    IconButton(onClick = onClearHistory) {
                        Icon(Icons.Rounded.DeleteOutline, "Limpiar historial", tint = Loqy.Muted)
                    }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DownloadFilter.entries.forEach { f ->
                LoqyChip(f.label, selected = f == filter, onClick = { filterName = f.name })
            }
        }

        if (visible.isEmpty()) {
            EmptyDownloads(
                noResults = downloads.isNotEmpty(),
                searching = q.isNotEmpty(),
                onGoHome = onGoHome
            )
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(visible, key = { it.id }) { entry ->
                    DownloadRow(
                        item = entry,
                        onOpen = { onOpen(entry) },
                        onShare = { onShare(entry) },
                        onCancel = { onCancel(entry) },
                        onPause = { onPause(entry) },
                        onRetry = { onRetry(entry) },
                        onRemove = { onRemove(entry) },
                        onDeleteFile = { onDeleteFile(entry) },
                        selectionMode = selecting,
                        selected = entry.id in selected,
                        onToggleSelect = {
                            selected = if (entry.id in selected) selected - entry.id else selected + entry.id
                        },
                        onLongPress = { if (!selecting) selected = setOf(entry.id) }
                    )
                }
            }
        }
    }

    if (confirmDelete) {
        val n = selectedItems.size
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Loqy.Panel,
            title = { Text("Eliminar $n elemento" + if (n == 1) "" else "s", color = Loqy.White) },
            text = {
                Text(
                    "Se borrarán del teléfono los archivos terminados y se cancelarán las descargas en curso. " +
                        "Esta acción no se puede deshacer.",
                    color = Loqy.Muted
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteMany(selectedItems)
                    selected = emptySet()
                    confirmDelete = false
                }) { Text("Eliminar", color = Loqy.Danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancelar", color = Loqy.Muted) }
            }
        )
    }
}

@Composable
private fun EmptyDownloads(noResults: Boolean, searching: Boolean, onGoHome: () -> Unit) {
    // Pulso suave del icono para que el estado vacío no se sienta estático.
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0.94f, targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Reverse),
        label = "scale"
    )
    Column(
        Modifier.fillMaxSize().padding(bottom = 80.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            if (searching) Icons.Rounded.Search else Icons.Rounded.CloudDownload, null,
            Modifier.size(64.dp).scale(pulse), tint = Loqy.Teal
        )
        Spacer(Modifier.height(14.dp))
        Text(
            when {
                searching -> "Sin resultados"
                noResults -> "Nada en esta categoría"
                else -> "Aún no hay descargas"
            },
            color = Loqy.White, fontWeight = FontWeight.Bold, fontSize = 16.sp
        )
        Spacer(Modifier.height(6.dp))
        Text(
            if (searching) "Prueba con otro título o sitio" else "Tus videos y audios aparecerán aquí",
            color = Loqy.Muted, fontSize = 13.sp, textAlign = TextAlign.Center
        )
        if (!noResults && !searching) {
            Spacer(Modifier.height(20.dp))
            GradientButton("Nueva descarga", onGoHome)
        }
    }
}

/** Fila de descarga reutilizada en Inicio (compact) y en Descargas. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadRow(
    item: DownloadItem,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onCancel: () -> Unit,
    onPause: () -> Unit = {},
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    onDeleteFile: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onLongPress: () -> Unit = {}
) {
    val done = item.status == DownloadStatus.COMPLETED
    val active = item.status.isActive
    val paused = item.status == DownloadStatus.PAUSED
    var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)

    Row(
        modifier.fillMaxWidth().clip(shape).background(Loqy.Panel)
            .border(1.dp, if (selected) Loqy.Teal else Color.Transparent, shape)
            .combinedClickable(
                onClick = {
                    if (selectionMode) onToggleSelect() else if (done) onOpen()
                },
                onLongClick = onLongPress
            ).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selectionMode) {
            Icon(
                if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                tint = if (selected) Loqy.Teal else Loqy.Muted, modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(10.dp))
        }
        Thumb(item.thumbnail, item.audio, item.durationSec, Modifier.width(104.dp).height(64.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title, color = Loqy.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 17.sp
            )
            Spacer(Modifier.height(3.dp))
            val meta = listOf(item.quality, formatSize(item.sizeBytes), LinkGuard.siteLabel(item.url))
                .filter { it.isNotBlank() }.joinToString(" · ")
            Text(meta, color = Loqy.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)

            if (active || paused) {
                Spacer(Modifier.height(8.dp))
                val determinate = (item.status == DownloadStatus.DOWNLOADING && item.progress > 0) ||
                    (paused && item.progress > 0)
                GradientProgressBar(
                    progress = if (determinate) item.progress / 100f else null,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                Row {
                    Text(
                        item.status.label,
                        color = if (paused) Loqy.Muted else Loqy.Teal, fontSize = 11.sp
                    )
                    Spacer(Modifier.weight(1f))
                    if (determinate) {
                        Text("${item.progress}%", color = Loqy.White, fontSize = 11.sp)
                    }
                }
            } else if (!done) {
                Spacer(Modifier.height(4.dp))
                Text(
                    item.error ?: item.status.label,
                    color = if (item.status == DownloadStatus.ERROR) Loqy.Danger else Loqy.Muted,
                    fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (!selectionMode) {
            when {
                active || paused -> Column {
                    IconButton(onClick = if (paused) onRetry else onPause, modifier = Modifier.size(38.dp)) {
                        Icon(
                            if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            if (paused) "Reanudar" else "Pausar",
                            tint = Loqy.Teal, modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(onClick = onCancel, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.Close, "Cancelar", tint = Loqy.Muted, modifier = Modifier.size(20.dp))
                    }
                }
                done && compact -> IconButton(onClick = onOpen) {
                    Icon(Icons.Rounded.PlayArrow, "Abrir", tint = Loqy.Teal)
                }
                done -> Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Rounded.MoreVert, "Más opciones", tint = Loqy.Muted)
                    }
                    DropdownMenu(
                        expanded = menu, onDismissRequest = { menu = false },
                        modifier = Modifier.background(Loqy.Elevated)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Reproducir", color = Loqy.White) },
                            leadingIcon = { Icon(Icons.Rounded.PlayArrow, null, tint = Loqy.Teal) },
                            onClick = { menu = false; onOpen() }
                        )
                        DropdownMenuItem(
                            text = { Text("Compartir", color = Loqy.White) },
                            leadingIcon = { Icon(Icons.Rounded.Share, null, tint = Loqy.Teal) },
                            onClick = { menu = false; onShare() }
                        )
                        DropdownMenuItem(
                            text = { Text("Quitar del historial", color = Loqy.White) },
                            leadingIcon = { Icon(Icons.Rounded.Close, null, tint = Loqy.Muted) },
                            onClick = { menu = false; onRemove() }
                        )
                        DropdownMenuItem(
                            text = { Text("Eliminar archivo", color = Loqy.Danger) },
                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = Loqy.Danger) },
                            onClick = { menu = false; onDeleteFile() }
                        )
                    }
                }
                else -> Column {
                    IconButton(onClick = onRetry) {
                        Icon(
                            if (item.status.isResumable) Icons.Rounded.PlayArrow else Icons.Rounded.Replay,
                            if (item.status.isResumable) "Reanudar" else "Reintentar", tint = Loqy.Teal
                        )
                    }
                    if (!compact) {
                        IconButton(onClick = onRemove) {
                            Icon(Icons.Rounded.Close, "Quitar", tint = Loqy.Muted)
                        }
                    }
                }
            }
        }
    }
}
