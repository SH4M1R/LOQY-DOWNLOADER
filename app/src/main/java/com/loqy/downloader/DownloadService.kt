package com.loqy.downloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Environment
import android.os.IBinder
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

class DownloadService : Service() {

    companion object {
        private const val ACTION_START = "com.loqy.downloader.START"
        private const val ACTION_CANCEL = "com.loqy.downloader.CANCEL"
        private const val ACTION_PAUSE = "com.loqy.downloader.PAUSE"
        private const val EXTRA_ID = "downloadId"
        private const val EXTRA_IDS = "downloadIds"
        private const val CH_PROGRESS = "loqy_download_progress"
        private const val CH_DONE = "loqy_download_done"
        private const val NOTIF_FOREGROUND = 2026

        fun enqueue(context: Context, id: String): Boolean = enqueueMany(context, listOf(id))

        /** Encola varias descargas con un solo arranque del servicio (listas de reproducción). */
        fun enqueueMany(context: Context, ids: List<String>): Boolean = try {
            ContextCompat.startForegroundService(
                context,
                Intent(context, DownloadService::class.java)
                    .setAction(ACTION_START).putExtra(EXTRA_IDS, ids.toTypedArray())
            )
            true
        } catch (e: Exception) {
            false
        }

        fun pause(context: Context, id: String) {
            try {
                context.startService(
                    Intent(context, DownloadService::class.java)
                        .setAction(ACTION_PAUSE).putExtra(EXTRA_ID, id)
                )
            } catch (_: Exception) {
                DownloadData.update(id) { it.copy(status = DownloadStatus.PAUSED) }
            }
        }

        fun cancel(context: Context, id: String) {
            try {
                context.startService(
                    Intent(context, DownloadService::class.java)
                        .setAction(ACTION_CANCEL).putExtra(EXTRA_ID, id)
                )
            } catch (_: Exception) {
                DownloadData.update(id) { it.copy(status = DownloadStatus.CANCELED) }
            }
        }
    }

    private class UserCanceled : Exception()

    private val workScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }
    )
    private val queue = Channel<String>(Channel.UNLIMITED)
    private val toCancel = ConcurrentHashMap.newKeySet<String>()
    private val toPause = ConcurrentHashMap.newKeySet<String>()
    private val running = ConcurrentHashMap.newKeySet<String>()
    private val outstanding = AtomicInteger(0)
    private val lastStartId = AtomicInteger(0)
    private val activeProgress = ConcurrentHashMap<String, Int>()
    private val activeTitle = ConcurrentHashMap<String, String>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CH_PROGRESS, "Descargas en curso", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_DONE, "Descargas terminadas", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val gate = Semaphore(Prefs.maxParallel)
        workScope.launch {
            // El servicio acaba de nacer: nada está en curso. Se conservan sólo los parciales
            // de descargas pausadas/interrumpidas para poder reanudarlas.
            val keep = DownloadData.items.value.filter { it.status.isResumable }.map { it.id }.toSet()
            File(workBase(), "pending").listFiles()?.forEach { if (it.name !in keep) it.deleteRecursively() }
            for (id in queue) {
                launch {
                    gate.withPermit {
                        try { download(id) } finally { finish() }
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId.set(startId)
        val id = intent?.getStringExtra(EXTRA_ID)
        when (intent?.action) {
            ACTION_CANCEL -> {
                if (id == null) return START_NOT_STICKY
                toCancel.add(id)
                killProcesses(id)
                DownloadData.update(id) { it.copy(status = DownloadStatus.CANCELED, progress = 0) }
                if (outstanding.get() == 0) stopSelf(startId)
            }
            ACTION_PAUSE -> {
                if (id == null) return START_NOT_STICKY
                toPause.add(id)
                killProcesses(id)
                DownloadData.update(id) { it.copy(status = DownloadStatus.PAUSED) }
                if (outstanding.get() == 0) stopSelf(startId)
            }
            ACTION_START -> {
                // Siempre hay que llamar a startForeground tras startForegroundService.
                startAsForeground()
                val ids = intent.getStringArrayExtra(EXTRA_IDS)?.toList() ?: listOfNotNull(id)
                if (ids.isEmpty()) {
                    if (outstanding.get() == 0) {
                        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(startId)
                    }
                    return START_NOT_STICKY
                }
                ids.forEach { one ->
                    toCancel.remove(one)
                    toPause.remove(one)
                    outstanding.incrementAndGet()
                    queue.trySend(one)
                }
            }
            else -> if (outstanding.get() == 0) stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun killProcesses(id: String) {
        runCatching { YoutubeDL.getInstance().destroyProcessById(id) }
        runCatching { YoutubeDL.getInstance().destroyProcessById("info-$id") }
    }

    // ---------------------------------------------------------------- descarga

    private fun download(id: String) {
        var item = DownloadData.get(id) ?: return
        if (toCancel.remove(id)) return           // ya marcada como cancelada
        if (toPause.remove(id)) return            // ya marcada como pausada
        if (item.status == DownloadStatus.COMPLETED || item.status == DownloadStatus.PAUSED ||
            item.status == DownloadStatus.CANCELED) return // entrada duplicada en la cola
        if (!running.add(id)) return              // ya se está descargando
        val tempDir = File(workBase(), "pending/$id").apply { mkdirs() }
        activeTitle[id] = item.title
        activeProgress[id] = 0
        refreshNotification()

        var stage = 0
        var lastPct = -1
        var lastUi = 0L
        var processing = false
        var keepTemp = false

        fun execute(request: YoutubeDLRequest, current: DownloadItem) {
            MediaEngine.withEngine {
                YoutubeDL.getInstance().execute(request, id) { progress, _, line ->
                    if (line.contains("[download] Destination:")) stage++
                    val postStep = line.startsWith("[Merger]") || line.startsWith("[ExtractAudio]") ||
                        line.startsWith("[VideoConvertor]") || line.startsWith("[Fixup") ||
                        line.startsWith("[Metadata]") || line.startsWith("[VideoRemuxer]") ||
                        line.startsWith("[EmbedThumbnail]") || line.startsWith("[ThumbnailsConvertor]")
                    if (postStep) {
                        if (!processing) {
                            processing = true
                            DownloadData.update(id, persist = false) {
                                it.copy(status = DownloadStatus.PROCESSING, progress = 99)
                            }
                            activeProgress[id] = 99
                            refreshNotification()
                        }
                    } else if (!processing && progress >= 0f) {
                        val raw = progress.coerceIn(0f, 100f)
                        // El % de yt-dlp es por archivo: se reparte entre video y audio.
                        val overall = when {
                            current.audio -> raw * 0.95f
                            current.twoStreams -> if (stage <= 1) raw * 0.90f else 90f + raw * 0.09f
                            else -> raw * 0.97f
                        }.toInt().coerceIn(0, 98)
                        val now = System.currentTimeMillis()
                        if (overall != lastPct && now - lastUi >= 400) {
                            lastPct = overall
                            lastUi = now
                            DownloadData.update(id, persist = false) {
                                it.copy(status = DownloadStatus.DOWNLOADING, progress = overall)
                            }
                            activeProgress[id] = overall
                            refreshNotification()
                        }
                    }
                }
            }
        }

        try {
            DownloadData.update(id) {
                it.copy(
                    status = DownloadStatus.PREPARING, error = null,
                    progress = if (it.status.isResumable) it.progress else 0
                )
            }
            MediaEngine.ensureReady(this)
            if (toCancel.contains(id)) throw UserCanceled()

            // Descarga rápida (compartir / widget): se consulta título y miniatura aquí.
            if (item.needsInfo) {
                when (val outcome = MediaAnalyzer.analyze(item.url, "info-$id")) {
                    is AnalysisOutcome.Playlist -> throw IllegalStateException(
                        "Este enlace es una lista de reproducción. Ábrelo desde LOQY para elegir los videos."
                    )
                    is AnalysisOutcome.Single -> {
                        val info = outcome.info
                        val option = info.videoOptions.filter { item.height <= 0 || it.height <= item.height }
                            .maxByOrNull { it.height } ?: info.videoOptions.firstOrNull()
                        DownloadData.update(id) {
                            it.copy(
                                title = info.title, uploader = info.uploader, thumbnail = info.thumbnail,
                                durationSec = info.durationSec, needsInfo = false,
                                twoStreams = option?.needsMerge ?: true
                            )
                        }
                        activeTitle[id] = info.title
                    }
                }
                item = DownloadData.get(id) ?: item
                if (toCancel.contains(id)) throw UserCanceled()
                if (toPause.contains(id)) throw YoutubeDL.CanceledException()
            }

            val withCover = item.audio && item.audioFormat == "mp3"
            DownloadData.update(id) { it.copy(status = DownloadStatus.DOWNLOADING) }
            try {
                execute(buildRequest(item, tempDir, embedCover = withCover), item)
            } catch (e: Exception) {
                // Si sólo falló incrustar la carátula, se repite sin ella (el audio es lo importante).
                val coverProblem = e.message.orEmpty().let {
                    it.contains("thumbnail", true) || it.contains("mutagen", true)
                }
                if (withCover && coverProblem && e !is YoutubeDL.CanceledException &&
                    !toCancel.contains(id) && !toPause.contains(id)
                ) {
                    processing = false
                    execute(buildRequest(item, tempDir, embedCover = false), item)
                } else {
                    throw e
                }
            }
            if (toCancel.contains(id)) throw UserCanceled()

            val extensions = if (item.audio) setOf("mp3", "m4a", "opus", "ogg", "aac", "flac", "wav")
            else setOf("mp4", "mkv", "webm", "mov", "m4v")
            val output = tempDir.listFiles().orEmpty()
                .filter { it.isFile && it.extension.lowercase() in extensions }
                .maxByOrNull { it.length() }
                ?: throw IllegalStateException("No se generó ningún archivo de salida")

            DownloadData.update(id, persist = false) {
                it.copy(status = DownloadStatus.PROCESSING, progress = 99)
            }
            val uri = publish(output, item.audio)
            val size = output.length()
            DownloadData.update(id) {
                it.copy(
                    status = DownloadStatus.COMPLETED, progress = 100, sizeBytes = size,
                    resultUri = uri.toString(), error = null
                )
            }
            runCatching {
                val json = org.json.JSONObject().apply {
                    put("app", "downloader")
                    put("lastTitle", item.title)
                    put("lastUploader", item.uploader)
                    put("lastAudio", item.audio)
                    put("lastTime", System.currentTimeMillis())
                }
                getSharedPreferences("loqy_share", MODE_PRIVATE).edit().putString("summary", json.toString()).apply()
            }
            notifyDone(id, item.title, "Descarga completada")
        } catch (e: UserCanceled) {
            markCanceled(id)
        } catch (e: YoutubeDL.CanceledException) {
            if (toPause.contains(id)) {
                keepTemp = true // se conservan los .part para reanudar
                DownloadData.update(id) { it.copy(status = DownloadStatus.PAUSED) }
            } else {
                markCanceled(id)
            }
        } catch (e: InterruptedException) {
            keepTemp = true
            DownloadData.update(id) { it.copy(status = DownloadStatus.INTERRUPTED) }
        } catch (e: Throwable) {
            if (toCancel.contains(id)) {
                markCanceled(id)
            } else if (toPause.contains(id)) {
                keepTemp = true
                DownloadData.update(id) { it.copy(status = DownloadStatus.PAUSED) }
            } else {
                val msg = Errors.friendly(e)
                DownloadData.update(id) { it.copy(status = DownloadStatus.ERROR, error = msg) }
                notifyDone(id, item.title, "Falló: $msg")
            }
        } finally {
            if (!keepTemp) tempDir.deleteRecursively()
            toCancel.remove(id)
            toPause.remove(id)
            running.remove(id)
            activeProgress.remove(id)
            activeTitle.remove(id)
        }
    }

    private fun markCanceled(id: String) {
        DownloadData.update(id) { it.copy(status = DownloadStatus.CANCELED, progress = 0) }
    }

    private fun buildRequest(item: DownloadItem, tempDir: File, embedCover: Boolean): YoutubeDLRequest {
        val r = YoutubeDLRequest(item.url)
        r.addOption("--no-playlist")
        r.addOption("--playlist-items", "1")
        r.addOption("--ignore-config")
        r.addOption("--no-mtime")
        r.addOption("--newline")
        r.addOption("--windows-filenames")
        r.addOption("--retries", "10")
        r.addOption("--fragment-retries", "10")
        r.addOption("--socket-timeout", "30")
        r.addOption("-N", 4) // fragmentos en paralelo (DASH/HLS): mucho más rápido
        // Nombre estable: así yt-dlp puede reanudar el .part tras una pausa.
        val nameTemplate = if (item.fileName.isNotBlank()) {
            item.fileName.replace("%", "%%") + ".%(ext)s"
        } else {
            "%(title).150B.%(ext)s"
        }
        r.addOption("-o", File(tempDir, item.numPrefix + nameTemplate).absolutePath)

        if (item.trimStart >= 0 && item.trimEnd > item.trimStart) {
            r.addOption("--download-sections", "*${item.trimStart}-${item.trimEnd}")
            r.addOption("--force-keyframes-at-cuts") // cortes exactos
        }

        if (item.audio) {
            val m4a = item.audioFormat == "m4a"
            r.addOption("-f", if (m4a) "ba[ext=m4a]/ba/b" else "ba/b")
            r.addOption("-x")
            r.addOption("--audio-format", item.audioFormat)
            if (!m4a) r.addOption("--audio-quality", item.audioBitrate)
            // Título, artista, álbum, fecha… como etiquetas ID3.
            r.addOption("--embed-metadata")
            // Etiquetas propias (importación de Spotify): sobrescriben las del video de YouTube.
            fun tag(field: String, value: String) {
                if (value.isBlank()) return
                // En --parse-metadata: "%" se duplica y ":" se escapa con "\:".
                val v = value.replace("%", "%%").replace(":", "\\:")
                r.addOption("--parse-metadata", "$v:%(meta_$field)s")
            }
            tag("title", item.metaTitle)
            tag("artist", item.metaArtist)
            tag("album", item.metaAlbum)
            if (embedCover) {
                r.addOption("--embed-thumbnail")
                r.addOption("--convert-thumbnails", "jpg")
            }
        } else {
            val h = item.height
            // Si el filtro de altura no encuentra nada, cae a lo mejor disponible en vez de fallar.
            val format = if (h > 0) "bv*[height<=$h]+ba/b[height<=$h]/bv*+ba/b" else "bv*+ba/b"
            r.addOption("-f", format)
            // Mayor resolución primero; a igualdad, H.264 + AAC (se reproduce en cualquier teléfono).
            r.addOption("-S", "res,vcodec:h264,acodec:aac")
            r.addOption("--merge-output-format", "mp4/mkv")
        }
        return r
    }

    // ------------------------------------------------------- guardado final

    private fun publish(file: File, audio: Boolean): Uri {
        val ext = file.extension.lowercase()
        val mime = when (ext) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> if (audio) "audio/webm" else "video/webm"
            "mov" -> "video/quicktime"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "ogg", "opus" -> "audio/ogg"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            else -> if (audio) "audio/mpeg" else "video/mp4"
        }
        val collection = if (audio) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val root = if (audio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$root/LOQY")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(collection, values)
            ?: throw IllegalStateException("Android no permitió crear el archivo")
        try {
            val out = contentResolver.openOutputStream(uri)
                ?: throw IllegalStateException("No se pudo escribir en el almacenamiento")
            out.use { o -> file.inputStream().use { it.copyTo(o, 256 * 1024) } }
            contentResolver.update(uri, ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }, null, null)
            return uri
        } catch (e: Exception) {
            runCatching { contentResolver.delete(uri, null, null) }
            throw e
        }
    }

    private fun workBase(): File = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: cacheDir

    // ---------------------------------------------------------- notificaciones

    private fun startAsForeground() {
        ServiceCompat.startForeground(
            this, NOTIF_FOREGROUND, progressNotification("Preparando descarga", 0),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun progressNotification(text: String, pct: Int): Notification =
        NotificationCompat.Builder(this, CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("LOQY Downloader")
            .setContentText(text)
            .setContentIntent(openAppIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, pct, pct <= 0)
            .build()

    private fun refreshNotification() {
        val n = activeProgress.size
        val text: String
        val pct: Int
        if (n == 0) {
            text = "Preparando descarga"; pct = 0
        } else if (n == 1) {
            val id = activeProgress.keys.first()
            text = (activeTitle[id] ?: "Descargando") + " · " + (activeProgress[id] ?: 0) + "%"
            pct = activeProgress[id] ?: 0
        } else {
            pct = activeProgress.values.average().toInt()
            text = "$n descargas en curso · $pct%"
        }
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .notify(NOTIF_FOREGROUND, progressNotification(text, pct))
    }

    private fun notifyDone(id: String, title: String, text: String) {
        val n = NotificationCompat.Builder(this, CH_DONE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
            .build()
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .notify(abs(id.hashCode()) + 10, n)
    }

    private fun finish() {
        if (outstanding.decrementAndGet() <= 0) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(lastStartId.get())
        } else {
            refreshNotification()
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15 limita los servicios dataSync (~6 h). Se cierra limpio.
        activeProgress.keys.forEach { id ->
            DownloadData.update(id) { it.copy(status = DownloadStatus.INTERRUPTED) }
        }
        workScope.cancel()
        stopSelf()
    }

    override fun onDestroy() {
        queue.close()
        workScope.cancel()
        super.onDestroy()
    }
}
