package app.bikontrol.iptv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.bikontrol.iptv.data.AppPrefs
import app.bikontrol.iptv.data.AppUpdater
import app.bikontrol.iptv.data.EpgEntry
import app.bikontrol.iptv.data.ImdbRepository
import app.bikontrol.iptv.data.IptvChannel
import app.bikontrol.iptv.data.IptvDatabase
import app.bikontrol.iptv.data.IptvEpisode
import app.bikontrol.iptv.data.IptvSeriesDetail
import app.bikontrol.iptv.data.IptvSeriesItem
import app.bikontrol.iptv.data.IptvSource
import app.bikontrol.iptv.data.IptvVodInfo
import app.bikontrol.iptv.data.IptvVodItem
import app.bikontrol.iptv.data.PlaybackRequest
import app.bikontrol.iptv.data.QrSetupServer
import app.bikontrol.iptv.data.UpdateCheckResult
import app.bikontrol.iptv.data.WatchHistoryItem
import app.bikontrol.iptv.data.XtreamClient
import app.bikontrol.iptv.player.TvPlayerScreen
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class TvTab(val label: String, val icon: ImageVector) {
    LIVE("Canlı TV", Icons.Default.LiveTv),
    VOD("Filmler", Icons.Default.Movie),
    SERIES("Diziler", Icons.Default.Tv),
    HISTORY("Son İzlenen", Icons.Default.History),
    SETTINGS("Ayarlar & QR", Icons.Default.Settings),
}

@Composable
fun BiIptvApp(
    db: IptvDatabase,
    qrUrl: String,
    incomingSource: IptvSource?,
    onClearIncomingSource: () -> Unit,
    onPlaybackActiveChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(TvTab.LIVE) }
    var prefs by remember { mutableStateOf(db.getPrefs()) }
    var sources by remember { mutableStateOf(db.listSources()) }
    var syncingId by remember { mutableStateOf<String?>(null) }
    var syncStatusText by remember { mutableStateOf("Senkronize...") }
    var toastMsg by remember { mutableStateOf<String?>(null) }

    // Self-update state
    var updateInfo by remember { mutableStateOf<UpdateCheckResult?>(null) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var downloadingUpdate by remember { mutableStateOf(false) }
    var downloadPercent by remember { mutableIntStateOf(0) }
    var downloadProgressText by remember { mutableStateOf("") }

    var searchQuery by remember { mutableStateOf("") }
    var favOnly by remember { mutableStateOf(false) }
    var groupVariants by remember { mutableStateOf(true) }
    var sortByImdb by remember { mutableStateOf(false) }

    // Active fullscreen player
    var activePlayback by remember { mutableStateOf<PlaybackRequest?>(null) }

    // Live TV state
    var liveGroups by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedLiveGroup by remember { mutableStateOf("") }
    var channels by remember { mutableStateOf<List<IptvChannel>>(emptyList()) }
    var selectedChannel by remember { mutableStateOf<IptvChannel?>(null) }
    var shortEpg by remember { mutableStateOf<List<EpgEntry>>(emptyList()) }

    // VOD state
    var vodGroups by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedVodGroup by remember { mutableStateOf("") }
    var vodList by remember { mutableStateOf<List<IptvVodItem>>(emptyList()) }
    var selectedVod by remember { mutableStateOf<IptvVodItem?>(null) }
    var vodVariants by remember { mutableStateOf<List<IptvVodItem>>(emptyList()) }
    var vodInfo by remember { mutableStateOf<IptvVodInfo?>(null) }
    val vodGridState = rememberLazyGridState()
    val vodCatListState = rememberLazyListState()
    var lastOpenedVodId by remember { mutableStateOf<Long?>(null) }

    // Series state
    var seriesGroups by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedSeriesGroup by remember { mutableStateOf("") }
    var seriesList by remember { mutableStateOf<List<IptvSeriesItem>>(emptyList()) }
    var selectedSeries by remember { mutableStateOf<IptvSeriesItem?>(null) }
    var seriesVariants by remember { mutableStateOf<List<IptvSeriesItem>>(emptyList()) }
    var seriesDetail by remember { mutableStateOf<IptvSeriesDetail?>(null) }
    var activeSeason by remember { mutableIntStateOf(1) }
    val seriesGridState = rememberLazyGridState()
    val seriesCatListState = rememberLazyListState()
    var lastOpenedSeriesId by remember { mutableStateOf<Long?>(null) }

    // History
    var history by remember { mutableStateOf<List<WatchHistoryItem>>(emptyList()) }

    fun showToast(msg: String) {
        toastMsg = msg
    }

    LaunchedEffect(toastMsg) {
        if (toastMsg != null) {
            delay(3500L)
            toastMsg = null
        }
    }

    LaunchedEffect(activePlayback != null) {
        onPlaybackActiveChange(activePlayback != null)
    }

    suspend fun reloadAllData() {
        withContext(Dispatchers.IO) {
            val sList = db.listSources()
            val lg = db.listLiveGroups()
            val ch = db.searchChannels(searchQuery, selectedLiveGroup, favOnly)
            val vg = db.listVodGroups()
            val vl = db.searchVod(searchQuery, selectedVodGroup, favOnly, groupVariants, sortByImdb)
            val sg = db.listSeriesGroups()
            val sl = db.searchSeries(searchQuery, selectedSeriesGroup, favOnly, groupVariants, sortByImdb)
            val hist = db.listHistory(40)
            withContext(Dispatchers.Main) {
                sources = sList
                liveGroups = lg
                channels = ch
                vodGroups = vg
                vodList = vl
                seriesGroups = sg
                seriesList = sl
                history = hist
                if (sList.isEmpty() && tab == TvTab.LIVE) {
                    tab = TvTab.SETTINGS
                }
            }
        }
    }

    fun syncSourceAsync(src: IptvSource) {
        if (syncingId != null) return
        syncingId = src.id
        syncStatusText = "Başlatılıyor..."
        showToast("${src.name} senkronize ediliyor...")
        scope.launch {
            runCatching {
                val res = XtreamClient.syncSource(db, src) { stage ->
                    scope.launch(Dispatchers.Main) {
                        syncStatusText = stage
                    }
                }
                reloadAllData()
                showToast("Hazır: ${res.liveCount} kanal, ${res.vodCount} film, ${res.seriesCount} dizi")
            }.onFailure {
                showToast("Senkronizasyon hatası: ${it.message}")
            }
            syncingId = null
        }
    }

    fun checkUpdate(silent: Boolean) {
        if (checkingUpdate || downloadingUpdate) return
        checkingUpdate = true
        scope.launch {
            runCatching {
                val res = AppUpdater.checkForUpdate(context)
                updateInfo = res
                if (res.available && res.latestVersion != null) {
                    showToast("Yeni sürüm mevcut: v${res.latestVersion}")
                } else if (!silent) {
                    showToast("Uygulama güncel (v${res.currentVersion}).")
                }
            }.onFailure {
                if (!silent) showToast("Güncelleme kontrolü hatası: ${it.message}")
            }
            checkingUpdate = false
        }
    }

    fun installUpdate() {
        val info = updateInfo ?: return
        val dlUrl = info.downloadUrl ?: return
        if (downloadingUpdate) return
        downloadingUpdate = true
        downloadPercent = 0
        downloadProgressText = "İndirme başlatılıyor..."
        scope.launch {
            runCatching {
                val apkFile = AppUpdater.downloadApk(
                    context = context,
                    downloadUrl = dlUrl,
                    version = info.latestVersion ?: "latest",
                    expectedSizeBytes = info.assetSizeBytes,
                ) { downloaded, total, pct ->
                    scope.launch(Dispatchers.Main) {
                        downloadPercent = pct
                        val dlMb = "%.1f".format(downloaded / (1024.0 * 1024.0))
                        val totMb = if (total > 0) " / %.1f MB".format(total / (1024.0 * 1024.0)) else " MB"
                        downloadProgressText = "İndiriliyor... $dlMb$totMb"
                    }
                }
                downloadPercent = 100
                downloadProgressText = "Kurulum ekranı açılıyor..."
                delay(150L)
                val launched = AppUpdater.launchInstaller(context, apkFile)
                if (!launched) {
                    showToast("Bilinmeyen uygulama kurulum iznini açıp tekrar 'İndir ve Kur'a basın.")
                }
            }.onFailure {
                showToast("İndirme hatası: ${it.message}")
            }
            downloadingUpdate = false
        }
    }

    LaunchedEffect(Unit) {
        reloadAllData()
        checkUpdate(silent = true)
    }

    LaunchedEffect(incomingSource) {
        if (incomingSource != null) {
            db.upsertSource(incomingSource)
            onClearIncomingSource()
            syncSourceAsync(incomingSource)
        }
    }

    LaunchedEffect(searchQuery, favOnly, groupVariants, sortByImdb, selectedLiveGroup, selectedVodGroup, selectedSeriesGroup, tab) {
        withContext(Dispatchers.IO) {
            when (tab) {
                TvTab.LIVE -> {
                    val lg = db.listLiveGroups()
                    val ch = db.searchChannels(searchQuery, selectedLiveGroup, favOnly)
                    withContext(Dispatchers.Main) { liveGroups = lg; channels = ch }
                }
                TvTab.VOD -> {
                    val vg = db.listVodGroups()
                    val vl = db.searchVod(searchQuery, selectedVodGroup, favOnly, groupVariants, sortByImdb)
                    withContext(Dispatchers.Main) { vodGroups = vg; vodList = vl }
                }
                TvTab.SERIES -> {
                    val sg = db.listSeriesGroups()
                    val sl = db.searchSeries(searchQuery, selectedSeriesGroup, favOnly, groupVariants, sortByImdb)
                    withContext(Dispatchers.Main) { seriesGroups = sg; seriesList = sl }
                }
                TvTab.HISTORY -> {
                    val hist = db.listHistory(40)
                    withContext(Dispatchers.Main) { history = hist }
                }
                TvTab.SETTINGS -> {
                    val sList = db.listSources()
                    withContext(Dispatchers.Main) { sources = sList; prefs = db.getPrefs() }
                }
            }
        }
    }

    // Background IMDb rating enrichment (zero API key via Cinemeta, cached in SQLite)
    LaunchedEffect(tab, selectedVodGroup, selectedSeriesGroup, vodList.size, seriesList.size) {
        if (tab == TvTab.VOD && selectedVod == null && vodList.any { it.ratingNum <= 0.0 }) {
            ImdbRepository.enrichMissingVodRatings(db, vodList, maxToFetch = 30) { ckey, ratingTxt, ratingNum ->
                withContext(Dispatchers.Main) {
                    val updated = vodList.map {
                        if (it.canonicalKey == ckey) it.copy(rating = ratingTxt, ratingNum = ratingNum) else it
                    }
                    vodList = if (sortByImdb) updated.sortedByDescending { it.ratingNum } else updated
                }
            }
        } else if (tab == TvTab.SERIES && selectedSeries == null && seriesList.any { it.ratingNum <= 0.0 }) {
            ImdbRepository.enrichMissingSeriesRatings(db, seriesList, maxToFetch = 30) { ckey, ratingTxt, ratingNum ->
                withContext(Dispatchers.Main) {
                    val updated = seriesList.map {
                        if (it.canonicalKey == ckey) it.copy(rating = ratingTxt, ratingNum = ratingNum) else it
                    }
                    seriesList = if (sortByImdb) updated.sortedByDescending { it.ratingNum } else updated
                }
            }
        }
    }

    // Play helpers
    fun playChannel(ch: IptvChannel) {
        scope.launch {
            val url = ch.streamUrl.ifBlank {
                val src = withContext(Dispatchers.IO) { db.getSource(ch.sourceId) } ?: return@launch
                XtreamClient.buildLiveUrl(src, ch.streamId)
            }
            activePlayback = PlaybackRequest(
                sourceId = ch.sourceId,
                mediaType = "live",
                itemKey = ch.id.toString(),
                url = url,
                title = ch.name,
                subtitle = ch.groupName,
                posterUrl = ch.logoUrl,
            )
        }
    }

    fun playVod(v: IptvVodItem, resumeSecs: Double = 0.0) {
        scope.launch {
            val src = withContext(Dispatchers.IO) { db.getSource(v.sourceId) } ?: return@launch
            val url = XtreamClient.buildVodUrl(src, v.streamId, v.containerExtension)
            activePlayback = PlaybackRequest(
                sourceId = v.sourceId,
                mediaType = "vod",
                itemKey = v.id.toString(),
                url = url,
                title = v.cleanTitle.ifBlank { v.name },
                searchTitle = v.cleanTitle.ifBlank { v.name },
                subtitle = v.groupName,
                posterUrl = v.posterUrl,
                resumeSecs = resumeSecs,
            )
        }
    }

    fun playEpisode(s: IptvSeriesItem, ep: IptvEpisode, allEps: List<IptvEpisode>, resumeSecs: Double = 0.0) {
        scope.launch {
            val src = withContext(Dispatchers.IO) { db.getSource(s.sourceId) } ?: return@launch
            val url = XtreamClient.buildEpisodeUrl(src, ep.id, ep.containerExtension)
            val cleanName = s.cleanTitle.ifBlank { s.name }
            val idx = allEps.indexOfFirst { it.id == ep.id }
            val next = if (idx >= 0 && idx + 1 < allEps.size) allEps[idx + 1] else null
            activePlayback = PlaybackRequest(
                sourceId = s.sourceId,
                mediaType = "series",
                itemKey = "${s.id}:${ep.id}:${ep.containerExtension}",
                url = url,
                title = "$cleanName • S${ep.season}B${ep.episodeNum} - ${ep.title}",
                searchTitle = cleanName,
                subtitle = cleanName,
                posterUrl = s.coverUrl,
                resumeSecs = resumeSecs,
                season = ep.season,
                episode = ep.episodeNum,
                nextEpisode = next,
                seriesRef = s,
                allEpisodes = allEps,
            )
        }
    }

    // If video player is open, render fullscreen
    val playback = activePlayback
    if (playback != null) {
        val nextEp = playback.nextEpisode
        val sRef = playback.seriesRef
        TvPlayerScreen(
            request = playback,
            db = db,
            prefs = prefs,
            onExit = {
                activePlayback = null
                scope.launch { history = withContext(Dispatchers.IO) { db.listHistory(40) } }
            },
            onPlayNextEpisode = if (nextEp != null && sRef != null) {
                { playEpisode(sRef, nextEp, playback.allEpisodes) }
            } else null,
            onPrefsChange = { prefs = it },
            onToast = ::showToast,
        )
        return
    }

    BackHandler(enabled = selectedVod != null || selectedSeries != null) {
        when {
            selectedVod != null -> selectedVod = null
            selectedSeries != null -> selectedSeries = null
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(BiColors.Bg)) {
        Row(modifier = Modifier.fillMaxSize()) {
            // Left Vertical TV Nav Rail
            Column(
                modifier = Modifier
                    .width(196.dp)
                    .fillMaxHeight()
                    .background(BiColors.Surface)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                ) {
                    Icon(Icons.Default.LiveTv, contentDescription = null, tint = BiColors.Cyan, modifier = Modifier.size(26.dp))
                    Column {
                        Text("Bi'IPTV", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Android TV", color = BiColors.Emerald, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }

                TvTab.entries.forEach { item ->
                    val active = tab == item
                    TvFocusableSurface(
                        onClick = {
                            if (tab != item) {
                                selectedVod = null
                                selectedSeries = null
                            }
                            tab = item
                        },
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = if (active) BiColors.Cyan.copy(alpha = 0.18f) else Color.Transparent,
                        focusedContainerColor = if (active) BiColors.Cyan.copy(alpha = 0.28f) else BiColors.SurfaceRaised,
                        borderColor = if (active) BiColors.Cyan.copy(alpha = 0.5f) else Color.Transparent,
                        scaleOnFocus = 1.02f,
                    ) { focused ->
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                item.icon,
                                contentDescription = null,
                                tint = if (active || focused) BiColors.Cyan else BiColors.TextSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                item.label,
                                color = if (active || focused) Color.White else BiColors.TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            if (item == TvTab.SETTINGS && updateInfo?.available == true) {
                                TvBadge("Yeni", bgColor = BiColors.Emerald, textColor = Color(0xFF020617))
                            }
                        }
                    }
                }

                Spacer(Modifier.weight(1f))

                if (syncingId != null) {
                    Row(
                        modifier = Modifier.padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = BiColors.Cyan)
                        Text(syncStatusText, color = BiColors.Cyan, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            // Main Content Area
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Top Search / Filter Bar (for Live, VOD, Series)
                if (tab == TvTab.LIVE || tab == TvTab.VOD || tab == TvTab.SERIES) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = BiColors.TextSecondary) },
                            placeholder = { Text("Ara...", fontSize = 13.sp) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = BiColors.Cyan,
                                unfocusedBorderColor = BiColors.Border,
                                focusedContainerColor = BiColors.Surface,
                                unfocusedContainerColor = BiColors.Surface,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.width(260.dp),
                        )
                        TvButton(
                            text = "Favoriler",
                            active = favOnly,
                            accent = BiColors.Amber,
                            leading = {
                                Icon(
                                    if (favOnly) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = null,
                                    tint = if (favOnly) BiColors.Amber else BiColors.TextSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            onClick = { favOnly = !favOnly },
                        )
                        if (tab == TvTab.VOD || tab == TvTab.SERIES) {
                            TvButton(
                                text = "Grupla",
                                active = groupVariants,
                                accent = BiColors.Cyan,
                                leading = {
                                    Icon(Icons.Default.Layers, contentDescription = null, tint = if (groupVariants) BiColors.Cyan else BiColors.TextSecondary, modifier = Modifier.size(16.dp))
                                },
                                onClick = { groupVariants = !groupVariants },
                            )
                            TvButton(
                                text = "IMDb ↓",
                                active = sortByImdb,
                                accent = BiColors.Amber,
                                leading = {
                                    Icon(Icons.Default.Star, contentDescription = null, tint = if (sortByImdb) BiColors.Amber else BiColors.TextSecondary, modifier = Modifier.size(16.dp))
                                },
                                onClick = { sortByImdb = !sortByImdb },
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (sources.isNotEmpty()) {
                            TvButton(
                                text = "Yenile",
                                leading = { Icon(Icons.Default.Refresh, contentDescription = null, tint = BiColors.Emerald, modifier = Modifier.size(16.dp)) },
                                onClick = { sources.firstOrNull()?.let(::syncSourceAsync) },
                            )
                        }
                    }
                }

                // Tab Body
                when (tab) {
                    TvTab.LIVE -> LiveTvSection(
                        groups = liveGroups,
                        selectedGroup = selectedLiveGroup,
                        onSelectGroup = { selectedLiveGroup = it },
                        channels = channels,
                        selectedChannel = selectedChannel,
                        epg = shortEpg,
                        onFocusOrSelectChannel = { ch ->
                            selectedChannel = ch
                            scope.launch {
                                val src = db.getSource(ch.sourceId) ?: return@launch
                                shortEpg = XtreamClient.fetchShortEpg(src, ch.streamId)
                            }
                        },
                        onPlayChannel = ::playChannel,
                        onToggleFavorite = { ch ->
                            scope.launch {
                                val updated = withContext(Dispatchers.IO) {
                                    db.toggleChannelFavorite(ch.id)
                                    db.searchChannels(searchQuery, selectedLiveGroup, favOnly)
                                }
                                channels = updated
                                selectedChannel = updated.find { it.id == ch.id } ?: selectedChannel?.copy(isFavorite = !ch.isFavorite)
                            }
                        },
                    )

                    TvTab.VOD -> {
                        val curVod = selectedVod
                        if (curVod != null) {
                            VodDetailSection(
                                vod = curVod,
                                variants = vodVariants,
                                info = vodInfo,
                                onBack = { selectedVod = null },
                                onSelectVariant = { v ->
                                    selectedVod = v
                                    vodInfo = null
                                    scope.launch {
                                        val src = db.getSource(v.sourceId) ?: return@launch
                                        vodInfo = runCatching { XtreamClient.fetchVodInfo(src, v) }.getOrNull()
                                    }
                                },
                                onPlay = { playVod(curVod) },
                                onToggleFav = {
                                    scope.launch {
                                        val (fav, list) = withContext(Dispatchers.IO) {
                                            val f = db.toggleVodFavorite(curVod.id)
                                            f to db.searchVod(searchQuery, selectedVodGroup, favOnly, groupVariants, sortByImdb)
                                        }
                                        selectedVod = curVod.copy(isFavorite = fav)
                                        vodList = list
                                    }
                                },
                            )
                        } else {
                            VodGridSection(
                                groups = vodGroups,
                                selectedGroup = selectedVodGroup,
                                onSelectGroup = {
                                    selectedVodGroup = it
                                    lastOpenedVodId = null
                                    scope.launch { vodGridState.scrollToItem(0) }
                                },
                                items = vodList,
                                gridState = vodGridState,
                                catListState = vodCatListState,
                                restoreFocusId = lastOpenedVodId,
                                onFocusRestored = { lastOpenedVodId = null },
                                onOpenVod = { v ->
                                    lastOpenedVodId = v.id
                                    selectedVod = v
                                    vodInfo = null
                                    vodVariants = emptyList()
                                    scope.launch {
                                        val vars = withContext(Dispatchers.IO) { db.getVodVariants(v.id) }
                                        vodVariants = vars
                                        val src = withContext(Dispatchers.IO) { db.getSource(v.sourceId) }
                                        if (src != null) {
                                            vodInfo = runCatching { XtreamClient.fetchVodInfo(src, v) }.getOrNull()
                                        }
                                        if (v.ratingNum <= 0.0) {
                                            val found = ImdbRepository.fetchImdbRating(v.cleanTitle.ifBlank { v.name }, isSeries = false)
                                            if (found != null) {
                                                withContext(Dispatchers.IO) {
                                                    db.updateVodRatingByCanonicalKey(v.canonicalKey, found.first, found.second)
                                                }
                                                selectedVod = selectedVod?.takeIf { it.canonicalKey == v.canonicalKey }?.copy(
                                                    rating = found.first,
                                                    ratingNum = found.second,
                                                )
                                            }
                                        }
                                    }
                                },
                            )
                        }
                    }

                    TvTab.SERIES -> {
                        val curSeries = selectedSeries
                        if (curSeries != null) {
                            SeriesDetailSection(
                                series = curSeries,
                                variants = seriesVariants,
                                detail = seriesDetail,
                                activeSeason = activeSeason,
                                onSelectSeason = { activeSeason = it },
                                onBack = { selectedSeries = null },
                                onSelectVariant = { s ->
                                    selectedSeries = s
                                    seriesDetail = null
                                    scope.launch {
                                        val src = db.getSource(s.sourceId) ?: return@launch
                                        runCatching { XtreamClient.fetchSeriesDetail(src, s) }
                                            .onSuccess { d ->
                                                seriesDetail = d
                                                activeSeason = d.seasons.firstOrNull() ?: 1
                                            }
                                            .onFailure { showToast("Dizi detayı alınamadı.") }
                                    }
                                },
                                onPlayEpisode = { ep ->
                                    playEpisode(curSeries, ep, seriesDetail?.episodes.orEmpty())
                                },
                                onToggleFav = {
                                    scope.launch {
                                        val (fav, list) = withContext(Dispatchers.IO) {
                                            val f = db.toggleSeriesFavorite(curSeries.id)
                                            f to db.searchSeries(searchQuery, selectedSeriesGroup, favOnly, groupVariants, sortByImdb)
                                        }
                                        selectedSeries = curSeries.copy(isFavorite = fav)
                                        seriesList = list
                                    }
                                },
                            )
                        } else {
                            SeriesGridSection(
                                groups = seriesGroups,
                                selectedGroup = selectedSeriesGroup,
                                onSelectGroup = {
                                    selectedSeriesGroup = it
                                    lastOpenedSeriesId = null
                                    scope.launch { seriesGridState.scrollToItem(0) }
                                },
                                items = seriesList,
                                gridState = seriesGridState,
                                catListState = seriesCatListState,
                                restoreFocusId = lastOpenedSeriesId,
                                onFocusRestored = { lastOpenedSeriesId = null },
                                onOpenSeries = { s ->
                                    lastOpenedSeriesId = s.id
                                    selectedSeries = s
                                    seriesDetail = null
                                    seriesVariants = emptyList()
                                    scope.launch {
                                        seriesVariants = withContext(Dispatchers.IO) { db.getSeriesVariants(s.id) }
                                        val src = withContext(Dispatchers.IO) { db.getSource(s.sourceId) }
                                        if (src != null) {
                                            runCatching { XtreamClient.fetchSeriesDetail(src, s) }
                                                .onSuccess { d ->
                                                    seriesDetail = d
                                                    activeSeason = d.seasons.firstOrNull() ?: 1
                                                }
                                                .onFailure { showToast("Dizi detayı alınamadı.") }
                                        }
                                        if (s.ratingNum <= 0.0) {
                                            val found = ImdbRepository.fetchImdbRating(s.cleanTitle.ifBlank { s.name }, isSeries = true)
                                            if (found != null) {
                                                withContext(Dispatchers.IO) {
                                                    db.updateSeriesRatingByCanonicalKey(s.canonicalKey, found.first, found.second)
                                                }
                                                selectedSeries = selectedSeries?.takeIf { it.canonicalKey == s.canonicalKey }?.copy(
                                                    rating = found.first,
                                                    ratingNum = found.second,
                                                )
                                            }
                                        }
                                    }
                                },
                            )
                        }
                    }

                    TvTab.HISTORY -> HistorySection(
                        items = history,
                        onDeleteItem = { h ->
                            scope.launch {
                                val updated = withContext(Dispatchers.IO) {
                                    db.deleteHistoryItem(h.mediaType, h.itemKey)
                                    db.listHistory(40)
                                }
                                history = updated
                                showToast("Geçmişten silindi.")
                            }
                        },
                        onClearAll = {
                            scope.launch {
                                withContext(Dispatchers.IO) { db.clearHistory() }
                                history = emptyList()
                                showToast("İzleme geçmişi temizlendi.")
                            }
                        },
                        onResume = { h ->
                            scope.launch {
                                val src = withContext(Dispatchers.IO) { db.getSource(h.sourceId) }
                                if (src == null) {
                                    showToast("Kaynak bulunamadı.")
                                    return@launch
                                }
                                when (h.mediaType) {
                                    "live" -> {
                                        val chId = h.itemKey.toLongOrNull() ?: return@launch
                                        val ch = withContext(Dispatchers.IO) {
                                            db.searchChannels("", "", false, 2000).find { it.id == chId }
                                        }
                                        if (ch != null) playChannel(ch)
                                    }
                                    "vod" -> {
                                        val vId = h.itemKey.toLongOrNull() ?: return@launch
                                        val v = withContext(Dispatchers.IO) {
                                            db.searchVod("", "", false, false, false, 2000).find { it.id == vId }
                                        }
                                        if (v != null) playVod(v, if (h.positionSecs > 15) h.positionSecs else 0.0)
                                    }
                                    "series" -> {
                                        val parts = h.itemKey.split(":")
                                        val epId = parts.getOrNull(1) ?: return@launch
                                        val ext = parts.getOrNull(2) ?: "mp4"
                                        val url = XtreamClient.buildEpisodeUrl(src, epId, ext)
                                        val se = Regex("S(\\d+)B(\\d+)").find(h.title)
                                        activePlayback = PlaybackRequest(
                                            sourceId = h.sourceId,
                                            mediaType = "series",
                                            itemKey = h.itemKey,
                                            url = url,
                                            title = h.title,
                                            searchTitle = h.subtitle.ifBlank { h.title },
                                            subtitle = h.subtitle,
                                            posterUrl = h.posterUrl,
                                            resumeSecs = if (h.positionSecs > 15) h.positionSecs else 0.0,
                                            season = se?.groupValues?.get(1)?.toIntOrNull(),
                                            episode = se?.groupValues?.get(2)?.toIntOrNull(),
                                        )
                                    }
                                }
                            }
                        },
                    )

                    TvTab.SETTINGS -> SettingsAndQrSection(
                        qrUrl = qrUrl,
                        sources = sources,
                        syncingId = syncingId,
                        prefs = prefs,
                        currentVersion = AppUpdater.getCurrentVersion(context),
                        updateInfo = updateInfo,
                        checkingUpdate = checkingUpdate,
                        downloadingUpdate = downloadingUpdate,
                        downloadPercent = downloadPercent,
                        downloadProgressText = downloadProgressText,
                        onCheckUpdate = { checkUpdate(silent = false) },
                        onInstallUpdate = ::installUpdate,
                        onSyncSource = ::syncSourceAsync,
                        onDeleteSource = { src ->
                            scope.launch {
                                withContext(Dispatchers.IO) { db.deleteSource(src.id) }
                                reloadAllData()
                                showToast("${src.name} silindi.")
                            }
                        },
                        onAddManualSource = { src ->
                            scope.launch {
                                withContext(Dispatchers.IO) { db.upsertSource(src) }
                                syncSourceAsync(src)
                            }
                        },
                        onSavePrefs = { newPrefs ->
                            prefs = newPrefs
                            scope.launch {
                                withContext(Dispatchers.IO) { db.savePrefs(newPrefs) }
                                showToast("Tercihler kaydedildi.")
                            }
                        },
                    )
                }
            }
        }

        // Toast Banner
        if (toastMsg != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp)
                    .background(Color(0xEE0F172A), RoundedCornerShape(14.dp))
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text(toastMsg!!, color = BiColors.Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun LiveTvSection(
    groups: List<String>,
    selectedGroup: String,
    onSelectGroup: (String) -> Unit,
    channels: List<IptvChannel>,
    selectedChannel: IptvChannel?,
    epg: List<EpgEntry>,
    onFocusOrSelectChannel: (IptvChannel) -> Unit,
    onPlayChannel: (IptvChannel) -> Unit,
    onToggleFavorite: (IptvChannel) -> Unit,
) {
    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // Categories
        Column(
            modifier = Modifier
                .width(210.dp)
                .fillMaxHeight()
                .background(BiColors.Surface, RoundedCornerShape(16.dp))
                .padding(10.dp),
        ) {
            Text("KATEGORİLER (${groups.size})", color = BiColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(6.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item {
                    TvButton(
                        text = "Tümü",
                        active = selectedGroup.isEmpty(),
                        onClick = { onSelectGroup("") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                items(groups) { g ->
                    TvButton(
                        text = g,
                        active = selectedGroup == g,
                        onClick = { onSelectGroup(g) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Channels
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(BiColors.Surface, RoundedCornerShape(16.dp))
                .padding(10.dp),
        ) {
            Text("KANALLAR (${channels.size})", color = BiColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(6.dp))
            if (channels.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Kanal yok. Ayarlar & QR ekranından kaynak ekleyin.", color = BiColors.TextSecondary, fontSize = 13.sp)
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(channels, key = { it.id }) { ch ->
                        val active = selectedChannel?.id == ch.id
                        TvFocusableSurface(
                            onClick = {
                                if (active) onPlayChannel(ch) else onFocusOrSelectChannel(ch)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = if (active) BiColors.Cyan.copy(alpha = 0.14f) else BiColors.Bg,
                            borderColor = if (active) BiColors.Cyan.copy(alpha = 0.55f) else BiColors.Border,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (ch.logoUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = ch.logoUrl,
                                        contentDescription = null,
                                        modifier = Modifier.size(30.dp).clip(RoundedCornerShape(6.dp)),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ch.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (ch.groupName.isNotBlank()) {
                                        Text(ch.groupName, color = BiColors.TextMuted, fontSize = 10.sp, maxLines = 1)
                                    }
                                }
                                if (ch.isFavorite) {
                                    Icon(Icons.Default.Favorite, contentDescription = null, tint = BiColors.Amber, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Right EPG & Action Panel
        Column(
            modifier = Modifier
                .width(270.dp)
                .fillMaxHeight()
                .background(BiColors.Surface, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (selectedChannel != null) {
                Text(selectedChannel.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                Text(selectedChannel.groupName, color = BiColors.Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvButton(
                        text = "İzle",
                        active = true,
                        accent = BiColors.Emerald,
                        leading = { Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White) },
                        onClick = { onPlayChannel(selectedChannel) },
                    )
                    TvButton(
                        text = if (selectedChannel.isFavorite) "Çıkar" else "Favori",
                        accent = BiColors.Amber,
                        onClick = { onToggleFavorite(selectedChannel) },
                    )
                }
                Text("YAYIN AKIŞI (EPG)", color = BiColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                if (epg.isEmpty()) {
                    Text("Bu kanal için EPG verisi bulunamadı.", color = BiColors.TextSecondary, fontSize = 12.sp)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(epg) { item ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(BiColors.Bg, RoundedCornerShape(10.dp))
                                    .padding(10.dp),
                            ) {
                                Text("${item.start} - ${item.end}", color = BiColors.Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text(item.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                if (item.description.isNotBlank()) {
                                    Text(item.description, color = BiColors.TextSecondary, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("EPG ve hızlı izleme için bir kanal seçin.", color = BiColors.TextSecondary, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun VodGridSection(
    groups: List<String>,
    selectedGroup: String,
    onSelectGroup: (String) -> Unit,
    items: List<IptvVodItem>,
    gridState: LazyGridState,
    catListState: LazyListState,
    restoreFocusId: Long?,
    onFocusRestored: () -> Unit,
    onOpenVod: (IptvVodItem) -> Unit,
) {
    val restoreFocusRequester = remember { FocusRequester() }
    LaunchedEffect(restoreFocusId, items.size) {
        if (restoreFocusId != null && items.any { it.id == restoreFocusId }) {
            delay(60L)
            runCatching { restoreFocusRequester.requestFocus() }
            onFocusRestored()
        }
    }

    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            modifier = Modifier.width(200.dp).fillMaxHeight().background(BiColors.Surface, RoundedCornerShape(16.dp)).padding(10.dp),
        ) {
            Text("FİLM KATEGORİ (${groups.size})", color = BiColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(6.dp))
            LazyColumn(state = catListState, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item { TvButton("Tümü", active = selectedGroup.isEmpty(), onClick = { onSelectGroup("") }, modifier = Modifier.fillMaxWidth()) }
                items(groups) { g -> TvButton(g, active = selectedGroup == g, onClick = { onSelectGroup(g) }, modifier = Modifier.fillMaxWidth()) }
            }
        }

        if (items.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Text("Film bulunamadı. Kaynağınızı senkronize edin.", color = BiColors.TextSecondary)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 148.dp),
                state = gridState,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                contentPadding = PaddingValues(4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items, key = { it.id }) { v ->
                    PosterCard(
                        title = v.cleanTitle.ifBlank { v.name },
                        posterUrl = v.posterUrl,
                        rating = v.rating,
                        isFavorite = v.isFavorite,
                        badges = v.variantBadges,
                        variantCount = v.variantCount,
                        modifier = if (v.id == restoreFocusId) Modifier.focusRequester(restoreFocusRequester) else Modifier,
                        onClick = { onOpenVod(v) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SeriesGridSection(
    groups: List<String>,
    selectedGroup: String,
    onSelectGroup: (String) -> Unit,
    items: List<IptvSeriesItem>,
    gridState: LazyGridState,
    catListState: LazyListState,
    restoreFocusId: Long?,
    onFocusRestored: () -> Unit,
    onOpenSeries: (IptvSeriesItem) -> Unit,
) {
    val restoreFocusRequester = remember { FocusRequester() }
    LaunchedEffect(restoreFocusId, items.size) {
        if (restoreFocusId != null && items.any { it.id == restoreFocusId }) {
            delay(60L)
            runCatching { restoreFocusRequester.requestFocus() }
            onFocusRestored()
        }
    }

    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            modifier = Modifier.width(200.dp).fillMaxHeight().background(BiColors.Surface, RoundedCornerShape(16.dp)).padding(10.dp),
        ) {
            Text("DİZİ KATEGORİ (${groups.size})", color = BiColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(6.dp))
            LazyColumn(state = catListState, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item { TvButton("Tümü", active = selectedGroup.isEmpty(), onClick = { onSelectGroup("") }, modifier = Modifier.fillMaxWidth()) }
                items(groups) { g -> TvButton(g, active = selectedGroup == g, onClick = { onSelectGroup(g) }, modifier = Modifier.fillMaxWidth()) }
            }
        }

        if (items.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Text("Dizi bulunamadı. Kaynağınızı senkronize edin.", color = BiColors.TextSecondary)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 148.dp),
                state = gridState,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                contentPadding = PaddingValues(4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items, key = { it.id }) { s ->
                    PosterCard(
                        title = s.cleanTitle.ifBlank { s.name },
                        posterUrl = s.coverUrl,
                        rating = s.rating,
                        isFavorite = s.isFavorite,
                        badges = s.variantBadges,
                        variantCount = s.variantCount,
                        modifier = if (s.id == restoreFocusId) Modifier.focusRequester(restoreFocusRequester) else Modifier,
                        onClick = { onOpenSeries(s) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PosterCard(
    title: String,
    posterUrl: String,
    rating: String,
    isFavorite: Boolean,
    badges: List<String>,
    variantCount: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    TvFocusableSurface(onClick = onClick, modifier = modifier, scaleOnFocus = 1.05f) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).background(Color(0xFF020617))) {
                if (posterUrl.isNotBlank()) {
                    AsyncImage(
                        model = posterUrl,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(Icons.Default.Movie, contentDescription = null, tint = BiColors.TextMuted, modifier = Modifier.align(Alignment.Center).size(36.dp))
                }
                if (rating.isNotBlank()) {
                    Box(modifier = Modifier.align(Alignment.TopStart).padding(6.dp)) {
                        TvBadge("★ $rating", textColor = BiColors.Amber)
                    }
                }
                if (isFavorite) {
                    Icon(Icons.Default.Favorite, contentDescription = null, tint = BiColors.Amber, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp))
                }
                if (badges.isNotEmpty() || variantCount > 1) {
                    Row(
                        modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        badges.take(2).forEach { TvBadge(it) }
                        if (variantCount > 1) {
                            TvBadge("$variantCount sürüm", bgColor = BiColors.Emerald, textColor = Color(0xFF020617))
                        }
                    }
                }
            }
            Text(
                text = title,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(8.dp),
            )
        }
    }
}

@Composable
private fun VodDetailSection(
    vod: IptvVodItem,
    variants: List<IptvVodItem>,
    info: IptvVodInfo?,
    onBack: () -> Unit,
    onSelectVariant: (IptvVodItem) -> Unit,
    onPlay: () -> Unit,
    onToggleFav: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BiColors.Surface, RoundedCornerShape(20.dp))
            .padding(22.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TvButton(
            text = "Film Listesine Dön",
            leading = { Icon(Icons.Default.ArrowBack, contentDescription = null, tint = Color.White) },
            onClick = onBack,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            if (vod.posterUrl.isNotBlank()) {
                AsyncImage(
                    model = vod.posterUrl,
                    contentDescription = vod.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.width(190.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(16.dp)),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(vod.cleanTitle.ifBlank { vod.name }, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                val vodRating = vod.rating.ifBlank { info?.rating.orEmpty() }
                val meta = listOfNotNull(
                    info?.releaseDate?.takeIf { it.isNotBlank() },
                    info?.genre?.takeIf { it.isNotBlank() },
                    info?.duration?.takeIf { it.isNotBlank() },
                ).joinToString(" • ")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (vodRating.isNotBlank()) {
                        TvBadge("★ IMDb $vodRating", bgColor = BiColors.Amber.copy(alpha = 0.22f), textColor = BiColors.Amber)
                    }
                    if (meta.isNotBlank()) {
                        Text(meta, color = BiColors.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(
                    info?.plot?.ifBlank { "Açıklama sağlanmadı." } ?: "Detaylar yükleniyor...",
                    color = BiColors.TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
                if (!info?.cast.isNullOrBlank()) {
                    Text("Oyuncular: ${info?.cast}", color = BiColors.TextSecondary, fontSize = 12.sp)
                }

                if (variants.size > 1) {
                    Text("SÜRÜM / DİL SEÇİMİ (${variants.size})", color = BiColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(variants, key = { it.id }) { v ->
                            val lbl = listOf(v.langTag.ifBlank { v.groupName }, v.qualityTag, v.containerExtension.uppercase())
                                .filter { it.isNotBlank() }
                                .joinToString(" • ")
                            TvButton(
                                text = lbl,
                                active = v.id == vod.id,
                                accent = BiColors.Cyan,
                                onClick = { onSelectVariant(v) },
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
                    TvButton(
                        text = "Filmi Başlat",
                        active = true,
                        accent = BiColors.Emerald,
                        horizontalPadding = 22.dp,
                        verticalPadding = 12.dp,
                        leading = { Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White) },
                        onClick = onPlay,
                    )
                    TvButton(
                        text = if (vod.isFavorite) "Favoriden Çıkar" else "Favoriye Ekle",
                        accent = BiColors.Amber,
                        onClick = onToggleFav,
                    )
                }
            }
        }
    }
}

@Composable
private fun SeriesDetailSection(
    series: IptvSeriesItem,
    variants: List<IptvSeriesItem>,
    detail: IptvSeriesDetail?,
    activeSeason: Int,
    onSelectSeason: (Int) -> Unit,
    onBack: () -> Unit,
    onSelectVariant: (IptvSeriesItem) -> Unit,
    onPlayEpisode: (IptvEpisode) -> Unit,
    onToggleFav: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BiColors.Surface, RoundedCornerShape(20.dp))
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            TvButton(
                text = "Dizi Listesine Dön",
                leading = { Icon(Icons.Default.ArrowBack, contentDescription = null, tint = Color.White) },
                onClick = onBack,
            )
            TvButton(
                text = if (series.isFavorite) "Favoriden Çıkar" else "Favori",
                accent = BiColors.Amber,
                onClick = onToggleFav,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (series.coverUrl.isNotBlank()) {
                AsyncImage(
                    model = series.coverUrl,
                    contentDescription = series.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.width(120.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp)),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(series.cleanTitle.ifBlank { series.name }, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sRating = series.rating.ifBlank { detail?.rating.orEmpty() }
                    if (sRating.isNotBlank()) {
                        TvBadge("★ IMDb $sRating", bgColor = BiColors.Amber.copy(alpha = 0.22f), textColor = BiColors.Amber)
                    }
                }
                Text(detail?.plot?.ifBlank { series.plot }.orEmpty(), color = BiColors.TextSecondary, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (variants.size > 1) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(variants, key = { it.id }) { v ->
                            val lbl = listOf(v.langTag.ifBlank { v.groupName }, v.qualityTag)
                                .filter { it.isNotBlank() }
                                .joinToString(" • ")
                            TvButton(lbl, active = v.id == series.id, onClick = { onSelectVariant(v) })
                        }
                    }
                }
            }
        }

        if (detail == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = BiColors.Cyan)
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(detail.seasons) { sn ->
                    TvButton("$sn. Sezon", active = sn == activeSeason, accent = BiColors.Emerald, onClick = { onSelectSeason(sn) })
                }
            }
            val eps = detail.episodes.filter { it.season == activeSeason }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 240.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(eps, key = { it.id }) { ep ->
                    TvFocusableSurface(onClick = { onPlayEpisode(ep) }, containerColor = BiColors.Bg) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = BiColors.Emerald)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${ep.episodeNum}. ${ep.title}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (ep.duration.isNotBlank()) Text(ep.duration, color = BiColors.TextMuted, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistorySection(
    items: List<WatchHistoryItem>,
    onResume: (WatchHistoryItem) -> Unit,
    onDeleteItem: (WatchHistoryItem) -> Unit,
    onClearAll: () -> Unit,
) {
    var menuItem by remember { mutableStateOf<WatchHistoryItem?>(null) }
    var sawFreshOkDown by remember(menuItem) { mutableStateOf(false) }
    val firstBtnFocus = remember { FocusRequester() }

    LaunchedEffect(menuItem) {
        if (menuItem != null) {
            sawFreshOkDown = false
            delay(50L)
            runCatching { firstBtnFocus.requestFocus() }
        }
    }

    BackHandler(enabled = menuItem != null) {
        menuItem = null
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Son İzlenenler (Kaldığın Yerden Devam)", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Devam etmek için OK • Seçenekler / silmek için OK tuşuna basılı tutun",
                    color = BiColors.TextMuted,
                    fontSize = 11.sp,
                )
            }
            if (items.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Henüz izleme geçmişi yok.", color = BiColors.TextSecondary)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 240.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(items, key = { "${it.mediaType}:${it.itemKey}" }) { h ->
                        val pct = if (h.durationSecs > 10) (h.positionSecs / h.durationSecs).toFloat().coerceIn(0f, 1f) else 0f
                        TvFocusableSurface(
                            onClick = { onResume(h) },
                            onLongClick = { menuItem = h },
                            containerColor = BiColors.Surface,
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (h.posterUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = h.posterUrl,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(48.dp, 68.dp).clip(RoundedCornerShape(8.dp)),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        TvBadge(
                                            when (h.mediaType) { "vod" -> "FİLM"; "series" -> "DİZİ"; else -> "CANLI" },
                                            textColor = BiColors.Emerald,
                                        )
                                        Text(h.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (pct > 0f) {
                                    LinearProgressIndicator(
                                        progress = { pct },
                                        modifier = Modifier.fillMaxWidth().height(4.dp),
                                        color = BiColors.Emerald,
                                        trackColor = BiColors.Border,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Long-press options modal
        val target = menuItem
        if (target != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xAA020617))
                    .onPreviewKeyEvent { ev ->
                        val code = ev.nativeKeyEvent.keyCode
                        val isOk = code == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                            code == android.view.KeyEvent.KEYCODE_ENTER ||
                            code == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER
                        if (!isOk) return@onPreviewKeyEvent false
                        when (ev.nativeKeyEvent.action) {
                            android.view.KeyEvent.ACTION_DOWN -> {
                                if (ev.nativeKeyEvent.repeatCount == 0) {
                                    sawFreshOkDown = true
                                    false
                                } else {
                                    true // swallow key repeats from the long-press
                                }
                            }
                            android.view.KeyEvent.ACTION_UP -> {
                                if (!sawFreshOkDown) {
                                    true // swallow the release of the long-press that opened this modal
                                } else {
                                    false
                                }
                            }
                            else -> false
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .width(380.dp)
                        .background(BiColors.Surface, RoundedCornerShape(20.dp))
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = target.title,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text("Ne yapmak istersiniz?", color = BiColors.TextSecondary, fontSize = 12.sp)
                    Spacer(Modifier.height(2.dp))
                    TvButton(
                        text = "Listeden Sil",
                        active = true,
                        accent = BiColors.Rose,
                        leading = { Icon(Icons.Default.Delete, contentDescription = null, tint = BiColors.Rose) },
                        modifier = Modifier.fillMaxWidth().focusRequester(firstBtnFocus),
                        onClick = {
                            menuItem = null
                            onDeleteItem(target)
                        },
                    )
                    TvButton(
                        text = "Devam Et",
                        active = true,
                        accent = BiColors.Emerald,
                        leading = { Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White) },
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            menuItem = null
                            onResume(target)
                        },
                    )
                    TvButton(
                        text = "Tüm Geçmişi Temizle",
                        accent = BiColors.Amber,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            menuItem = null
                            onClearAll()
                        },
                    )
                    TvButton(
                        text = "İptal",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            menuItem = null
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsAndQrSection(
    qrUrl: String,
    sources: List<IptvSource>,
    syncingId: String?,
    prefs: AppPrefs,
    currentVersion: String,
    updateInfo: UpdateCheckResult?,
    checkingUpdate: Boolean,
    downloadingUpdate: Boolean,
    downloadPercent: Int,
    downloadProgressText: String,
    onCheckUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onSyncSource: (IptvSource) -> Unit,
    onDeleteSource: (IptvSource) -> Unit,
    onAddManualSource: (IptvSource) -> Unit,
    onSavePrefs: (AppPrefs) -> Unit,
) {
    val qrBitmap = remember(qrUrl) { QrSetupServer.generateQrBitmap(qrUrl, 340) }
    var name by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var audioLangs by remember(prefs.preferredAudioLangs) { mutableStateOf(prefs.preferredAudioLangs) }
    var subLangs by remember(prefs.preferredSubLangs) { mutableStateOf(prefs.preferredSubLangs) }

    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        // Left: QR Setup
        Column(
            modifier = Modifier
                .width(260.dp)
                .fillMaxHeight()
                .background(BiColors.Surface, RoundedCornerShape(20.dp))
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.QrCode2, contentDescription = null, tint = BiColors.Cyan)
                Text("Telefonla Hızlı Kurulum", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
            }
            Text(
                "Kumandayla şifre yazmamak için telefonunuzu aynı Wi-Fi ağına bağlayın ve QR kodu okutun:",
                color = BiColors.TextSecondary,
                fontSize = 11.sp,
            )
            Box(
                modifier = Modifier
                    .background(Color.White, RoundedCornerShape(16.dp))
                    .padding(8.dp),
            ) {
                Image(bitmap = qrBitmap, contentDescription = "QR Setup", modifier = Modifier.size(156.dp))
            }
            Text(qrUrl, color = BiColors.Emerald, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
            Text("Stremio Türkçe altyazı ücretsiz & anahtarsız aktiftir.", color = BiColors.TextMuted, fontSize = 10.sp)
        }

        // Right: Update + Sources + Manual + Language Prefs
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Self-Update Card
            Column(
                modifier = Modifier.fillMaxWidth().background(BiColors.Surface, RoundedCornerShape(20.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = BiColors.Cyan)
                    Text("Uygulama Güncellemesi", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    TvBadge("v$currentVersion", textColor = BiColors.Cyan)
                }
                if (updateInfo?.available == true && !updateInfo.notes.isNullOrBlank()) {
                    Text(
                        text = updateInfo.notes,
                        color = BiColors.TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(BiColors.Bg, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (updateInfo?.available == true && updateInfo.latestVersion != null && updateInfo.downloadUrl != null) {
                        TvButton(
                            text = if (downloadingUpdate) "İndiriliyor..." else "v${updateInfo.latestVersion} İndir ve Kur",
                            active = true,
                            accent = BiColors.Emerald,
                            onClick = onInstallUpdate,
                        )
                    }
                    TvButton(
                        text = if (checkingUpdate) "Kontrol..." else "Kontrol Et",
                        onClick = onCheckUpdate,
                    )
                }
                if (downloadingUpdate) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(downloadProgressText, color = BiColors.TextSecondary, fontSize = 11.sp)
                            Text("%$downloadPercent", color = BiColors.Emerald, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        LinearProgressIndicator(
                            progress = { (downloadPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp),
                            color = BiColors.Emerald,
                            trackColor = BiColors.Border,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().background(BiColors.Surface, RoundedCornerShape(20.dp)).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Kayıtlı IPTV Kaynakları (${sources.size})", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                if (sources.isEmpty()) {
                    Text("Henüz kaynak yok. Sol taraftaki QR kodu telefonunuzla okutup ekleyebilirsiniz.", color = BiColors.TextSecondary, fontSize = 12.sp)
                } else {
                    sources.forEach { src ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(BiColors.Bg, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(src.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text("${src.liveCount} kanal • ${src.vodCount} film • ${src.seriesCount} dizi", color = BiColors.TextSecondary, fontSize = 11.sp)
                            }
                            TvButton(
                                text = if (syncingId == src.id) "Senk..." else "Yenile",
                                accent = BiColors.Emerald,
                                onClick = { onSyncSource(src) },
                            )
                            TvButton(
                                text = "Sil",
                                accent = BiColors.Rose,
                                leading = { Icon(Icons.Default.Delete, contentDescription = null, tint = BiColors.Rose, modifier = Modifier.size(15.dp)) },
                                onClick = { onDeleteSource(src) },
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().background(BiColors.Surface, RoundedCornerShape(20.dp)).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Manuel Xtream Ekle (İsteğe Bağlı)", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkInput(name, { name = it }, "Ad (örn: Ana IPTV)", Modifier.weight(1f))
                    DarkInput(server, { server = it }, "http://sunucu:8080", Modifier.weight(1.5f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkInput(user, { user = it }, "Kullanıcı adı", Modifier.weight(1f))
                    DarkInput(pass, { pass = it }, "Şifre", Modifier.weight(1f))
                    TvButton(
                        text = "Ekle",
                        active = true,
                        accent = BiColors.Emerald,
                        onClick = {
                            if (server.isBlank()) return@TvButton
                            onAddManualSource(
                                IptvSource(
                                    id = UUID.randomUUID().toString(),
                                    name = name.ifBlank { "IPTV" },
                                    sourceType = "xtream",
                                    serverUrl = server.trim(),
                                    username = user.trim(),
                                    password = pass,
                                )
                            )
                            name = ""; server = ""; user = ""; pass = ""
                        },
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().background(BiColors.Surface, RoundedCornerShape(20.dp)).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Varsayılan Dil Tercihleri", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    DarkInput(audioLangs, { audioLangs = it }, "Ses (en,eng,tr,tur)", Modifier.weight(1f))
                    DarkInput(subLangs, { subLangs = it }, "Altyazı (tr,tur)", Modifier.weight(1f))
                    TvButton(
                        text = "Kaydet",
                        active = true,
                        onClick = { onSavePrefs(prefs.copy(preferredAudioLangs = audioLangs, preferredSubLangs = subLangs)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        placeholder = { Text(placeholder, fontSize = 12.sp) },
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedBorderColor = BiColors.Cyan,
            unfocusedBorderColor = BiColors.Border,
            focusedContainerColor = BiColors.Bg,
            unfocusedContainerColor = BiColors.Bg,
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier,
    )
}
