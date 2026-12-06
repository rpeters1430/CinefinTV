package com.rpeters.cinefintv.ui.player

import android.graphics.Color as AndroidColor
import android.graphics.Typeface
import android.util.TypedValue
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.tv.material3.Border
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import com.rpeters.cinefintv.ui.theme.CinefinGold
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.text.SubtitleStyle
import androidx.media3.common.util.UnstableApi
import androidx.annotation.OptIn
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import com.rpeters.cinefintv.ui.components.CinefinDialogActions
import com.rpeters.cinefintv.ui.components.CinefinDialogSurface
import com.rpeters.cinefintv.data.preferences.SubtitleAppearancePreferences
import com.rpeters.cinefintv.data.preferences.SubtitleBackground
import com.rpeters.cinefintv.data.preferences.SubtitleFont
import com.rpeters.cinefintv.data.preferences.SubtitleTextColor
import com.rpeters.cinefintv.ui.player.PlayerConstants.CONTROLS_HIDE_DELAY_MS
import com.rpeters.cinefintv.ui.player.PlayerConstants.EXIT_TRANSITION_DURATION_MS
import com.rpeters.cinefintv.ui.player.PlayerConstants.NEXT_EPISODE_COUNTDOWN_THRESHOLD_MS
import com.rpeters.cinefintv.ui.player.PlayerConstants.NEXT_EPISODE_POLL_INTERVAL_MS
import com.rpeters.cinefintv.ui.player.PlayerConstants.PROGRESS_UPDATE_INTERVAL_ACTIVE_MS
import com.rpeters.cinefintv.ui.player.PlayerConstants.PROGRESS_UPDATE_INTERVAL_IDLE_MS
import com.rpeters.cinefintv.ui.player.PlayerConstants.SKIP_RANGE_POLL_INTERVAL_MS
import com.rpeters.cinefintv.ui.theme.LocalCinefinExpressiveColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class PlayerRenderState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val duration: Long = 0L,
    val bufferedFraction: Float = 0f,
)

@OptIn(UnstableApi::class)
private fun PlayerView.applySubtitleAppearance(preferences: SubtitleAppearancePreferences) {
    subtitleView?.apply {
        setApplyEmbeddedStyles(false)
        setApplyEmbeddedFontSizes(false)
        setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, preferences.textSize.sizeSp)
        setStyle(
            SubtitleStyle.Builder()
                .setForegroundColor(textColorFor(preferences.textColor))
                .setBackgroundColor(backgroundColorFor(preferences.background))
                .setWindowColor(AndroidColor.TRANSPARENT)
                .setEdgeType(SubtitleStyle.EDGE_TYPE_DROP_SHADOW)
                .setEdgeColor(AndroidColor.BLACK)
                .setTypeface(typefaceFor(preferences.font))
                .build()
        )
    }
}

private fun backgroundColorFor(background: SubtitleBackground): Int = when (background) {
    SubtitleBackground.NONE -> AndroidColor.TRANSPARENT
    SubtitleBackground.BLACK -> AndroidColor.BLACK
    SubtitleBackground.SEMI_TRANSPARENT -> AndroidColor.argb(160, 0, 0, 0)
}

private fun textColorFor(textColor: SubtitleTextColor): Int = when (textColor) {
    SubtitleTextColor.WHITE -> AndroidColor.WHITE
    SubtitleTextColor.OFF_WHITE -> AndroidColor.rgb(240, 240, 230)
    SubtitleTextColor.YELLOW -> AndroidColor.rgb(255, 235, 120)
    SubtitleTextColor.CYAN -> AndroidColor.rgb(150, 235, 255)
    SubtitleTextColor.GREEN -> AndroidColor.rgb(170, 255, 170)
}

private fun typefaceFor(font: SubtitleFont): Typeface? = when (font) {
    SubtitleFont.DEFAULT -> null
    SubtitleFont.SANS_SERIF -> Typeface.SANS_SERIF
    SubtitleFont.SERIF -> Typeface.SERIF
    SubtitleFont.MONOSPACE -> Typeface.MONOSPACE
    SubtitleFont.ROBOTO -> Typeface.create("sans-serif", Typeface.NORMAL)
    SubtitleFont.ROBOTO_FLEX -> Typeface.create("sans-serif", Typeface.NORMAL)
    SubtitleFont.ROBOTO_SERIF -> Typeface.create("serif", Typeface.NORMAL)
    SubtitleFont.ROBOTO_MONO -> Typeface.create("monospace", Typeface.NORMAL)
}

@OptIn(UnstableApi::class)
@Composable
private fun PlayerVideoSurface(
    exoPlayer: Player,
    subtitleAppearance: SubtitleAppearancePreferences,
    aspectRatioMode: com.rpeters.cinefintv.data.preferences.AspectRatioMode,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PlayerView(ctx).apply {
                layoutParams = android.view.ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
                useController = false
                player = exoPlayer
                isFocusable = false
                isFocusableInTouchMode = false
                resizeMode = aspectRatioMode.resizeMode
                applySubtitleAppearance(subtitleAppearance)
            }
        },
        update = { pv ->
            if (pv.player !== exoPlayer) {
                pv.player = exoPlayer
            }
            pv.resizeMode = aspectRatioMode.resizeMode
            pv.applySubtitleAppearance(subtitleAppearance)
        },
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@UnstableApi
@Composable
fun PlayerScreen(
    itemId: String,
    startPositionMs: Long = -1L,
    queueIds: List<String> = emptyList(),
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit = {},
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    LaunchedEffect(itemId, startPositionMs, queueIds) {
        viewModel.init(itemId, startPositionMs, queueIds)
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    if (uiState.securityError != null) {
        SecurityAlertDialog(
            hostname = uiState.securityError?.hostname ?: "Server",
            onTrust = { viewModel.trustNewCertificate() },
            onCancel = onBack
        )
    }

    when {
        uiState.isLoading || uiState.isRetrying -> {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(48.dp),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (uiState.isRetrying) {
                            "Connection lost. Retrying (Attempt ${uiState.retryCount})..."
                        } else {
                            "Preparing player..."
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }

        uiState.errorMessage != null -> {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                Column(
                    modifier = Modifier.padding(48.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Playback unavailable",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = uiState.errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Button(onClick = viewModel::load) {
                            Text("Retry")
                        }
                        OutlinedButton(onClick = onBack) {
                            Text("Back")
                        }
                    }
                }
            }
        }

        else -> {
            val currentContext by rememberUpdatedState(context)
            var player by remember { mutableStateOf<ExoPlayer?>(null) }

            LaunchedEffect(currentContext) {
                player = viewModel.setupPlayer(currentContext)
            }

            if (player == null) {
                Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(48.dp),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            } else {
                val exoPlayer = player ?: return
                var isClosing by remember(uiState.itemId) { mutableStateOf(false) }
                var controlsVisible by remember { mutableStateOf(true) }
                var showSyncPlayDialog by remember { mutableStateOf(false) }
                val syncPlayState by viewModel.syncPlayState.collectAsStateWithLifecycle()
                val availableSyncGroups by viewModel.availableSyncGroups.collectAsStateWithLifecycle()
                var renderState by remember(exoPlayer) {
                    mutableStateOf(
                        PlayerRenderState(
                            isPlaying = exoPlayer.isPlaying,
                            isBuffering = exoPlayer.playbackState == Player.STATE_BUFFERING,
                            duration = exoPlayer.duration.coerceAtLeast(0L),
                            bufferedFraction = exoPlayer.bufferedPercentage / 100f,
                        )
                    )
                }

                DisposableEffect(exoPlayer) {
                    val listener = object : Player.Listener {
                        override fun onEvents(player: Player, events: Player.Events) {
                            // Only update on major events, skip progress polling here
                            if (events.containsAny(
                                    Player.EVENT_PLAY_WHEN_READY_CHANGED,
                                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                                    Player.EVENT_IS_PLAYING_CHANGED,
                                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                                )) {
                                renderState = PlayerRenderState(
                                    isPlaying = exoPlayer.isPlaying,
                                    isBuffering = exoPlayer.playbackState == Player.STATE_BUFFERING,
                                    duration = exoPlayer.duration.coerceAtLeast(0L),
                                    bufferedFraction = exoPlayer.bufferedPercentage / 100f,
                                )
                            }
                        }
                    }

                    exoPlayer.addListener(listener)
                    onDispose {
                        exoPlayer.removeListener(listener)
                    }
                }

                // Throttled polling for progress-dependent state
                LaunchedEffect(exoPlayer, controlsVisible) {
                    if (controlsVisible) {
                        while (true) {
                            renderState = PlayerRenderState(
                                isPlaying = exoPlayer.isPlaying,
                                isBuffering = exoPlayer.playbackState == Player.STATE_BUFFERING,
                                duration = exoPlayer.duration.coerceAtLeast(0L),
                                bufferedFraction = exoPlayer.bufferedPercentage / 100f,
                            )
                            delay(PROGRESS_UPDATE_INTERVAL_ACTIVE_MS)
                        }
                    }
                }

                // Periodic progress updates to keep seeker and time in sync
                val positionProvider = { exoPlayer.currentPosition.coerceAtLeast(0L) }

                val coroutineScope = rememberCoroutineScope()
                val requestClose = {
                    if (isClosing) {
                        Unit
                    } else {
                        isClosing = true
                        exoPlayer.pause()
                        viewModel.savePlaybackPosition(
                            positionMs = exoPlayer.currentPosition,
                            durationMs = exoPlayer.duration.coerceAtLeast(0L),
                            isPaused = true,
                        )
                    }
                }

                LaunchedEffect(isClosing) {
                    if (isClosing) {
                        delay(EXIT_TRANSITION_DURATION_MS)
                        onBack()
                    }
                }

                PlayerLifecycleManager(
                    player = exoPlayer,
                    viewModel = viewModel,
                    uiState = uiState,
                    isPlaying = renderState.isPlaying,
                    onNextEpisodeRequest = { nextId ->
                        coroutineScope.launch {
                            if (nextId.isNotBlank()) {
                                onOpenItem(nextId)
                            } else {
                                requestClose()
                            }
                        }
                    }
                )

                if (showSyncPlayDialog) {
                    com.rpeters.cinefintv.ui.player.syncplay.SyncPlayGroupDialog(
                        sessionState = syncPlayState,
                        availableGroups = availableSyncGroups,
                        isLoading = false,
                        onCreateGroup = { name ->
                            viewModel.createSyncPlayGroup(name)
                            showSyncPlayDialog = false
                        },
                        onJoinGroup = { groupId ->
                            viewModel.joinSyncPlayGroup(groupId)
                            showSyncPlayDialog = false
                        },
                        onLeaveGroup = {
                            viewModel.leaveSyncPlayGroup()
                            showSyncPlayDialog = false
                        },
                        onDismiss = { showSyncPlayDialog = false },
                    )
                }

                Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                    AnimatedVisibility(
                        visible = !isClosing,
                        enter = fadeIn(),
                        exit = fadeOut(animationSpec = tween(durationMillis = EXIT_TRANSITION_DURATION_MS.toInt())),
                    ) {
                        PlayerPlaybackContent(
                            exoPlayer = exoPlayer,
                            uiState = uiState,
                            renderStateProvider = { renderState },
                            positionProvider = positionProvider,
                            controlsVisible = controlsVisible,
                            onControlsVisibleChange = { controlsVisible = it },
                            onBack = requestClose,
                            onOpenItem = onOpenItem,
                            onResumePlayback = { resume -> viewModel.onResumePlayback(resume) },
                            onAudioTrackSelected = {
                                viewModel.selectAudioTrack(it, positionProvider(), renderState.isPlaying)
                            },
                            onSubtitleTrackSelected = {
                                viewModel.selectSubtitleTrack(it, positionProvider(), renderState.isPlaying)
                            },
                            onQualitySelected = {
                                viewModel.setTranscodingQuality(it, positionProvider(), renderState.isPlaying)
                            },
                            onPlaybackSpeedSelected = { viewModel.setPlaybackSpeed(it) },
                            onAspectRatioSelected = { viewModel.setAspectRatioMode(it) },
                            onToggleStats = { viewModel.toggleStatsForNerds() },
                            onAutoPlayChange = { viewModel.setAutoPlayNextEpisode(it) },
                            onWatchTogetherClick = {
                                viewModel.loadAvailableSyncGroups()
                                showSyncPlayDialog = true
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, UnstableApi::class)
@Composable
internal fun PlayerPlaybackContent(
    exoPlayer: Player,
    uiState: PlayerUiState,
    renderStateProvider: () -> PlayerRenderState,
    positionProvider: () -> Long,
    controlsVisible: Boolean,
    onControlsVisibleChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onResumePlayback: (Boolean) -> Unit,
    onAudioTrackSelected: (TrackOption) -> Unit,
    onSubtitleTrackSelected: (TrackOption?) -> Unit,
    onQualitySelected: (com.rpeters.cinefintv.data.preferences.TranscodingQuality) -> Unit,
    onPlaybackSpeedSelected: (Float) -> Unit,
    onAspectRatioSelected: (com.rpeters.cinefintv.data.preferences.AspectRatioMode) -> Unit = {},
    onToggleStats: () -> Unit = {},
    onAutoPlayChange: (Boolean) -> Unit,
    onWatchTogetherClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    showVideoSurface: Boolean = true,
    controlsHideDelayMs: Long = CONTROLS_HIDE_DELAY_MS,
) {
    val coroutineScope = rememberCoroutineScope()
    var isTrackPanelVisible by remember { mutableStateOf(false) }
    var trackPanelSection by remember { mutableStateOf(SettingsSection.ALL) }
    var trackPanelAnchor by remember { mutableStateOf<Rect?>(null) }
    val playPauseFocusRequester = remember { FocusRequester() }
    val seekBarFocusRequester = remember { FocusRequester() }
    val playerFocusRequester = remember { FocusRequester() }
    val skipFocusRequester = remember { FocusRequester() }
    val creditsFocusRequester = remember { FocusRequester() }
    var overlayActionFocused by remember { mutableStateOf(false) }
    var isContentShelfVisible by remember { mutableStateOf(false) }
    var lastInteraction by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val expressiveColors = LocalCinefinExpressiveColors.current

    var quickSeekText by remember { mutableStateOf<String?>(null) }
    var isQuickSeekVisible by remember { mutableStateOf(false) }

    LaunchedEffect(isQuickSeekVisible, quickSeekText) {
        if (isQuickSeekVisible) {
            delay(1200L)
            isQuickSeekVisible = false
        }
    }

    val isPlaying = renderStateProvider().isPlaying

    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            onControlsVisibleChange(true)
        }
    }

    LaunchedEffect(lastInteraction, isPlaying, isTrackPanelVisible, controlsHideDelayMs) {
        if (isPlaying && !isTrackPanelVisible) {
            delay(controlsHideDelayMs)
            onControlsVisibleChange(false)
            isContentShelfVisible = false
        }
    }

    fun onInteract() {
        onControlsVisibleChange(true)
        lastInteraction = System.currentTimeMillis()
    }

    val handleBack = {
        when {
            isTrackPanelVisible -> {
                isTrackPanelVisible = false
            }
            isContentShelfVisible -> {
                isContentShelfVisible = false
                onInteract()
            }
            controlsVisible -> {
                onInteract()
                onControlsVisibleChange(false)
            }
            else -> onBack()
        }
    }

    BackHandler(onBack = handleBack)

    LaunchedEffect(controlsVisible, isTrackPanelVisible) {
        if (controlsVisible && !isTrackPanelVisible) {
            playPauseFocusRequester.requestFocus()
        } else if (!controlsVisible) {
            playerFocusRequester.requestFocus()
            isContentShelfVisible = false
        }
    }

    val introRange = uiState.introSkipRange
    val creditsRange = uiState.creditsSkipRange

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag(PlayerTestTags.PlaybackRoot)
            .onKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) {
                    when (keyEvent.key) {
                        Key.Back, Key.Escape -> {
                            handleBack()
                            true
                        }
                        Key.DirectionCenter, Key.Enter, Key.Spacebar -> {
                            if (!controlsVisible && overlayActionFocused) {
                                return@onKeyEvent false
                            }
                            val wereControlsVisible = controlsVisible
                            onInteract()
                            if (!wereControlsVisible) {
                                onControlsVisibleChange(true)
                            } else {
                                if (renderStateProvider().isPlaying) exoPlayer.pause() else exoPlayer.play()
                            }
                            true
                        }
                        Key.DirectionDown -> {
                            if (!controlsVisible) {
                                onInteract()
                                true
                            } else if (!isContentShelfVisible && uiState.contentRow != null) {
                                isContentShelfVisible = true
                                onInteract()
                                true
                            } else {
                                false
                            }
                        }
                        Key.DirectionUp -> {
                            if (!controlsVisible) {
                                onInteract()
                                true
                            } else {
                                false
                            }
                        }
                        Key.DirectionLeft, Key.DirectionRight -> {
                            if (!controlsVisible) {
                                onInteract()
                                val duration = renderStateProvider().duration
                                if (duration > 0L && !overlayActionFocused) {
                                    val seekMs = uiState.videoSeekIncrement.millis
                                    val isLeft = keyEvent.key == Key.DirectionLeft
                                    val delta = if (isLeft) -seekMs else seekMs
                                    val newPos = (exoPlayer.currentPosition + delta)
                                        .coerceIn(0L, duration)
                                    exoPlayer.seekTo(newPos)
                                    quickSeekText = if (isLeft) "-${uiState.videoSeekIncrement.shortLabel}" else "+${uiState.videoSeekIncrement.shortLabel}"
                                    isQuickSeekVisible = true
                                }
                                true
                            } else {
                                false
                            }
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
            .focusRequester(playerFocusRequester)
            .focusable()
    ) {
        if (showVideoSurface) {
            PlayerVideoSurface(
                exoPlayer = exoPlayer,
                subtitleAppearance = uiState.subtitleAppearance,
                aspectRatioMode = uiState.aspectRatioMode,
                modifier = Modifier.fillMaxSize(),
            )
        }

        PlayerControlsWrapper(
            isVisible = controlsVisible,
            renderStateProvider = renderStateProvider,
            positionProvider = positionProvider,
            uiState = uiState,
            player = exoPlayer,
            playPauseFocusRequester = playPauseFocusRequester,
            seekBarFocusRequester = seekBarFocusRequester,
            isContentShelfVisible = isContentShelfVisible,
            onHideShelf = { isContentShelfVisible = false },
            onInteract = ::onInteract,
            onSettingsClick = { section, anchor ->
                trackPanelSection = section
                trackPanelAnchor = anchor
                isTrackPanelVisible = true
            },
            onBack = onBack,
            onOpenItem = onOpenItem,
            onWatchTogetherClick = onWatchTogetherClick,
        )

        BufferingIndicator(
            isBufferingProvider = { renderStateProvider().isBuffering }
        )

        // Top badges localized
        PlayerTopBadges(
            isHdr = uiState.isHdrPlayback,
            qualityLabel = uiState.transcodingQuality.takeIf { it != com.rpeters.cinefintv.data.preferences.TranscodingQuality.AUTO }?.label,
            playbackSpeed = uiState.playbackSpeed,
            modifier = Modifier.align(Alignment.TopEnd)
        )

        StatsForNerdsOverlay(
            uiState = uiState,
            renderStateProvider = renderStateProvider,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 80.dp, start = 32.dp)
        )

        QuickSeekFeedbackOverlay(
            text = quickSeekText,
            isVisible = isQuickSeekVisible,
            modifier = Modifier.align(Alignment.Center)
        )

        // Skip intro — bottom left
        PlayerSkipIntroAction(
            player = exoPlayer,
            introRange = introRange,
            autoSkip = uiState.autoSkipIntro,
            controlsVisible = controlsVisible,
            onSkip = { targetMs ->
                exoPlayer.seekTo(targetMs)
                onInteract()
            },
            focusRequester = skipFocusRequester,
            onFocusChanged = { overlayActionFocused = it },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(bottom = 96.dp, start = 48.dp)
        )

        // Skip credits — bottom right
        PlayerSkipCreditsAction(
            player = exoPlayer,
            creditsRange = creditsRange,
            autoSkip = uiState.autoSkipCredits,
            controlsVisible = controlsVisible,
            onSkip = { targetMs ->
                exoPlayer.seekTo(targetMs)
                onInteract()
            },
            focusRequester = creditsFocusRequester,
            onFocusChanged = { overlayActionFocused = it },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 96.dp, end = 48.dp)
        )

        // Next Episode Overlay
        NextEpisodeOverlay(
            player = exoPlayer,
            uiState = uiState,
            autoFocusPlayNow = !controlsVisible,
            onPlayNow = {
                uiState.nextEpisodeId?.let { onOpenItem(it) }
            },
            onFocusChanged = { overlayActionFocused = it },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 96.dp, end = 48.dp)
        )

        if (uiState.shouldShowResumeDialog) {
            ResumeDialog(
                positionMs = uiState.savedPlaybackPositionMs,
                onResume = { onResumePlayback(true) },
                onStartOver = { onResumePlayback(false) }
            )
        }

        PlayerTrackPanel(
            isVisible = controlsVisible && isTrackPanelVisible,
            section = trackPanelSection,
            anchorBounds = trackPanelAnchor,
            uiState = uiState,
            audioTracks = uiState.audioTracks,
            subtitleTracks = uiState.subtitleTracks,
            onAudioTrackSelected = onAudioTrackSelected,
            onSubtitleTrackSelected = onSubtitleTrackSelected,
            onSectionSelected = { trackPanelSection = it },
            onQualitySelected = onQualitySelected,
            onPlaybackSpeedSelected = onPlaybackSpeedSelected,
            onAspectRatioSelected = onAspectRatioSelected,
            onToggleStats = onToggleStats,
            onAutoPlayChange = onAutoPlayChange,
            onClose = {
                isTrackPanelVisible = false
                trackPanelAnchor = null
            },
            onInteract = ::onInteract
        )
    }
}

@Composable
private fun PlayerControlsWrapper(
    isVisible: Boolean,
    renderStateProvider: () -> PlayerRenderState,
    positionProvider: () -> Long,
    uiState: PlayerUiState,
    player: Player,
    playPauseFocusRequester: FocusRequester,
    seekBarFocusRequester: FocusRequester,
    isContentShelfVisible: Boolean,
    onHideShelf: () -> Unit,
    onInteract: () -> Unit,
    onSettingsClick: (SettingsSection, Rect?) -> Unit,
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onWatchTogetherClick: () -> Unit,
) {
    val renderState = renderStateProvider()
    PlayerControls(
        isVisible = isVisible,
        isPlaying = renderState.isPlaying,
        positionProvider = positionProvider,
        duration = renderState.duration,
        bufferedFraction = renderState.bufferedFraction,
        uiState = uiState,
        player = player,
        playPauseFocusRequester = playPauseFocusRequester,
        seekBarFocusRequester = seekBarFocusRequester,
        isContentShelfVisible = isContentShelfVisible,
        onHideShelf = onHideShelf,
        onInteract = onInteract,
        onSettingsClick = onSettingsClick,
        onBack = onBack,
        onOpenItem = onOpenItem,
        onWatchTogetherClick = onWatchTogetherClick,
    )
}


