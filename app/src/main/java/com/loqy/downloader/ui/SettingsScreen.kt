package com.loqy.downloader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loqy.downloader.MainViewModel

@Composable
fun SettingsScreen(vm: MainViewModel) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text("Ajustes", color = Loqy.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(18.dp))

        Group("Al compartir un enlace") {
            SettingChoice(
                Icons.Rounded.Share, "Acción", "Qué hace LOQY cuando le compartes un enlace",
                options = listOf("ask" to "Preguntar", "video" to "Video", "audio" to "Audio"),
                selected = vm.shareMode, onSelect = { vm.changeShareMode(it) }
            )
            SettingChoice(
                Icons.Rounded.Movie, "Calidad de video rápida", "Se usa en la descarga directa",
                options = listOf("0" to "Mejor", "1080" to "1080p", "720" to "720p", "480" to "480p", "360" to "360p"),
                selected = vm.quickHeight.toString(), onSelect = { vm.changeQuickHeight(it.toInt()) }
            )
            SettingChoice(
                Icons.Rounded.AudioFile, "Calidad de audio rápida", "Se usa en la descarga directa",
                options = listOf("mp3_320" to "MP3 320", "mp3_128" to "MP3 128", "m4a" to "M4A"),
                selected = vm.quickAudio, onSelect = { vm.changeQuickAudio(it) }
            )
            SettingRow(
                Icons.Rounded.Widgets, "Widget en la pantalla de inicio",
                "Mantén pulsado el escritorio → Widgets → LOQY. Lee el enlace copiado y lo descarga (o abre el selector, según la acción de arriba)."
            ) {}
        }

        Spacer(Modifier.height(16.dp))
        Group("Descargas") {
            SettingRow(Icons.Rounded.Speed, "Descargas simultáneas", "Cuántas se descargan a la vez") {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..3).forEach { n ->
                        LoqyChip("$n", selected = vm.maxParallel == n, onClick = { vm.changeMaxParallel(n) })
                    }
                }
            }
            SettingRow(Icons.Rounded.ContentPaste, "Detectar enlaces copiados", "Muestra un aviso en Inicio") {
                LoqySwitch(vm.clipboardWatch) { vm.changeClipboardWatch(it) }
            }
            SettingRow(
                Icons.Rounded.FolderOpen, "Carpetas de guardado",
                "Videos: Películas/LOQY\nAudio: Música/LOQY"
            ) {}
        }

        Spacer(Modifier.height(16.dp))
        Group("Búsqueda") {
            SettingRow(
                Icons.Rounded.Search, "Sugerencias en línea",
                "Envía lo que escribes a Google/YouTube para sugerirte búsquedas. Desactívalo para que todo quede en el teléfono."
            ) {
                LoqySwitch(vm.onlineSuggestions) { vm.changeOnlineSuggestions(it) }
            }
        }

        Spacer(Modifier.height(16.dp))
        Group("Motor de descarga") {
            SettingRow(
                Icons.Rounded.Update, "Actualizar yt-dlp",
                "Versión: ${vm.engineVersion}\nSi un sitio deja de funcionar, actualiza aquí."
            ) {
                if (vm.engineBusy) {
                    CircularProgressIndicator(
                        color = Loqy.Teal, strokeWidth = 2.dp, modifier = Modifier.size(24.dp)
                    )
                } else {
                    GradientButton("Actualizar", { vm.updateEngine() }, Modifier.height(38.dp))
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Group("Acerca de") {
            SettingRow(
                Icons.Rounded.Gavel, "Uso personal",
                "Sin cuentas, anuncios ni analíticas. Descarga sólo contenido propio, libre o para el que tengas permiso. No se admiten contenidos privados ni con DRM."
            ) {}
        }
        Spacer(Modifier.height(24.dp))
        Text(
            "LOQY Downloader · v1.3.0", color = Loqy.Muted, fontSize = 11.sp,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Text(title.uppercase(), color = Loqy.Teal, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
    Spacer(Modifier.height(8.dp))
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Loqy.Panel)
    ) { content() }
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailing: @Composable () -> Unit
) {
    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Loqy.Soft, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Loqy.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = Loqy.Muted, fontSize = 12.sp, lineHeight = 17.sp)
        }
        Spacer(Modifier.width(10.dp))
        trailing()
    }
}

/** Título + fila de opciones desplazable (para listas de chips que no caben al lado del texto). */
@Composable
private fun SettingChoice(
    icon: ImageVector,
    title: String,
    subtitle: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Loqy.Soft, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(14.dp))
            Column {
                Text(title, color = Loqy.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = Loqy.Muted, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (key, label) ->
                LoqyChip(label, selected = key == selected, onClick = { onSelect(key) })
            }
        }
    }
}

@Composable
private fun LoqySwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    Switch(
        checked = checked, onCheckedChange = onChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Loqy.Bg, checkedTrackColor = Loqy.Teal,
            uncheckedThumbColor = Loqy.Muted, uncheckedTrackColor = Loqy.Elevated,
            uncheckedBorderColor = Loqy.Outline
        )
    )
}
