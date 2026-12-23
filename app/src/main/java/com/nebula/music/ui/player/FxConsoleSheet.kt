package com.nebula.music.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nebula.music.NebulaApp
import com.nebula.music.ui.fx.BackgroundEngine
import com.nebula.music.ui.fx.bounceClick
import com.nebula.music.ui.fx.glass
import kotlin.math.roundToInt

/**
 * Folia-inspired Director & FX Tuning Console:
 * Mix-and-match 9 Visual Stages × 6 AGSL Background Shaders + 3-Channel BeatFX sliders +
 * Lyric Romanization / Sync Offset + Zen Wallpaper Mode launcher.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FxConsoleSheet(
    app: NebulaApp,
    accent: Color,
    onEnterZenMode: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val stageKey by app.settings.stageModeFlow.collectAsState()
    val bgKey by app.settings.backgroundModeFlow.collectAsState()
    val vizStyle by app.settings.visualizerStyleFlow.collectAsState()
    val fxIntensity by app.settings.fxIntensityFlow.collectAsState()
    val beatLens by app.settings.beatLensFxFlow.collectAsState()
    val touchRipple by app.settings.touchRippleFxFlow.collectAsState()
    val chorusOverdrive by app.settings.chorusOverdriveFlow.collectAsState()
    val lyricSubMode by app.settings.lyricSubModeFlow.collectAsState()
    val lyricOffsetMs by app.settings.lyricOffsetFlow.collectAsState()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xF2100C1C),
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Header + Zen Wallpaper Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("导演视觉调音台", fontSize = 21.sp, fontWeight = FontWeight.Black, color = Color.White)
                    Text("前景舞台 × AGSL 背景自由混搭", fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f))
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Brush.horizontalGradient(listOf(accent, Color(0xFF7B2FF7))))
                        .bounceClick {
                            onDismiss()
                            onEnterZenMode()
                        }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Fullscreen, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("纯享壁纸模式", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                }
            }

            // 1. Visual Director Stages (9 modes)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ConsoleSectionHeader(Icons.Rounded.AutoAwesome, "全屏歌词 / 视觉舞台 (9 种)", accent)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StageMode.entries.forEach { stage ->
                        val selected = stage.key == stageKey
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (selected) accent.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.06f))
                                .border(
                                    1.dp,
                                    if (selected) accent else Color.White.copy(alpha = 0.12f),
                                    RoundedCornerShape(16.dp),
                                )
                                .clickable { app.settings.stageMode = stage.key }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = stage.label,
                                    color = if (selected) Color.White else Color.White.copy(alpha = 0.85f),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stage.badge,
                                    color = if (selected) Color.Black else accent,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Black,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (selected) accent else accent.copy(alpha = 0.18f))
                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                )
                            }
                            Text(
                                text = stage.subtitle,
                                color = Color.White.copy(alpha = 0.52f),
                                fontSize = 10.sp,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
            }

            // 2. Decoupled AGSL Background Engines (6 modes)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ConsoleSectionHeader(Icons.Rounded.Layers, "AGSL 着色器背景引擎 (6 种自由混搭)", accent)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BackgroundEngine.entries.forEach { bg ->
                        val selected = bg.key == bgKey
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (selected) Color(0xFF7B2FF7).copy(alpha = 0.30f) else Color.White.copy(alpha = 0.06f))
                                .border(
                                    1.dp,
                                    if (selected) Color(0xFFC084FC) else Color.White.copy(alpha = 0.12f),
                                    RoundedCornerShape(16.dp),
                                )
                                .clickable { app.settings.backgroundMode = bg.key }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                        ) {
                            Text(
                                text = bg.label,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = bg.subtitle,
                                color = Color.White.copy(alpha = 0.52f),
                                fontSize = 10.sp,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
            }

            // 3. Real-Time 3-Band Audio Dynamics & Interactive FX
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .glass(RoundedCornerShape(22.dp), alpha = 0.08f, rim = 0.20f)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ConsoleSectionHeader(Icons.Rounded.Tune, "三通道智能动感引擎 (Kick / Vocal / Treble)", accent)

                // Spectrum style pills (for Vinyl / Hologram stages)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("星环粒子", "霓虹矩阵", "示波丝带", "纯净关闭").forEachIndexed { i, name ->
                        val sel = vizStyle == i
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (sel) accent.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.06f))
                                .border(1.dp, if (sel) accent else Color.Transparent, RoundedCornerShape(12.dp))
                                .clickable { app.settings.visualizerStyle = i }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(name, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else Color.White.copy(alpha = 0.6f))
                        }
                    }
                }

                // Master FX Intensity Slider
                Column {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("全局动感驱动强度", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        Text(
                            "${(fxIntensity * 100).roundToInt()}%",
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                        )
                    }
                    Slider(
                        value = fxIntensity,
                        onValueChange = { app.settings.fxIntensity = it },
                        valueRange = 0f..2f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = accent,
                            inactiveTrackColor = Color.White.copy(alpha = 0.2f),
                        ),
                    )
                }

                ConsoleToggleRow(
                    title = "重拍色散镜头冲击 (Lens Tear)",
                    subtitle = "强鼓点触发边缘 RGB 色散与扩散波环",
                    checked = beatLens,
                    accent = accent,
                    onCheckedChange = { app.settings.beatLensFx = it },
                )
                ConsoleToggleRow(
                    title = "指尖声波触控水波纹 (Touch Ripple)",
                    subtitle = "屏幕任意点按/滑动绽放全息色散涟漪与微粒",
                    checked = touchRipple,
                    accent = accent,
                    onCheckedChange = { app.settings.touchRippleFx = it },
                )
                ConsoleToggleRow(
                    title = "副歌高潮超频模式 (Chorus Overdrive)",
                    subtitle = "进入网易云官方标记的高潮段时特效全面爆发",
                    checked = chorusOverdrive,
                    accent = accent,
                    onCheckedChange = { app.settings.chorusOverdrive = it },
                )
            }

            // 4. Lyric Lab (Romanization / Translation + Real-Time Sync Offset)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .glass(RoundedCornerShape(22.dp), alpha = 0.08f, rim = 0.20f)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ConsoleSectionHeader(Icons.Rounded.Lyrics, "歌词实验室（翻译 / 日韩罗马音 / 偏移）", accent)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("翻译", "罗马音", "双轨同显", "纯原文").forEachIndexed { idx, label ->
                        val sel = lyricSubMode == idx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (sel) accent.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.06f))
                                .border(1.dp, if (sel) accent else Color.Transparent, RoundedCornerShape(12.dp))
                                .clickable { app.settings.lyricSubMode = idx }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else Color.White.copy(alpha = 0.65f))
                        }
                    }
                }

                // Real-time Lyric Sync Offset buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("时间轴微调", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OffsetPill("-0.5s") { app.settings.lyricOffsetMs = lyricOffsetMs - 500L }
                        OffsetPill("-0.1s") { app.settings.lyricOffsetMs = lyricOffsetMs - 100L }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(accent.copy(alpha = 0.22f))
                                .clickable { app.settings.lyricOffsetMs = 0L }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            val sign = if (lyricOffsetMs > 0) "+" else ""
                            Text(
                                text = "$sign${"%.1f".format(lyricOffsetMs / 1000f)}s",
                                color = accent,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                        OffsetPill("+0.1s") { app.settings.lyricOffsetMs = lyricOffsetMs + 100L }
                        OffsetPill("+0.5s") { app.settings.lyricOffsetMs = lyricOffsetMs + 500L }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConsoleSectionHeader(icon: ImageVector, title: String, accent: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(7.dp))
        Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun ConsoleToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Color.White.copy(alpha = 0.50f), fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = accent,
                uncheckedThumbColor = Color.White.copy(alpha = 0.6f),
                uncheckedTrackColor = Color.White.copy(alpha = 0.14f),
            ),
        )
    }
}

@Composable
private fun OffsetPill(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}
