package com.nebula.music.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nebula.music.NebulaApp
import com.nebula.music.data.model.ChorusRange
import com.nebula.music.data.model.Playlist
import com.nebula.music.ui.auth.LoginSheet
import com.nebula.music.ui.fx.FluidBackground
import com.nebula.music.ui.fx.rememberSpectrumState
import com.nebula.music.ui.fx.rememberTilt
import com.nebula.music.ui.player.ExpandablePlayerSheet
import com.nebula.music.ui.screens.DiscoverScreen
import com.nebula.music.ui.screens.LibraryScreen
import com.nebula.music.ui.screens.PlaylistDetailScreen
import com.nebula.music.ui.screens.SearchScreen
import com.nebula.music.ui.theme.ArtColors
import com.nebula.music.ui.theme.LocalArtColors
import com.nebula.music.ui.theme.NebulaTheme
import com.nebula.music.ui.theme.rememberArtColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@Composable
fun NebulaRoot(app: NebulaApp) {
    val scope = rememberCoroutineScope()
    val playerState by app.player.state.collectAsState()
    val fxIntensity by app.settings.fxIntensityFlow.collectAsState()
    val chorusOverdrive by app.settings.chorusOverdriveFlow.collectAsState()

    val songId = playerState.song?.id
    var chorusRanges by remember(songId) { mutableStateOf<List<ChorusRange>>(emptyList()) }
    var inChorus by remember(songId) { mutableStateOf(false) }

    // Fetch official NetEase chorus ranges for the active track
    LaunchedEffect(songId) {
        chorusRanges = emptyList()
        inChorus = false
        if (songId != null) {
            runCatching { app.api.songChorus(songId) }.onSuccess { chorusRanges = it }
        }
    }

    // Track whether live playback is inside a Chorus Climax window
    LaunchedEffect(chorusRanges, playerState.isPlaying) {
        if (chorusRanges.isEmpty()) {
            inChorus = false
            return@LaunchedEffect
        }
        while (true) {
            val pos = app.player.positionMs
            val nowChorus = chorusRanges.any { it.contains(pos) }
            if (nowChorus != inChorus) inChorus = nowChorus
            delay(if (playerState.isPlaying) 250L else 700L)
        }
    }

    val artColors = rememberArtColors(playerState.song?.cover)
    val spectrum = rememberSpectrumState(
        playing = playerState.isPlaying,
        intensity = fxIntensity,
        inChorus = chorusOverdrive && inChorus,
    )
    val tilt = rememberTilt(enabled = true)

    var currentTab by remember { mutableIntStateOf(0) }
    var activePlaylist by remember { mutableStateOf<Playlist?>(null) }
    var showLogin by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    val playerExpansion = remember { Animatable(0f) }
    val shellBgActive by remember { derivedStateOf { playerExpansion.value < 0.94f } }
    val shellReactive by remember(playerState.isPlaying) {
        derivedStateOf { playerState.isPlaying && playerExpansion.value < 0.8f }
    }

    LaunchedEffect(Unit) {
        app.player.connect()
        app.events.collectLatest { msg ->
            toastMessage = msg
            delay(2600)
            toastMessage = null
        }
    }

    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val statusInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val hasMiniPlayer = playerState.song != null
    val contentBottomClearance = navInset + 76.dp + (if (hasMiniPlayer) 74.dp else 0.dp)

    NebulaTheme(accent = artColors.accent) {
        CompositionLocalProvider(LocalArtColors provides artColors) {
            Box(Modifier.fillMaxSize().background(Color(0xFF07060C))) {
                // Ambient Living AGSL Shader across the shell (auto-pauses when Full Player covers it)
                FluidBackground(
                    colors = artColors.gradient,
                    speed = 0.45f,
                    reactive = shellReactive,
                    dim = 0.56f,
                    active = shellBgActive,
                    bassSource = { spectrum.bass },
                    modifier = Modifier.fillMaxSize(),
                )

                // Main Content Layer (Scales back in 3D depth as Full Player expands)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = playerExpansion.value.coerceIn(0f, 1f)
                            val s = 1f - p * 0.06f
                            scaleX = s
                            scaleY = s
                            alpha = (1f - p * 1.15f).coerceIn(0f, 1f)
                        },
                ) {
                    AnimatedContent(
                        targetState = activePlaylist,
                        transitionSpec = {
                            (fadeIn() + scaleIn(initialScale = 0.94f)) togetherWith
                                (fadeOut() + scaleOut(targetScale = 1.03f))
                        },
                        label = "playlist_nav",
                    ) { detailPl ->
                        if (detailPl != null) {
                            PlaylistDetailScreen(
                                app = app,
                                initial = detailPl,
                                bottomPadding = contentBottomClearance,
                                onBack = { activePlaylist = null },
                            )
                        } else {
                            AnimatedContent(
                                targetState = currentTab,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                label = "tab_switch",
                            ) { tab ->
                                when (tab) {
                                    0 -> DiscoverScreen(
                                        app = app,
                                        accent = artColors.accent,
                                        bottomPadding = contentBottomClearance,
                                        onOpenPlaylist = { activePlaylist = it },
                                        onOpenLogin = { showLogin = true },
                                        onExpandPlayer = {
                                            scope.launch {
                                                playerExpansion.animateTo(1f, spring(0.80f, Spring.StiffnessMediumLow))
                                            }
                                        },
                                    )
                                    1 -> SearchScreen(
                                        app = app,
                                        accent = artColors.accent,
                                        bottomPadding = contentBottomClearance,
                                        onOpenPlaylist = { activePlaylist = it },
                                    )
                                    else -> LibraryScreen(
                                        app = app,
                                        accent = artColors.accent,
                                        bottomPadding = contentBottomClearance,
                                        onOpenPlaylist = { activePlaylist = it },
                                        onOpenLogin = { showLogin = true },
                                    )
                                }
                            }
                        }
                    }
                }

                // Morphing MiniPlayer <-> Full-Screen Director Now Playing Sheet
                if (hasMiniPlayer) {
                    ExpandablePlayerSheet(
                        app = app,
                        playerState = playerState,
                        chorusRanges = chorusRanges,
                        inChorus = inChorus,
                        artColors = artColors,
                        spectrum = spectrum,
                        tilt = tilt,
                        bottomNavClearance = 78.dp,
                        expansion = playerExpansion,
                    )
                }

                // Floating Theme-Matched Frosted-Glass Capsule Bottom Navigation Bar
                FloatingGlassNavBar(
                    currentTab = currentTab,
                    artColors = artColors,
                    onSelect = { tab ->
                        activePlaylist = null
                        currentTab = tab
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = navInset + 10.dp, start = 28.dp, end = 28.dp)
                        .graphicsLayer {
                            val p = playerExpansion.value.coerceIn(0f, 1f)
                            translationY = p * 260f
                            alpha = (1f - p * 2f).coerceIn(0f, 1f)
                        },
                )

                // Floating Neon Glass Toast Banner at the top
                AnimatedVisibility(
                    visible = toastMessage != null,
                    enter = slideInVertically { -it } + fadeIn(),
                    exit = slideOutVertically { -it } + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = statusInset + 10.dp, start = 24.dp, end = 24.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .shadow(16.dp, RoundedCornerShape(50), spotColor = artColors.accent)
                            .clip(RoundedCornerShape(50))
                            .background(artColors.deep.copy(alpha = 0.92f))
                            .border(1.dp, artColors.accent.copy(alpha = 0.6f), RoundedCornerShape(50))
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = artColors.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = toastMessage.orEmpty(),
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            if (showLogin) {
                LoginSheet(
                    app = app,
                    accent = artColors.accent,
                    onDismiss = { showLogin = false },
                )
            }
        }
    }
}

private data class NavItem(val label: String, val icon: ImageVector)

@Composable
private fun FloatingGlassNavBar(
    currentTab: Int,
    artColors: ArtColors,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = remember {
        listOf(
            NavItem("星云探索", Icons.Rounded.Explore),
            NavItem("声波检索", Icons.Rounded.Search),
            NavItem("我的音乐", Icons.Rounded.LibraryMusic),
        )
    }
    val shape = RoundedCornerShape(50)
    val midTone = lerp(artColors.deep, artColors.primary, 0.28f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .shadow(18.dp, shape, ambientColor = artColors.accent, spotColor = artColors.primary)
            .clip(shape)
            .background(
                Brush.horizontalGradient(
                    listOf(
                        artColors.deep.copy(alpha = 0.86f),
                        midTone.copy(alpha = 0.78f),
                        artColors.deep.copy(alpha = 0.88f),
                    ),
                ),
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.26f),
                        artColors.accent.copy(alpha = 0.34f),
                    ),
                ),
                shape = shape,
            )
            .padding(horizontal = 6.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { idx, item ->
            val selected = currentTab == idx
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(shape)
                    .background(
                        if (selected) {
                            Brush.horizontalGradient(
                                listOf(
                                    artColors.accent.copy(alpha = 0.28f),
                                    artColors.primary.copy(alpha = 0.34f),
                                ),
                            )
                        } else {
                            Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                        },
                    )
                    .then(
                        if (selected) Modifier.border(1.dp, artColors.accent.copy(alpha = 0.55f), shape) else Modifier,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSelect(idx) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = if (selected) artColors.accent else Color.White.copy(alpha = 0.62f),
                    modifier = Modifier.size(20.dp),
                )
                if (selected) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = item.label,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }
    }
}
