package com.loqy.downloader

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantReadWriteLock

/** Inicializa yt-dlp + FFmpeg y coordina las actualizaciones del motor. */
object MediaEngine {
    private const val UPDATE_EVERY_MS = 12L * 60 * 60 * 1000
    @Volatile private var ready = false
    private val lock = ReentrantReadWriteLock()

    @Synchronized
    fun ensureReady(context: Context) {
        if (ready) return
        val app = context.applicationContext
        YoutubeDL.getInstance().init(app)
        FFmpeg.getInstance().init(app)
        ready = true
    }

    /**
     * Toda ejecución de yt-dlp pasa por aquí: así una actualización del motor
     * nunca reemplaza el binario mientras hay una descarga en marcha.
     */
    fun <T> withEngine(block: () -> T): T {
        val read = lock.readLock()
        val acquired = runCatching { read.tryLock(25, TimeUnit.SECONDS) }.getOrDefault(false)
        try {
            return block()
        } finally {
            if (acquired) read.unlock()
        }
    }

    fun autoUpdateIfStale(context: Context) {
        if (System.currentTimeMillis() - Prefs.lastEngineUpdate < UPDATE_EVERY_MS) return
        runCatching { update(context, waitSeconds = 2) }
    }

    /** Actualiza yt-dlp (canal estable). Es lo que arregla YouTube/TikTok cuando "dejan de funcionar". */
    fun update(context: Context, waitSeconds: Long = 3): String {
        val app = context.applicationContext
        ensureReady(app)
        val write = lock.writeLock()
        if (!write.tryLock(waitSeconds, TimeUnit.SECONDS)) {
            return "Hay descargas en curso. Inténtalo cuando terminen."
        }
        try {
            val status = YoutubeDL.getInstance().updateYoutubeDL(app, YoutubeDL.UpdateChannel.STABLE)
            Prefs.lastEngineUpdate = System.currentTimeMillis()
            return when (status) {
                YoutubeDL.UpdateStatus.DONE -> "Motor actualizado correctamente"
                YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "Ya tienes la versión más reciente"
                null -> "Sin cambios"
            }
        } finally {
            write.unlock()
        }
    }

    fun version(context: Context): String =
        runCatching { YoutubeDL.getInstance().versionName(context.applicationContext) }
            .getOrNull()?.takeIf { it.isNotBlank() } ?: "Incluida en la app"
}

data class VideoOption(
    val height: Int,
    val label: String,
    val detail: String,
    val sizeBytes: Long,
    val needsMerge: Boolean
)

data class AudioOption(
    val title: String,
    val detail: String,
    val format: String,
    val bitrate: String,
    val sizeBytes: Long
)

data class MediaInfo(
    val url: String,
    val title: String,
    val uploader: String,
    val durationSec: Long,
    val thumbnail: String?,
    val site: String,
    val videoOptions: List<VideoOption>,
    val audioOptions: List<AudioOption>,
    /** Si el video pertenece a una lista (YouTube), URL de la lista completa. */
    val playlistUrl: String? = null
)

data class PlaylistEntry(
    val index: Int,
    val url: String,
    val title: String,
    val durationSec: Long,
    val thumbnail: String?
)

data class PlaylistInfo(
    val url: String,
    val title: String,
    val uploader: String,
    val entries: List<PlaylistEntry>
)

data class TrimRange(val startSec: Int, val endSec: Int)

sealed interface AnalysisOutcome {
    data class Single(val info: MediaInfo) : AnalysisOutcome
    data class Playlist(val info: PlaylistInfo) : AnalysisOutcome
}

object MediaAnalyzer {

    private class Fmt(val height: Int, val hasVideo: Boolean, val hasAudio: Boolean, val size: Long)

    private const val MAX_PLAYLIST = 200

    fun analyze(url: String, processId: String): AnalysisOutcome {
        // Páginas que son una lista: se salta el análisis de "un video" (es lento y no sirve).
        if (LinkGuard.isPlaylistPage(url)) {
            return AnalysisOutcome.Playlist(analyzePlaylist(url, "$processId-pl"))
        }
        val request = YoutubeDLRequest(url).apply {
            addOption("--dump-single-json")
            addOption("--no-playlist")
            addOption("--playlist-items", "1")
            addOption("--no-warnings")
            addOption("--ignore-config")
            addOption("--socket-timeout", "20")
            addOption("--retries", "3")
        }
        val out = MediaEngine.withEngine {
            YoutubeDL.getInstance().execute(request, processId, null).out
        }
        val start = out.indexOf('{')
        val end = out.lastIndexOf('}')
        if (start < 0 || end <= start) throw IllegalStateException("No se obtuvo información del enlace")
        val root = JSONObject(out.substring(start, end + 1))
        val entries = root.optJSONArray("entries")
        if (str(root, "_type") == "playlist" && entries != null) {
            // Sitios donde el enlace es una lista (SoundCloud, Instagram con varias fotos/videos…).
            val pl = analyzePlaylist(url, "$processId-pl")
            if (pl.entries.size == 1 && pl.entries[0].url != url) return analyze(pl.entries[0].url, processId)
            return AnalysisOutcome.Playlist(pl)
        }
        val json = root

        val duration = num(json, "duration")
        val title = str(json, "title").ifBlank { str(json, "fulltitle") }
            .ifBlank { LinkGuard.siteLabel(url) }
        val uploader = str(json, "uploader").ifBlank { str(json, "channel") }

        var thumb = str(json, "thumbnail")
        if (thumb.isBlank()) {
            val thumbs = json.optJSONArray("thumbnails")
            if (thumbs != null && thumbs.length() > 0) {
                thumb = thumbs.optJSONObject(thumbs.length() - 1)?.let { str(it, "url") }.orEmpty()
            }
        }
        if (thumb.startsWith("http://")) thumb = "https://" + thumb.removePrefix("http://")

        val formats = mutableListOf<Fmt>()
        val arr = json.optJSONArray("formats")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                if (str(f, "ext") == "mhtml" || str(f, "protocol") == "mhtml") continue
                val vcodec = str(f, "vcodec")
                val acodec = str(f, "acodec")
                val h = num(f, "height").toInt()
                val hasVideo = vcodec != "none" && (vcodec.isNotBlank() || h > 0)
                val hasAudio = acodec != "none" && (acodec.isNotBlank() || (vcodec.isBlank() && h > 0))
                var size = num(f, "filesize")
                if (size <= 0) size = num(f, "filesize_approx")
                if (size <= 0 && duration > 0) {
                    val tbr = f.optDouble("tbr", 0.0)
                    if (!tbr.isNaN() && tbr > 0) size = (tbr * 1000 / 8 * duration).toLong()
                }
                formats += Fmt(h, hasVideo, hasAudio, size)
            }
        }

        val bestAudioSize = formats.filter { it.hasAudio && !it.hasVideo }.maxOfOrNull { it.size } ?: 0L
        val videoOptions = formats
            .filter { it.hasVideo && it.height >= 144 }
            .groupBy { it.height }
            .map { (h, list) ->
                val combined = list.any { it.hasAudio }
                val vSize = list.maxOf { it.size }
                val total = if (vSize > 0) vSize + (if (combined) 0 else bestAudioSize) else 0L
                VideoOption(h, qualityLabel(h), qualityDetail(h), total, !combined)
            }
            .sortedByDescending { it.height }
            .ifEmpty { listOf(VideoOption(0, "Mejor calidad", "MP4 · lo mejor disponible", 0L, true)) }

        val audioOpts = audioOptions(duration, bestAudioSize)

        return AnalysisOutcome.Single(
            MediaInfo(
                url = url, title = title, uploader = uploader, durationSec = duration,
                thumbnail = thumb.ifBlank { null }, site = LinkGuard.siteLabel(url),
                videoOptions = videoOptions, audioOptions = audioOpts,
                playlistUrl = LinkGuard.playlistUrlFor(url)
            )
        )
    }

    /** Lista los videos de una lista de reproducción sin analizar cada uno (rápido). */
    fun analyzePlaylist(url: String, processId: String): PlaylistInfo {
        val request = YoutubeDLRequest(url).apply {
            addOption("--flat-playlist")
            addOption("--dump-single-json")
            addOption("--playlist-end", MAX_PLAYLIST)
            addOption("--no-warnings")
            addOption("--ignore-config")
            addOption("--socket-timeout", "20")
            addOption("--retries", "3")
        }
        val out = MediaEngine.withEngine {
            YoutubeDL.getInstance().execute(request, processId, null).out
        }
        val start = out.indexOf('{')
        val end = out.lastIndexOf('}')
        if (start < 0 || end <= start) throw IllegalStateException("No se obtuvo información de la lista")
        val root = JSONObject(out.substring(start, end + 1))
        val arr = root.optJSONArray("entries") ?: throw IllegalStateException("No se encontraron videos en la lista")

        val list = mutableListOf<PlaylistEntry>()
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            val ie = str(e, "ie_key")
            if (ie.endsWith("Tab") || str(e, "_type") == "playlist") continue // sub-listas / pestañas de canal
            val id = str(e, "id")
            var link = str(e, "url")
            if (!link.startsWith("http")) {
                link = if (ie.equals("Youtube", true) && id.isNotBlank()) "https://www.youtube.com/watch?v=$id"
                else str(e, "webpage_url")
            }
            if (!link.startsWith("http") || !LinkGuard.isAllowed(link)) continue
            var thumb = str(e, "thumbnail")
            if (thumb.isBlank()) {
                val ts = e.optJSONArray("thumbnails")
                if (ts != null && ts.length() > 0) thumb = ts.optJSONObject(ts.length() - 1)?.let { str(it, "url") }.orEmpty()
            }
            if (thumb.isBlank() && ie.equals("Youtube", true) && id.isNotBlank()) {
                thumb = "https://i.ytimg.com/vi/$id/mqdefault.jpg"
            }
            if (thumb.startsWith("http://")) thumb = "https://" + thumb.removePrefix("http://")
            list += PlaylistEntry(
                index = list.size + 1,
                url = link,
                title = str(e, "title").ifBlank { "Video ${list.size + 1}" },
                durationSec = num(e, "duration"),
                thumbnail = thumb.ifBlank { null }
            )
        }
        if (list.isEmpty()) throw IllegalStateException("No se encontraron videos en la lista")
        return PlaylistInfo(
            url = url,
            title = str(root, "title").ifBlank { "Lista de reproducción" },
            uploader = str(root, "uploader").ifBlank { str(root, "channel") },
            entries = list
        )
    }

    /** Calidades predefinidas para listas (no se conoce el formato de cada video). */
    fun videoPresets(): List<VideoOption> = listOf(
        VideoOption(0, "Mejor", "MP4 · lo mejor disponible", 0L, true),
        VideoOption(1080, "1080p", "MP4 · Full HD", 0L, true),
        VideoOption(720, "720p", "MP4 · HD", 0L, true),
        VideoOption(480, "480p", "MP4 · SD", 0L, true),
        VideoOption(360, "360p", "MP4 · Ahorra datos", 0L, true)
    )

    fun audioOptions(durationSec: Long, bestAudioSize: Long = 0L): List<AudioOption> = listOf(
        AudioOption("MP3 · 320 kbps", "Máxima calidad, compatible con todo", "mp3", "320K", estimate(durationSec, 320)),
        AudioOption("MP3 · 128 kbps", "Ligero, ahorra espacio", "mp3", "128K", estimate(durationSec, 128)),
        AudioOption("M4A · Original", "Sin recodificar, mejor fidelidad", "m4a", "0", bestAudioSize)
    )

    private fun estimate(durationSec: Long, kbps: Int): Long =
        if (durationSec > 0) durationSec * kbps * 1000L / 8 else 0L

    private fun qualityLabel(h: Int): String = when {
        h >= 4320 -> "8K"
        h >= 2160 -> "4K"
        h >= 1440 -> "2K"
        else -> "${h}p"
    }

    private fun qualityDetail(h: Int): String = when {
        h >= 4320 -> "MP4 · 8K Ultra HD"
        h >= 2160 -> "MP4 · 4K Ultra HD"
        h >= 1440 -> "MP4 · 2K QHD"
        h >= 1080 -> "MP4 · Full HD"
        h >= 720 -> "MP4 · HD"
        h >= 480 -> "MP4 · SD"
        else -> "MP4 · Ahorra datos"
    }

    private fun str(o: JSONObject, key: String): String =
        if (o.isNull(key)) "" else o.optString(key, "")

    private fun num(o: JSONObject, key: String): Long {
        if (o.isNull(key)) return 0L
        val d = o.optDouble(key, 0.0)
        return if (d.isNaN()) 0L else d.toLong()
    }
}

/** Traduce los mensajes de yt-dlp a algo legible. */
object Errors {
    fun friendly(t: Throwable): String {
        val m = t.message.orEmpty()
        return when {
            m.contains("Unsupported URL", true) -> "Este enlace no es compatible"
            m.contains("not a bot", true) || m.contains("Sign in to confirm", true) ->
                "El sitio pide verificación. Actualiza el motor en Ajustes e inténtalo de nuevo."
            m.contains("Private video", true) || m.contains("private", true) -> "Este contenido es privado"
            m.contains("login", true) || m.contains("sign in", true) -> "Este contenido requiere iniciar sesión"
            m.contains("429") -> "Demasiadas solicitudes. Espera unos minutos."
            m.contains("403") -> "El sitio rechazó la solicitud (403). Prueba actualizar el motor en Ajustes."
            m.contains("Unable to resolve host", true) || m.contains("timed out", true) ||
                m.contains("Temporary failure", true) || m.contains("Network is unreachable", true) ->
                "Sin conexión a Internet"
            m.contains("No se encontraron videos", true) -> "No se encontraron videos en esa lista"
            m.contains("DRM", true) -> "Contenido protegido con DRM (no compatible)"
            m.contains("unavailable", true) -> "El video no está disponible"
            t is UnsatisfiedLinkError -> "El motor no es compatible con este dispositivo"
            else -> m.lines().lastOrNull { it.isNotBlank() }
                ?.removePrefix("ERROR: ")?.take(160)
                ?: "No se pudo completar la operación"
        }
    }
}
