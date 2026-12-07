package com.loqy.downloader

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class DownloadStatus(val label: String) {
    QUEUED("En cola"),
    PREPARING("Preparando"),
    DOWNLOADING("Descargando"),
    PROCESSING("Procesando"),
    PAUSED("En pausa"),
    COMPLETED("Completada"),
    ERROR("Error"),
    CANCELED("Cancelada"),
    INTERRUPTED("Interrumpida");

    val isActive: Boolean
        get() = this == QUEUED || this == PREPARING || this == DOWNLOADING || this == PROCESSING

    /** Se puede continuar desde donde quedó (yt-dlp reanuda los .part). */
    val isResumable: Boolean
        get() = this == PAUSED || this == INTERRUPTED

    companion object {
        fun fromStored(raw: String): DownloadStatus =
            entries.firstOrNull { it.name == raw }
                ?: entries.firstOrNull { it.label.equals(raw, ignoreCase = true) }
                ?: ERROR
    }
}

/** Una descarga del historial. Todo se guarda localmente. */
data class DownloadItem(
    val id: String = UUID.randomUUID().toString(),
    val url: String,
    val title: String,
    val uploader: String = "",
    val thumbnail: String? = null,
    val durationSec: Long = 0,
    val audio: Boolean,
    /** Texto que se muestra: "1080p", "MP3 · 320 kbps"… */
    val quality: String,
    /** Alto máximo en píxeles; 0 = la mejor calidad disponible. */
    val height: Int = 0,
    val audioFormat: String = "mp3",
    val audioBitrate: String = "320K",
    /** true si el video suele venir en dos streams (video + audio) que hay que unir. */
    val twoStreams: Boolean = false,
    /** Prefijo de numeración para listas: "01 - ". */
    val numPrefix: String = "",
    /** Recorte en segundos; -1 = sin recorte. */
    val trimStart: Int = -1,
    val trimEnd: Int = -1,
    /** Etiquetas para MP3/M4A importados desde otra plataforma (Spotify…). */
    val metaTitle: String = "",
    val metaArtist: String = "",
    val metaAlbum: String = "",
    /** Nombre de archivo (sin extensión); vacío = título del video. */
    val fileName: String = "",
    /** true = el servicio debe consultar título/miniatura antes de bajar (descarga rápida). */
    val needsInfo: Boolean = false,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val progress: Int = 0,
    val sizeBytes: Long = 0,
    val resultUri: String? = null,
    val error: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

object DownloadData {
    private const val MAX_HISTORY = 500
    private val mutableItems = MutableStateFlow<List<DownloadItem>>(emptyList())
    val items: StateFlow<List<DownloadItem>> = mutableItems.asStateFlow()
    private lateinit var appContext: Context

    @Synchronized
    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences("loqy_downloads", Context.MODE_PRIVATE)
        val arr = runCatching { JSONArray(prefs.getString("items", "[]")) }.getOrDefault(JSONArray())
        val loaded = mutableListOf<DownloadItem>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val stored = DownloadStatus.fromStored(o.optString("status"))
            loaded += DownloadItem(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                url = o.optString("url"),
                title = o.optString("title"),
                uploader = o.optString("uploader"),
                thumbnail = o.optString("thumbnail").takeUnless { it.isBlank() },
                durationSec = o.optLong("durationSec"),
                audio = o.optBoolean("audio"),
                quality = o.optString("quality", "720p"),
                height = o.optInt("height"),
                audioFormat = o.optString("audioFormat", "mp3"),
                audioBitrate = o.optString("audioBitrate", "320K"),
                twoStreams = o.optBoolean("twoStreams"),
                numPrefix = o.optString("numPrefix"),
                trimStart = o.optInt("trimStart", -1),
                trimEnd = o.optInt("trimEnd", -1),
                needsInfo = o.optBoolean("needsInfo"),
                metaTitle = o.optString("metaTitle"),
                metaArtist = o.optString("metaArtist"),
                metaAlbum = o.optString("metaAlbum"),
                fileName = o.optString("fileName"),
                // Si la app murió con una descarga en curso, ya no está en curso.
                status = if (stored.isActive) DownloadStatus.INTERRUPTED else stored,
                progress = o.optInt("progress"),
                sizeBytes = o.optLong("sizeBytes"),
                resultUri = o.optString("resultUri").takeUnless { it.isBlank() },
                error = o.optString("error").takeUnless { it.isBlank() },
                createdAt = o.optLong("createdAt")
            )
        }
        mutableItems.value = loaded
    }

    @Synchronized
    fun get(id: String): DownloadItem? = mutableItems.value.firstOrNull { it.id == id }

    @Synchronized
    fun add(item: DownloadItem) {
        mutableItems.value = (listOf(item) + mutableItems.value).take(MAX_HISTORY)
        persist()
    }

    /** Añade varias manteniendo su orden (la primera queda arriba). */
    @Synchronized
    fun addAll(newItems: List<DownloadItem>) {
        mutableItems.value = (newItems + mutableItems.value).take(MAX_HISTORY)
        persist()
    }

    /** [persist] = false para actualizaciones frecuentes (progreso) que no hace falta guardar. */
    @Synchronized
    fun update(id: String, persist: Boolean = true, edit: (DownloadItem) -> DownloadItem) {
        mutableItems.value = mutableItems.value.map { if (it.id == id) edit(it) else it }
        if (persist) persist()
    }

    @Synchronized
    fun remove(id: String) {
        mutableItems.value = mutableItems.value.filterNot { it.id == id }
        persist()
    }

    @Synchronized
    fun clearFinished() {
        mutableItems.value = mutableItems.value.filter { it.status.isActive }
        persist()
    }

    @Synchronized
    private fun persist() {
        if (!::appContext.isInitialized) return
        val arr = JSONArray()
        mutableItems.value.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("url", it.url)
                put("title", it.title)
                put("uploader", it.uploader)
                put("thumbnail", it.thumbnail ?: "")
                put("durationSec", it.durationSec)
                put("audio", it.audio)
                put("quality", it.quality)
                put("height", it.height)
                put("audioFormat", it.audioFormat)
                put("audioBitrate", it.audioBitrate)
                put("twoStreams", it.twoStreams)
                put("numPrefix", it.numPrefix)
                put("trimStart", it.trimStart)
                put("trimEnd", it.trimEnd)
                put("needsInfo", it.needsInfo)
                put("metaTitle", it.metaTitle)
                put("metaArtist", it.metaArtist)
                put("metaAlbum", it.metaAlbum)
                put("fileName", it.fileName)
                put("status", it.status.name)
                put("progress", it.progress)
                put("sizeBytes", it.sizeBytes)
                put("resultUri", it.resultUri ?: "")
                put("error", it.error ?: "")
                put("createdAt", it.createdAt)
            })
        }
        appContext.getSharedPreferences("loqy_downloads", Context.MODE_PRIVATE)
            .edit().putString("items", arr.toString()).apply()
    }
}

/** Ajustes sencillos, sólo locales. */
object Prefs {
    private lateinit var sp: SharedPreferences

    fun init(context: Context) {
        if (::sp.isInitialized) return
        sp = context.applicationContext.getSharedPreferences("loqy_prefs", Context.MODE_PRIVATE)
    }

    var clipboardWatch: Boolean
        get() = sp.getBoolean("clipboard_watch", true)
        set(v) = sp.edit().putBoolean("clipboard_watch", v).apply()

    var maxParallel: Int
        get() = sp.getInt("max_parallel", 2).coerceIn(1, 3)
        set(v) = sp.edit().putInt("max_parallel", v.coerceIn(1, 3)).apply()

    /** "ask" = mostrar selector; "video" / "audio" = descargar directo al compartir. */
    var shareMode: String
        get() = sp.getString("share_mode", "ask") ?: "ask"
        set(v) = sp.edit().putString("share_mode", v).apply()

    var quickHeight: Int
        get() = sp.getInt("quick_height", 720)
        set(v) = sp.edit().putInt("quick_height", v).apply()

    /** mp3_320 | mp3_128 | m4a */
    var quickAudio: String
        get() = sp.getString("quick_audio", "mp3_320") ?: "mp3_320"
        set(v) = sp.edit().putString("quick_audio", v).apply()

    var onlineSuggestions: Boolean
        get() = sp.getBoolean("online_suggestions", true)
        set(v) = sp.edit().putBoolean("online_suggestions", v).apply()

    var searchHistory: List<String>
        get() = runCatching {
            val arr = JSONArray(sp.getString("search_history", "[]"))
            List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
        set(v) = sp.edit().putString("search_history", JSONArray(v.take(20)).toString()).apply()

    var lastEngineUpdate: Long
        get() = sp.getLong("last_engine_update", 0L)
        set(v) = sp.edit().putLong("last_engine_update", v).apply()
}

/** Sólo HTTP/HTTPS público. Rechaza localhost, redes privadas y esquemas raros. */
object LinkGuard {
    private val urlRegex = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)
    private val bareDomain = Regex("^(?:[a-z0-9-]+\\.)+[a-z]{2,}(?:[/?#]\\S*)?$", RegexOption.IGNORE_CASE)

    fun firstUrl(text: String): String? =
        urlRegex.find(text)?.value?.trimEnd('.', ',', ')', ']', '!', '?')

    /** Convierte lo que escribió/pegó la persona en una URL http(s) o null. */
    fun normalize(input: String): String? {
        val t = input.trim()
        if (t.isEmpty()) return null
        firstUrl(t)?.let { return it }
        if (!t.contains(' ') && bareDomain.matches(t)) return "https://$t"
        return null
    }

    fun searchUrl(query: String): String =
        "https://m.youtube.com/results?search_query=" + Uri.encode(query.trim())

    fun isAllowed(input: String): Boolean {
        val uri = runCatching { Uri.parse(input.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "https" && scheme != "http") return false
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        if (host.isBlank() || host == "localhost" || host.endsWith(".localhost") ||
            host.endsWith(".local") || host.endsWith(".internal")) return false
        if (host.contains(':')) return false
        if (Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(host)) {
            val p = host.split('.').mapNotNull { it.toIntOrNull() }
            if (p.size != 4 || p.any { it !in 0..255 }) return false
            val a = p[0]; val b = p[1]
            if (a == 0 || a == 10 || a == 127 || a >= 224 ||
                (a == 169 && b == 254) || (a == 172 && b in 16..31) ||
                (a == 192 && b == 168) || (a == 100 && b in 64..127) ||
                (a == 192 && b == 0) || (a == 198 && b in 18..19)) return false
        }
        return true
    }

    fun isHomePage(url: String): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return true
        val path = uri.path.orEmpty()
        return (path.isEmpty() || path == "/") && uri.query.isNullOrEmpty()
    }

    /** Páginas que son una lista en sí mismas (no un video dentro de una lista). */
    fun isPlaylistPage(url: String): Boolean {
        val u = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val host = u.host?.lowercase().orEmpty()
        val path = u.path.orEmpty()
        return (host.contains("youtube.com") && path.startsWith("/playlist")) ||
            (host.contains("soundcloud.com") && path.contains("/sets/"))
    }

    /** Para un video de YouTube que pertenece a una lista, la URL de la lista completa. */
    fun playlistUrlFor(url: String): String? {
        val u = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        val host = u.host?.lowercase().orEmpty()
        if (!host.contains("youtube.com") && !host.contains("youtu.be")) return null
        val list = u.getQueryParameter("list")?.takeIf { it.isNotBlank() } ?: return null
        // "RD…" son mezclas/radios automáticas (infinitas): no son una lista real.
        if (list.startsWith("RD") || list.startsWith("UL")) return null
        return "https://www.youtube.com/playlist?list=" + Uri.encode(list)
    }

    /** Sitios de música: el selector se abre directamente en la pestaña Audio. */
    fun isMusicSite(url: String): Boolean {
        val host = runCatching { Uri.parse(url).host?.lowercase().orEmpty() }.getOrDefault("")
        return host == "music.youtube.com" || host.endsWith(".soundcloud.com") ||
            host == "soundcloud.com" || host.endsWith("bandcamp.com")
    }

    fun siteLabel(url: String): String = runCatching {
        Uri.parse(url).host.orEmpty().removePrefix("www.").removePrefix("m.").ifBlank { "Enlace web" }
    }.getOrDefault("Enlace web")
}

/** Descargas rápidas (compartir / widget): usan las calidades por defecto de Ajustes. */
object QuickDownload {
    fun audioSpec(key: String): Triple<String, String, String> = when (key) {
        "mp3_128" -> Triple("mp3", "128K", "MP3 · 128 kbps")
        "m4a" -> Triple("m4a", "0", "M4A · Original")
        else -> Triple("mp3", "320K", "MP3 · 320 kbps")
    }

    fun build(url: String, audio: Boolean): DownloadItem {
        val title = LinkGuard.siteLabel(url)
        return if (audio) {
            val (fmt, bitrate, label) = audioSpec(Prefs.quickAudio)
            DownloadItem(
                url = url, title = title, audio = true, quality = label,
                audioFormat = fmt, audioBitrate = bitrate, needsInfo = true
            )
        } else {
            val h = Prefs.quickHeight
            DownloadItem(
                url = url, title = title, audio = false,
                quality = if (h > 0) "${h}p" else "Mejor calidad",
                height = h, twoStreams = true, needsInfo = true
            )
        }
    }
}
