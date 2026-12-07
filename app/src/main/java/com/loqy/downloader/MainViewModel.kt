package com.loqy.downloader

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.loqy.downloader.ui.formatDuration
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

sealed interface AnalysisState {
    data object Hidden : AnalysisState
    data class Loading(val url: String) : AnalysisState
    data class Ready(val info: MediaInfo) : AnalysisState
    data class PlaylistReady(val info: PlaylistInfo) : AnalysisState
    data class Failed(val url: String, val message: String) : AnalysisState
}

data class ImportTrackState(
    val track: ImportedTrack,
    val searching: Boolean = true,
    val match: TrackMatch? = null,
    val checked: Boolean = false
)

data class ImportState(
    val name: String,
    val loading: Boolean = false,
    val error: String? = null,
    /** Si el archivo trae varias listas, se elige una. */
    val choices: List<ImportedList>? = null,
    val tracks: List<ImportTrackState> = emptyList()
) {
    val resolved: Int get() = tracks.count { !it.searching }
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    var tab by mutableIntStateOf(0)
    var analysis by mutableStateOf<AnalysisState>(AnalysisState.Hidden); private set
    var browserUrl by mutableStateOf<String?>(null); private set

    var clipUrl by mutableStateOf<String?>(null); private set
    var clipboardWatch by mutableStateOf(Prefs.clipboardWatch); private set
    var maxParallel by mutableIntStateOf(Prefs.maxParallel); private set

    // Descarga rápida (compartir / widget)
    var shareMode by mutableStateOf(Prefs.shareMode); private set
    var quickHeight by mutableIntStateOf(Prefs.quickHeight); private set
    var quickAudio by mutableStateOf(Prefs.quickAudio); private set

    // Buscador
    var history by mutableStateOf(Prefs.searchHistory); private set
    var suggestions by mutableStateOf<List<String>>(emptyList()); private set
    var onlineSuggestions by mutableStateOf(Prefs.onlineSuggestions); private set

    var importState by mutableStateOf<ImportState?>(null); private set

    var engineVersion by mutableStateOf("…"); private set
    var engineBusy by mutableStateOf(false); private set

    /** Mensajes cortos para el Snackbar. */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    private var analyzeJob: Job? = null
    private var analyzeProcessId: String? = null
    private var suggestJob: Job? = null
    private var importJob: Job? = null
    private val importPids = ConcurrentHashMap.newKeySet<String>()
    private var dismissedClip: String? = null

    init {
        // Calienta el motor al abrir la app para que el primer análisis sea inmediato.
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                MediaEngine.ensureReady(getApplication())
                MediaEngine.autoUpdateIfStale(getApplication())
            }
            val v = MediaEngine.version(getApplication())
            withContext(Dispatchers.Main) { engineVersion = v }
        }
    }

    fun toast(text: String) { messages.tryEmit(text) }

    // ----------------------------------------------------------- análisis

    /** Acepta URL, dominio suelto o texto compartido con una URL dentro. */
    fun analyze(raw: String) {
        val url = LinkGuard.normalize(raw)
        if (url == null || !LinkGuard.isAllowed(url)) {
            toast("Introduce un enlace http o https válido")
            return
        }
        if (url == clipUrl) dismissClip()
        runAnalysis(url) { pid ->
            when (val outcome = MediaAnalyzer.analyze(url, pid)) {
                is AnalysisOutcome.Single -> AnalysisState.Ready(outcome.info)
                is AnalysisOutcome.Playlist -> AnalysisState.PlaylistReady(outcome.info)
            }
        }
    }

    /** "Ver lista completa" desde un video que pertenece a una lista. */
    fun analyzePlaylist(url: String) {
        runAnalysis(url) { pid -> AnalysisState.PlaylistReady(MediaAnalyzer.analyzePlaylist(url, pid)) }
    }

    private fun runAnalysis(url: String, work: (String) -> AnalysisState) {
        cancelAnalysis()
        analysis = AnalysisState.Loading(url)
        val pid = "analyze-" + UUID.randomUUID()
        analyzeProcessId = pid
        analyzeJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    MediaEngine.ensureReady(getApplication())
                    work(pid)
                }
            }
            analysis = result.fold(
                onSuccess = { it },
                onFailure = { AnalysisState.Failed(url, Errors.friendly(it)) }
            )
        }
    }

    /** Texto del buscador: si es enlace se analiza; si no, se busca en el navegador integrado. */
    fun submitQuery(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        suggestions = emptyList()
        val url = LinkGuard.normalize(t)
        if (url != null && LinkGuard.isAllowed(url)) {
            analyze(url)
        } else {
            rememberQuery(t)
            browserUrl = LinkGuard.searchUrl(t)
        }
    }

    fun dismissAnalysis() {
        cancelAnalysis()
        analysis = AnalysisState.Hidden
    }

    private fun cancelAnalysis() {
        analyzeJob?.cancel()
        analyzeProcessId?.let {
            runCatching { YoutubeDL.getInstance().destroyProcessById(it) }
            runCatching { YoutubeDL.getInstance().destroyProcessById("$it-pl") }
        }
        analyzeProcessId = null
    }

    // ------------------------------------------------------------- descargas

    fun downloadVideo(info: MediaInfo, option: VideoOption, trim: TrimRange?) = enqueue(
        DownloadItem(
            url = info.url, title = info.title, uploader = info.uploader,
            thumbnail = info.thumbnail,
            durationSec = if (trim != null) (trim.endSec - trim.startSec).toLong() else info.durationSec,
            audio = false, quality = qualityText(option.label, trim), height = option.height,
            twoStreams = option.needsMerge,
            trimStart = trim?.startSec ?: -1, trimEnd = trim?.endSec ?: -1
        )
    )

    fun downloadAudio(info: MediaInfo, option: AudioOption, trim: TrimRange?) = enqueue(
        DownloadItem(
            url = info.url, title = info.title, uploader = info.uploader,
            thumbnail = info.thumbnail,
            durationSec = if (trim != null) (trim.endSec - trim.startSec).toLong() else info.durationSec,
            audio = true, quality = qualityText(option.title, trim),
            audioFormat = option.format, audioBitrate = option.bitrate,
            trimStart = trim?.startSec ?: -1, trimEnd = trim?.endSec ?: -1
        )
    )

    private fun qualityText(base: String, trim: TrimRange?): String =
        if (trim == null) base else "$base · ✂ ${clock(trim.startSec)}–${clock(trim.endSec)}"

    private fun clock(sec: Int) = formatDuration(sec.toLong()).ifEmpty { "0:00" }

    /** Descarga los videos elegidos de una lista, con numeración opcional ("01 - Título"). */
    fun downloadPlaylist(
        info: PlaylistInfo,
        entries: List<PlaylistEntry>,
        audio: Boolean,
        video: VideoOption,
        audioOption: AudioOption,
        numbered: Boolean
    ) {
        if (entries.isEmpty()) {
            toast("Selecciona al menos un video")
            return
        }
        val width = maxOf(2, info.entries.size.toString().length)
        val items = entries.map { e ->
            DownloadItem(
                url = e.url, title = e.title, uploader = info.uploader,
                thumbnail = e.thumbnail, durationSec = e.durationSec,
                audio = audio,
                quality = if (audio) audioOption.title else video.label,
                height = if (audio) 0 else video.height,
                audioFormat = audioOption.format, audioBitrate = audioOption.bitrate,
                twoStreams = !audio,
                numPrefix = if (numbered) "%0${width}d - ".format(e.index) else ""
            )
        }
        DownloadData.addAll(items)
        analysis = AnalysisState.Hidden
        if (DownloadService.enqueueMany(getApplication(), items.map { it.id })) {
            toast("${items.size} descargas añadidas")
        } else {
            items.forEach {
                DownloadData.update(it.id) { d ->
                    d.copy(status = DownloadStatus.ERROR, error = "Android impidió iniciar la descarga")
                }
            }
            toast("No fue posible iniciar el servicio de descarga")
        }
    }

    private fun enqueue(item: DownloadItem) {
        DownloadData.add(item)
        analysis = AnalysisState.Hidden
        if (DownloadService.enqueue(getApplication(), item.id)) {
            toast("Añadido a Descargas")
        } else {
            DownloadData.update(item.id) {
                it.copy(status = DownloadStatus.ERROR, error = "Android impidió iniciar la descarga")
            }
            toast("No fue posible iniciar el servicio de descarga")
        }
    }

    /** Reintenta (error/cancelada) o reanuda (pausada/interrumpida: conserva lo ya descargado). */
    fun retry(item: DownloadItem) {
        val keep = item.status.isResumable
        DownloadData.update(item.id) {
            it.copy(status = DownloadStatus.QUEUED, progress = if (keep) it.progress else 0, error = null)
        }
        if (!DownloadService.enqueue(getApplication(), item.id)) {
            DownloadData.update(item.id) {
                it.copy(status = DownloadStatus.ERROR, error = "Android impidió iniciar la descarga")
            }
        }
    }

    fun pause(item: DownloadItem) = DownloadService.pause(getApplication(), item.id)

    fun cancel(item: DownloadItem) = DownloadService.cancel(getApplication(), item.id)

    // -------------------------------------------------------------- navegador

    fun openBrowser(url: String) { browserUrl = url }
    fun closeBrowser() { browserUrl = null }

    // ----------------------------------------------- historial y sugerencias

    fun onQueryChanged(text: String) {
        suggestJob?.cancel()
        val q = text.trim()
        if (q.length < 2 || !onlineSuggestions || LinkGuard.normalize(q) != null) {
            suggestions = emptyList()
            return
        }
        suggestJob = viewModelScope.launch {
            delay(300) // espera a que la persona deje de escribir
            val result = withContext(Dispatchers.IO) { runCatching { fetchSuggestions(q) }.getOrDefault(emptyList()) }
            suggestions = result
        }
    }

    private fun fetchSuggestions(q: String): List<String> {
        val url = URL("https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&q=" + Uri.encode(q))
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 4000
            conn.readTimeout = 4000
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val arr = JSONArray(body).getJSONArray(1)
            return List(minOf(arr.length(), 8)) { arr.optString(it) }.filter { it.isNotBlank() }
        } finally {
            conn.disconnect()
        }
    }

    private fun rememberQuery(text: String) {
        val updated = (listOf(text) + history.filterNot { it.equals(text, ignoreCase = true) }).take(20)
        history = updated
        Prefs.searchHistory = updated
    }

    fun removeHistory(text: String) {
        history = history.filterNot { it == text }
        Prefs.searchHistory = history
    }

    fun clearHistory() {
        history = emptyList()
        Prefs.searchHistory = emptyList()
    }

    // ------------------------------------------------- importar listas (Spotify…)

    fun importFromUri(uri: Uri) {
        cancelImport()
        importState = ImportState(name = "Leyendo archivo…", loading = true)
        importJob = viewModelScope.launch {
            val parsed = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = getApplication<Application>().contentResolver
                    val fileName = resolver.query(uri, null, null, null, null)?.use { c ->
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
                    }.orEmpty()
                    val text = resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: throw IllegalStateException("No se pudo abrir el archivo")
                    if (text.length > 5_000_000) throw IllegalStateException("El archivo es demasiado grande")
                    ImportParser.parse(text, fileName)
                }
            }
            parsed.fold(
                onSuccess = { lists ->
                    when {
                        lists.isEmpty() -> importState = ImportState(
                            name = "Importar lista",
                            error = "No encontré canciones en el archivo. Usa un CSV (Exportify, TuneMyMusic…) " +
                                "o el JSON de \"Descargar tus datos\" de Spotify."
                        )
                        lists.size == 1 -> startMatching(lists[0])
                        else -> importState = ImportState(name = "Elige una lista", choices = lists)
                    }
                },
                onFailure = {
                    importState = ImportState(name = "Importar lista", error = "No se pudo leer el archivo: " + Errors.friendly(it))
                }
            )
        }
    }

    fun chooseImportList(index: Int) {
        importState?.choices?.getOrNull(index)?.let { startMatching(it) }
    }

    /** Busca cada canción en YouTube (2 a la vez) y va mostrando las coincidencias en vivo. */
    private fun startMatching(list: ImportedList) {
        val tracks = list.tracks.take(ImportParser.MAX_TRACKS)
        importState = ImportState(name = list.name, tracks = tracks.map { ImportTrackState(it) })
        importJob?.cancel()
        importJob = viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { MediaEngine.ensureReady(getApplication()) } }
            val gate = Semaphore(2)
            coroutineScope {
                tracks.forEachIndexed { idx, t ->
                    launch(Dispatchers.IO) {
                        gate.withPermit {
                            val pid = "import-" + UUID.randomUUID()
                            importPids.add(pid)
                            val match = runCatching {
                                TrackMatcher.find(t.artist, t.title, t.durationSec, pid)
                            }.getOrNull()
                            importPids.remove(pid)
                            withContext(Dispatchers.Main) {
                                updateImportTrack(idx) {
                                    it.copy(searching = false, match = match, checked = match?.confident == true)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun updateImportTrack(index: Int, edit: (ImportTrackState) -> ImportTrackState) {
        val st = importState ?: return
        if (index !in st.tracks.indices) return
        val list = st.tracks.toMutableList()
        list[index] = edit(list[index])
        importState = st.copy(tracks = list)
    }

    fun toggleImportTrack(index: Int) {
        updateImportTrack(index) { if (it.match != null) it.copy(checked = !it.checked) else it }
    }

    fun setImportAll(checked: Boolean) {
        val st = importState ?: return
        importState = st.copy(tracks = st.tracks.map { if (it.match != null) it.copy(checked = checked) else it })
    }

    fun downloadImport(audioOption: AudioOption, numbered: Boolean) {
        val st = importState ?: return
        val chosen = st.tracks.withIndex().filter { it.value.checked && it.value.match != null }
        if (chosen.isEmpty()) {
            toast("Selecciona al menos una canción")
            return
        }
        val width = maxOf(2, st.tracks.size.toString().length)
        val items = chosen.map { (idx, ts) ->
            val m = ts.match!!
            val t = ts.track
            val display = if (t.artist.isNotBlank()) "${t.artist} - ${t.title}" else t.title
            DownloadItem(
                url = m.url, title = display, uploader = t.artist,
                thumbnail = m.thumbnail, durationSec = m.durationSec.toLong(),
                audio = true, quality = audioOption.title,
                audioFormat = audioOption.format, audioBitrate = audioOption.bitrate,
                metaTitle = t.title, metaArtist = t.artist, metaAlbum = t.album,
                fileName = ImportParser.safeFileName(display),
                numPrefix = if (numbered) "%0${width}d - ".format(idx + 1) else ""
            )
        }
        cancelImport()
        importState = null
        DownloadData.addAll(items)
        if (DownloadService.enqueueMany(getApplication(), items.map { it.id })) {
            toast("${items.size} canciones añadidas a Descargas")
        } else {
            items.forEach {
                DownloadData.update(it.id) { d ->
                    d.copy(status = DownloadStatus.ERROR, error = "Android impidió iniciar la descarga")
                }
            }
            toast("No fue posible iniciar el servicio de descarga")
        }
    }

    fun dismissImport() {
        cancelImport()
        importState = null
    }

    private fun cancelImport() {
        importJob?.cancel()
        importJob = null
        importPids.toList().forEach { runCatching { YoutubeDL.getInstance().destroyProcessById(it) } }
        importPids.clear()
    }

    // ------------------------------------------------------------ portapapeles

    fun onClipboardText(text: String?) {
        if (!clipboardWatch || text.isNullOrBlank()) return
        val url = LinkGuard.firstUrl(text)?.takeIf { LinkGuard.isAllowed(it) } ?: return
        if (url != dismissedClip) clipUrl = url
    }

    fun dismissClip() {
        dismissedClip = clipUrl
        clipUrl = null
    }

    // ---------------------------------------------------------------- ajustes

    fun changeClipboardWatch(value: Boolean) {
        clipboardWatch = value
        Prefs.clipboardWatch = value
        if (!value) clipUrl = null
    }

    fun changeMaxParallel(value: Int) {
        maxParallel = value.coerceIn(1, 3)
        Prefs.maxParallel = maxParallel
        toast("Se aplicará en la próxima descarga")
    }

    fun changeShareMode(value: String) { shareMode = value; Prefs.shareMode = value }
    fun changeQuickHeight(value: Int) { quickHeight = value; Prefs.quickHeight = value }
    fun changeQuickAudio(value: String) { quickAudio = value; Prefs.quickAudio = value }

    fun changeOnlineSuggestions(value: Boolean) {
        onlineSuggestions = value
        Prefs.onlineSuggestions = value
        if (!value) suggestions = emptyList()
    }

    fun updateEngine() {
        if (engineBusy) return
        engineBusy = true
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                runCatching { MediaEngine.update(getApplication()) }
                    .getOrElse { "No se pudo actualizar: " + Errors.friendly(it) }
            }
            engineVersion = withContext(Dispatchers.IO) { MediaEngine.version(getApplication()) }
            engineBusy = false
            toast(msg)
        }
    }

    override fun onCleared() {
        cancelAnalysis()
        cancelImport()
        super.onCleared()
    }
}
