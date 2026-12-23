package com.nebula.music.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nebula.music.data.model.Playlist
import com.nebula.music.data.model.Song
import com.nebula.music.ui.fx.bounceClick
import com.nebula.music.ui.fx.glass
import com.nebula.music.ui.player.formatCount

@Composable
fun SongRow(
    song: Song,
    index: Int? = null,
    isPlayingThis: Boolean = false,
    isLiked: Boolean = false,
    accent: Color,
    onClick: () -> Unit,
    onPlayNext: (() -> Unit)? = null,
    onToggleLike: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (isPlayingThis) accent.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.04f),
            )
            .then(
                if (isPlayingThis) Modifier.border(1.dp, accent.copy(alpha = 0.45f), shape) else Modifier,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (index != null) {
            Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) {
                if (isPlayingThis) {
                    MiniEqualizerBars(color = accent, modifier = Modifier.size(16.dp))
                } else {
                    Text(
                        text = "%02d".format(index + 1),
                        color = if (index < 3) accent else Color.White.copy(alpha = 0.42f),
                        fontWeight = if (index < 3) FontWeight.ExtraBold else FontWeight.Medium,
                        fontSize = 12.sp,
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
        }

        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = song.cover?.let { "$it?param=160y160" },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (index == null && isPlayingThis) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.48f)),
                    contentAlignment = Alignment.Center,
                ) {
                    MiniEqualizerBars(color = accent, modifier = Modifier.size(18.dp))
                }
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = song.name,
                    color = if (isPlayingThis) accent else Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (song.isVip) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(accent.copy(alpha = 0.22f))
                            .border(0.6.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    ) {
                        Text("VIP", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Black)
                    }
                }
            }
            val sub = buildString {
                append(song.artistText)
                if (song.album.name.isNotBlank()) append(" · ").append(song.album.name)
                if (!song.alias.isNullOrBlank()) append(" (").append(song.alias).append(")")
            }
            Text(
                text = sub,
                color = Color.White.copy(alpha = 0.56f),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }

        if (onToggleLike != null) {
            IconButton(onClick = onToggleLike, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "喜欢",
                    tint = if (isLiked) Color(0xFFFF3B6B) else Color.White.copy(alpha = 0.42f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (onPlayNext != null) {
            IconButton(onClick = onPlayNext, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    contentDescription = "下一首播放",
                    tint = Color.White.copy(alpha = 0.58f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
fun MiniEqualizerBars(color: Color, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "eq")
    val b1 by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(380), RepeatMode.Reverse), label = "b1")
    val b2 by t.animateFloat(0.95f, 0.2f, infiniteRepeatable(tween(310), RepeatMode.Reverse), label = "b2")
    val b3 by t.animateFloat(0.4f, 0.9f, infiniteRepeatable(tween(440), RepeatMode.Reverse), label = "b3")
    Canvas(modifier) {
        val bars = listOf(b1, b2, b3)
        val w = size.width / 4.5f
        val gap = (size.width - w * 3) / 2f
        bars.forEachIndexed { i, v ->
            val h = size.height * v
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (w + gap), size.height - h),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2f),
            )
        }
    }
}

@Composable
fun PlaylistCard(
    playlist: Playlist,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .bounceClick(scaleDown = 0.95f, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .glass(shape, alpha = 0.08f, rim = 0.24f),
        ) {
            AsyncImage(
                model = playlist.coverUrl?.let { "$it?param=400y400" },
                contentDescription = playlist.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // Bottom dark vignette + play button badge
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.28f),
                            0.45f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.62f),
                        ),
                    ),
            )
            if (playlist.playCount > 0) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.48f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(11.dp),
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = formatCount(playlist.playCount),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.90f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = playlist.name,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            lineHeight = 17.sp,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
