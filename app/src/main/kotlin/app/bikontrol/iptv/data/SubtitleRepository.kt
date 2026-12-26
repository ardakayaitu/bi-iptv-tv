package app.bikontrol.iptv.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URLEncoder
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlin.math.roundToLong

object SubtitleRepository {

    private const val CINEMETA_BASE = "https://v3-cinemeta.strem.io"
    private const val STREMIO_OPENSUB_BASE = "https://opensubtitles-v3.strem.io"
    private const val SUBDL_API_BASE = "https://api.subdl.com/api/v1/subtitles"
    private const val SUBDL_DL_BASE = "https://dl.subdl.com"

    /** Windows-1254 (Turkish) high-byte mapping table (0x80..0xFF). */
    private val CP1254_TABLE = charArrayOf(
        '\u20AC', '\u0081', '\u201A', '\u0192', '\u201E', '\u2026', '\u2020', '\u2021',
        '\u02C6', '\u2030', '\u0160', '\u2039', '\u0152', '\u008D', '\u008E', '\u008F',
        '\u0090', '\u2018', '\u2019', '\u201C', '\u201D', '\u2022', '\u2013', '\u2014',
        '\u02DC', '\u2122', '\u0161', '\u203A', '\u0153', '\u009D', '\u009E', '\u0178',
        '\u00A0', '\u00A1', '\u00A2', '\u00A3', '\u00A4', '\u00A5', '\u00A6', '\u00A7',
        '\u00A8', '\u00A9', '\u00AA', '\u00AB', '\u00AC', '\u00AD', '\u00AE', '\u00AF',
        '\u00B0', '\u00B1', '\u00B2', '\u00B3', '\u00B4', '\u00B5', '\u00B6', '\u00B7',
        '\u00B8', '\u00B9', '\u00BA', '\u00BB', '\u00BC', '\u00BD', '\u00BE', '\u00BF',
        '\u00C0', '\u00C1', '\u00C2', '\u00C3', '\u00C4', '\u00C5', '\u00C6', '\u00C7',
        '\u00C8', '\u00C9', '\u00CA', '\u00CB', '\u00CC', '\u00CD', '\u00CE', '\u00CF',
        '\u011E', '\u00D1', '\u00D2', '\u00D3', '\u00D4', '\u00D5', '\u00D6', '\u00D7',
        '\u00D8', '\u00D9', '\u00DA', '\u00DB', '\u00DC', '\u0130', '\u015E', '\u00DF',
        '\u00E0', '\u00E1', '\u00E2', '\u00E3', '\u00E4', '\u00E5', '\u00E6', '\u00E7',
        '\u00E8', '\u00E9', '\u00EA', '\u00EB', '\u00EC', '\u00ED', '\u00EE', '\u00EF',
        '\u011F', '\u00F1', '\u00F2', '\u00F3', '\u00F4', '\u00F5', '\u00F6', '\u00F7',
        '\u00F8', '\u00F9', '\u00FA', '\u00FB', '\u00FC', '\u0131', '\u015F', '\u00FF',
    )

    fun normalizeToUtf8(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        val utf8Decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
        try {
            return utf8Decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        } catch (_: Throwable) {
            // Fall through to UTF-16 / CP1254
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        val sb = StringBuilder(bytes.size)
        for (b in bytes) {
            val u = b.toInt() and 0xFF
            if (u < 0x80) sb.append(u.toChar()) else sb.append(CP1254_TABLE[u - 0x80])
        }
        return sb.toString()
    }

    private fun normalizeLang(raw: String): String = when (raw.trim().lowercase()) {
        "tur", "tr", "turkish" -> "tr"
        "eng", "en", "english" -> "en"
        "deu", "ger", "de" -> "de"
        "fra", "fre", "fr" -> "fr"
        "spa", "es" -> "es"
        "ita", "it" -> "it"
        else -> raw.trim().lowercase()
    }

    private fun langMatches(subLang: String, filterCsv: String): Boolean {
        val norm = normalizeLang(subLang)
        val wanted = filterCsv.split(',').map(::normalizeLang).filter { it.isNotEmpty() }
        return wanted.isEmpty() || wanted.contains(norm)
    }

    private fun splitTrailingYear(raw: String): Pair<String, String?> {
        val t = raw.trim()
        val open = t.lastIndexOf('(')
        val close = t.indexOf(')', startIndex = (open.coerceAtLeast(0)))
        if (open >= 0 && close > open) {
            val inner = t.substring(open + 1, close).trim()
            if (inner.length == 4 && inner.all { it.isDigit() }) {
                val name = t.substring(0, open).trim()
                if (name.isNotEmpty()) return name to inner
            }
        }
        return t to null
    }

    private fun encPath(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private suspend fun httpGetBytes(url: String): ByteArray = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).header("User-Agent", "BiIPTV-TV/1.0").build()
        XtreamClient.httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            resp.body?.bytes() ?: ByteArray(0)
        }
    }

    private suspend fun resolveImdbCandidates(query: String, isSeries: Boolean): List<Triple<String, String, String>> {
        val (cleanName, targetYear) = splitTrailingYear(query)
        if (cleanName.isEmpty()) return emptyList()
        val type = if (isSeries) "series" else "movie"
        val url = "$CINEMETA_BASE/catalog/$type/top/search=${encPath(cleanName)}.json"
        val txt = String(httpGetBytes(url), Charsets.UTF_8)
        val metas = JSONObject(txt).optJSONArray("metas") ?: return emptyList()

        data class Cand(val id: String, val name: String, val year: String, val yearMatch: Boolean)
        val list = mutableListOf<Cand>()
        for (i in 0 until metas.length()) {
            val m = metas.optJSONObject(i) ?: continue
            val id = m.optString("id").ifEmpty { m.optString("imdb_id") }.trim()
            if (!id.startsWith("tt")) continue
            val name = m.optString("name", cleanName).trim()
            val rel = m.optString("releaseInfo").ifEmpty { m.optString("year") }.trim()
            val ym = targetYear != null && rel.startsWith(targetYear)
            list += Cand(id, name, rel, ym)
        }
        if (targetYear != null) list.sortByDescending { it.yearMatch }
        return list.take(3).map { Triple(it.id, it.name, it.year) }
    }

    suspend fun search(
        query: String,
        languages: String = "tr",
        isSeries: Boolean = false,
        season: Int? = null,
        episode: Int? = null,
        subdlApiKey: String = "",
    ): List<SubtitleSearchResult> {
        val results = mutableListOf<SubtitleSearchResult>()

        // 1. Stremio (Cinemeta + OpenSubtitles v3) — zero API key!
        runCatching {
            results += searchStremio(query, languages, isSeries, season, episode)
        }

        // 2. Optional Subdl API
        if (subdlApiKey.isNotBlank()) {
            runCatching {
                results += searchSubdl(subdlApiKey.trim(), query, languages, isSeries, season, episode)
            }
        }

        return results.sortedBy { if (it.language.startsWith("tr")) 0 else 1 }
    }

    private suspend fun searchStremio(
        query: String,
        languages: String,
        isSeriesInput: Boolean,
        season: Int?,
        episode: Int?,
    ): List<SubtitleSearchResult> {
        var isSeries = isSeriesInput || (season != null && season > 0) || (episode != null && episode > 0)
        var candidates = resolveImdbCandidates(query, isSeries)
        if (candidates.isEmpty() && !isSeries) {
            val sc = resolveImdbCandidates(query, true)
            if (sc.isNotEmpty()) {
                candidates = sc
                isSeries = true
            }
        }
        for ((imdbId, title, releaseInfo) in candidates) {
            val url = if (isSeries) {
                val s = season?.takeIf { it > 0 } ?: 1
                val e = episode?.takeIf { it > 0 } ?: 1
                "$STREMIO_OPENSUB_BASE/subtitles/series/$imdbId:$s:$e.json"
            } else {
                "$STREMIO_OPENSUB_BASE/subtitles/movie/$imdbId.json"
            }
            val body = runCatching { String(httpGetBytes(url), Charsets.UTF_8) }.getOrNull() ?: continue
            val arr = runCatching { JSONObject(body).optJSONArray("subtitles") }.getOrNull() ?: continue
            val matched = mutableListOf<SubtitleSearchResult>()
            val epTag = if (isSeries) {
                val s = season?.takeIf { it > 0 } ?: 1
                val e = episode?.takeIf { it > 0 } ?: 1
                " S%02dE%02d".format(s, e)
            } else ""
            val yrTag = if (releaseInfo.isNotEmpty()) " ($releaseInfo)" else ""

            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val subUrl = o.optString("url").trim()
                val rawLang = o.optString("lang").trim()
                if (subUrl.isEmpty() || !langMatches(rawLang, languages)) continue
                val normLang = normalizeLang(rawLang)
                val sid = o.optString("id", "$imdbId-$i")
                matched += SubtitleSearchResult(
                    id = "stremio-$sid",
                    provider = "stremio",
                    title = title,
                    releaseName = "$title$yrTag$epTag • #${matched.size + 1}",
                    language = normLang,
                    season = if (isSeries) (season ?: 1) else null,
                    episode = if (isSeries) (episode ?: 1) else null,
                    downloadUrl = subUrl,
                    fileName = "${title}${epTag}_${normLang}.srt",
                )
            }
            if (matched.isNotEmpty()) return matched
        }
        return emptyList()
    }

    private suspend fun searchSubdl(
        apiKey: String,
        query: String,
        languages: String,
        isSeries: Boolean,
        season: Int?,
        episode: Int?,
    ): List<SubtitleSearchResult> {
        val langsUp = languages.split(',').map { it.trim().uppercase() }.filter { it.isNotEmpty() }.joinToString(",")
        val sb = StringBuilder("$SUBDL_API_BASE?api_key=${encPath(apiKey)}&film_name=${encPath(query)}&languages=${langsUp.ifEmpty { "TR" }}&subs_per_page=20")
        sb.append(if (isSeries) "&type=tv" else "&type=movie")
        if (season != null && season > 0) sb.append("&season_number=$season")
        if (episode != null && episode > 0) sb.append("&episode_number=$episode")
        val txt = String(httpGetBytes(sb.toString()), Charsets.UTF_8)
        val arr = JSONObject(txt).optJSONArray("subtitles") ?: return emptyList()
        val out = mutableListOf<SubtitleSearchResult>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val relUrl = o.optString("url").trim()
            if (relUrl.isEmpty()) continue
            val dlUrl = if (relUrl.startsWith("http")) relUrl else "$SUBDL_DL_BASE${if (relUrl.startsWith("/")) "" else "/"}$relUrl"
            val release = o.optString("release_name").ifEmpty { o.optString("name", "Altyazı") }
            val lang = normalizeLang(o.optString("lang").ifEmpty { o.optString("language", "tr") })
            out += SubtitleSearchResult(
                id = "subdl-$i-${relUrl.take(16)}",
                provider = "subdl",
                title = o.optString("name", release),
                releaseName = release,
                language = lang,
                season = o.optInt("season", 0).takeIf { it > 0 },
                episode = o.optInt("episode", 0).takeIf { it > 0 },
                downloadUrl = dlUrl,
                fileName = if (release.endsWith(".srt") || release.endsWith(".zip")) release else "$release.srt",
            )
        }
        return out
    }

    private fun extractFromZip(bytes: ByteArray): Pair<String, ByteArray>? {
        val zis = ZipInputStream(ByteArrayInputStream(bytes))
        var bestName: String? = null
        var bestBytes: ByteArray? = null
        var bestPrio = 99
        while (true) {
            val entry = zis.nextEntry ?: break
            if (!entry.isDirectory) {
                val n = entry.name
                val ext = n.substringAfterLast('.', "").lowercase()
                val prio = when (ext) {
                    "srt" -> 0
                    "ass", "ssa" -> 1
                    "vtt" -> 2
                    else -> 99
                }
                if (prio < bestPrio) {
                    bestPrio = prio
                    bestName = n.substringAfterLast('/')
                    bestBytes = zis.readBytes()
                }
            }
            zis.closeEntry()
        }
        return if (bestName != null && bestBytes != null) bestName to bestBytes else null
    }

    /** Download, unzip if needed, normalize CP1254/UTF-16 to UTF-8, and return SRT text. */
    suspend fun downloadSubtitleText(item: SubtitleSearchResult): String {
        val raw = httpGetBytes(item.downloadUrl)
        val isZip = raw.size >= 2 && raw[0] == 'P'.code.toByte() && raw[1] == 'K'.code.toByte()
        val finalBytes = if (isZip || item.fileName.lowercase().endsWith(".zip")) {
            extractFromZip(raw)?.second ?: throw IllegalStateException("ZIP içinde altyazı bulunamadı")
        } else {
            raw
        }
        return normalizeToUtf8(finalBytes)
    }

    private val srtTimeRe = Regex("(\\d{2}):(\\d{2}):(\\d{2}),(\\d{3})")

    /** Shift all SRT timestamps by [delaySeconds] (positive = later, negative = earlier). */
    fun shiftSrtTimestamps(srt: String, delaySeconds: Double): String {
        if (kotlin.math.abs(delaySeconds) < 0.01) return srt
        val deltaMs = (delaySeconds * 1000.0).roundToLong()
        return srtTimeRe.replace(srt) { m ->
            val h = m.groupValues[1].toLong()
            val min = m.groupValues[2].toLong()
            val s = m.groupValues[3].toLong()
            val ms = m.groupValues[4].toLong()
            val total = (h * 3600_000L + min * 60_000L + s * 1000L + ms + deltaMs).coerceAtLeast(0L)
            val nh = total / 3600_000L
            val nmin = (total % 3600_000L) / 60_000L
            val ns = (total % 60_000L) / 1000L
            val nms = total % 1000L
            "%02d:%02d:%02d,%03d".format(nh, nmin, ns, nms)
        }
    }

    fun writeCachedSrt(context: Context, rawText: String, delaySeconds: Double): File {
        val dir = File(context.cacheDir, "subtitles_cache").apply { mkdirs() }
        // Keep cache small
        val existing = dir.listFiles()?.sortedBy { it.lastModified() }.orEmpty()
        if (existing.size > 20) {
            existing.take(existing.size - 20).forEach { it.delete() }
        }
        val shifted = shiftSrtTimestamps(rawText, delaySeconds)
        val outFile = File(dir, "sub_${UUID.randomUUID().toString().take(8)}.srt")
        outFile.writeText(shifted, Charsets.UTF_8)
        return outFile
    }
}
