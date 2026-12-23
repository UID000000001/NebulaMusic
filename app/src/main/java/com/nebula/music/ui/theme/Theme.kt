package com.nebula.music.ui.theme

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import android.graphics.drawable.BitmapDrawable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
data class ArtColors(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val deep: Color,
    val accent: Color,
) {
    val gradient get() = listOf(primary, secondary, tertiary, deep)

    companion object {
        val Default = ArtColors(
            primary = Color(0xFF7B2FF7),
            secondary = Color(0xFFF107A3),
            tertiary = Color(0xFF2E5BFF),
            deep = Color(0xFF120A2A),
            accent = Color(0xFFFF4D8D),
        )
    }
}

val LocalArtColors = staticCompositionLocalOf { ArtColors.Default }

private fun Color.tune(minSat: Float, light: Float): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(toArgb(), hsl)
    hsl[1] = hsl[1].coerceAtLeast(minSat)
    hsl[2] = light
    return Color(ColorUtils.HSLToColor(hsl))
}

suspend fun extractArtColors(context: android.content.Context, url: String?): ArtColors? {
    if (url == null) return null
    return withContext(Dispatchers.Default) {
        val req = ImageRequest.Builder(context).data("$url?param=200y200").allowHardware(false).size(160).build()
        val result = context.imageLoader.execute(req) as? SuccessResult ?: return@withContext null
        val bmp: Bitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return@withContext null
        val p = Palette.from(bmp).maximumColorCount(24).generate()
        val fallback = p.getDominantColor(0xFF6A2BD9.toInt())
        fun sw(vararg c: Int?) = Color(c.firstOrNull { it != null && it != 0 } ?: fallback)
        val vibrant = sw(p.vibrantSwatch?.rgb, p.lightVibrantSwatch?.rgb, p.dominantSwatch?.rgb)
        val darkVibrant = sw(p.darkVibrantSwatch?.rgb, p.darkMutedSwatch?.rgb, p.dominantSwatch?.rgb)
        val muted = sw(p.mutedSwatch?.rgb, p.lightMutedSwatch?.rgb, p.vibrantSwatch?.rgb)
        val dominant = sw(p.dominantSwatch?.rgb)
        ArtColors(
            primary = vibrant.tune(0.45f, 0.45f),
            secondary = darkVibrant.tune(0.5f, 0.32f),
            tertiary = muted.tune(0.35f, 0.38f),
            deep = dominant.tune(0.3f, 0.12f),
            accent = vibrant.tune(0.7f, 0.66f),
        )
    }
}

/** Animated (cross-faded) colors extracted from the given artwork. */
@Composable
fun rememberArtColors(url: String?): ArtColors {
    val ctx = LocalContext.current
    var target by remember { mutableStateOf(ArtColors.Default) }
    LaunchedEffect(url) { extractArtColors(ctx, url)?.let { target = it } }
    val spec = tween<Color>(1400)
    val p by animateColorAsState(target.primary, spec, label = "p")
    val s by animateColorAsState(target.secondary, spec, label = "s")
    val t by animateColorAsState(target.tertiary, spec, label = "t")
    val d by animateColorAsState(target.deep, spec, label = "d")
    val a by animateColorAsState(target.accent, spec, label = "a")
    return ArtColors(p, s, t, d, a)
}

private val NebulaTypography = Typography(
    headlineLarge = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.ExtraBold),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp),
)

@Composable
fun NebulaTheme(accent: Color, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = accent,
            secondary = accent,
            background = Color(0xFF07060C),
            surface = Color(0xFF12101C),
            onPrimary = Color.Black,
            onBackground = Color.White,
            onSurface = Color.White,
        ),
        typography = NebulaTypography,
        content = content,
    )
}
