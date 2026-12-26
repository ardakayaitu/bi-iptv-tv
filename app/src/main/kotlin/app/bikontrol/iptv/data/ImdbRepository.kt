package app.bikontrol.iptv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object ImdbRepository {

    private const val CINEMETA_BASE = "https://v3-cinemeta.strem.io"
    private val checkedKeys = ConcurrentHashMap.newKeySet<String>()

    private fun splitTrailingYear(raw: String): Pair<String, String?> {
        val t = raw.trim()
        val open = t.lastIndexOf('(')
        val close = t.indexOf(')', startIndex = open.coerceAtLeast(0))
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

    suspend fun fetchImdbRating(cleanTitle: String, isSeries: Boolean): Pair<String, Double>? =
        withContext(Dispatchers.IO) {
            val (nameOnly, targetYear) = splitTrailingYear(cleanTitle)
            if (nameOnly.isBlank()) return@withContext null

            val type = if (isSeries) "series" else "movie"
            val url = "$CINEMETA_BASE/catalog/$type/top/search=${encPath(nameOnly)}.json"
            val req = Request.Builder().url(url).header("User-Agent", "BiIPTV-TV/1.0").build()

            val body = runCatching {
                XtreamClient.httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) null else resp.body?.string()
                }
            }.getOrNull() ?: return@withContext null

            val metas = runCatching { JSONObject(body).optJSONArray("metas") }.getOrNull()
                ?: return@withContext null

            var bestFallback: Pair<String, Double>? = null
            for (i in 0 until minOf(metas.length(), 5)) {
                val m = metas.optJSONObject(i) ?: continue
                val ratingStr = m.optString("imdbRating").trim().replace(',', '.')
                val score = ratingStr.toDoubleOrNull() ?: continue
                if (score !in 0.1..10.0) continue
                val formatted = "%.1f".format(Locale.US, score)
                val rel = m.optString("releaseInfo").ifEmpty { m.optString("year") }.trim()
                if (targetYear != null && rel.startsWith(targetYear)) {
                    return@withContext formatted to score
                }
                if (bestFallback == null) {
                    bestFallback = formatted to score
                }
            }
            bestFallback
        }

    suspend fun enrichMissingVodRatings(
        db: IptvDatabase,
        items: List<IptvVodItem>,
        maxToFetch: Int = 24,
        onUpdated: suspend (canonicalKey: String, rating: String, ratingNum: Double) -> Unit,
    ) = coroutineScope {
        val pending = items
            .filter { it.ratingNum <= 0.0 && it.canonicalKey.isNotBlank() && checkedKeys.add("vod:${it.canonicalKey}") }
            .distinctBy { it.canonicalKey }
            .take(maxToFetch)
        if (pending.isEmpty()) return@coroutineScope

        val sem = Semaphore(4)
        pending.map { item ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val found = fetchImdbRating(item.cleanTitle.ifBlank { item.name }, isSeries = false)
                    if (found != null) {
                        db.updateVodRatingByCanonicalKey(item.canonicalKey, found.first, found.second)
                        onUpdated(item.canonicalKey, found.first, found.second)
                    }
                }
            }
        }.awaitAll()
    }

    suspend fun enrichMissingSeriesRatings(
        db: IptvDatabase,
        items: List<IptvSeriesItem>,
        maxToFetch: Int = 24,
        onUpdated: suspend (canonicalKey: String, rating: String, ratingNum: Double) -> Unit,
    ) = coroutineScope {
        val pending = items
            .filter { it.ratingNum <= 0.0 && it.canonicalKey.isNotBlank() && checkedKeys.add("ser:${it.canonicalKey}") }
            .distinctBy { it.canonicalKey }
            .take(maxToFetch)
        if (pending.isEmpty()) return@coroutineScope

        val sem = Semaphore(4)
        pending.map { item ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val found = fetchImdbRating(item.cleanTitle.ifBlank { item.name }, isSeries = true)
                    if (found != null) {
                        db.updateSeriesRatingByCanonicalKey(item.canonicalKey, found.first, found.second)
                        onUpdated(item.canonicalKey, found.first, found.second)
                    }
                }
            }
        }.awaitAll()
    }
}
