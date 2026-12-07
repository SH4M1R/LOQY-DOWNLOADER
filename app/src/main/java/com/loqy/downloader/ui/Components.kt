package com.loqy.downloader.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.fillMaxHeight
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.loqy.downloader.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

fun formatDuration(sec: Long): String {
    if (sec <= 0) return ""
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun formatSize(bytes: Long): String {
    if (bytes <= 0) return ""
    val mb = bytes / 1048576.0
    return when {
        mb >= 1024 -> "%.1f GB".format(mb / 1024)
        mb >= 10 -> "%.0f MB".format(mb)
        else -> "%.1f MB".format(mb)
    }
}

@Composable
fun LoqyLogo(size: Dp = 40.dp) {
    Image(
        painter = painterResource(R.drawable.loqy_logo),
        contentDescription = "LOQY",
        modifier = Modifier.size(size).clip(CircleShape)
    )
}

@Composable
fun GradientCircleButton(
    icon: ImageVector,
    description: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    Box(
        modifier.size(size).clip(CircleShape).background(Loqy.AccentDiagonal).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, description, tint = Loqy.Bg, modifier = Modifier.size(size * 0.55f))
    }
}

@Composable
fun GradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    Box(
        modifier.height(46.dp).clip(RoundedCornerShape(23.dp)).background(Loqy.Accent)
            .clickable(onClick = onClick).padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, tint = Loqy.Bg, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, color = Loqy.Bg, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
    }
}

@Composable
fun LoqyChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier.clip(shape)
            .background(if (selected) Loqy.Teal else Loqy.Panel)
            .border(1.dp, if (selected) Loqy.Teal else Loqy.Outline, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) Loqy.Bg else Loqy.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title, color = Loqy.White, fontSize = 17.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) { Text(actionLabel, color = Loqy.Teal, fontSize = 13.sp) }
        }
    }
}

/** Miniatura con insignia de duración. Si no hay imagen, muestra un icono. */
@Composable
fun Thumb(url: String?, audio: Boolean, durationSec: Long, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(Loqy.Elevated),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (audio) Icons.Rounded.Headphones else Icons.Rounded.Movie, null,
            tint = if (audio) Loqy.Soft else Loqy.Teal, modifier = Modifier.size(26.dp)
        )
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url, contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        }
        val d = formatDuration(durationSec)
        if (d.isNotEmpty()) {
            Box(
                Modifier.align(Alignment.BottomEnd).padding(4.dp)
                    .clip(RoundedCornerShape(6.dp)).background(Color(0xCC000000))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(d, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

/** "1:20", "01:20" o "1:02:03" → segundos. null si el formato no es válido. */
fun parseClock(text: String): Int? {
    val parts = text.trim().split(":")
    if (parts.isEmpty() || parts.size > 3) return null
    var total = 0
    for (p in parts) {
        val n = p.trim().toIntOrNull() ?: return null
        if (n < 0) return null
        total = total * 60 + n
    }
    return total
}

fun clockText(sec: Int): String = formatDuration(sec.toLong()).ifEmpty { "0:00" }

/** Entrada suave: aparece con fundido y subiendo ligeramente, escalonada por [index]. */
@Composable
fun Modifier.appear(index: Int): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index * 45L)
        progress.animateTo(1f, tween(300))
    }
    return this.graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 28f
    }
}

/**
 * Barra de progreso con degradado teal. [progress] entre 0 y 1;
 * null = indeterminada (segmento que se desplaza).
 */
@Composable
fun GradientProgressBar(progress: Float?, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    if (progress != null) {
        val animated by animateFloatAsState(progress.coerceIn(0f, 1f), tween(350), label = "progress")
        Box(modifier.height(5.dp).clip(shape).background(Loqy.Elevated)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(animated).clip(shape).background(Loqy.Accent))
        }
    } else {
        val t by rememberInfiniteTransition(label = "indeterminate").animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing)),
            label = "slide"
        )
        Canvas(modifier.height(5.dp).clip(shape).background(Loqy.Elevated)) {
            val w = size.width * 0.35f
            val x = (size.width + w) * t - w
            drawRoundRect(
                brush = Loqy.Accent,
                topLeft = Offset(x, 0f),
                size = Size(w, size.height),
                cornerRadius = CornerRadius(size.height / 2f)
            )
        }
    }
}
