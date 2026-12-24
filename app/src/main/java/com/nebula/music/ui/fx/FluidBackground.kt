package com.nebula.music.ui.fx

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import com.nebula.music.audio.SpectrumAnalyzer
import kotlin.math.cos
import kotlin.math.sin

/**
 * Apple-Music-style living gradient. On Android 13+ it's a domain-warped fBm AGSL shader rendered
 * into a quarter-resolution offscreen layer and bilinearly upscaled (cheap + naturally soft);
 * the warp intensity breathes with the live bass energy. Older devices get a Canvas fallback.
 */
@Composable
fun FluidBackground(
    colors: List<Color>,
    modifier: Modifier = Modifier,
    speed: Float = 1f,
    reactive: Boolean = true,
    dim: Float = 0f,
    active: Boolean = true,
    bassSource: () -> Float = { SpectrumAnalyzer.bass },
) {
    val time = remember { mutableFloatStateOf(0f) }
    val bass = remember { mutableFloatStateOf(0f) }
    val currentReactive by rememberUpdatedState(reactive)
    val currentSpeed by rememberUpdatedState(speed)
    val currentBassSource by rememberUpdatedState(bassSource)
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { now ->
            val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
            last = now
            val target = if (currentReactive) currentBassSource() else 0f
            bass.floatValue += (target - bass.floatValue) * (1f - kotlin.math.exp(-12f * dt))
            time.floatValue += dt * currentSpeed * (1f + bass.floatValue * 1.4f)
        }
    }
    if (!active) {
        Box(modifier)
        return
    }
    val c = colors.ifEmpty { listOf(Color(0xFF2B0F54), Color(0xFFAB1F65), Color(0xFF3F2A8C), Color(0xFF0B1A3A)) }
    Box(modifier) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ShaderGradient(c, { time.floatValue }, { bass.floatValue })
        } else {
            CanvasGradient(c, { time.floatValue }, { bass.floatValue })
        }
        if (dim > 0f) Canvas(Modifier.fillMaxSize()) { drawRect(Color.Black.copy(alpha = dim)) }
    }
}

private const val SHADER = """
uniform float2 iResolution;
uniform float iTime;
uniform float iBass;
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
float fbm(float2 p) {
    float v = 0.0; float a = 0.5;
    for (int i = 0; i < 4; i++) { v += a * noise(p); p = p * 2.03 + float2(1.7, 9.2); a *= 0.5; }
    return v;
}
half4 main(float2 fragCoord) {
    float2 safeRes = max(iResolution, float2(1.0));
    float2 uv = fragCoord / safeRes;
    float2 p = uv * float2(safeRes.x / safeRes.y, 1.0) * 1.7;
    float t = iTime * 0.09;
    float2 q = float2(fbm(p + float2(0.0, t)), fbm(p + float2(5.2, 1.3) - t));
    float2 r = float2(fbm(p + 3.0 * q + float2(1.7, 9.2) + t * 1.4),
                      fbm(p + 3.0 * q + float2(8.3, 2.8) - t * 1.1));
    float f = fbm(p + (3.2 + iBass * 2.0) * r);
    float3 col = mix(c0, c1, clamp(f * f * 2.4, 0.0, 1.0));
    col = mix(col, c2, clamp(length(q) * 0.85, 0.0, 1.0));
    col = mix(col, c3, clamp(r.x * r.x * 1.5, 0.0, 1.0));
    col *= 0.70 + 0.65 * f + iBass * 0.35;
    float v = smoothstep(1.3, 0.2, length(uv - 0.5) * 1.35);
    col *= mix(0.40, 1.0, v);
    col += (hash(fragCoord + fract(iTime * 7.0)) - 0.5) * 0.04;
    return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun ShaderGradient(colors: List<Color>, time: () -> Float, bass: () -> Float) {
    val shader = remember { runCatching { RuntimeShader(SHADER) }.getOrNull() }
    if (shader == null) {
        CanvasGradient(colors, time, bass)
        return
    }
    val brush = remember(shader) { ShaderBrush(shader) }
    val scale = 4f
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val w = (constraints.maxWidth / scale).coerceAtLeast(1f)
        val h = (constraints.maxHeight / scale).coerceAtLeast(1f)
        Canvas(
            Modifier
                .align(Alignment.TopStart)
                .requiredSize(with(density) { w.toDp() }, with(density) { h.toDp() })
                .graphicsLayer {
                    // render small offscreen, then scale up: GPU bilinear upscale = free blur
                    compositingStrategy = CompositingStrategy.Offscreen
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale; scaleY = scale
                },
        ) {
            shader.setFloatUniform("iResolution", size.width, size.height)
            shader.setFloatUniform("iTime", time())
            shader.setFloatUniform("iBass", bass())
            fun set(name: String, c: Color) = shader.setFloatUniform(name, c.red, c.green, c.blue)
            set("c0", colors[0]); set("c1", colors[1 % colors.size])
            set("c2", colors[2 % colors.size]); set("c3", colors[3 % colors.size])
            drawRect(brush)
        }
    }
}

@Composable
private fun CanvasGradient(colors: List<Color>, time: () -> Float, bass: () -> Float) {
    Canvas(Modifier.fillMaxSize()) {
        val t = time()
        val b = bass()
        drawRect(colors.last().copy(alpha = 1f).let { Color(it.red * 0.35f, it.green * 0.35f, it.blue * 0.35f) })
        colors.forEachIndexed { i, c ->
            val phase = i * 1.7f
            val center = Offset(
                size.width * (0.5f + 0.38f * sin(t * 0.21f + phase)),
                size.height * (0.5f + 0.36f * cos(t * 0.17f + phase * 1.3f)),
            )
            val radius = size.maxDimension * (0.55f + 0.1f * sin(t * 0.3f + i) + b * 0.15f)
            drawCircle(
                Brush.radialGradient(listOf(c.copy(alpha = 0.85f), c.copy(alpha = 0f)), center, radius),
                radius, center, blendMode = BlendMode.Screen,
            )
        }
    }
}
