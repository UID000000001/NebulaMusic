package com.nebula.music.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.nebula.music.ui.fx.BarSpectrum
import com.nebula.music.ui.fx.CircularSpectrum
import com.nebula.music.ui.fx.ParticleField
import com.nebula.music.ui.fx.SpectrumState
import com.nebula.music.ui.fx.TiltState
import com.nebula.music.ui.fx.WaveRibbon
import com.nebula.music.ui.theme.ArtColors
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Dual-sided 3D hero stage:
 *  - Side A (0°): Realistic spinning Vinyl Turntable with anisotropic sheen, micro-grooves,
 *    animated pivoting Tonearm, radial FFT spectrum halo, and beat particle bursts.
 *  - Side B (180°): 3D Holographic Parallax Album Cover driven by gyroscope + touch drag,
 *    with shifting rainbow iridescent foil glare and beat-reactive bounce.
 *
 * Tap the stage to flip 180° in 3D perspective; drag in Vinyl mode to scratch/spin the record,
 * or drag in Hologram mode to tilt the 3D card.
 */
@Composable
fun VinylCoverStage(
    coverUrl: String?,
    isPlaying: Boolean,
    artColors: ArtColors,
    spectrum: SpectrumState,
    tilt: TiltState,
    showVinyl: Boolean,
    vizMode: Int, // 0: Halo+Particles, 1: Neon Bars, 2: Wave Ribbon, 3: Off
    onToggleSide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val flipRotation by animateFloatAsState(
        targetValue = if (showVinyl) 0f else 180f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
        label = "flip3d",
    )

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        // Background particle bursts + spectrum layer behind the stage
        if (vizMode == 0) {
            ParticleField(
                state = spectrum,
                colors = listOf(artColors.accent, artColors.primary, artColors.secondary),
                modifier = Modifier.fillMaxSize(),
            )
            if (showVinyl) {
                CircularSpectrum(
                    state = spectrum,
                    colors = listOf(artColors.accent, artColors.primary),
                    innerRadiusFraction = 0.35f,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else if (vizMode == 1) {
            BarSpectrum(
                state = spectrum,
                colors = listOf(artColors.accent, artColors.primary),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 32.dp)
                    .graphicsLayer { alpha = 0.48f },
            )
        } else if (vizMode == 2) {
            WaveRibbon(
                state = spectrum,
                color = artColors.accent,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 40.dp),
            )
        }

        // 3D Flippable Container
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationY = flipRotation
                    cameraDistance = 16f * density
                }
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onToggleSide() })
                },
            contentAlignment = Alignment.Center,
        ) {
            if (flipRotation <= 90f) {
                VinylTurntableFace(
                    coverUrl = coverUrl,
                    isPlaying = isPlaying,
                    artColors = artColors,
                    spectrum = spectrum,
                    onTap = onToggleSide,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                HolographicCoverFace(
                    coverUrl = coverUrl,
                    artColors = artColors,
                    spectrum = spectrum,
                    tilt = tilt,
                    onTap = onToggleSide,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { rotationY = 180f }, // un-mirror back face
                )
            }
        }
    }
}

@Composable
private fun VinylTurntableFace(
    coverUrl: String?,
    isPlaying: Boolean,
    artColors: ArtColors,
    spectrum: SpectrumState,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var discAngle by remember { mutableFloatStateOf(0f) }
    var isScratching by remember { mutableFloatStateOf(0f) } // 1f when dragging
    val playing by rememberUpdatedState(isPlaying)

    LaunchedEffect(Unit) {
        var last = 0L
        while (true) withFrameNanos { now ->
            val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceIn(0f, 0.1f)
            last = now
            if (playing && isScratching < 0.5f) {
                // 33 1/3 RPM ≈ 200 deg/sec, slightly gentle for visual elegance (26 deg/sec)
                discAngle = (discAngle + dt * 28f) % 360f
            }
        }
    }

    val needleAngle by animateFloatAsState(
        targetValue = if (isPlaying) 24f else 2f,
        animationSpec = tween(650, easing = FastOutSlowInEasing),
        label = "tonearm",
    )

    Box(modifier.padding(18.dp), contentAlignment = Alignment.Center) {
        // Spinning Vinyl Platter
        var lastTouchAngle by remember { mutableFloatStateOf(0f) }
        Box(
            modifier = Modifier
                .fillMaxSize(0.76f)
                .aspectRatio(1f)
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onTap() })
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { pos ->
                            isScratching = 1f
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            lastTouchAngle = Math.toDegrees(atan2((pos.y - cy).toDouble(), (pos.x - cx).toDouble())).toFloat()
                        },
                        onDragEnd = { isScratching = 0f },
                        onDragCancel = { isScratching = 0f },
                        onDrag = { change, _ ->
                            change.consume()
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val ang = Math.toDegrees(atan2((change.position.y - cy).toDouble(), (change.position.x - cx).toDouble())).toFloat()
                            var delta = ang - lastTouchAngle
                            if (delta > 180f) delta -= 360f
                            if (delta < -180f) delta += 360f
                            discAngle = (discAngle + delta) % 360f
                            lastTouchAngle = ang
                        },
                    )
                }
                .graphicsLayer {
                    spectrum.frame
                    val s = 1f + spectrum.pulse * 0.028f + spectrum.bass * 0.022f
                    scaleX = s
                    scaleY = s
                },
            contentAlignment = Alignment.Center,
        ) {
            // Outer neon ambient halo + vinyl grooves + anisotropic sheen
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                // Soft colored glow
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(artColors.accent.copy(alpha = 0.45f), Color.Transparent),
                        center = center,
                        radius = r * 1.12f,
                    ),
                    radius = r * 1.12f,
                    blendMode = BlendMode.Plus,
                )
                // Base obsidian vinyl platter
                drawCircle(Color(0xFF0B0A10), radius = r)
                drawCircle(
                    Brush.radialGradient(
                        listOf(Color(0xFF232030), Color(0xFF0A090F), Color(0xFF1A1826), Color(0xFF07060B)),
                        center = center,
                        radius = r,
                    ),
                    radius = r,
                )
                // Anisotropic light cone reflection (stays fixed in world lighting while grooves spin)
                rotate(-28f, center) {
                    drawCircle(
                        brush = Brush.sweepGradient(
                            0.00f to Color.Transparent,
                            0.08f to Color.White.copy(alpha = 0.16f),
                            0.14f to Color.Transparent,
                            0.50f to Color.Transparent,
                            0.58f to Color.White.copy(alpha = 0.14f),
                            0.64f to Color.Transparent,
                            1.00f to Color.Transparent,
                            center = center,
                        ),
                        radius = r * 0.98f,
                    )
                }
                // Concentric micro-grooves
                rotate(discAngle, center) {
                    for (i in 1..14) {
                        val gr = r * (0.48f + i * 0.034f)
                        val alpha = if (i % 4 == 0) 0.14f else 0.055f
                        drawCircle(Color.White.copy(alpha = alpha), radius = gr, style = Stroke(1.1f))
                    }
                }
                // Outer rim highlight
                drawCircle(
                    Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0.38f), artColors.accent.copy(alpha = 0.4f), Color.White.copy(alpha = 0.08f)),
                    ),
                    radius = r - 1.5f,
                    style = Stroke(2.5f),
                )
            }

            // Center album art label spinning with the disc
            Box(
                modifier = Modifier
                    .fillMaxSize(0.48f)
                    .graphicsLayer { rotationZ = discAngle }
                    .clip(CircleShape)
                    .border(2.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = coverUrl?.let { "$it?param=600y600" },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(artColors.deep),
                )
                // Spindle hole
                Box(
                    Modifier
                        .fillMaxSize(0.14f)
                        .clip(CircleShape)
                        .background(Color(0xFF09080E))
                        .border(1.5.dp, Color.White.copy(alpha = 0.5f), CircleShape),
                )
            }
        }

        // Mechanical metallic Tonearm (top-right pivot)
        Canvas(Modifier.fillMaxSize()) {
            val pivot = Offset(size.width * 0.84f, size.height * 0.11f)
            // Pivot base turret
            drawCircle(Color(0xFF282636), radius = 22f, center = pivot)
            drawCircle(Color.White.copy(alpha = 0.35f), radius = 22f, center = pivot, style = Stroke(2f))
            drawCircle(artColors.accent, radius = 7f, center = pivot)

            rotate(needleAngle, pivot) {
                val armEnd = Offset(pivot.x - size.width * 0.06f, pivot.y + size.height * 0.36f)
                val headEnd = Offset(armEnd.x - size.width * 0.09f, armEnd.y + size.height * 0.08f)
                val path = Path().apply {
                    moveTo(pivot.x, pivot.y)
                    lineTo(armEnd.x, armEnd.y)
                    lineTo(headEnd.x, headEnd.y)
                }
                // Drop shadow
                drawPath(
                    path,
                    Color.Black.copy(alpha = 0.45f),
                    style = Stroke(width = 12f, cap = StrokeCap.Round),
                )
                // Metallic arm tube
                drawPath(
                    path,
                    Brush.linearGradient(
                        listOf(Color(0xFFF4F4F8), Color(0xFF9EA0B2), Color(0xFFE0E2EE)),
                        start = pivot,
                        end = headEnd,
                    ),
                    style = Stroke(width = 6.5f, cap = StrokeCap.Round),
                )
                // Stylus headshell capsule
                rotate(42f, headEnd) {
                    drawRoundRect(
                        color = Color(0xFF1E1C2A),
                        topLeft = Offset(headEnd.x - 10f, headEnd.y - 16f),
                        size = Size(20f, 30f),
                        cornerRadius = CornerRadius(6f),
                    )
                    drawRoundRect(
                        color = artColors.accent,
                        topLeft = Offset(headEnd.x - 6f, headEnd.y + 6f),
                        size = Size(12f, 5f),
                        cornerRadius = CornerRadius(2f),
                    )
                }
            }
        }
    }
}

@Composable
private fun HolographicCoverFace(
    coverUrl: String?,
    artColors: ArtColors,
    spectrum: SpectrumState,
    tilt: TiltState,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val dragX = remember { Animatable(0f) }
    val dragY = remember { Animatable(0f) }

    Box(modifier.padding(26.dp), contentAlignment = Alignment.Center) {
        val shape = RoundedCornerShape(28.dp)
        Box(
            modifier = Modifier
                .fillMaxSize(0.84f)
                .aspectRatio(1f)
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onTap() })
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = {
                            scope.launch { dragX.animateTo(0f, spring(0.55f, Spring.StiffnessLow)) }
                            scope.launch { dragY.animateTo(0f, spring(0.55f, Spring.StiffnessLow)) }
                        },
                        onDragCancel = {
                            scope.launch { dragX.animateTo(0f, spring()) }
                            scope.launch { dragY.animateTo(0f, spring()) }
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            scope.launch {
                                dragX.snapTo((dragX.value + amount.x / 180f).coerceIn(-1f, 1f))
                                dragY.snapTo((dragY.value + amount.y / 180f).coerceIn(-1f, 1f))
                            }
                        },
                    )
                }
                .graphicsLayer {
                    spectrum.frame
                    val tx = (tilt.x + dragX.value).coerceIn(-1.2f, 1.2f)
                    val ty = (tilt.y + dragY.value).coerceIn(-1.2f, 1.2f)
                    rotationY = tx * 16f
                    rotationX = -ty * 16f
                    cameraDistance = 14f * density
                    val s = 1f + spectrum.pulse * 0.032f + spectrum.bass * 0.022f
                    scaleX = s
                    scaleY = s
                }
                .shadow(
                    elevation = 32.dp,
                    shape = shape,
                    ambientColor = artColors.accent,
                    spotColor = artColors.primary,
                )
                .clip(shape)
                .background(artColors.deep)
                .drawWithContent {
                    drawContent()
                    // Dynamic holographic rainbow foil & specular sheen tied to tilt angle
                    val tx = (tilt.x + dragX.value).coerceIn(-1f, 1f)
                    val ty = (tilt.y + dragY.value).coerceIn(-1f, 1f)
                    val shift = (tx + ty) * 0.5f
                    val gx = size.width * (0.5f + tx * 0.45f)
                    val gy = size.height * (0.5f + ty * 0.45f)

                    // Iridescent foil diagonal band
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFFFF4D9D).copy(alpha = 0.16f),
                                Color(0xFF4DFFEA).copy(alpha = 0.18f),
                                Color(0xFFFFE66D).copy(alpha = 0.14f),
                                Color.Transparent,
                            ),
                            start = Offset(size.width * (-0.3f + shift), 0f),
                            end = Offset(size.width * (1.1f + shift), size.height),
                        ),
                        blendMode = BlendMode.Screen,
                    )
                    // Specular hotspot
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(Color.White.copy(alpha = 0.28f), Color.Transparent),
                            center = Offset(gx, gy),
                            radius = size.maxDimension * 0.65f,
                        ),
                        radius = size.maxDimension * 0.65f,
                        center = Offset(gx, gy),
                        blendMode = BlendMode.Plus,
                    )
                }
                .border(
                    1.5.dp,
                    Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0.45f), artColors.accent.copy(alpha = 0.35f), Color.White.copy(alpha = 0.1f)),
                    ),
                    shape,
                ),
        ) {
            AsyncImage(
                model = coverUrl?.let { "$it?param=800y800" },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
