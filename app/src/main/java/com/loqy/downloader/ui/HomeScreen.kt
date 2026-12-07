package com.loqy.downloader.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loqy.downloader.DownloadItem
import com.loqy.downloader.MainViewModel

private data class Site(val name: String, val glyph: String, val url: String)

private val sites = listOf(
    Site("YouTube", "Y", "https://m.youtube.com"),
    Site("YT Music", "M", "https://music.youtube.com"),
    Site("TikTok", "T", "https://www.tiktok.com"),
    Site("Instagram", "I", "https://www.instagram.com"),
    Site("Facebook", "F", "https://m.facebook.com"),
    Site("X", "X", "https://x.com"),
    Site("Vimeo", "V", "https://vimeo.com"),
    Site("SoundCloud", "S", "https://m.soundcloud.com"),
    Site("Dailymotion", "D", "https://www.dailymotion.com"),
    Site("Twitch", "TV", "https://m.twitch.tv")
)

@Composable
fun HomeScreen(
    vm: MainViewModel,
    downloads: List<DownloadItem>,
    onOpenFile: (DownloadItem) -> Unit,
    onSeeAll: () -> Unit
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }

    // Detecta enlaces copiados cuando la app vuelve a primer plano.
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused, vm.clipboardWatch) {
        if (focused && vm.clipboardWatch) {
            val text = runCatching {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
            }.getOrNull()
            vm.onClipboardText(text)
        }
    }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importFromUri(uri)
    }
    val focusManager = LocalFocusManager.current
    var searchFocused by remember { mutableStateOf(false) }

    fun submit(text: String = query) {
        focusManager.clearFocus()
        query = ""
        vm.submitQuery(text)
    }

    // Panel de búsqueda: historial + sugerencias en línea.
    val q = query.trim()
    val fromHistory = if (q.isEmpty()) vm.history.take(8)
    else vm.history.filter { it.contains(q, ignoreCase = true) && !it.equals(q, ignoreCase = true) }.take(4)
    val online = vm.suggestions.filter { sug -> fromHistory.none { it.equals(sug, ignoreCase = true) } }.take(6)
    val panel = fromHistory.map { Suggestion(it, true) } + online.map { Suggestion(it, false) }
    val showPanel = searchFocused && panel.isNotEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding().imePadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        // ---- Barra superior: logo + buscador
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LoqyLogo(44.dp)
                Spacer(Modifier.width(12.dp))
                TextField(
                    value = query,
                    onValueChange = { query = it; vm.onQueryChanged(it) },
                    modifier = Modifier.weight(1f).onFocusChanged { searchFocused = it.isFocused },
                    placeholder = { Text("Pega un enlace o busca…", fontSize = 14.sp) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Loqy.Muted) },
                    trailingIcon = {
                        if (query.isEmpty()) {
                            IconButton(onClick = {
                                val text = runCatching {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                                }.getOrNull().orEmpty()
                                if (text.isNotBlank()) query = text.trim()
                            }) { Icon(Icons.Rounded.ContentPaste, "Pegar", tint = Loqy.Teal) }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { query = ""; vm.onQueryChanged("") }) {
                                    Icon(Icons.Rounded.Close, "Borrar", tint = Loqy.Muted)
                                }
                                GradientCircleButton(Icons.Rounded.ArrowForward, "Ir", { submit(query) }, size = 34.dp)
                                Spacer(Modifier.width(8.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { submit(query) }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Loqy.Panel,
                        unfocusedContainerColor = Loqy.Panel,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        cursorColor = Loqy.Teal,
                        focusedTextColor = Loqy.White,
                        unfocusedTextColor = Loqy.White,
                        focusedPlaceholderColor = Loqy.Muted,
                        unfocusedPlaceholderColor = Loqy.Muted
                    )
                )
            }
        }

        if (showPanel) {
            item {
                Spacer(Modifier.height(10.dp))
                if (q.isEmpty()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Búsquedas recientes", color = Loqy.Muted, fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 4.dp)
                        )
                        TextButton(onClick = { vm.clearHistory() }) {
                            Text("Borrar todo", color = Loqy.Teal, fontSize = 12.sp)
                        }
                    }
                }
            }
            items(panel, key = { (if (it.fromHistory) "h:" else "s:") + it.text }) { sug ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .clickable { submit(sug.text) }.padding(start = 6.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (sug.fromHistory) Icons.Rounded.History else Icons.Rounded.Search, null,
                        tint = Loqy.Muted, modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Text(
                        sug.text, color = Loqy.White, fontSize = 14.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                    if (sug.fromHistory) {
                        IconButton(onClick = { vm.removeHistory(sug.text) }) {
                            Icon(Icons.Rounded.Close, "Quitar", tint = Loqy.Muted, modifier = Modifier.size(18.dp))
                        }
                    } else {
                        Spacer(Modifier.height(48.dp))
                    }
                }
            }
        } else {
        // ---- Enlace detectado en el portapapeles
        val clip = vm.clipUrl
        if (clip != null) {
            item {
                Spacer(Modifier.height(14.dp))
                ClipboardCard(
                    url = clip,
                    onDownload = { vm.analyze(clip) },
                    onDismiss = { vm.dismissClip() }
                )
            }
        }

        // ---- Sitios populares
        item {
            Spacer(Modifier.height(22.dp))
            SectionHeader("Sitios populares")
            Spacer(Modifier.height(6.dp))
        }
        items(sites.chunked(5)) { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                row.forEachIndexed { i, site ->
                    SiteTile(site, tint = if (i % 2 == 0) Loqy.Teal else Loqy.Soft,
                        modifier = Modifier.weight(1f)) { vm.openBrowser(site.url) }
                }
                repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }

        // ---- Importar lista de Spotify
        item {
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Loqy.Panel)
                    .border(1.dp, Loqy.Outline, RoundedCornerShape(16.dp))
                    .clickable { importPicker.launch(arrayOf("*/*")) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.LibraryMusic, null, tint = Loqy.Teal, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Importar lista de Spotify", color = Loqy.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Abre el CSV o JSON exportado: busco cada canción en YouTube y la bajo en MP3 con carátula.",
                        color = Loqy.Muted, fontSize = 12.sp, lineHeight = 16.sp
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Desde cualquier app usa Compartir → LOQY, o abre un sitio y toca el botón de descarga.",
                color = Loqy.Muted, fontSize = 11.sp, lineHeight = 15.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        // ---- Recientes
        if (downloads.isNotEmpty()) {
            item {
                Spacer(Modifier.height(22.dp))
                SectionHeader("Recientes", actionLabel = "Ver todas", onAction = onSeeAll)
                Spacer(Modifier.height(6.dp))
            }
            items(downloads.take(3), key = { it.id }) { entry ->
                DownloadRow(
                    item = entry,
                    onOpen = { onOpenFile(entry) },
                    onShare = {}, onCancel = { vm.cancel(entry) }, onPause = { vm.pause(entry) },
                    onRetry = { vm.retry(entry) },
                    onRemove = {}, onDeleteFile = {},
                    compact = true,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
        }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun SiteTile(site: Site, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(Loqy.Panel)
                .border(1.dp, tint.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(site.glyph, color = tint, fontSize = if (site.glyph.length > 1) 17.sp else 21.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            site.name, color = Loqy.White, fontSize = 11.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ClipboardCard(url: String, onDownload: () -> Unit, onDismiss: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Loqy.Panel)
            .border(1.dp, Loqy.Teal.copy(alpha = 0.5f), shape).padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Link, null, tint = Loqy.Teal, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("Enlace copiado", color = Loqy.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(url, color = Loqy.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        GradientButton("Descargar", onDownload, Modifier.height(38.dp))
        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Descartar", tint = Loqy.Muted) }
    }
}

private data class Suggestion(val text: String, val fromHistory: Boolean)
