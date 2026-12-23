package com.nebula.music.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.nebula.music.playback.PlayerUiState
import com.nebula.music.ui.fx.glass

@Composable
fun QueueSheet(
    state: PlayerUiState,
    accent: Color,
    onSelect: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onCycleMode: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val listState = rememberLazyListState()
    LaunchedEffect(state.index) {
        if (state.index > 0) runCatching { listState.scrollToItem((state.index - 2).coerceAtLeast(0)) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xEE120F1D),
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.72f)
                .padding(horizontal = 20.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("当前播放队列", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                    Text("共 ${state.queue.size} 首曲目", fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f))
                }
                val (icon, label) = modeMeta(state.repeatMode, state.shuffle)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .glass(RoundedCornerShape(50), alpha = 0.12f)
                        .clickable(onClick = onCycleMode)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(state.queue, key = { i, s -> "${s.id}_$i" }) { index, song ->
                    val current = index == state.index
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (current) accent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.04f))
                            .clickable { onSelect(index) }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(
                            model = song.cover?.let { "$it?param=120y120" },
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.08f)),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (current) {
                                    Icon(
                                        Icons.Rounded.GraphicEq,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(16.dp).padding(end = 4.dp),
                                    )
                                }
                                Text(
                                    song.name,
                                    color = if (current) accent else Color.White,
                                    fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                song.artistText,
                                color = Color.White.copy(alpha = 0.55f),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { onRemove(index) }, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "移除",
                                tint = Color.White.copy(alpha = 0.45f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun QualityDialog(
    current: String,
    accent: Color,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val options = listOf(
        Triple("standard", "标准音质", "128 kbps · 省流畅听"),
        Triple("higher", "较高音质", "192 kbps · 均衡清晰"),
        Triple("exhigh", "极高音质 HQ", "320 kbps · 饱满细节"),
        Triple("lossless", "无损音质 SQ", "FLAC · 母带级还原 (部分需黑胶VIP)"),
        Triple("hires", "高解析度 Hi-Res", "24bit/96kHz · 超越CD (部分需黑胶VIP)"),
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xF0120F1D),
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            Text("音频串流品质", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(bottom = 4.dp))
            Text("切换后将在下一首或重新加载曲目时生效", fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f), modifier = Modifier.padding(bottom = 16.dp))
            options.forEach { (key, title, desc) ->
                val selected = current == key
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (selected) accent.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.05f))
                        .clickable { onSelect(key); onDismiss() }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = if (selected) accent else Color.White)
                        Text(desc, fontSize = 12.sp, color = Color.White.copy(alpha = 0.58f))
                    }
                    if (selected) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(accent)
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                        ) {
                            Text("当前", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

fun qualityBadge(q: String): String = when (q) {
    "standard" -> "STD 128K"
    "higher" -> "HIGH 192K"
    "exhigh" -> "HQ 320K"
    "lossless" -> "LOSSLESS FLAC"
    "hires" -> "HI-RES 24BIT"
    else -> "HQ 320K"
}

fun modeMeta(repeatMode: Int, shuffle: Boolean) = when {
    shuffle -> Icons.Rounded.Shuffle to "随机漫游"
    repeatMode == Player.REPEAT_MODE_ONE -> Icons.Rounded.RepeatOne to "单曲循环"
    else -> Icons.Rounded.Repeat to "列表循环"
}
