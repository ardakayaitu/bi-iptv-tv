package app.bikontrol.iptv.data

data class IptvSource(
    val id: String,
    val name: String,
    val sourceType: String, // "xtream" | "m3u_url"
    val serverUrl: String,
    val username: String,
    val password: String,
    val lastSyncedAt: String = "",
    val liveCount: Int = 0,
    val vodCount: Int = 0,
    val seriesCount: Int = 0,
)

data class IptvChannel(
    val id: Long = 0,
    val sourceId: String,
    val streamId: String,
    val name: String,
    val groupName: String,
    val logoUrl: String,
    val epgChannelId: String = "",
    val streamUrl: String = "",
    val isFavorite: Boolean = false,
)

data class IptvVodItem(
    val id: Long = 0,
    val sourceId: String,
    val sourceName: String = "",
    val streamId: String,
    val name: String,
    val groupName: String,
    val posterUrl: String,
    val containerExtension: String = "mp4",
    val rating: String = "",
    val ratingNum: Double = 0.0,
    val isFavorite: Boolean = false,
    val tmdbId: String = "",
    val canonicalKey: String = "",
    val cleanTitle: String = "",
    val langTag: String = "",
    val qualityTag: String = "",
    val variantCount: Int = 1,
    val variantBadges: List<String> = emptyList(),
)

data class IptvVodInfo(
    val plot: String = "",
    val cast: String = "",
    val director: String = "",
    val genre: String = "",
    val releaseDate: String = "",
    val duration: String = "",
    val rating: String = "",
    val backdropUrl: String = "",
)

data class IptvSeriesItem(
    val id: Long = 0,
    val sourceId: String,
    val sourceName: String = "",
    val seriesId: String,
    val name: String,
    val groupName: String,
    val coverUrl: String,
    val plot: String = "",
    val rating: String = "",
    val ratingNum: Double = 0.0,
    val releaseDate: String = "",
    val isFavorite: Boolean = false,
    val tmdbId: String = "",
    val canonicalKey: String = "",
    val cleanTitle: String = "",
    val langTag: String = "",
    val qualityTag: String = "",
    val variantCount: Int = 1,
    val variantBadges: List<String> = emptyList(),
)

data class IptvEpisode(
    val id: String,
    val season: Int,
    val episodeNum: Int,
    val title: String,
    val containerExtension: String = "mp4",
    val duration: String = "",
    val plot: String = "",
)

data class IptvSeriesDetail(
    val seriesId: String,
    val name: String,
    val coverUrl: String = "",
    val plot: String = "",
    val cast: String = "",
    val genre: String = "",
    val releaseDate: String = "",
    val rating: String = "",
    val seasons: List<Int> = emptyList(),
    val episodes: List<IptvEpisode> = emptyList(),
)

data class EpgEntry(
    val title: String,
    val description: String = "",
    val start: String = "",
    val end: String = "",
)

data class WatchHistoryItem(
    val id: Long = 0,
    val sourceId: String,
    val mediaType: String, // "live" | "vod" | "series"
    val itemKey: String,
    val title: String,
    val subtitle: String = "",
    val posterUrl: String = "",
    val positionSecs: Double = 0.0,
    val durationSecs: Double = 0.0,
    val updatedAt: Long = System.currentTimeMillis(),
)

data class SyncResult(
    val liveCount: Int,
    val vodCount: Int,
    val seriesCount: Int,
)

data class SubtitleSearchResult(
    val id: String,
    val provider: String, // "stremio" | "subdl"
    val title: String,
    val releaseName: String,
    val language: String,
    val season: Int? = null,
    val episode: Int? = null,
    val downloadUrl: String,
    val fileName: String,
)

data class AppPrefs(
    val preferredAudioLangs: String = "en,eng,tr,tur",
    val preferredSubLangs: String = "tr,tur",
    val subdlApiKey: String = "",
    val subScale: Float = 1.0f,
    val subBgOpacity: Float = 0.55f,
    val subTextColor: String = "white", // "white" | "yellow" | "gray" | "cyan"
    val subBottomPadding: Float = 0.08f,
)

data class PlaybackRequest(
    val sourceId: String,
    val mediaType: String, // "live" | "vod" | "series"
    val itemKey: String,
    val url: String,
    val title: String,
    val searchTitle: String = title,
    val subtitle: String = "",
    val posterUrl: String = "",
    val resumeSecs: Double = 0.0,
    val season: Int? = null,
    val episode: Int? = null,
    val nextEpisode: IptvEpisode? = null,
    val seriesRef: IptvSeriesItem? = null,
    val allEpisodes: List<IptvEpisode> = emptyList(),
)
