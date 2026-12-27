package app.bikontrol.iptv.player

import android.net.Uri
import android.util.TypedValue
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import app.bikontrol.iptv.data.AppPrefs
import app.bikontrol.iptv.data.IptvDatabase
import app.bikontrol.iptv.data.PlaybackRequest
import app.bikontrol.iptv.data.SubtitleRepository
import app.bikontrol.iptv.data.SubtitleSearchResult
import app.bikontrol.iptv.data.WatchHistoryItem
import app.bikontrol.iptv.data.XtreamClient
import app.bikontrol.iptv.ui.BiColors
import app.bikontrol.iptv.ui.TvBadge
import app.bikontrol.iptv.ui.TvButton
import app.bikontrol.iptv.ui.TvFocusableSurface
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class PlayerDrawer { NONE, AUDIO, SUBTITLES, ONLINE_SUB, SUB_STYLE }

private data class TrackOption(
    val label: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val selected: Boolean,
)

private fun formatMs(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSec = ms / 1000L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun TvPlayerScreen(
    request: PlaybackRequest,
    db: IptvDatabase,
    prefs: AppPrefs,
    onExit: () -> Unit,
    onPlayNextEpisode: (() -> Unit)? = null,
    onPrefsChange: (AppPrefs) -> Unit = {},
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showOsd by remember { mutableStateOf(true) }
    var osdInteractionTick by remember { mutableIntStateOf(0) }
    val rootFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }
    var drawer by remember { mutableStateOf(PlayerDrawer.NONE) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var positionMs by remember(request.url) { mutableLongStateOf((request.resumeSecs * 1000).toLong()) }
    var durationMs by remember(request.url) { mutableLongStateOf(0L) }
    var errorMsg by remember(request.url) { mutableStateOf<String?>(null) }

    // Netflix-style Next Episode auto-advance state
    var showNextEpOverlay by remember(request.url) { mutableStateOf(false) }
    var nextEpDismissed by remember(request.url) { mutableStateOf(false) }
    var nextEpRemainingMs by remember(request.url) { mutableLongStateOf(5000L) }
    var playbackEnded by remember(request.url) { mutableStateOf(false) }
    val nextEpFocusRequester = remember { FocusRequester() }

    // Interactive seekbar scrub state
    var scrubPositionMs by remember(request.url) { mutableStateOf<Long?>(null) }
    var seekBarFocused by remember { mutableStateOf(false) }
    var scrubCommitJob by remember { mutableStateOf<Job?>(null) }

    var audioTracks by remember { mutableStateOf<List<TrackOption>>(emptyList()) }
    var textTracks by remember { mutableStateOf<List<TrackOption>>(emptyList()) }
    var currentTracks by remember { mutableStateOf<Tracks>(Tracks.EMPTY) }

    // External subtitle state (Stremio / Subdl)
    var activeSubRawText by remember { mutableStateOf<String?>(null) }
    var activeSubLabel by remember { mutableStateOf<String?>(null) }
    var subDelaySecs by remember { mutableDoubleStateOf(0.0) }
    var subScale by remember { mutableFloatStateOf(prefs.subScale) }
    var subBgOpacity by remember { mutableFloatStateOf(prefs.subBgOpacity) }
    var subTextColor by remember { mutableStateOf(prefs.subTextColor) }
    var subBottomPadding by remember { mutableFloatStateOf(prefs.subBottomPadding) }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    // Online subtitle search state
    var subQuery by remember(request.itemKey) { mutableStateOf(request.searchTitle) }
    var subLang by remember { mutableStateOf("tr") }
    var subResults by remember { mutableStateOf<List<SubtitleSearchResult>>(emptyList()) }
    var subSearching by remember { mutableStateOf(false) }
    var subLoadingId by remember { mutableStateOf<String?>(null) }
    var loadedSubItemId by remember(request.url) { mutableStateOf<String?>(null) }

    val exoPlayer = remember(request.url) {
        val dsFactory = OkHttpDataSource.Factory(XtreamClient.httpClient)
            .setUserAgent("BiIPTV-TV/1.0")
        val mediaSourceFactory = DefaultMediaSourceFactory(dsFactory)

        ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .build().apply {
                val audioLangs = prefs.preferredAudioLangs.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toTypedArray()
                val subLangs = prefs.preferredSubLangs.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toTypedArray()
                trackSelectionParameters = trackSelectionParameters.buildUpon().apply {
                    if (audioLangs.isNotEmpty()) setPreferredAudioLanguages(*audioLangs)
                    if (subLangs.isNotEmpty()) setPreferredTextLanguages(*subLangs)
                }.build()

                setMediaItem(MediaItem.fromUri(request.url))
                if (request.resumeSecs > 10.0) {
                    seekTo((request.resumeSecs * 1000.0).toLong())
                }
                prepare()
                playWhenReady = true
            }
    }

    fun commitScrub() {
        scrubCommitJob?.cancel()
        scrubCommitJob = null
        val target = scrubPositionMs ?: return
        exoPlayer.seekTo(target.coerceIn(0L, durationMs.coerceAtLeast(0L)))
        positionMs = target
        scrubPositionMs = null
    }

    fun applyExternalSubtitle(rawSrt: String, label: String, delay: Double) {
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val cachedFile = SubtitleRepository.writeCachedSrt(context, rawSrt, delay)
        val subConfig = MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(cachedFile))
            .setMimeType(MimeTypes.APPLICATION_SUBRIP)
            .setLanguage("tr")
            .setLabel(label)
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT or C.SELECTION_FLAG_FORCED)
            .build()
        val mediaItem = MediaItem.Builder()
            .setUri(request.url)
            .setSubtitleConfigurations(listOf(subConfig))
            .build()
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
        exoPlayer.setMediaItem(mediaItem, pos)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    fun persistSubPrefs(
        scale: Float = subScale,
        bgOpacity: Float = subBgOpacity,
        textColor: String = subTextColor,
        bottomPadding: Float = subBottomPadding,
    ) {
        val updated = prefs.copy(
            subScale = scale,
            subBgOpacity = bgOpacity,
            subTextColor = textColor,
            subBottomPadding = bottomPadding,
        )
        db.savePrefs(updated)
        onPrefsChange(updated)
    }

    fun resolveSubColorInt(key: String): Int = when (key) {
        "yellow" -> android.graphics.Color.rgb(250, 204, 21)
        "gray" -> android.graphics.Color.rgb(203, 213, 225)
        "cyan" -> android.graphics.Color.rgb(103, 232, 249)
        else -> android.graphics.Color.WHITE
    }

    fun updateCaptionStyle(
        pv: PlayerView?,
        scale: Float,
        bgOpacity: Float,
        textColorKey: String,
        bottomPadding: Float,
    ) {
        pv?.subtitleView?.apply {
            setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, 20f * scale)
            setBottomPaddingFraction(bottomPadding)
            val bgAlpha = (bgOpacity.coerceIn(0f, 1f) * 255f).roundToInt()
            val bgColor = if (bgAlpha <= 0) android.graphics.Color.TRANSPARENT else android.graphics.Color.argb(bgAlpha, 0, 0, 0)
            setStyle(
                CaptionStyleCompat(
                    resolveSubColorInt(textColorKey),
                    bgColor,
                    android.graphics.Color.TRANSPARENT,
                    CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                    android.graphics.Color.BLACK,
                    null,
                )
            )
        }
    }

    LaunchedEffect(subScale, subBgOpacity, subTextColor, subBottomPadding, playerViewRef) {
        updateCaptionStyle(playerViewRef, subScale, subBgOpacity, subTextColor, subBottomPadding)
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    errorMsg = null
                    playbackEnded = false
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                } else if (state == Player.STATE_ENDED) {
                    playbackEnded = true
                    if (onPlayNextEpisode != null && request.nextEpisode != null && !nextEpDismissed) {
                        showNextEpOverlay = true
                    }
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                isBuffering = false
                errorMsg = "Yayın açılamadı: ${error.errorCodeName}"
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
                val aList = mutableListOf<TrackOption>()
                val tList = mutableListOf<TrackOption>()
                tracks.groups.forEachIndexed { gIdx, group ->
                    if (group.type == C.TRACK_TYPE_AUDIO) {
                        for (tIdx in 0 until group.length) {
                            val fmt = group.getTrackFormat(tIdx)
                            val lbl = listOfNotNull(
                                fmt.label?.takeIf { it.isNotBlank() },
                                fmt.language?.uppercase()?.takeIf { it.isNotBlank() },
                            ).joinToString(" • ").ifEmpty { "Ses #${aList.size + 1}" }
                            aList += TrackOption(lbl, gIdx, tIdx, group.isTrackSelected(tIdx))
                        }
                    } else if (group.type == C.TRACK_TYPE_TEXT) {
                        for (tIdx in 0 until group.length) {
                            val fmt = group.getTrackFormat(tIdx)
                            val lbl = listOfNotNull(
                                fmt.label?.takeIf { it.isNotBlank() },
                                fmt.language?.uppercase()?.takeIf { it.isNotBlank() },
                            ).joinToString(" • ").ifEmpty { "Altyazı #${tList.size + 1}" }
                            tList += TrackOption(lbl, gIdx, tIdx, group.isTrackSelected(tIdx))
                        }
                    }
                }
                audioTracks = aList
                textTracks = tList
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L) / 1000.0
            val dur = exoPlayer.duration.coerceAtLeast(0L) / 1000.0
            if (request.mediaType != "live" && pos > 5.0) {
                runCatching {
                    db.upsertHistory(
                        WatchHistoryItem(
                            sourceId = request.sourceId,
                            mediaType = request.mediaType,
                            itemKey = request.itemKey,
                            title = request.title,
                            subtitle = request.subtitle,
                            posterUrl = request.posterUrl,
                            positionSecs = pos,
                            durationSecs = dur,
                        )
                    )
                }
            }
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Periodic progress & watch history tick
    LaunchedEffect(exoPlayer) {
        var tick = 0
        while (true) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            if (onPlayNextEpisode != null &&
                request.nextEpisode != null &&
                !nextEpDismissed &&
                !showNextEpOverlay &&
                durationMs > 60_000L &&
                positionMs > 0L &&
                (durationMs - positionMs) in 1L..15_000L
            ) {
                showNextEpOverlay = true
            }
            tick++
            if (tick % 10 == 0 && request.mediaType != "live" && positionMs > 10_000L) {
                runCatching {
                    db.upsertHistory(
                        WatchHistoryItem(
                            sourceId = request.sourceId,
                            mediaType = request.mediaType,
                            itemKey = request.itemKey,
                            title = request.title,
                            subtitle = request.subtitle,
                            posterUrl = request.posterUrl,
                            positionSecs = positionMs / 1000.0,
                            durationSecs = durationMs / 1000.0,
                        )
                    )
                }
            }
            delay(1000L)
        }
    }

    // Countdown & auto-advance for Netflix-style next episode overlay
    LaunchedEffect(showNextEpOverlay, request.url) {
        if (!showNextEpOverlay || onPlayNextEpisode == null || request.nextEpisode == null) return@LaunchedEffect
        nextEpRemainingMs = 5000L
        delay(80L)
        runCatching { nextEpFocusRequester.requestFocus() }
        while (showNextEpOverlay && nextEpRemainingMs > 0L) {
            delay(50L)
            if (isPlaying || playbackEnded) {
                nextEpRemainingMs = (nextEpRemainingMs - 50L).coerceAtLeast(0L)
            }
        }
        if (showNextEpOverlay && nextEpRemainingMs <= 0L) {
            showNextEpOverlay = false
            onPlayNextEpisode()
        }
    }

    // Auto-hide OSD after 6s when playing and no drawer open
    LaunchedEffect(showOsd, drawer, isPlaying, osdInteractionTick, scrubPositionMs) {
        if (showOsd && drawer == PlayerDrawer.NONE && isPlaying && scrubPositionMs == null) {
            delay(6000L)
            showOsd = false
        }
    }

    // Keep Compose focus alive when OSD hides so remote keys keep working
    LaunchedEffect(showOsd, drawer, showNextEpOverlay) {
        if (showNextEpOverlay && drawer == PlayerDrawer.NONE) {
            return@LaunchedEffect
        }
        if (!showOsd && drawer == PlayerDrawer.NONE) {
            runCatching { rootFocusRequester.requestFocus() }
        } else if (showOsd && drawer == PlayerDrawer.NONE) {
            delay(60L)
            runCatching { playPauseFocusRequester.requestFocus() }
        }
    }

    BackHandler {
        when {
            drawer != PlayerDrawer.NONE -> drawer = PlayerDrawer.NONE
            scrubPositionMs != null -> {
                scrubCommitJob?.cancel()
                scrubCommitJob = null
                scrubPositionMs = null
            }
            showNextEpOverlay -> {
                showNextEpOverlay = false
                nextEpDismissed = true
            }
            showOsd -> showOsd = false
            else -> onExit()
        }
    }

    val isVod = request.mediaType != "live" && durationMs > 1000L

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { ev ->
                val code = ev.nativeKeyEvent.keyCode
                // Handle Back / Escape immediately on first press (and swallow ACTION_UP so BackHandler doesn't double-fire)
                if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
                    if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN && ev.nativeKeyEvent.repeatCount == 0) {
                        when {
                            drawer != PlayerDrawer.NONE -> drawer = PlayerDrawer.NONE
                            scrubPositionMs != null -> {
                                scrubCommitJob?.cancel()
                                scrubCommitJob = null
                                scrubPositionMs = null
                            }
                            showNextEpOverlay -> {
                                showNextEpOverlay = false
                                nextEpDismissed = true
                            }
                            showOsd -> showOsd = false
                            else -> onExit()
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                if (ev.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                if (showNextEpOverlay && drawer == PlayerDrawer.NONE && (
                        code == KeyEvent.KEYCODE_DPAD_CENTER ||
                        code == KeyEvent.KEYCODE_ENTER ||
                        code == KeyEvent.KEYCODE_NUMPAD_ENTER ||
                        code == KeyEvent.KEYCODE_DPAD_LEFT ||
                        code == KeyEvent.KEYCODE_DPAD_RIGHT ||
                        code == KeyEvent.KEYCODE_DPAD_UP ||
                        code == KeyEvent.KEYCODE_DPAD_DOWN
                    )
                ) {
                    return@onPreviewKeyEvent false
                }
                osdInteractionTick++
                when (code) {
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        if (!showOsd && drawer == PlayerDrawer.NONE) {
                            showOsd = true
                            true
                        } else {
                            false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (!showOsd && drawer == PlayerDrawer.NONE) {
                            showOsd = true
                            true
                        } else {
                            false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (!showOsd && drawer == PlayerDrawer.NONE && isVod) {
                            exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                            showOsd = true
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (!showOsd && drawer == PlayerDrawer.NONE && isVod) {
                            exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs))
                            showOsd = true
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        showOsd = true
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY -> {
                        exoPlayer.play()
                        showOsd = true
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                        exoPlayer.pause()
                        showOsd = true
                        true
                    }
                    KeyEvent.KEYCODE_MENU -> {
                        showOsd = true
                        drawer = if (drawer == PlayerDrawer.NONE) PlayerDrawer.ONLINE_SUB else PlayerDrawer.NONE
                        true
                    }
                    else -> false
                }
            },
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    isFocusable = false
                    isFocusableInTouchMode = false
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    updateCaptionStyle(this, subScale, subBgOpacity, subTextColor, subBottomPadding)
                    playerViewRef = this
                }
            },
        )

        if (isBuffering) {
            CircularProgressIndicator(
                color = BiColors.Cyan,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        if (errorMsg != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color(0xE60F172A), RoundedCornerShape(20.dp))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(errorMsg!!, color = BiColors.Rose, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                TvButton("Geri Dön", onClick = onExit, accent = BiColors.Rose)
            }
        }

        // OSD Overlay
        if (showOsd || drawer != PlayerDrawer.NONE) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Brush.verticalGradient(listOf(Color(0xCC020617), Color.Transparent)))
                    .padding(horizontal = 28.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    TvButton(
                        text = "Çıkış",
                        onClick = onExit,
                        leading = { Icon(Icons.Default.ArrowBack, contentDescription = null, tint = Color.White) },
                    )
                    if (request.mediaType == "live") {
                        TvBadge("CANLI", bgColor = BiColors.Rose, textColor = Color.White)
                    }
                    Text(
                        text = request.title,
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (onPlayNextEpisode != null) {
                    TvButton(
                        text = "Sonraki Bölüm",
                        onClick = onPlayNextEpisode,
                        accent = BiColors.Emerald,
                        leading = { Icon(Icons.Default.SkipNext, contentDescription = null, tint = BiColors.Emerald) },
                    )
                }
            }

            // Bottom control bar + Drawer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEE020617))))
                    .padding(horizontal = 28.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Drawers
                when (drawer) {
                    PlayerDrawer.AUDIO -> {
                        DrawerPanel(title = "Ses Kanalı Seç") {
                            if (audioTracks.isEmpty()) {
                                Text("Ek ses kanalı bulunamadı.", color = BiColors.TextSecondary, fontSize = 12.sp)
                            } else {
                                LazyColumn(modifier = Modifier.height(160.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(audioTracks) { tr ->
                                        TvButton(
                                            text = if (tr.selected) "✓ ${tr.label}" else tr.label,
                                            active = tr.selected,
                                            onClick = {
                                                val grp = currentTracks.groups.getOrNull(tr.groupIndex)
                                                if (grp != null) {
                                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                        .buildUpon()
                                                        .setOverrideForType(TrackSelectionOverride(grp.mediaTrackGroup, tr.trackIndex))
                                                        .build()
                                                }
                                                drawer = PlayerDrawer.NONE
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    PlayerDrawer.SUBTITLES -> {
                        DrawerPanel(title = "Gömülü Altyazılar") {
                            LazyColumn(modifier = Modifier.height(170.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                item {
                                    TvButton(
                                        text = "Altyazıyı Kapat",
                                        accent = BiColors.Rose,
                                        onClick = {
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                                .build()
                                            drawer = PlayerDrawer.NONE
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                items(textTracks) { tr ->
                                    TvButton(
                                        text = if (tr.selected) "✓ ${tr.label}" else tr.label,
                                        active = tr.selected,
                                        accent = BiColors.Emerald,
                                        onClick = {
                                            val grp = currentTracks.groups.getOrNull(tr.groupIndex)
                                            if (grp != null) {
                                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                    .buildUpon()
                                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                                    .setOverrideForType(TrackSelectionOverride(grp.mediaTrackGroup, tr.trackIndex))
                                                    .build()
                                            }
                                            drawer = PlayerDrawer.NONE
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }

                    PlayerDrawer.ONLINE_SUB -> {
                        DrawerPanel(title = "Online Altyazı (Stremio Ücretsiz${if (prefs.subdlApiKey.isNotBlank()) " + Subdl" else ""})") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedTextField(
                                    value = subQuery,
                                    onValueChange = { subQuery = it },
                                    singleLine = true,
                                    placeholder = { Text("Film/dizi adı...") },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                        focusedBorderColor = BiColors.Cyan,
                                        unfocusedBorderColor = BiColors.Border,
                                        focusedContainerColor = BiColors.Bg,
                                        unfocusedContainerColor = BiColors.Bg,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                                TvButton(
                                    text = if (subLang == "tr") "TR" else if (subLang == "tr,en") "TR+EN" else "EN",
                                    onClick = { subLang = when (subLang) { "tr" -> "tr,en"; "tr,en" -> "en"; else -> "tr" } },
                                )
                                TvButton(
                                    text = if (subSearching) "Aranıyor..." else "Ara",
                                    accent = BiColors.Emerald,
                                    active = true,
                                    leading = { Icon(Icons.Default.Search, contentDescription = null, tint = Color.White) },
                                    onClick = {
                                        if (subSearching || subQuery.isBlank()) return@TvButton
                                        subSearching = true
                                        scope.launch {
                                            val list = SubtitleRepository.search(
                                                query = subQuery,
                                                languages = subLang,
                                                isSeries = request.mediaType == "series",
                                                season = request.season,
                                                episode = request.episode,
                                                subdlApiKey = prefs.subdlApiKey,
                                            )
                                            subResults = list
                                            subSearching = false
                                            if (list.isEmpty()) onToast("Altyazı bulunamadı.")
                                        }
                                    },
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            if (subResults.isNotEmpty()) {
                                LazyColumn(modifier = Modifier.height(175.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(subResults, key = { it.id }) { item ->
                                        TvFocusableSurface(
                                            onClick = {
                                                if (subLoadingId != null) return@TvFocusableSurface
                                                subLoadingId = item.id
                                                scope.launch {
                                                    runCatching {
                                                        val raw = SubtitleRepository.downloadSubtitleText(item)
                                                        activeSubRawText = raw
                                                        activeSubLabel = "${item.language.uppercase()} • ${item.provider}"
                                                        subDelaySecs = 0.0
                                                        applyExternalSubtitle(raw, activeSubLabel!!, 0.0)
                                                        loadedSubItemId = item.id
                                                        onToast("Altyazı yüklendi: ${item.releaseName}")
                                                    }.onFailure {
                                                        onToast("Altyazı indirilemedi: ${it.message}")
                                                    }
                                                    subLoadingId = null
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            containerColor = BiColors.Bg,
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                TvBadge(item.provider.uppercase(), textColor = BiColors.Cyan)
                                                TvBadge(
                                                    item.language.uppercase(),
                                                    textColor = if (item.language.startsWith("tr")) BiColors.Emerald else Color.LightGray,
                                                )
                                                Text(
                                                    text = item.releaseName,
                                                    color = Color.White,
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Text(
                                                    text = when {
                                                        subLoadingId == item.id -> "Yükleniyor..."
                                                        loadedSubItemId == item.id -> "✓ Yüklü"
                                                        else -> "Yükle"
                                                    },
                                                    color = if (loadedSubItemId == item.id) BiColors.Cyan else BiColors.Emerald,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    PlayerDrawer.SUB_STYLE -> {
                        DrawerPanel(title = "Altyazı Görünüm & Senkron") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                // Live preview
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0x66020617), RoundedCornerShape(10.dp))
                                        .padding(vertical = 8.dp, horizontal = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Örnek altyazı metni — Dunkirk (2017)",
                                        color = Color(resolveSubColorInt(subTextColor)),
                                        fontSize = (14f * subScale).coerceIn(11f, 26f).sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .background(
                                                Color.Black.copy(alpha = subBgOpacity.coerceIn(0f, 1f)),
                                                RoundedCornerShape(4.dp),
                                            )
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }

                                // Size
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text("Boyut:", color = BiColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.width(74.dp))
                                    listOf(0.7f, 0.85f, 1.0f, 1.2f, 1.4f, 1.65f, 1.9f).forEach { sc ->
                                        TvButton(
                                            text = "%${(sc * 100).roundToInt()}",
                                            active = kotlin.math.abs(subScale - sc) < 0.05f,
                                            accent = BiColors.Emerald,
                                            horizontalPadding = 10.dp,
                                            verticalPadding = 6.dp,
                                            onClick = {
                                                subScale = sc
                                                persistSubPrefs(scale = sc)
                                            },
                                        )
                                    }
                                }

                                // Background opacity
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text("Arka Plan:", color = BiColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.width(74.dp))
                                    listOf(0f to "Kapalı", 0.25f to "%25", 0.50f to "%50", 0.75f to "%75", 1.0f to "%100").forEach { (op, lbl) ->
                                        TvButton(
                                            text = lbl,
                                            active = kotlin.math.abs(subBgOpacity - op) < 0.05f,
                                            accent = BiColors.Emerald,
                                            horizontalPadding = 10.dp,
                                            verticalPadding = 6.dp,
                                            onClick = {
                                                subBgOpacity = op
                                                persistSubPrefs(bgOpacity = op)
                                            },
                                        )
                                    }
                                }

                                // Text color
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text("Renk:", color = BiColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.width(74.dp))
                                    listOf(
                                        "white" to "Beyaz",
                                        "yellow" to "Sarı",
                                        "gray" to "Gri",
                                        "cyan" to "Camgöbeği",
                                    ).forEach { (key, lbl) ->
                                        TvButton(
                                            text = lbl,
                                            active = subTextColor == key,
                                            accent = BiColors.Cyan,
                                            horizontalPadding = 10.dp,
                                            verticalPadding = 6.dp,
                                            onClick = {
                                                subTextColor = key
                                                persistSubPrefs(textColor = key)
                                            },
                                        )
                                    }
                                }

                                // Bottom position
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text("Konum:", color = BiColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.width(74.dp))
                                    listOf(
                                        0.04f to "Alt",
                                        0.08f to "Normal",
                                        0.14f to "Orta-Alt",
                                        0.20f to "Yukarı",
                                    ).forEach { (pad, lbl) ->
                                        TvButton(
                                            text = lbl,
                                            active = kotlin.math.abs(subBottomPadding - pad) < 0.02f,
                                            accent = BiColors.Cyan,
                                            horizontalPadding = 10.dp,
                                            verticalPadding = 6.dp,
                                            onClick = {
                                                subBottomPadding = pad
                                                persistSubPrefs(bottomPadding = pad)
                                            },
                                        )
                                    }
                                }

                                // Delay / sync
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text("Gecikme:", color = BiColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.width(74.dp))
                                    listOf(-0.5, -0.1, 0.0, 0.1, 0.5).forEach { delta ->
                                        TvButton(
                                            text = when {
                                                delta == 0.0 -> "0.0s (${"%.1f".format(subDelaySecs)})"
                                                delta > 0 -> "+${delta}s"
                                                else -> "${delta}s"
                                            },
                                            horizontalPadding = 10.dp,
                                            verticalPadding = 6.dp,
                                            onClick = {
                                                val raw = activeSubRawText
                                                if (raw == null) {
                                                    onToast("Önce Online Altyazı yükleyin.")
                                                    return@TvButton
                                                }
                                                val next = if (delta == 0.0) 0.0 else (subDelaySecs + delta).coerceIn(-30.0, 30.0)
                                                subDelaySecs = next
                                                applyExternalSubtitle(raw, activeSubLabel ?: "TR", next)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    PlayerDrawer.NONE -> Unit
                }

                // Interactive seek progress bar for VOD/Series
                if (isVod) {
                    val displayPosMs = scrubPositionMs ?: positionMs
                    val isScrubbing = scrubPositionMs != null
                    val fraction = (displayPosMs.toFloat() / durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
                    val density = LocalDensity.current

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (seekBarFocused || isScrubbing) {
                            Text(
                                text = if (isScrubbing) {
                                    "Hedef: ${formatMs(displayPosMs)}  •  Bırakınca veya OK ile gider"
                                } else {
                                    "◀ ▶ Süreyi sürükle • OK: Git"
                                },
                                color = if (isScrubbing) BiColors.Cyan else BiColors.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (isScrubbing) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.padding(start = 52.dp),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = formatMs(displayPosMs),
                                color = if (isScrubbing) BiColors.Cyan else Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            BoxWithConstraints(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(30.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(
                                        BorderStroke(
                                            if (seekBarFocused) 1.5.dp else 0.dp,
                                            if (seekBarFocused) BiColors.Cyan else Color.Transparent,
                                        ),
                                        RoundedCornerShape(10.dp),
                                    )
                                    .background(
                                        if (seekBarFocused) Color(0x3322D3EE) else Color.Transparent,
                                        RoundedCornerShape(10.dp),
                                    )
                                    .onFocusChanged {
                                        seekBarFocused = it.isFocused
                                        if (!it.isFocused && scrubPositionMs != null) {
                                            commitScrub()
                                        }
                                    }
                                    .focusable()
                                    .onPreviewKeyEvent { ev ->
                                        val code = ev.nativeKeyEvent.keyCode
                                        when (code) {
                                            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                                if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                                    scrubCommitJob?.cancel()
                                                    scrubCommitJob = null
                                                    osdInteractionTick++
                                                    val rep = ev.nativeKeyEvent.repeatCount
                                                    val step = when {
                                                        rep == 0 -> 10_000L
                                                        rep <= 4 -> 15_000L
                                                        rep <= 12 -> 30_000L
                                                        else -> 60_000L
                                                    }
                                                    val dir = if (code == KeyEvent.KEYCODE_DPAD_RIGHT) 1L else -1L
                                                    val base = scrubPositionMs ?: positionMs
                                                    scrubPositionMs = (base + dir * step).coerceIn(0L, durationMs)
                                                    true
                                                } else if (ev.nativeKeyEvent.action == KeyEvent.ACTION_UP) {
                                                    if (scrubPositionMs != null) {
                                                        scrubCommitJob?.cancel()
                                                        scrubCommitJob = scope.launch {
                                                            delay(350L)
                                                            commitScrub()
                                                        }
                                                    }
                                                    true
                                                } else {
                                                    false
                                                }
                                            }
                                            KeyEvent.KEYCODE_DPAD_CENTER,
                                            KeyEvent.KEYCODE_ENTER,
                                            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                                if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                                    osdInteractionTick++
                                                    if (scrubPositionMs != null) commitScrub()
                                                }
                                                true
                                            }
                                            else -> false
                                        }
                                    }
                                    .pointerInput(durationMs) {
                                        detectTapGestures { offset ->
                                            if (size.width <= 0 || durationMs <= 0L) return@detectTapGestures
                                            osdInteractionTick++
                                            val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                            val target = (frac * durationMs).toLong().coerceIn(0L, durationMs)
                                            scrubCommitJob?.cancel()
                                            scrubCommitJob = null
                                            scrubPositionMs = null
                                            exoPlayer.seekTo(target)
                                            positionMs = target
                                        }
                                    }
                                    .pointerInput(durationMs) {
                                        detectHorizontalDragGestures(
                                            onDragStart = { offset ->
                                                if (size.width <= 0 || durationMs <= 0L) return@detectHorizontalDragGestures
                                                scrubCommitJob?.cancel()
                                                scrubCommitJob = null
                                                osdInteractionTick++
                                                val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                                scrubPositionMs = (frac * durationMs).toLong().coerceIn(0L, durationMs)
                                            },
                                            onHorizontalDrag = { change, _ ->
                                                if (size.width <= 0 || durationMs <= 0L) return@detectHorizontalDragGestures
                                                change.consume()
                                                osdInteractionTick++
                                                val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                                scrubPositionMs = (frac * durationMs).toLong().coerceIn(0L, durationMs)
                                            },
                                            onDragEnd = {
                                                commitScrub()
                                            },
                                            onDragCancel = {
                                                scrubCommitJob?.cancel()
                                                scrubCommitJob = null
                                                scrubPositionMs = null
                                            },
                                        )
                                    },
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                val trackHeight = if (seekBarFocused || isScrubbing) 8.dp else 6.dp
                                val thumbSize = if (seekBarFocused || isScrubbing) 18.dp else 12.dp
                                val thumbSizePx = with(density) { thumbSize.toPx() }
                                val barWidthPx = constraints.maxWidth.toFloat()
                                val thumbOffsetX = ((barWidthPx - thumbSizePx) * fraction).coerceIn(0f, (barWidthPx - thumbSizePx).coerceAtLeast(0f))

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp)
                                        .height(trackHeight)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0x66334155)),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(fraction = fraction)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(if (isScrubbing) BiColors.Cyan else BiColors.Emerald),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .offset { IntOffset(thumbOffsetX.roundToInt(), 0) }
                                        .size(thumbSize)
                                        .background(
                                            if (isScrubbing || seekBarFocused) Color.White else BiColors.Emerald,
                                            CircleShape,
                                        )
                                        .border(
                                            BorderStroke(2.dp, if (isScrubbing) BiColors.Cyan else BiColors.Emerald),
                                            CircleShape,
                                        ),
                                )
                            }
                            Text(formatMs(durationMs), color = BiColors.TextSecondary, fontSize = 12.sp)
                        }
                    }
                }

                // Action buttons row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TvButton(
                        text = if (isPlaying) "Duraklat" else "Oynat",
                        active = true,
                        accent = BiColors.Emerald,
                        modifier = Modifier.focusRequester(playPauseFocusRequester),
                        leading = {
                            Icon(
                                if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                            )
                        },
                        onClick = {
                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        },
                    )
                    if (isVod) {
                        TvButton(
                            text = "-10sn",
                            leading = { Icon(Icons.Default.Replay10, contentDescription = null, tint = Color.White) },
                            onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) },
                        )
                        TvButton(
                            text = "+10sn",
                            leading = { Icon(Icons.Default.Forward10, contentDescription = null, tint = Color.White) },
                            onClick = { exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs)) },
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    TvButton(
                        text = "Ses",
                        active = drawer == PlayerDrawer.AUDIO,
                        leading = { Icon(Icons.Default.Audiotrack, contentDescription = null, tint = BiColors.Cyan) },
                        onClick = { drawer = if (drawer == PlayerDrawer.AUDIO) PlayerDrawer.NONE else PlayerDrawer.AUDIO },
                    )
                    TvButton(
                        text = "Altyazı",
                        active = drawer == PlayerDrawer.SUBTITLES,
                        leading = { Icon(Icons.Default.Subtitles, contentDescription = null, tint = BiColors.Cyan) },
                        onClick = { drawer = if (drawer == PlayerDrawer.SUBTITLES) PlayerDrawer.NONE else PlayerDrawer.SUBTITLES },
                    )
                    if (request.mediaType != "live") {
                        TvButton(
                            text = "TR Altyazı Ara",
                            active = drawer == PlayerDrawer.ONLINE_SUB,
                            accent = BiColors.Emerald,
                            leading = { Icon(Icons.Default.Search, contentDescription = null, tint = BiColors.Emerald) },
                            onClick = { drawer = if (drawer == PlayerDrawer.ONLINE_SUB) PlayerDrawer.NONE else PlayerDrawer.ONLINE_SUB },
                        )
                        TvButton(
                            text = "Altyazı Ayarı",
                            active = drawer == PlayerDrawer.SUB_STYLE,
                            onClick = { drawer = if (drawer == PlayerDrawer.SUB_STYLE) PlayerDrawer.NONE else PlayerDrawer.SUB_STYLE },
                        )
                    }
                }
            }
        }

        // Netflix-style 5s animated Next Episode overlay
        val nextEp = request.nextEpisode
        AnimatedVisibility(
            visible = showNextEpOverlay && nextEp != null && onPlayNextEpisode != null && drawer == PlayerDrawer.NONE,
            enter = fadeIn() + slideInHorizontally(initialOffsetX = { it / 2 }),
            exit = fadeOut() + slideOutHorizontally(targetOffsetX = { it / 2 }),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 28.dp, bottom = if (showOsd) 148.dp else 28.dp),
        ) {
            if (nextEp != null && onPlayNextEpisode != null) {
                val secsLeft = ((nextEpRemainingMs + 999L) / 1000L).coerceAtLeast(1L)
                val fillFraction = (1f - (nextEpRemainingMs / 5000f)).coerceIn(0f, 1f)
                Column(
                    modifier = Modifier
                        .width(380.dp)
                        .background(Color(0xEE0B1220), RoundedCornerShape(18.dp))
                        .border(BorderStroke(1.5.dp, BiColors.Emerald.copy(alpha = 0.65f)), RoundedCornerShape(18.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "SONRAKİ BÖLÜM",
                            color = BiColors.Emerald,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        TvBadge(
                            text = "$secsLeft sn",
                            bgColor = BiColors.Amber.copy(alpha = 0.22f),
                            textColor = BiColors.Amber,
                        )
                    }
                    Text(
                        text = "S${nextEp.season}B${nextEp.episodeNum} • ${nextEp.title}",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TvFocusableSurface(
                            onClick = {
                                showNextEpOverlay = false
                                onPlayNextEpisode()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .focusRequester(nextEpFocusRequester),
                            containerColor = Color(0xFF1E293B),
                            focusedContainerColor = Color(0xFF1E293B),
                            borderColor = BiColors.Emerald.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(12.dp),
                            scaleOnFocus = 1.03f,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF1E293B)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(fraction = fillFraction)
                                        .background(BiColors.Emerald),
                                )
                                Row(
                                    modifier = Modifier.align(Alignment.Center),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        Icons.Default.SkipNext,
                                        contentDescription = null,
                                        tint = Color.White,
                                    )
                                    Text(
                                        text = "Şimdi İzle",
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                    )
                                }
                            }
                        }
                        TvButton(
                            text = "İptal",
                            onClick = {
                                showNextEpOverlay = false
                                nextEpDismissed = true
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerPanel(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xF00F172A), RoundedCornerShape(18.dp))
            .padding(16.dp),
    ) {
        Text(
            text = title,
            color = BiColors.Cyan,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(bottom = 10.dp),
        )
        content()
    }
}
