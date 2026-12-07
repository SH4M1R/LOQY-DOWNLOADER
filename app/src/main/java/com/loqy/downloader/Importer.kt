package com.loqy.downloader

import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

data class ImportedTrack(
    val title: String,
    val artist: String,
    val album: String = "",
    val durationSec: Int = 0
)

data class ImportedList(val name: String, val tracks: List<ImportedTrack>)

data class TrackMatch(
    val url: String,
    val title: String,
    val channel: String,
    val durationSec: Int,
    val thumbnail: String?,
    /** false = la coincidencia es dudosa (otra versión, duración distinta…). */
    val confident: Boolean
)

/**
 * Lee listas exportadas de Spotify (y similares) sin usar su API:
 *  - Exportify / TuneMyMusic / Soundiiz: CSV
 *  - "Descargar tus datos" de Spotify: JSON (Playlist1.json)
 *  - Texto plano: una canción por línea, "Artista - Título"
 */
object ImportParser {
    const val MAX_TRACKS = 300

    fun parse(text: String, fileName: String): List<ImportedList> {
        val clean = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        val base = fileName.substringBeforeLast('.').ifBlank { "Lista importada" }
        val lists = when {
            clean.startsWith("{") || clean.startsWith("[") -> parseJson(clean, base)
            else -> parseCsvOrText(clean, base)
        }
        return lists.filter { it.tracks.isNotEmpty() }
            .map { it.copy(tracks = it.tracks.take(MAX_TRACKS)) }
    }

    // ------------------------------------------------------------------ JSON

    private fun parseJson(text: String, base: String): List<ImportedList> {
        val out = mutableListOf<ImportedList>()
        val root: Any = if (text.startsWith("[")) JSONArray(text) else JSONObject(text)
        if (root is JSONObject) {
            val playlists = root.optJSONArray("playlists")
            if (playlists != null) {
                // Datos de cuenta de Spotify: { "playlists": [ { name, items: [ { track: {...} } ] } ] }
                for (i in 0 until playlists.length()) {
                    val p = playlists.optJSONObject(i) ?: continue
                    out += ImportedList(
                        p.optString("name").ifBlank { "Lista ${i + 1}" },
                        tracksFromItems(p.optJSONArray("items"))
                    )
                }
                return out
            }
            // Respuesta de la API: { "items": [ { track: { name, artists: [...] } } ] }
            out += ImportedList(root.optString("name").ifBlank { base }, tracksFromItems(root.optJSONArray("items")))
        } else if (root is JSONArray) {
            out += ImportedList(base, tracksFromItems(root))
        }
        return out
    }

    private fun tracksFromItems(items: JSONArray?): List<ImportedTrack> {
        if (items == null) return emptyList()
        val list = mutableListOf<ImportedTrack>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val t = item.optJSONObject("track") ?: item
            val title = t.optString("trackName").ifBlank { t.optString("name") }.ifBlank { t.optString("title") }
            var artist = t.optString("artistName").ifBlank { t.optString("artist") }
            if (artist.isBlank()) {
                val artists = t.optJSONArray("artists")
                if (artists != null && artists.length() > 0) artist = artists.optJSONObject(0)?.optString("name").orEmpty()
            }
            val album = t.optString("albumName").ifBlank { t.optJSONObject("album")?.optString("name").orEmpty() }
            val ms = t.optLong("duration_ms", t.optLong("durationMs", 0L))
            if (title.isNotBlank()) list += ImportedTrack(title.trim(), artist.trim(), album.trim(), (ms / 1000).toInt())
        }
        return list
    }

    // ------------------------------------------------------------ CSV / texto

    private fun parseCsvOrText(text: String, base: String): List<ImportedList> {
        val firstLine = text.lineSequence().firstOrNull().orEmpty()
        val delim = if (firstLine.count { it == ';' } > firstLine.count { it == ',' }) ';' else ','
        val rows = csvRows(text, delim)
        if (rows.isNotEmpty()) {
            val header = rows[0].map { it.trim().lowercase() }
            fun col(vararg names: String) = header.indexOfFirst { it in names }
            val titleIdx = col("track name", "track title", "title", "song", "song name", "track", "name")
            val artistIdx = col("artist name(s)", "artist name", "artist names", "artist(s)", "artists", "artist")
            if (titleIdx >= 0) {
                val albumIdx = col("album name", "album title", "album")
                val msIdx = col("track duration (ms)", "duration (ms)", "duration_ms", "duration ms")
                val secIdx = col("duration", "length", "time")
                val tracks = rows.drop(1).mapNotNull { r ->
                    val title = r.getOrNull(titleIdx)?.trim().orEmpty()
                    if (title.isBlank()) return@mapNotNull null
                    // Exportify separa varios artistas con ";" → se usa el principal.
                    val artist = r.getOrNull(artistIdx)?.substringBefore(';')?.trim().orEmpty()
                    val album = r.getOrNull(albumIdx)?.trim().orEmpty()
                    val dur = when {
                        msIdx >= 0 -> ((r.getOrNull(msIdx)?.trim()?.toLongOrNull() ?: 0L) / 1000).toInt()
                        secIdx >= 0 -> parseDuration(r.getOrNull(secIdx).orEmpty())
                        else -> 0
                    }
                    ImportedTrack(title, artist, album, dur)
                }
                return listOf(ImportedList(base, tracks))
            }
        }
        // Texto plano: "Artista - Título" por línea.
        val tracks = text.lines().map { it.trim() }.filter { it.isNotBlank() }.map { line ->
            val parts = line.split(" - ", limit = 2)
            if (parts.size == 2) ImportedTrack(parts[1].trim(), parts[0].trim()) else ImportedTrack(line, "")
        }
        return listOf(ImportedList(base, tracks))
    }

    private fun parseDuration(raw: String): Int {
        val t = raw.trim()
        if (t.isEmpty()) return 0
        t.toIntOrNull()?.let { return it }
        var total = 0
        for (part in t.split(":")) total = total * 60 + (part.toIntOrNull() ?: return 0)
        return total
    }

    private fun csvRows(text: String, delim: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < text.length && text[i + 1] == '"') { sb.append('"'); i++ } else inQuotes = false
                    } else sb.append(c)
                }
                c == '"' -> inQuotes = true
                c == delim -> { row.add(sb.toString()); sb.setLength(0) }
                c == '\n' -> {
                    row.add(sb.toString()); sb.setLength(0)
                    rows.add(row); row = mutableListOf()
                }
                c == '\r' -> {}
                else -> sb.append(c)
            }
            i++
        }
        if (sb.isNotEmpty() || row.isNotEmpty()) { row.add(sb.toString()); rows.add(row) }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }

    fun safeFileName(s: String): String =
        s.replace(Regex("[\\\\/:*?\"<>|%\\u0000-\\u001f]"), " ").replace(Regex("\\s+"), " ").trim().take(120)
}

/** Busca cada canción en YouTube y elige la versión más probable (prefiere audio "- Topic"). */
object TrackMatcher {
    private val unwanted = listOf(
        "live", "en vivo", "cover", "remix", "karaoke", "instrumental", "sped up", "slowed",
        "reverb", "nightcore", "8d", "reaction", "tutorial", "lesson", "mashup"
    )

    fun find(artist: String, title: String, durationSec: Int, processId: String): TrackMatch? {
        val query = "ytsearch5:" + listOf(artist, title).filter { it.isNotBlank() }.joinToString(" ") + " audio"
        val request = YoutubeDLRequest(query).apply {
            addOption("--flat-playlist")
            addOption("--dump-single-json")
            addOption("--no-warnings")
            addOption("--ignore-config")
            addOption("--socket-timeout", "15")
            addOption("--retries", "2")
        }
        val out = MediaEngine.withEngine {
            YoutubeDL.getInstance().execute(request, processId, null).out
        }
        val start = out.indexOf('{')
        val end = out.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val entries = JSONObject(out.substring(start, end + 1)).optJSONArray("entries") ?: return null

        val wanted = title.lowercase()
        val firstWord = wanted.split(' ', '-', '(', '[').firstOrNull { it.length > 2 }
        var best: TrackMatch? = null
        var bestScore = Int.MIN_VALUE

        for (i in 0 until entries.length()) {
            val e = entries.optJSONObject(i) ?: continue
            val id = str(e, "id")
            var url = str(e, "url")
            if (!url.startsWith("http")) {
                if (id.isBlank()) continue
                url = "https://www.youtube.com/watch?v=$id"
            }
            val ytTitle = str(e, "title")
            val lower = ytTitle.lowercase()
            val channel = str(e, "channel").ifBlank { str(e, "uploader") }
            val dur = if (e.isNull("duration")) 0 else e.optDouble("duration", 0.0).toInt()

            var score = 0
            if (durationSec > 0 && dur > 0) {
                val d = abs(dur - durationSec)
                score += when {
                    d <= 3 -> 50
                    d <= 10 -> 35
                    d <= 20 -> 15
                    d > 45 -> -40
                    else -> 0
                }
            }
            if (channel.endsWith("- Topic", ignoreCase = true)) score += 30
            if (lower.contains("official audio") || lower.contains("audio oficial")) score += 10
            for (w in unwanted) if (lower.contains(w) && !wanted.contains(w)) score -= 35
            if (dur > 900) score -= 20 // recopilaciones / álbumes completos
            if (firstWord != null) score += if (lower.contains(firstWord)) 10 else -15

            if (score > bestScore) {
                bestScore = score
                best = TrackMatch(
                    url = url, title = ytTitle, channel = channel, durationSec = dur,
                    thumbnail = if (id.isNotBlank()) "https://i.ytimg.com/vi/$id/mqdefault.jpg" else null,
                    confident = false
                )
            }
        }
        val needed = if (durationSec > 0) 35 else 25
        return best?.copy(confident = bestScore >= needed)
    }

    private fun str(o: JSONObject, key: String): String =
        if (o.isNull(key)) "" else o.optString(key, "")
}
