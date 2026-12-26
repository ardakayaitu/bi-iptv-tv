package app.bikontrol.iptv.data

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object XtreamClient {

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun optStr(obj: JSONObject, vararg keys: String): String {
        for (k in keys) {
            if (!obj.has(k) || obj.isNull(k)) continue
            val v = obj.opt(k)
            val s = when (v) {
                is String -> v.trim()
                is Number -> v.toString()
                else -> ""
            }
            if (s.isNotEmpty()) return s
        }
        return ""
    }

    private fun decodeMaybeBase64(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        return try {
            val bytes = Base64.decode(t, Base64.DEFAULT)
            val decoded = String(bytes, Charsets.UTF_8)
            if (decoded.isNotBlank() && !decoded.contains('\uFFFD')) decoded else t
        } catch (_: Throwable) {
            t
        }
    }

    private suspend fun getText(url: String): String = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "BiIPTV-TV/1.0")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Sunucu hatası (${resp.code})")
            resp.body?.string().orEmpty()
        }
    }

    private fun apiUrl(src: IptvSource, action: String, extra: String = ""): String {
        val base = src.serverUrl.trim().trimEnd('/')
        return "$base/player_api.php?username=${enc(src.username)}&password=${enc(src.password)}&action=$action$extra"
    }

    fun buildLiveUrl(src: IptvSource, streamId: String): String {
        val base = src.serverUrl.trim().trimEnd('/')
        return "$base/live/${enc(src.username)}/${enc(src.password)}/$streamId.ts"
    }

    fun buildVodUrl(src: IptvSource, streamId: String, ext: String): String {
        val base = src.serverUrl.trim().trimEnd('/')
        val cleanExt = ext.trim().trimStart('.').ifEmpty { "mp4" }
        return "$base/movie/${enc(src.username)}/${enc(src.password)}/$streamId.$cleanExt"
    }

    fun buildEpisodeUrl(src: IptvSource, episodeId: String, ext: String): String {
        val base = src.serverUrl.trim().trimEnd('/')
        val cleanExt = ext.trim().trimStart('.').ifEmpty { "mp4" }
        return "$base/series/${enc(src.username)}/${enc(src.password)}/$episodeId.$cleanExt"
    }

    suspend fun syncSource(
        db: IptvDatabase,
        src: IptvSource,
        onProgress: (String) -> Unit = {},
    ): SyncResult = withContext(Dispatchers.IO) {
        if (src.sourceType == "m3u_url") {
            onProgress("M3U listesi indiriliyor...")
            val content = getText(src.serverUrl)
            onProgress("Kanallar işleniyor...")
            val channels = parseM3u(src.id, content)
            val liveCount = db.replaceSourceChannels(src.id, channels)
            db.updateSyncStats(src.id, liveCount, 0, 0)
            return@withContext SyncResult(liveCount, 0, 0)
        }

        // Xtream Codes
        onProgress("Canlı kanallar indiriliyor...")
        val liveCats = parseCategoryMap(runCatching { getText(apiUrl(src, "get_live_categories")) }.getOrDefault("[]"))
        val liveJson = getText(apiUrl(src, "get_live_streams"))
        onProgress("Canlı kanallar kaydediliyor...")
        val liveList = parseLiveStreams(src, liveCats, liveJson)
        val liveCount = db.replaceSourceChannels(src.id, liveList)

        val vodCount = runCatching {
            onProgress("Filmler indiriliyor...")
            val vodCats = parseCategoryMap(runCatching { getText(apiUrl(src, "get_vod_categories")) }.getOrDefault("[]"))
            val vodJson = getText(apiUrl(src, "get_vod_streams"))
            val vodList = parseVodStreams(src.id, vodCats, vodJson)
            onProgress("Filmler kaydediliyor (${vodList.size})...")
            db.replaceSourceVod(src.id, vodList)
        }.getOrDefault(0)

        val seriesCount = runCatching {
            onProgress("Diziler indiriliyor...")
            val serCats = parseCategoryMap(runCatching { getText(apiUrl(src, "get_series_categories")) }.getOrDefault("[]"))
            val serJson = getText(apiUrl(src, "get_series"))
            val serList = parseSeriesStreams(src.id, serCats, serJson)
            onProgress("Diziler kaydediliyor (${serList.size})...")
            db.replaceSourceSeries(src.id, serList)
        }.getOrDefault(0)

        db.updateSyncStats(src.id, liveCount, vodCount, seriesCount)
        SyncResult(liveCount, vodCount, seriesCount)
    }

    private fun parseCategoryMap(jsonStr: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val arr = runCatching { JSONArray(jsonStr) }.getOrNull() ?: return map
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val cid = optStr(o, "category_id")
            val name = optStr(o, "category_name")
            if (cid.isNotEmpty() && name.isNotEmpty()) map[cid] = name
        }
        return map
    }

    private fun parseLiveStreams(src: IptvSource, cats: Map<String, String>, jsonStr: String): List<IptvChannel> {
        val arr = runCatching { JSONArray(jsonStr) }.getOrNull() ?: return emptyList()
        val out = ArrayList<IptvChannel>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val sid = optStr(o, "stream_id")
            val name = optStr(o, "name")
            if (sid.isEmpty() || name.isEmpty()) continue
            val cid = optStr(o, "category_id")
            out += IptvChannel(
                sourceId = src.id,
                streamId = sid,
                name = name,
                groupName = cats[cid].orEmpty(),
                logoUrl = optStr(o, "stream_icon"),
                epgChannelId = optStr(o, "epg_channel_id"),
                streamUrl = buildLiveUrl(src, sid),
            )
        }
        return out
    }

    private fun parseRatingScore(ratingStr: String, rating5BasedStr: String): Pair<String, Double> {
        val raw10 = ratingStr.trim().replace(',', '.').toDoubleOrNull()
        if (raw10 != null && raw10 in 0.1..10.0) {
            return ("%.1f".format(java.util.Locale.US, raw10)) to raw10
        }
        val raw5 = rating5BasedStr.trim().replace(',', '.').toDoubleOrNull()
        if (raw5 != null && raw5 in 0.1..5.0) {
            val scaled = raw5 * 2.0
            return ("%.1f".format(java.util.Locale.US, scaled)) to scaled
        }
        return "" to 0.0
    }

    private fun parseVodStreams(sourceId: String, cats: Map<String, String>, jsonStr: String): List<IptvVodItem> {
        val arr = runCatching { JSONArray(jsonStr) }.getOrNull() ?: return emptyList()
        val out = ArrayList<IptvVodItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val sid = optStr(o, "stream_id")
            val name = optStr(o, "name")
            if (sid.isEmpty() || name.isEmpty()) continue
            val cid = optStr(o, "category_id")
            val ext = optStr(o, "container_extension").trimStart('.').ifEmpty { "mp4" }
            val tmdb = MediaVariantUtils.sanitizeTmdbId(optStr(o, "tmdb", "tmdb_id"))
            val (ratingTxt, ratingNum) = parseRatingScore(optStr(o, "rating"), optStr(o, "rating_5based"))
            out += IptvVodItem(
                sourceId = sourceId,
                streamId = sid,
                name = name,
                groupName = cats[cid].orEmpty(),
                posterUrl = optStr(o, "stream_icon"),
                containerExtension = ext,
                rating = ratingTxt,
                ratingNum = ratingNum,
                tmdbId = tmdb,
            )
        }
        return out
    }

    private fun parseSeriesStreams(sourceId: String, cats: Map<String, String>, jsonStr: String): List<IptvSeriesItem> {
        val arr = runCatching { JSONArray(jsonStr) }.getOrNull() ?: return emptyList()
        val out = ArrayList<IptvSeriesItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val sid = optStr(o, "series_id")
            val name = optStr(o, "name")
            if (sid.isEmpty() || name.isEmpty()) continue
            val cid = optStr(o, "category_id")
            val tmdb = MediaVariantUtils.sanitizeTmdbId(optStr(o, "tmdb", "tmdb_id"))
            val (ratingTxt, ratingNum) = parseRatingScore(optStr(o, "rating"), optStr(o, "rating_5based"))
            out += IptvSeriesItem(
                sourceId = sourceId,
                seriesId = sid,
                name = name,
                groupName = cats[cid].orEmpty(),
                coverUrl = optStr(o, "cover"),
                plot = optStr(o, "plot"),
                rating = ratingTxt,
                ratingNum = ratingNum,
                releaseDate = optStr(o, "releaseDate", "release_date"),
                tmdbId = tmdb,
            )
        }
        return out
    }

    private fun parseM3u(sourceId: String, content: String): List<IptvChannel> {
        val lines = content.replace("\r\n", "\n").split('\n')
        val out = mutableListOf<IptvChannel>()
        var pendingName = ""
        var pendingGroup = ""
        var pendingLogo = ""
        var pendingEpg = ""
        var idx = 1

        val logoRe = Regex("tvg-logo=\"([^\"]*)\"")
        val groupRe = Regex("group-title=\"([^\"]*)\"")
        val epgRe = Regex("tvg-id=\"([^\"]*)\"")

        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                pendingLogo = logoRe.find(line)?.groupValues?.get(1).orEmpty()
                pendingGroup = groupRe.find(line)?.groupValues?.get(1).orEmpty()
                pendingEpg = epgRe.find(line)?.groupValues?.get(1).orEmpty()
                pendingName = line.substringAfterLast(',', "").trim()
            } else if (!line.startsWith("#") && (line.startsWith("http://") || line.startsWith("https://"))) {
                if (pendingName.isNotEmpty()) {
                    out += IptvChannel(
                        sourceId = sourceId,
                        streamId = "m3u_$idx",
                        name = pendingName,
                        groupName = pendingGroup.ifEmpty { "Genel" },
                        logoUrl = pendingLogo,
                        epgChannelId = pendingEpg,
                        streamUrl = line,
                    )
                    idx++
                }
                pendingName = ""; pendingGroup = ""; pendingLogo = ""; pendingEpg = ""
            }
        }
        return out
    }

    suspend fun fetchVodInfo(src: IptvSource, vod: IptvVodItem): IptvVodInfo = withContext(Dispatchers.IO) {
        if (src.sourceType != "xtream") return@withContext IptvVodInfo()
        val txt = getText(apiUrl(src, "get_vod_info", "&vod_id=${enc(vod.streamId)}"))
        val root = runCatching { JSONObject(txt) }.getOrNull() ?: return@withContext IptvVodInfo()
        val info = root.optJSONObject("info") ?: return@withContext IptvVodInfo()
        val backdrops = info.optJSONArray("backdrop_path")
        val backdrop = if (backdrops != null && backdrops.length() > 0) backdrops.optString(0) else optStr(info, "movie_image")
        IptvVodInfo(
            plot = optStr(info, "plot", "description"),
            cast = optStr(info, "cast", "actors"),
            director = optStr(info, "director"),
            genre = optStr(info, "genre"),
            releaseDate = optStr(info, "releasedate", "releaseDate"),
            duration = optStr(info, "duration"),
            rating = optStr(info, "rating"),
            backdropUrl = backdrop,
        )
    }

    suspend fun fetchSeriesDetail(src: IptvSource, series: IptvSeriesItem): IptvSeriesDetail = withContext(Dispatchers.IO) {
        val txt = getText(apiUrl(src, "get_series_info", "&series_id=${enc(series.seriesId)}"))
        val root = JSONObject(txt)
        val info = root.optJSONObject("info") ?: JSONObject()
        val episodesObj = root.optJSONObject("episodes") ?: JSONObject()
        val episodes = mutableListOf<IptvEpisode>()
        val seasonSet = sortedSetOf<Int>()

        val keys = episodesObj.keys()
        while (keys.hasNext()) {
            val sKey = keys.next()
            val sNum = sKey.toIntOrNull() ?: continue
            val arr = episodesObj.optJSONArray(sKey) ?: continue
            seasonSet += sNum
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                val id = optStr(e, "id")
                if (id.isEmpty()) continue
                val epNum = optStr(e, "episode_num").toIntOrNull() ?: (i + 1)
                val eInfo = e.optJSONObject("info")
                episodes += IptvEpisode(
                    id = id,
                    season = sNum,
                    episodeNum = epNum,
                    title = optStr(e, "title").ifEmpty { "Bölüm $epNum" },
                    containerExtension = optStr(e, "container_extension").trimStart('.').ifEmpty { "mp4" },
                    duration = if (eInfo != null) optStr(eInfo, "duration") else "",
                    plot = if (eInfo != null) optStr(eInfo, "plot") else "",
                )
            }
        }
        episodes.sortWith(compareBy({ it.season }, { it.episodeNum }))

        IptvSeriesDetail(
            seriesId = series.seriesId,
            name = optStr(info, "name").ifEmpty { series.name },
            coverUrl = optStr(info, "cover").ifEmpty { series.coverUrl },
            plot = optStr(info, "plot").ifEmpty { series.plot },
            cast = optStr(info, "cast"),
            genre = optStr(info, "genre"),
            releaseDate = optStr(info, "releaseDate", "release_date").ifEmpty { series.releaseDate },
            rating = optStr(info, "rating").ifEmpty { series.rating },
            seasons = seasonSet.toList(),
            episodes = episodes,
        )
    }

    suspend fun fetchShortEpg(src: IptvSource, streamId: String): List<EpgEntry> = withContext(Dispatchers.IO) {
        if (src.sourceType != "xtream") return@withContext emptyList()
        val txt = runCatching { getText(apiUrl(src, "get_short_epg", "&stream_id=${enc(streamId)}&limit=6")) }
            .getOrNull() ?: return@withContext emptyList()
        val root = runCatching { JSONObject(txt) }.getOrNull() ?: return@withContext emptyList()
        val arr = root.optJSONArray("epg_listings") ?: return@withContext emptyList()
        val out = mutableListOf<EpgEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val title = decodeMaybeBase64(optStr(o, "title"))
            if (title.isEmpty()) continue
            out += EpgEntry(
                title = title,
                description = decodeMaybeBase64(optStr(o, "description")),
                start = optStr(o, "start").substringAfter(' ', optStr(o, "start")).take(5),
                end = optStr(o, "end").substringAfter(' ', optStr(o, "end")).take(5),
            )
        }
        out
    }
}
