package com.nebula.music.ui.fx

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.nebula.music.ui.theme.ArtColors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

enum class BackgroundEngine(val key: String, val label: String, val subtitle: String) {
    FLUID("fluid", "星云流体", "AGSL 域扭曲流体"),
    DITHER("dither", "潜影抖动", "Bayer 复古点阵渐变"),
    SORA("sora", "深空星穹", "陀螺仪视差银河流星"),
    MONET("monet", "斜切画境", "封面斜线明暗双质感"),
    AURORA("aurora", "极光帷幕", "声波驱动极地光幕"),
    CAUSTICS("caustics", "深海焦散", "折射棱镜水光波纹");

    companion object {
        fun fromKey(k: String): BackgroundEngine = entries.firstOrNull { it.key == k } ?: FLUID
    }
}

/** Pure Kotlin mirror of the AGSL 4x4 ordered Bayer matrix threshold (0..1) for verification tests. */
internal fun bayer4Threshold(x: Int, y: Int): Float {
    val mx = ((x % 4) + 4) % 4
    val my = ((y % 4) + 4) % 4
    val lox = (mx % 2).toFloat()
    val loy = (my % 2).toFloat()
    val hix = floor(mx * 0.5f)
    val hiy = floor(my * 0.5f)
    val v0 = 2f * abs(lox - loy) + loy
    val v1 = 2f * abs(hix - hiy) + hiy
    return (v0 * 4f + v1 + 0.5f) / 16f
}

/**
 * Decoupled multi-engine background switcher. Combines freely with any foreground Lyric PV stage.
 * Uses Android 13+ AGSL RuntimeShader rendered offscreen and upscaled for smooth 120fps performance,
 * with pure Compose Canvas fallbacks on older Android versions or shader compile failure.
 */
@Composable
fun MultiEngineBackground(
    engine: BackgroundEngine,
    artColors: ArtColors,
    coverUrl: String?,
    spectrum: SpectrumState,
    tilt: TiltState,
    modifier: Modifier = Modifier,
    dim: Float = 0.24f,
) {
    Crossfade(
        targetState = engine,
        animationSpec = tween(700),
        label = "bg_engine",
        modifier = modifier,
    ) { mode ->
        Box(Modifier.fillMaxSize()) {
            when (mode) {
                BackgroundEngine.FLUID -> {
                    FluidBackground(
                        colors = artColors.gradient,
                        speed = 1.0f + spectrum.chorusEnergy * 0.55f,
                        reactive = true,
                        dim = dim,
                        bassSource = { spectrum.bass },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                BackgroundEngine.DITHER -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        GenericAgslBackdrop(
                            shaderSource = DITHER_SHADER,
                            scale = 3f,
                            artColors = artColors,
                            spectrum = spectrum,
                            tilt = tilt,
                            dim = dim,
                            fallback = { DitherCanvasFallback(artColors, spectrum, dim) },
                        )
                    } else {
                        DitherCanvasFallback(artColors, spectrum, dim)
                    }
                }

                BackgroundEngine.SORA -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        GenericAgslBackdrop(
                            shaderSource = SORA_SHADER,
                            scale = 2f,
                            artColors = artColors,
                            spectrum = spectrum,
                            tilt = tilt,
                            dim = dim * 0.7f,
                            fallback = { SoraCanvasFallback(artColors, spectrum, tilt) },
                        )
                    } else {
                        SoraCanvasFallback(artColors, spectrum, tilt)
                    }
                }

                BackgroundEngine.MONET -> {
                    MonetSplitBackground(
                        coverUrl = coverUrl,
                        artColors = artColors,
                        spectrum = spectrum,
                        tilt = tilt,
                        dim = dim,
                    )
                }

                BackgroundEngine.AURORA -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        GenericAgslBackdrop(
                            shaderSource = AURORA_SHADER,
                            scale = 3.5f,
                            artColors = artColors,
                            spectrum = spectrum,
                            tilt = tilt,
                            dim = dim * 0.75f,
                            fallback = { AuroraCanvasFallback(artColors, spectrum) },
                        )
                    } else {
                        AuroraCanvasFallback(artColors, spectrum)
                    }
                }

                BackgroundEngine.CAUSTICS -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        GenericAgslBackdrop(
                            shaderSource = CAUSTICS_SHADER,
                            scale = 3.5f,
                            artColors = artColors,
                            spectrum = spectrum,
                            tilt = tilt,
                            dim = dim * 0.85f,
                            fallback = {
                                FluidBackground(artColors.gradient, speed = 1.25f, reactive = true, dim = dim, modifier = Modifier.fillMaxSize())
                            },
                        )
                    } else {
                        FluidBackground(artColors.gradient, speed = 1.25f, reactive = true, dim = dim, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun GenericAgslBackdrop(
    shaderSource: String,
    scale: Float,
    artColors: ArtColors,
    spectrum: SpectrumState,
    tilt: TiltState,
    dim: Float,
    fallback: @Composable () -> Unit,
) {
    val shader = remember(shaderSource) { runCatching { RuntimeShader(shaderSource) }.getOrNull() }
    if (shader == null) {
        fallback()
        return
    }
    val brush = remember(shader) { ShaderBrush(shader) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val w = (constraints.maxWidth / scale).coerceAtLeast(1f)
        val h = (constraints.maxHeight / scale).coerceAtLeast(1f)
        Canvas(
            Modifier
                .align(Alignment.TopStart)
                .requiredSize(with(density) { w.toDp() }, with(density) { h.toDp() })
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                },
        ) {
            spectrum.frame
            shader.setFloatUniform("iResolution", size.width, size.height)
            shader.setFloatUniform("iTime", spectrum.elapsedSec)
            shader.setFloatUniform("iBass", (spectrum.bass * spectrum.drive).coerceIn(0f, 2f))
            shader.setFloatUniform("iVocal", (spectrum.vocal * spectrum.drive).coerceIn(0f, 2f))
            shader.setFloatUniform("iTreble", (spectrum.treble * spectrum.drive).coerceIn(0f, 2f))
            shader.setFloatUniform("iChorus", spectrum.chorusEnergy)
            shader.setFloatUniform("iTilt", tilt.x, tilt.y)
            fun col(n: String, c: Color) = shader.setFloatUniform(n, c.red, c.green, c.blue)
            col("c0", artColors.primary)
            col("c1", artColors.secondary)
            col("c2", artColors.accent)
            col("c3", artColors.deep)
            drawRect(brush)
        }
        if (dim > 0f) {
            Canvas(Modifier.fillMaxSize()) { drawRect(Color.Black.copy(alpha = dim)) }
        }
    }
}

/**
 * 1) DITHER — Ordered 4x4 Bayer Matrix Halftone / Dithered Gradient Mesh
 * Pure float arithmetic Bayer threshold (100% SkSL safe on every Android GPU).
 */
private const val DITHER_SHADER = """
uniform float2 iResolution;
uniform float iTime;
uniform float iBass;
uniform float iVocal;
uniform float iTreble;
uniform float iChorus;
uniform float2 iTilt;
uniform float3 c0;
uniform float3 c1;
uniform float3 c2;
uniform float3 c3;

float bayer4(float2 p) {
    float2 m = mod(floor(p), 4.0);
    float2 lo = mod(m, 2.0);
    float2 hi = floor(m * 0.5);
    float v0 = 2.0 * abs(lo.x - lo.y) + lo.y;
    float v1 = 2.0 * abs(hi.x - hi.y) + hi.y;
    return (v0 * 4.0 + v1 + 0.5) / 16.0;
}

half4 main(float2 fragCoord) {
    float2 safeRes = max(iResolution, float2(1.0));
    float2 uv = fragCoord / safeRes;
    float aspect = safeRes.x / safeRes.y;
    float2 p = (uv - 0.5) * float2(aspect, 1.0) + iTilt * 0.08;
    float t = iTime * 0.35;

    float w1 = sin(p.x * 3.1 + t + cos(p.y * 2.4 - t * 0.7) * (1.2 + iBass * 0.9));
    float w2 = cos(p.y * 3.6 - t * 0.8 + sin(p.x * 2.8 + t * 0.5) * (1.1 + iVocal * 0.8));
    float field = 0.5 + 0.28 * w1 + 0.24 * w2;
    field += exp(-length(p - float2(sin(t * 0.6) * 0.25, cos(t * 0.45) * 0.25)) * 2.4) * (0.35 + iChorus * 0.3);
    field = clamp(field, 0.0, 1.0);

    // 4-stop stepped palette quantized by Bayer 4x4 matrix
    float b = bayer4(fragCoord * 0.55);
    float levels = 4.0;
    float q = floor(field * levels + b) / levels;

    float3 col = mix(c3 * 0.55, c1, smoothstep(0.0, 0.45, q));
    col = mix(col, c0, smoothstep(0.35, 0.78, q));
    col = mix(col, c2 * (1.05 + iTreble * 0.4), smoothstep(0.70, 1.0, q));

    // subtle film scanline
    col *= 0.92 + 0.08 * sin(fragCoord.y * 2.2);
    return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
}
"""

/**
 * 2) SORA — Deep-Space Parallax Starfield + Nebulous Galaxy + Shooting Comets on Treble
 */
private const val SORA_SHADER = """
uniform float2 iResolution;
uniform float iTime;
uniform float iBass;
uniform float iVocal;
uniform float iTreble;
uniform float iChorus;
uniform float2 iTilt;
uniform float3 c0;
uniform float3 c1;
uniform float3 c2;
uniform float3 c3;

float hash21(float2 p) {
    p = fract(p * float2(234.34, 435.345));
    p += dot(p, p + 34.23);
    return fract(p.x * p.y);
}

float starLayer(float2 uv, float scale, float t, float twinkle) {
    float2 gv = fract(uv * scale) - 0.5;
    float2 id = floor(uv * scale);
    float n = hash21(id);
    if (n < 0.72) return 0.0;
    float2 off = float2(fract(n * 34.1) - 0.5, fract(n * 91.7) - 0.5) * 0.68;
    float d = length(gv - off);
    float size = mix(0.015, 0.065, fract(n * 19.3));
    float pulse = 0.62 + 0.38 * sin(t * (2.0 + n * 5.0) + n * 40.0);
    float core = smoothstep(size, 0.0, d) * pulse;
    // crisp 4-point diffraction spikes on bright stars
    float rays = max(0.0, 1.0 - abs(gv.x - off.x) * 32.0) * max(0.0, 1.0 - abs(gv.y - off.y) * 5.0)
               + max(0.0, 1.0 - abs(gv.y - off.y) * 32.0) * max(0.0, 1.0 - abs(gv.x - off.x) * 5.0);
    return core + rays * 0.25 * (n - 0.72) * 3.5 * twinkle;
}

half4 main(float2 fragCoord) {
    float2 safeRes = max(iResolution, float2(1.0));
    float2 uv = fragCoord / safeRes;
    float aspect = safeRes.x / safeRes.y;
    float2 p = (uv - 0.5) * float2(aspect, 1.0);
    float t = iTime * 0.25;

    // Deep cosmic gradient + tilted Milky Way ribbon
    float3 col = mix(float3(0.015, 0.012, 0.038), c3 * 0.55, uv.y);
    float diag = p.y - p.x * 0.55 + sin(p.x * 2.2 + t * 0.5) * 0.14;
    float band = exp(-diag * diag * 7.5);
    col += mix(c0, c1, uv.x) * band * (0.28 + iVocal * 0.32 + iChorus * 0.25);
    col += c2 * exp(-length(p + iTilt * 0.12) * 2.5) * (0.16 + iBass * 0.28);

    // 3 parallax starfield depth layers driven by gyroscope tilt
    float tw = 1.0 + iTreble * 1.6 + iChorus * 0.6;
    float s1 = starLayer(p + iTilt * 0.04 + float2(t * 0.02, 0.0), 10.0, iTime, tw);
    float s2 = starLayer(p + iTilt * 0.09 + float2(-t * 0.03, t * 0.01), 19.0, iTime * 1.2, tw);
    float s3 = starLayer(p + iTilt * 0.15 + float2(t * 0.01, -t * 0.02), 34.0, iTime * 0.8, tw * 0.7);
    col += mix(float3(1.0), c2, 0.35) * s1 * 1.25;
    col += mix(float3(0.85, 0.92, 1.0), c0, 0.3) * s2 * 0.85;
    col += float3(0.75, 0.82, 1.0) * s3 * 0.45;

    // Periodic shooting meteor
    float mt = fract(iTime * 0.14);
    float2 mStart = float2(-0.55 + fract(floor(iTime * 0.14) * 0.37) * 0.9, 0.42);
    float2 mDir = normalize(float2(0.85, -0.52));
    float2 mPos = mStart + mDir * (mt * 2.2);
    float2 rel = p - mPos;
    float proj = dot(rel, -mDir);
    float perp = length(rel + mDir * clamp(proj, 0.0, 0.28));
    float meteor = smoothstep(0.012, 0.0, perp) * smoothstep(0.28, 0.0, proj) * smoothstep(0.0, 0.03, proj) * (1.0 - mt);
    col += mix(float3(1.0), c2, 0.4) * meteor * (1.4 + iTreble);

    return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
}
"""

/**
 * 3) AURORA — Volumetric Polar Aurora Curtains folding with Vocal + Bass
 */
private const val AURORA_SHADER = """
uniform float2 iResolution;
uniform float iTime;
uniform float iBass;
uniform float iVocal;
uniform float iTreble;
uniform float iChorus;
uniform float2 iTilt;
uniform float3 c0;
uniform float3 c1;
uniform float3 c2;
uniform float3 c3;

float hash(float2 p) { return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453); }
float noise(float2 p) {
    float2 i = floor(p); float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), u.x),
               mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), u.x), u.y);
}

half4 main(float2 fragCoord) {
    float2 safeRes = max(iResolution, float2(1.0));
    float2 uv = fragCoord / safeRes;
    float t = iTime * 0.28;
    float3 col = mix(c3 * 0.45, float3(0.02, 0.03, 0.08), uv.y);

    // 4 layered vertical shimmering aurora ribbons
    for (int i = 0; i < 4; i++) {
        float fi = float(i);
        float shift = fi * 1.45;
        float x = uv.x * (2.6 + fi * 0.55) + t * (0.22 + fi * 0.07) + iTilt.x * (0.25 + fi * 0.08);
        float wave = 0.26 + fi * 0.13 + sin(x * 2.1 + shift) * (0.09 + iVocal * 0.07)
                   + cos(x * 3.7 - t + shift) * (0.04 + iBass * 0.05);
        float dist = uv.y - wave;
        // sharp luminous bottom edge, soft upward vertical curtain fade
        float curtain = smoothstep(-0.04, 0.015, dist) * exp(-max(dist, 0.0) * (5.2 - iChorus * 1.4));
        float streaks = 0.55 + 0.45 * noise(float2(x * 4.5, uv.y * 2.2 - t * 0.8));
        float3 ribbonCol = mix(c0, c2, fract(fi * 0.37 + uv.x * 0.5));
        if (i == 2) ribbonCol = mix(c2, float3(0.25, 0.98, 0.82), 0.45);
        col += ribbonCol * curtain * streaks * (0.38 + iVocal * 0.35 + iChorus * 0.28);
    }

    // Distant polar horizon glow
    col += c1 * exp(-abs(uv.y - 0.88) * 5.0) * (0.22 + iBass * 0.28);
    return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
}
"""

/**
 * 4) CAUSTICS — Underwater Refractive Prism Caustics with RGB Dispersion
 */
private const val CAUSTICS_SHADER = """
uniform float2 iResolution;
uniform float iTime;
uniform float iBass;
uniform float iVocal;
uniform float iTreble;
uniform float iChorus;
uniform float2 iTilt;
uniform float3 c0;
uniform float3 c1;
uniform float3 c2;
uniform float3 c3;

float caustic(float2 p, float t) {
    float2 q = p;
    float acc = 0.0;
    for (int i = 0; i < 3; i++) {
        float fi = float(i) + 1.0;
        q = float2(
            q.x + sin(q.y * 1.7 + t * 0.8 * fi) * 0.48,
            q.y + cos(q.x * 1.6 - t * 0.7 * fi) * 0.48
        );
        acc += abs(sin(q.x + cos(q.y))) / fi;
    }
    return pow(clamp(1.0 - acc * 0.52, 0.0, 1.0), 3.2);
}

half4 main(float2 fragCoord) {
    float2 safeRes = max(iResolution, float2(1.0));
    float2 uv = fragCoord / safeRes;
    float aspect = safeRes.x / safeRes.y;
    float2 p = (uv - 0.5) * float2(aspect, 1.0) * 3.8 + iTilt * 0.4;
    float t = iTime * (0.45 + iChorus * 0.22);

    // Chromatic prism dispersion offset driven by bass & treble
    float disp = 0.045 + iBass * 0.08 + iChorus * 0.04;
    float rC = caustic(p + float2(disp, 0.0), t);
    float gC = caustic(p, t * 1.01);
    float bC = caustic(p - float2(disp, disp * 0.5), t * 0.99);

    float3 base = mix(c3 * 0.5, c1 * 0.55, uv.y);
    float3 prism = float3(rC, gC, bC);
    float3 tint = mix(c0, c2, 0.5 + 0.5 * sin(uv.x * 3.14 + t * 0.3));
    float3 col = base + prism * mix(tint, float3(1.0), 0.38) * (0.95 + iVocal * 0.65 + iTreble * 0.45);
    col += c2 * exp(-length(uv - 0.5) * 2.1) * (0.14 + iBass * 0.22);
    return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
}
"""

/**
 * 5) MONET — Split Art Canvas: Album artwork split along a living diagonal beam into
 * crisp vivid glass on one half and dreamy blurred neon paint on the other.
 */
@Composable
private fun MonetSplitBackground(
    coverUrl: String?,
    artColors: ArtColors,
    spectrum: SpectrumState,
    tilt: TiltState,
    dim: Float,
) {
    Box(Modifier.fillMaxSize()) {
        // Layer A (Full): Dreamy blurred & vibrant painted cover
        AsyncImage(
            model = coverUrl?.let { "$it?param=600y600" },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    spectrum.frame
                    val s = 1.15f + spectrum.bass * 0.06f
                    scaleX = s; scaleY = s
                    translationX = tilt.x * 24f
                    translationY = tilt.y * 24f
                }
                .then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(26.dp) else Modifier),
        )
        // Layer B (Diagonal clipped half): Sharper luminous cover + color wash
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
        ) {
            AsyncImage(
                model = coverUrl?.let { "$it?param=800y800" },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        spectrum.frame
                        val s = 1.06f + spectrum.kickPulse * 0.03f
                        scaleX = s; scaleY = s
                        translationX = -tilt.x * 16f
                        translationY = -tilt.y * 16f
                    },
            )
            // Mask upper-left / lower-right with animated luminous diagonal cut
            Canvas(Modifier.fillMaxSize()) {
                spectrum.frame
                val sway = sin(spectrum.elapsedSec * 0.35f) * size.width * 0.08f + tilt.x * 30f
                val cutPath = Path().apply {
                    moveTo(size.width * 0.62f + sway, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width, size.height)
                    lineTo(size.width * 0.28f + sway, size.height)
                    close()
                }
                // Clear right half so the dreamy blurred layer shows underneath
                drawPath(cutPath, Color.Black, blendMode = BlendMode.DstOut)
            }
        }
        // Luminous seam line + atmospheric gradient vignette
        Canvas(Modifier.fillMaxSize()) {
            spectrum.frame
            val sway = sin(spectrum.elapsedSec * 0.35f) * size.width * 0.08f + tilt.x * 30f
            val p1 = Offset(size.width * 0.62f + sway, 0f)
            val p2 = Offset(size.width * 0.28f + sway, size.height)
            drawLine(
                brush = Brush.linearGradient(listOf(Color.Transparent, artColors.accent, Color.White, artColors.primary, Color.Transparent), p1, p2),
                start = p1,
                end = p2,
                strokeWidth = 3f + spectrum.kickPulse * 4f,
                blendMode = BlendMode.Plus,
            )
            drawLine(
                brush = Brush.linearGradient(listOf(Color.Transparent, artColors.accent.copy(alpha = 0.45f), Color.Transparent), p1, p2),
                start = p1,
                end = p2,
                strokeWidth = 22f + spectrum.bass * 18f,
                blendMode = BlendMode.Plus,
            )
            // Dark artistic vignette for crisp white typography readability
            drawRect(
                Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = 0.45f + dim * 0.4f),
                        Color.Black.copy(alpha = 0.26f + dim * 0.3f),
                        Color.Black.copy(alpha = 0.68f + dim * 0.3f),
                    ),
                ),
            )
            drawRect(artColors.primary.copy(alpha = 0.16f), blendMode = BlendMode.Screen)
        }
    }
}

@Composable
private fun DitherCanvasFallback(artColors: ArtColors, spectrum: SpectrumState, dim: Float) {
    Canvas(Modifier.fillMaxSize()) {
        spectrum.frame
        drawRect(artColors.deep)
        val step = 18f
        val t = spectrum.elapsedSec * 0.5f
        var y = 0f
        while (y < size.height) {
            var x = 0f
            while (x < size.width) {
                val nx = x / size.width
                val ny = y / size.height
                val v = (0.5f + 0.5f * sin(nx * 5f + t) * cos(ny * 4f - t * 0.8f)).coerceIn(0f, 1f)
                val col = lerp(artColors.secondary, artColors.accent, v)
                drawCircle(col.copy(alpha = 0.55f * (1f - dim)), radius = (step * 0.42f * (0.25f + v * 0.75f)), center = Offset(x, y))
                x += step
            }
            y += step
        }
    }
}

@Composable
private fun SoraCanvasFallback(artColors: ArtColors, spectrum: SpectrumState, tilt: TiltState) {
    Canvas(Modifier.fillMaxSize()) {
        spectrum.frame
        drawRect(Brush.verticalGradient(listOf(Color(0xFF04030D), artColors.deep)))
        for (i in 0 until 90) {
            val fx = ((i * 73 % 100) / 100f + tilt.x * 0.04f + 1f) % 1f
            val fy = ((i * 41 % 100) / 100f + tilt.y * 0.04f + 1f) % 1f
            val tw = 0.4f + 0.6f * sin(spectrum.elapsedSec * 2f + i).let { it * it }
            drawCircle(
                Color.White.copy(alpha = tw * 0.85f),
                radius = 1.2f + (i % 3) * 1.1f,
                center = Offset(fx * size.width, fy * size.height),
            )
        }
    }
}

@Composable
private fun AuroraCanvasFallback(artColors: ArtColors, spectrum: SpectrumState) {
    Canvas(Modifier.fillMaxSize()) {
        spectrum.frame
        drawRect(Brush.verticalGradient(listOf(Color(0xFF040714), artColors.deep)))
        for (i in 0 until 3) {
            val yBase = size.height * (0.3f + i * 0.14f)
            val col = if (i == 1) artColors.accent else artColors.primary
            val path = Path().apply {
                moveTo(0f, yBase)
                for (s in 0..16) {
                    val x = s / 16f * size.width
                    val y = yBase + sin(s * 0.6f + spectrum.elapsedSec * 0.9f + i) * 55f * (1f + spectrum.vocal)
                    lineTo(x, y)
                }
                lineTo(size.width, 0f); lineTo(0f, 0f); close()
            }
            drawPath(
                path,
                Brush.verticalGradient(listOf(Color.Transparent, col.copy(alpha = 0.35f)), 0f, yBase + 60f),
                blendMode = BlendMode.Plus,
            )
        }
    }
}
