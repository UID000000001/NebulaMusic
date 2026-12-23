package com.nebula.music.ui.fx

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Frosted "glass" surface: translucent fill + specular gradient rim. */
fun Modifier.glass(shape: Shape, alpha: Float = 0.10f, rim: Float = 0.22f): Modifier = this
    .background(Color.White.copy(alpha = alpha), shape)
    .border(
        1.dp,
        Brush.linearGradient(
            listOf(Color.White.copy(alpha = rim), Color.White.copy(alpha = 0.02f), Color.White.copy(alpha = rim * 0.5f)),
        ),
        shape,
    )

/** Springy press feedback: squishes on touch, overshoots on release, then fires [onClick]. */
fun Modifier.bounceClick(scaleDown: Float = 0.9f, onClick: () -> Unit): Modifier = composed {
    val scale = remember { Animatable(1f) }
    this
        .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
        .pointerInput(onClick) {
            coroutineScope {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    launch { scale.animateTo(scaleDown, spring(stiffness = Spring.StiffnessHigh)) }
                    val up = waitForUpOrCancellation()
                    launch {
                        scale.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMediumLow))
                    }
                    if (up != null) { up.consume(); onClick() }
                }
            }
        }
}

/** Skeleton shimmer for loading placeholders. */
fun Modifier.shimmer(): Modifier = composed {
    val t = rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(-1f, 2f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "x")
    drawWithContent {
        drawContent()
        val w = size.width
        drawRect(
            Brush.linearGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = 0.12f), Color.Transparent),
                start = Offset(w * x - w * 0.5f, 0f), end = Offset(w * x + w * 0.5f, size.height),
            ),
        )
    }
}

/** Device tilt (rotation-vector sensor), interpolated at display refresh rate in -1..1. */
@Stable
class TiltState {
    var x by mutableFloatStateOf(0f)
    var y by mutableFloatStateOf(0f)
    @Volatile internal var targetX: Float = 0f
    @Volatile internal var targetY: Float = 0f
}

@Composable
fun rememberTilt(enabled: Boolean = true): TiltState {
    val ctx = LocalContext.current
    val state = remember { TiltState() }
    DisposableEffect(enabled) {
        if (!enabled) return@DisposableEffect onDispose { }
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) ?: sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val rot = FloatArray(9); val ori = FloatArray(3)
        var baseP = Float.NaN; var baseR = Float.NaN
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rot, e.values)
                SensorManager.getOrientation(rot, ori)
                val pitch = ori[1]; val roll = ori[2]
                if (baseP.isNaN()) { baseP = pitch; baseR = roll }
                // slowly re-centre so it follows how the user holds the phone
                baseP += (pitch - baseP) * 0.01f; baseR += (roll - baseR) * 0.01f
                state.targetX = ((roll - baseR) / 0.5f).coerceIn(-1f, 1f)
                state.targetY = ((pitch - baseP) / 0.5f).coerceIn(-1f, 1f)
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sensor != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sm.unregisterListener(listener) }
    }
    androidx.compose.runtime.LaunchedEffect(enabled, state) {
        if (!enabled) return@LaunchedEffect
        var last = 0L
        while (true) androidx.compose.runtime.withFrameNanos { now ->
            val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
            last = now
            val alpha = 1f - kotlin.math.exp(-10f * dt)
            state.x += (state.targetX - state.x) * alpha
            state.y += (state.targetY - state.y) * alpha
        }
    }
    return state
}
