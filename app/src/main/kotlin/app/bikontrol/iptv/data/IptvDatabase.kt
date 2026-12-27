package app.bikontrol.iptv.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class IptvDatabase(context: Context) : SQLiteOpenHelper(context, "bi_iptv.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE iptv_sources (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                source_type TEXT NOT NULL,
                server_url TEXT NOT NULL,
                username TEXT NOT NULL DEFAULT '',
                password TEXT NOT NULL DEFAULT '',
                last_synced_at TEXT NOT NULL DEFAULT '',
                live_count INTEGER NOT NULL DEFAULT 0,
                vod_count INTEGER NOT NULL DEFAULT 0,
                series_count INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE iptv_channels (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                source_id TEXT NOT NULL,
                stream_id TEXT NOT NULL,
                name TEXT NOT NULL,
                name_norm TEXT NOT NULL,
                group_name TEXT NOT NULL DEFAULT '',
                logo_url TEXT NOT NULL DEFAULT '',
                epg_channel_id TEXT NOT NULL DEFAULT '',
                stream_url TEXT NOT NULL DEFAULT '',
                is_favorite INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_ch_src ON iptv_channels(source_id)")
        db.execSQL("CREATE INDEX idx_ch_grp ON iptv_channels(group_name)")
        db.execSQL("CREATE INDEX idx_ch_norm ON iptv_channels(name_norm)")

        db.execSQL(
            """
            CREATE TABLE iptv_vod (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                source_id TEXT NOT NULL,
                stream_id TEXT NOT NULL,
                name TEXT NOT NULL,
                name_norm TEXT NOT NULL,
                group_name TEXT NOT NULL DEFAULT '',
                poster_url TEXT NOT NULL DEFAULT '',
                container_extension TEXT NOT NULL DEFAULT 'mp4',
                rating TEXT NOT NULL DEFAULT '',
                rating_num REAL NOT NULL DEFAULT 0,
                is_favorite INTEGER NOT NULL DEFAULT 0,
                tmdb_id TEXT NOT NULL DEFAULT '',
                canonical_key TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_vod_src ON iptv_vod(source_id)")
        db.execSQL("CREATE INDEX idx_vod_grp ON iptv_vod(group_name)")
        db.execSQL("CREATE INDEX idx_vod_norm ON iptv_vod(name_norm)")
        db.execSQL("CREATE INDEX idx_vod_ckey ON iptv_vod(canonical_key)")
        db.execSQL("CREATE INDEX idx_vod_rating ON iptv_vod(rating_num DESC)")

        db.execSQL(
            """
            CREATE TABLE iptv_series (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                source_id TEXT NOT NULL,
                series_id TEXT NOT NULL,
                name TEXT NOT NULL,
                name_norm TEXT NOT NULL,
                group_name TEXT NOT NULL DEFAULT '',
                cover_url TEXT NOT NULL DEFAULT '',
                plot TEXT NOT NULL DEFAULT '',
                rating TEXT NOT NULL DEFAULT '',
                rating_num REAL NOT NULL DEFAULT 0,
                release_date TEXT NOT NULL DEFAULT '',
                is_favorite INTEGER NOT NULL DEFAULT 0,
                tmdb_id TEXT NOT NULL DEFAULT '',
                canonical_key TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_ser_src ON iptv_series(source_id)")
        db.execSQL("CREATE INDEX idx_ser_grp ON iptv_series(group_name)")
        db.execSQL("CREATE INDEX idx_ser_norm ON iptv_series(name_norm)")
        db.execSQL("CREATE INDEX idx_ser_ckey ON iptv_series(canonical_key)")
        db.execSQL("CREATE INDEX idx_ser_rating ON iptv_series(rating_num DESC)")

        db.execSQL(
            """
            CREATE TABLE iptv_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                source_id TEXT NOT NULL,
                media_type TEXT NOT NULL,
                item_key TEXT NOT NULL,
                title TEXT NOT NULL,
                subtitle TEXT NOT NULL DEFAULT '',
                poster_url TEXT NOT NULL DEFAULT '',
                position_secs REAL NOT NULL DEFAULT 0,
                duration_secs REAL NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL DEFAULT 0,
                UNIQUE(media_type, item_key)
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE app_prefs (
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            runCatching { db.execSQL("ALTER TABLE iptv_vod ADD COLUMN rating_num REAL NOT NULL DEFAULT 0") }
            runCatching { db.execSQL("ALTER TABLE iptv_series ADD COLUMN rating_num REAL NOT NULL DEFAULT 0") }
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_vod_rating ON iptv_vod(rating_num DESC)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_ser_rating ON iptv_series(rating_num DESC)")
            db.execSQL(
                "UPDATE iptv_vod SET rating_num = CASE WHEN CAST(REPLACE(rating, ',', '.') AS REAL) BETWEEN 0.1 AND 10.0 THEN CAST(REPLACE(rating, ',', '.') AS REAL) ELSE 0 END WHERE rating != ''"
            )
            db.execSQL(
                "UPDATE iptv_series SET rating_num = CASE WHEN CAST(REPLACE(rating, ',', '.') AS REAL) BETWEEN 0.1 AND 10.0 THEN CAST(REPLACE(rating, ',', '.') AS REAL) ELSE 0 END WHERE rating != ''"
            )
        }
    }

    // ==================== SOURCES ====================

    fun listSources(): List<IptvSource> {
        val db = readableDatabase
        val out = mutableListOf<IptvSource>()
        db.rawQuery(
            "SELECT id, name, source_type, server_url, username, password, last_synced_at, live_count, vod_count, series_count FROM iptv_sources ORDER BY name ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out += IptvSource(
                    id = c.getString(0),
                    name = c.getString(1),
                    sourceType = c.getString(2),
                    serverUrl = c.getString(3),
                    username = c.getString(4),
                    password = c.getString(5),
                    lastSyncedAt = c.getString(6),
                    liveCount = c.getInt(7),
                    vodCount = c.getInt(8),
                    seriesCount = c.getInt(9),
                )
            }
        }
        return out
    }

    fun getSource(id: String): IptvSource? {
        return readableDatabase.rawQuery(
            "SELECT id, name, source_type, server_url, username, password, last_synced_at, live_count, vod_count, series_count FROM iptv_sources WHERE id = ?",
            arrayOf(id)
        ).use { c ->
            if (!c.moveToFirst()) null else IptvSource(
                id = c.getString(0),
                name = c.getString(1),
                sourceType = c.getString(2),
                serverUrl = c.getString(3),
                username = c.getString(4),
                password = c.getString(5),
                lastSyncedAt = c.getString(6),
                liveCount = c.getInt(7),
                vodCount = c.getInt(8),
                seriesCount = c.getInt(9),
            )
        }
    }

    fun upsertSource(src: IptvSource) {
        val cv = ContentValues().apply {
            put("id", src.id)
            put("name", src.name.trim())
            put("source_type", src.sourceType)
            put("server_url", src.serverUrl.trim().trimEnd('/'))
            put("username", src.username.trim())
            put("password", src.password)
            put("last_synced_at", src.lastSyncedAt)
            put("live_count", src.liveCount)
            put("vod_count", src.vodCount)
            put("series_count", src.seriesCount)
        }
        writableDatabase.insertWithOnConflict("iptv_sources", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteSource(sourceId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("iptv_channels", "source_id = ?", arrayOf(sourceId))
            db.delete("iptv_vod", "source_id = ?", arrayOf(sourceId))
            db.delete("iptv_series", "source_id = ?", arrayOf(sourceId))
            db.delete("iptv_sources", "id = ?", arrayOf(sourceId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun updateSyncStats(sourceId: String, live: Int, vod: Int, series: Int) {
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        val cv = ContentValues().apply {
            put("last_synced_at", now)
            put("live_count", live)
            put("vod_count", vod)
            put("series_count", series)
        }
        writableDatabase.update("iptv_sources", cv, "id = ?", arrayOf(sourceId))
    }

    // ==================== CHANNELS ====================

    fun replaceSourceChannels(sourceId: String, items: List<IptvChannel>): Int {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val favs = mutableSetOf<String>()
            db.rawQuery(
                "SELECT stream_id FROM iptv_channels WHERE source_id = ? AND is_favorite = 1",
                arrayOf(sourceId)
            ).use { c -> while (c.moveToNext()) favs += c.getString(0) }

            db.delete("iptv_channels", "source_id = ?", arrayOf(sourceId))
            val stmt = db.compileStatement(
                "INSERT INTO iptv_channels (source_id, stream_id, name, name_norm, group_name, logo_url, epg_channel_id, stream_url, is_favorite) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)"
            )
            for (ch in items) {
                stmt.clearBindings()
                stmt.bindString(1, sourceId)
                stmt.bindString(2, ch.streamId)
                stmt.bindString(3, ch.name)
                stmt.bindString(4, MediaVariantUtils.normalizeTurkish(ch.name))
                stmt.bindString(5, ch.groupName)
                stmt.bindString(6, ch.logoUrl)
                stmt.bindString(7, ch.epgChannelId)
                stmt.bindString(8, ch.streamUrl)
                stmt.bindLong(9, if (favs.contains(ch.streamId)) 1L else 0L)
                stmt.executeInsert()
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return items.size
    }

    fun listLiveGroups(): List<String> {
        val out = mutableListOf<String>()
        readableDatabase.rawQuery(
            "SELECT DISTINCT group_name FROM iptv_channels WHERE group_name != '' ORDER BY group_name ASC",
            null
        ).use { c -> while (c.moveToNext()) out += c.getString(0) }
        return out
    }

    fun searchChannels(query: String, groupName: String, favoritesOnly: Boolean, limit: Int = 300): List<IptvChannel> {
        val norm = MediaVariantUtils.normalizeTurkish(query)
        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (norm.isNotEmpty()) {
            clauses += "name_norm LIKE ?"
            args += "%$norm%"
        }
        if (groupName.isNotEmpty()) {
            clauses += "group_name = ?"
            args += groupName
        }
        if (favoritesOnly) {
            clauses += "is_favorite = 1"
        }
        val where = if (clauses.isEmpty()) "" else "WHERE " + clauses.joinToString(" AND ")
        val lim = limit.coerceIn(1, 2000)
        val out = mutableListOf<IptvChannel>()
        readableDatabase.rawQuery(
            """
            SELECT id, source_id, stream_id, name, group_name, logo_url, epg_channel_id, stream_url, is_favorite
            FROM iptv_channels
            $where
            ORDER BY is_favorite DESC, name ASC
            LIMIT $lim
            """.trimIndent(),
            if (args.isEmpty()) null else args.toTypedArray(),
        ).use { c ->
            while (c.moveToNext()) {
                out += IptvChannel(
                    id = c.getLong(0),
                    sourceId = c.getString(1),
                    streamId = c.getString(2),
                    name = c.getString(3),
                    groupName = c.getString(4),
                    logoUrl = c.getString(5),
                    epgChannelId = c.getString(6),
                    streamUrl = c.getString(7),
                    isFavorite = c.getInt(8) != 0,
                )
            }
        }
        return out
    }

    fun toggleChannelFavorite(id: Long): Boolean {
        writableDatabase.execSQL(
            "UPDATE iptv_channels SET is_favorite = CASE WHEN is_favorite = 1 THEN 0 ELSE 1 END WHERE id = ?",
            arrayOf(id)
        )
        return readableDatabase.rawQuery("SELECT is_favorite FROM iptv_channels WHERE id = ?", arrayOf(id.toString()))
            .use { c -> c.moveToFirst() && c.getInt(0) != 0 }
    }

    // ==================== VOD ====================

    fun replaceSourceVod(sourceId: String, items: List<IptvVodItem>): Int {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val favs = mutableSetOf<String>()
            db.rawQuery(
                "SELECT stream_id FROM iptv_vod WHERE source_id = ? AND is_favorite = 1",
                arrayOf(sourceId)
            ).use { c -> while (c.moveToNext()) favs += c.getString(0) }

            db.delete("iptv_vod", "source_id = ?", arrayOf(sourceId))
            val stmt = db.compileStatement(
                "INSERT INTO iptv_vod (source_id, stream_id, name, name_norm, group_name, poster_url, container_extension, rating, rating_num, is_favorite, tmdb_id, canonical_key) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
            )
            for (v in items) {
                val meta = MediaVariantUtils.extract(v.name, v.groupName, v.tmdbId)
                stmt.clearBindings()
                stmt.bindString(1, sourceId)
                stmt.bindString(2, v.streamId)
                stmt.bindString(3, v.name)
                stmt.bindString(4, MediaVariantUtils.normalizeTurkish(v.name))
                stmt.bindString(5, v.groupName)
                stmt.bindString(6, v.posterUrl)
                stmt.bindString(7, v.containerExtension)
                stmt.bindString(8, v.rating)
                stmt.bindDouble(9, v.ratingNum)
                stmt.bindLong(10, if (favs.contains(v.streamId)) 1L else 0L)
                stmt.bindString(11, MediaVariantUtils.sanitizeTmdbId(v.tmdbId))
                stmt.bindString(12, meta.canonicalKey)
                stmt.executeInsert()
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return items.size
    }

    fun listVodGroups(): List<String> {
        val out = mutableListOf<String>()
        readableDatabase.rawQuery(
            "SELECT DISTINCT group_name FROM iptv_vod WHERE group_name != '' ORDER BY group_name ASC",
            null
        ).use { c -> while (c.moveToNext()) out += c.getString(0) }
        return out
    }

    fun updateVodRatingByCanonicalKey(canonicalKey: String, rating: String, ratingNum: Double) {
        if (canonicalKey.isBlank() || ratingNum <= 0.0) return
        val cv = ContentValues().apply {
            put("rating", rating)
            put("rating_num", ratingNum)
        }
        writableDatabase.update("iptv_vod", cv, "canonical_key = ?", arrayOf(canonicalKey))
    }

    fun updateSeriesRatingByCanonicalKey(canonicalKey: String, rating: String, ratingNum: Double) {
        if (canonicalKey.isBlank() || ratingNum <= 0.0) return
        val cv = ContentValues().apply {
            put("rating", rating)
            put("rating_num", ratingNum)
        }
        writableDatabase.update("iptv_series", cv, "canonical_key = ?", arrayOf(canonicalKey))
    }

    fun searchVod(
        query: String,
        groupName: String,
        favoritesOnly: Boolean,
        groupVariants: Boolean = true,
        sortByImdb: Boolean = false,
        limit: Int = 180,
    ): List<IptvVodItem> {
        val norm = MediaVariantUtils.normalizeTurkish(query)
        val fetchLimit = (if (groupVariants) (limit * 5).coerceIn(200, 1800) else limit).coerceIn(1, 2000)
        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (norm.isNotEmpty()) {
            clauses += "v.name_norm LIKE ?"
            args += "%$norm%"
        }
        if (groupName.isNotEmpty()) {
            clauses += "v.group_name = ?"
            args += groupName
        }
        if (favoritesOnly) {
            clauses += "v.is_favorite = 1"
        }
        val where = if (clauses.isEmpty()) "" else "WHERE " + clauses.joinToString(" AND ")
        val orderBy = if (sortByImdb) {
            "ORDER BY v.rating_num DESC, v.is_favorite DESC, v.name ASC"
        } else {
            "ORDER BY v.is_favorite DESC, v.name ASC"
        }
        val raw = mutableListOf<IptvVodItem>()
        readableDatabase.rawQuery(
            """
            SELECT v.id, v.source_id, COALESCE(s.name, ''), v.stream_id, v.name, v.group_name,
                   v.poster_url, v.container_extension, v.rating, v.is_favorite, v.tmdb_id, v.canonical_key, v.rating_num
            FROM iptv_vod v
            LEFT JOIN iptv_sources s ON s.id = v.source_id
            $where
            $orderBy
            LIMIT $fetchLimit
            """.trimIndent(),
            if (args.isEmpty()) null else args.toTypedArray(),
        ).use { c ->
            while (c.moveToNext()) {
                val name = c.getString(4)
                val grp = c.getString(5)
                val tmdb = c.getString(10)
                val storedKey = c.getString(11)
                val rNum = c.getDouble(12)
                val meta = MediaVariantUtils.extract(name, grp, tmdb)
                val badges = listOf(meta.langTag, meta.qualityTag).filter { it.isNotEmpty() }
                raw += IptvVodItem(
                    id = c.getLong(0),
                    sourceId = c.getString(1),
                    sourceName = c.getString(2),
                    streamId = c.getString(3),
                    name = name,
                    groupName = grp,
                    posterUrl = c.getString(6),
                    containerExtension = c.getString(7),
                    rating = c.getString(8),
                    ratingNum = rNum,
                    isFavorite = c.getInt(9) != 0,
                    tmdbId = tmdb,
                    canonicalKey = storedKey.ifEmpty { meta.canonicalKey },
                    cleanTitle = meta.cleanTitle,
                    langTag = meta.langTag,
                    qualityTag = meta.qualityTag,
                    variantCount = 1,
                    variantBadges = badges,
                )
            }
        }
        if (!groupVariants) return raw.take(limit)

        val grouped = LinkedHashMap<String, MutableList<IptvVodItem>>()
        for (item in raw) {
            grouped.getOrPut(item.canonicalKey) { mutableListOf() }.add(item)
        }
        val mapped = grouped.values.take(limit).map { group ->
            val anyFav = group.any { it.isFavorite }
            val bestRated = group.maxByOrNull { it.ratingNum }
            val bestRatingNum = bestRated?.ratingNum ?: 0.0
            val bestRatingTxt = if (bestRatingNum > 0.0) bestRated?.rating.orEmpty() else group.firstOrNull { it.rating.isNotBlank() }?.rating.orEmpty()
            val langs = group.mapNotNull { it.langTag.takeIf(String::isNotEmpty) }.distinct()
                .sortedBy { MediaVariantUtils.langSortRank(it) }
            val quals = group.mapNotNull { it.qualityTag.takeIf(String::isNotEmpty) }.distinct()
                .sortedBy { MediaVariantUtils.qualitySortRank(it) }
            val rep = group.minWith(
                compareBy(
                    { if (it.isFavorite) 0 else 1 },
                    { if (it.posterUrl.isNotBlank()) 0 else 1 },
                    { MediaVariantUtils.langSortRank(it.langTag) * 10 + MediaVariantUtils.qualitySortRank(it.qualityTag) },
                )
            )
            rep.copy(
                rating = bestRatingTxt,
                ratingNum = bestRatingNum,
                isFavorite = anyFav,
                variantCount = group.size,
                variantBadges = langs + quals,
            )
        }
        return if (sortByImdb) mapped.sortedByDescending { it.ratingNum } else mapped
    }

    fun getVodVariants(vodId: Long): List<IptvVodItem> {
        val ckey = readableDatabase.rawQuery("SELECT canonical_key FROM iptv_vod WHERE id = ?", arrayOf(vodId.toString()))
            .use { c -> if (c.moveToFirst()) c.getString(0) else "" }
        if (ckey.isEmpty()) return emptyList()
        val out = mutableListOf<IptvVodItem>()
        readableDatabase.rawQuery(
            """
            SELECT v.id, v.source_id, COALESCE(s.name, ''), v.stream_id, v.name, v.group_name,
                   v.poster_url, v.container_extension, v.rating, v.is_favorite, v.tmdb_id, v.canonical_key, v.rating_num
            FROM iptv_vod v
            LEFT JOIN iptv_sources s ON s.id = v.source_id
            WHERE v.canonical_key = ?
            """.trimIndent(),
            arrayOf(ckey)
        ).use { c ->
            while (c.moveToNext()) {
                val name = c.getString(4)
                val grp = c.getString(5)
                val tmdb = c.getString(10)
                val meta = MediaVariantUtils.extract(name, grp, tmdb)
                out += IptvVodItem(
                    id = c.getLong(0),
                    sourceId = c.getString(1),
                    sourceName = c.getString(2),
                    streamId = c.getString(3),
                    name = name,
                    groupName = grp,
                    posterUrl = c.getString(6),
                    containerExtension = c.getString(7),
                    rating = c.getString(8),
                    ratingNum = c.getDouble(12),
                    isFavorite = c.getInt(9) != 0,
                    tmdbId = tmdb,
                    canonicalKey = c.getString(11),
                    cleanTitle = meta.cleanTitle,
                    langTag = meta.langTag,
                    qualityTag = meta.qualityTag,
                    variantCount = 1,
                    variantBadges = listOf(meta.langTag, meta.qualityTag).filter { it.isNotEmpty() },
                )
            }
        }
        return out.sortedWith(
            compareBy(
                { MediaVariantUtils.langSortRank(it.langTag) },
                { MediaVariantUtils.qualitySortRank(it.qualityTag) },
                { it.name },
            )
        ).map { it.copy(variantCount = out.size) }
    }

    fun toggleVodFavorite(id: Long): Boolean {
        writableDatabase.execSQL(
            "UPDATE iptv_vod SET is_favorite = CASE WHEN is_favorite = 1 THEN 0 ELSE 1 END WHERE id = ?",
            arrayOf(id)
        )
        return readableDatabase.rawQuery("SELECT is_favorite FROM iptv_vod WHERE id = ?", arrayOf(id.toString()))
            .use { c -> c.moveToFirst() && c.getInt(0) != 0 }
    }

    // ==================== SERIES ====================

    fun replaceSourceSeries(sourceId: String, items: List<IptvSeriesItem>): Int {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val favs = mutableSetOf<String>()
            db.rawQuery(
                "SELECT series_id FROM iptv_series WHERE source_id = ? AND is_favorite = 1",
                arrayOf(sourceId)
            ).use { c -> while (c.moveToNext()) favs += c.getString(0) }

            db.delete("iptv_series", "source_id = ?", arrayOf(sourceId))
            val stmt = db.compileStatement(
                "INSERT INTO iptv_series (source_id, series_id, name, name_norm, group_name, cover_url, plot, rating, rating_num, release_date, is_favorite, tmdb_id, canonical_key) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
            )
            for (s in items) {
                val meta = MediaVariantUtils.extract(s.name, s.groupName, s.tmdbId)
                stmt.clearBindings()
                stmt.bindString(1, sourceId)
                stmt.bindString(2, s.seriesId)
                stmt.bindString(3, s.name)
                stmt.bindString(4, MediaVariantUtils.normalizeTurkish(s.name))
                stmt.bindString(5, s.groupName)
                stmt.bindString(6, s.coverUrl)
                stmt.bindString(7, s.plot)
                stmt.bindString(8, s.rating)
                stmt.bindDouble(9, s.ratingNum)
                stmt.bindString(10, s.releaseDate)
                stmt.bindLong(11, if (favs.contains(s.seriesId)) 1L else 0L)
                stmt.bindString(12, MediaVariantUtils.sanitizeTmdbId(s.tmdbId))
                stmt.bindString(13, meta.canonicalKey)
                stmt.executeInsert()
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return items.size
    }

    fun listSeriesGroups(): List<String> {
        val out = mutableListOf<String>()
        readableDatabase.rawQuery(
            "SELECT DISTINCT group_name FROM iptv_series WHERE group_name != '' ORDER BY group_name ASC",
            null
        ).use { c -> while (c.moveToNext()) out += c.getString(0) }
        return out
    }

    fun searchSeries(
        query: String,
        groupName: String,
        favoritesOnly: Boolean,
        groupVariants: Boolean = true,
        sortByImdb: Boolean = false,
        limit: Int = 180,
    ): List<IptvSeriesItem> {
        val norm = MediaVariantUtils.normalizeTurkish(query)
        val fetchLimit = (if (groupVariants) (limit * 5).coerceIn(200, 1800) else limit).coerceIn(1, 2000)
        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (norm.isNotEmpty()) {
            clauses += "sr.name_norm LIKE ?"
            args += "%$norm%"
        }
        if (groupName.isNotEmpty()) {
            clauses += "sr.group_name = ?"
            args += groupName
        }
        if (favoritesOnly) {
            clauses += "sr.is_favorite = 1"
        }
        val where = if (clauses.isEmpty()) "" else "WHERE " + clauses.joinToString(" AND ")
        val orderBy = if (sortByImdb) {
            "ORDER BY sr.rating_num DESC, sr.is_favorite DESC, sr.name ASC"
        } else {
            "ORDER BY sr.is_favorite DESC, sr.name ASC"
        }
        val raw = mutableListOf<IptvSeriesItem>()
        readableDatabase.rawQuery(
            """
            SELECT sr.id, sr.source_id, COALESCE(s.name, ''), sr.series_id, sr.name, sr.group_name,
                   sr.cover_url, sr.plot, sr.rating, sr.release_date, sr.is_favorite, sr.tmdb_id, sr.canonical_key, sr.rating_num
            FROM iptv_series sr
            LEFT JOIN iptv_sources s ON s.id = sr.source_id
            $where
            $orderBy
            LIMIT $fetchLimit
            """.trimIndent(),
            if (args.isEmpty()) null else args.toTypedArray(),
        ).use { c ->
            while (c.moveToNext()) {
                val name = c.getString(4)
                val grp = c.getString(5)
                val tmdb = c.getString(11)
                val storedKey = c.getString(12)
                val rNum = c.getDouble(13)
                val meta = MediaVariantUtils.extract(name, grp, tmdb)
                raw += IptvSeriesItem(
                    id = c.getLong(0),
                    sourceId = c.getString(1),
                    sourceName = c.getString(2),
                    seriesId = c.getString(3),
                    name = name,
                    groupName = grp,
                    coverUrl = c.getString(6),
                    plot = c.getString(7),
                    rating = c.getString(8),
                    ratingNum = rNum,
                    releaseDate = c.getString(9),
                    isFavorite = c.getInt(10) != 0,
                    tmdbId = tmdb,
                    canonicalKey = storedKey.ifEmpty { meta.canonicalKey },
                    cleanTitle = meta.cleanTitle,
                    langTag = meta.langTag,
                    qualityTag = meta.qualityTag,
                    variantCount = 1,
                    variantBadges = listOf(meta.langTag, meta.qualityTag).filter { it.isNotEmpty() },
                )
            }
        }
        if (!groupVariants) return raw.take(limit)

        val grouped = LinkedHashMap<String, MutableList<IptvSeriesItem>>()
        for (item in raw) {
            grouped.getOrPut(item.canonicalKey) { mutableListOf() }.add(item)
        }
        val mapped = grouped.values.take(limit).map { group ->
            val anyFav = group.any { it.isFavorite }
            val bestRated = group.maxByOrNull { it.ratingNum }
            val bestRatingNum = bestRated?.ratingNum ?: 0.0
            val bestRatingTxt = if (bestRatingNum > 0.0) bestRated?.rating.orEmpty() else group.firstOrNull { it.rating.isNotBlank() }?.rating.orEmpty()
            val langs = group.mapNotNull { it.langTag.takeIf(String::isNotEmpty) }.distinct()
                .sortedBy { MediaVariantUtils.langSortRank(it) }
            val quals = group.mapNotNull { it.qualityTag.takeIf(String::isNotEmpty) }.distinct()
                .sortedBy { MediaVariantUtils.qualitySortRank(it) }
            val rep = group.minWith(
                compareBy(
                    { if (it.isFavorite) 0 else 1 },
                    { if (it.coverUrl.isNotBlank()) 0 else 1 },
                    { MediaVariantUtils.langSortRank(it.langTag) * 10 + MediaVariantUtils.qualitySortRank(it.qualityTag) },
                )
            )
            rep.copy(
                rating = bestRatingTxt,
                ratingNum = bestRatingNum,
                isFavorite = anyFav,
                variantCount = group.size,
                variantBadges = langs + quals,
            )
        }
        return if (sortByImdb) mapped.sortedByDescending { it.ratingNum } else mapped
    }

    fun getSeriesVariants(seriesDbId: Long): List<IptvSeriesItem> {
        val ckey = readableDatabase.rawQuery("SELECT canonical_key FROM iptv_series WHERE id = ?", arrayOf(seriesDbId.toString()))
            .use { c -> if (c.moveToFirst()) c.getString(0) else "" }
        if (ckey.isEmpty()) return emptyList()
        val out = mutableListOf<IptvSeriesItem>()
        readableDatabase.rawQuery(
            """
            SELECT sr.id, sr.source_id, COALESCE(s.name, ''), sr.series_id, sr.name, sr.group_name,
                   sr.cover_url, sr.plot, sr.rating, sr.release_date, sr.is_favorite, sr.tmdb_id, sr.canonical_key, sr.rating_num
            FROM iptv_series sr
            LEFT JOIN iptv_sources s ON s.id = sr.source_id
            WHERE sr.canonical_key = ?
            """.trimIndent(),
            arrayOf(ckey)
        ).use { c ->
            while (c.moveToNext()) {
                val name = c.getString(4)
                val grp = c.getString(5)
                val tmdb = c.getString(11)
                val meta = MediaVariantUtils.extract(name, grp, tmdb)
                out += IptvSeriesItem(
                    id = c.getLong(0),
                    sourceId = c.getString(1),
                    sourceName = c.getString(2),
                    seriesId = c.getString(3),
                    name = name,
                    groupName = grp,
                    coverUrl = c.getString(6),
                    plot = c.getString(7),
                    rating = c.getString(8),
                    ratingNum = c.getDouble(13),
                    releaseDate = c.getString(9),
                    isFavorite = c.getInt(10) != 0,
                    tmdbId = tmdb,
                    canonicalKey = c.getString(12),
                    cleanTitle = meta.cleanTitle,
                    langTag = meta.langTag,
                    qualityTag = meta.qualityTag,
                    variantCount = 1,
                    variantBadges = listOf(meta.langTag, meta.qualityTag).filter { it.isNotEmpty() },
                )
            }
        }
        return out.sortedWith(
            compareBy(
                { MediaVariantUtils.langSortRank(it.langTag) },
                { MediaVariantUtils.qualitySortRank(it.qualityTag) },
                { it.name },
            )
        ).map { it.copy(variantCount = out.size) }
    }

    fun toggleSeriesFavorite(id: Long): Boolean {
        writableDatabase.execSQL(
            "UPDATE iptv_series SET is_favorite = CASE WHEN is_favorite = 1 THEN 0 ELSE 1 END WHERE id = ?",
            arrayOf(id)
        )
        return readableDatabase.rawQuery("SELECT is_favorite FROM iptv_series WHERE id = ?", arrayOf(id.toString()))
            .use { c -> c.moveToFirst() && c.getInt(0) != 0 }
    }

    // ==================== HISTORY ====================

    fun upsertHistory(item: WatchHistoryItem) {
        val cv = ContentValues().apply {
            put("source_id", item.sourceId)
            put("media_type", item.mediaType)
            put("item_key", item.itemKey)
            put("title", item.title)
            put("subtitle", item.subtitle)
            put("poster_url", item.posterUrl)
            put("position_secs", item.positionSecs)
            put("duration_secs", item.durationSecs)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("iptv_history", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun listHistory(limit: Int = 40): List<WatchHistoryItem> {
        val lim = limit.coerceIn(1, 200)
        val out = mutableListOf<WatchHistoryItem>()
        readableDatabase.rawQuery(
            "SELECT id, source_id, media_type, item_key, title, subtitle, poster_url, position_secs, duration_secs, updated_at FROM iptv_history ORDER BY updated_at DESC LIMIT $lim",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                out += WatchHistoryItem(
                    id = c.getLong(0),
                    sourceId = c.getString(1),
                    mediaType = c.getString(2),
                    itemKey = c.getString(3),
                    title = c.getString(4),
                    subtitle = c.getString(5),
                    posterUrl = c.getString(6),
                    positionSecs = c.getDouble(7),
                    durationSecs = c.getDouble(8),
                    updatedAt = c.getLong(9),
                )
            }
        }
        return out
    }

    fun deleteHistoryItem(mediaType: String, itemKey: String) {
        writableDatabase.delete(
            "iptv_history",
            "media_type = ? AND item_key = ?",
            arrayOf(mediaType, itemKey),
        )
    }

    fun clearHistory() {
        writableDatabase.delete("iptv_history", null, null)
    }

    // ==================== PREFS ====================

    fun getPrefs(): AppPrefs {
        val map = mutableMapOf<String, String>()
        readableDatabase.rawQuery("SELECT key, value FROM app_prefs", null).use { c ->
            while (c.moveToNext()) map[c.getString(0)] = c.getString(1)
        }
        return AppPrefs(
            preferredAudioLangs = map["audio_langs"] ?: "en,eng,tr,tur",
            preferredSubLangs = map["sub_langs"] ?: "tr,tur",
            subdlApiKey = map["subdl_api_key"] ?: "",
            subScale = map["sub_scale"]?.toFloatOrNull()?.coerceIn(0.6f, 2.2f) ?: 1.0f,
            subBgOpacity = map["sub_bg_opacity"]?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 0.55f,
            subTextColor = map["sub_text_color"]?.takeIf { it in setOf("white", "yellow", "gray", "cyan") } ?: "white",
            subBottomPadding = map["sub_bottom_padding"]?.toFloatOrNull()?.coerceIn(0.02f, 0.28f) ?: 0.08f,
        )
    }

    fun savePrefs(prefs: AppPrefs) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            mapOf(
                "audio_langs" to prefs.preferredAudioLangs.trim(),
                "sub_langs" to prefs.preferredSubLangs.trim(),
                "subdl_api_key" to prefs.subdlApiKey.trim(),
                "sub_scale" to prefs.subScale.toString(),
                "sub_bg_opacity" to prefs.subBgOpacity.toString(),
                "sub_text_color" to prefs.subTextColor,
                "sub_bottom_padding" to prefs.subBottomPadding.toString(),
            ).forEach { (k, v) ->
                val cv = ContentValues().apply { put("key", k); put("value", v) }
                db.insertWithOnConflict("app_prefs", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
