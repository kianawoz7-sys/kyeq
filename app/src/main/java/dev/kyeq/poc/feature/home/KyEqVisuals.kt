package dev.kyeq.poc.feature.home

import android.app.Activity
import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.size
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import dev.kyeq.poc.feature.appearance.ThemePreference
import kotlinx.coroutines.*

private val WarmAccent = Color(0xFF6B715A)

/** Media polling can return a new Bitmap for the same cover; avoid repeating its fade. */
@Composable
fun rememberStableArtwork(bitmap: Bitmap?): Bitmap? {
    val previousPixels = remember { arrayOfNulls<IntArray>(1) }
    val stable by produceState(bitmap, bitmap) {
        delay(90)
        val pixels = withContext(Dispatchers.Default) { artworkPixels(bitmap) }
        if (pixels == null || !pixels.contentEquals(previousPixels[0])) {
            previousPixels[0] = pixels
            value = bitmap
        }
    }
    return stable
}

private fun artworkPixels(bitmap: Bitmap?): IntArray? {
    if (bitmap == null || bitmap.isRecycled) return null
    var software: Bitmap? = null
    var sample: Bitmap? = null
    return try {
        val input = if (bitmap.config == Bitmap.Config.HARDWARE) {
            software = bitmap.copy(Bitmap.Config.ARGB_8888, false)
            software ?: return null
        } else bitmap
        val scaled = Bitmap.createScaledBitmap(input, 24, 24, true)
        sample = scaled
        IntArray(24 * 24).also { scaled.getPixels(it, 0, 24, 0, 0, 24, 24) }
    } catch (_: RuntimeException) { null }
    finally {
        if (sample !== bitmap && sample !== software) sample?.recycle()
        software?.recycle()
    }
}

@Composable
fun KyEqTheme(theme: ThemePreference, artwork: Bitmap?, content: @Composable () -> Unit) {
    val dark = when (theme) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
    }
    // Debounce rapid skips; sample only off the UI thread.
    val artworkHue by produceState(WarmAccent, artwork) {
        delay(160)
        value = withContext(Dispatchers.Default) { artworkColor(artwork) }
    }
    val hue = remember(artworkHue) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(artworkHue.toArgb(), it) }[0]
    }
    val accent by animateColorAsState(Color.hsl(hue, .15f, if (dark) .72f else .35f), tween(480), label = "Artwork accent")
    val background = if (dark) Color(0xFF111110) else Color(0xFFF6F5F2)
    val text = if (dark) Color(0xFFF4F3F1) else Color(0xFF151515)
    val secondary = if (dark) Color(0xFFB4B3AC) else Color(0xFF68686C)
    val surface = if (dark) Color(0xFF242423) else Color.White
    val scheme = if (dark) darkColorScheme(
        primary = accent, onPrimary = Color(0xFF161711), background = background, onBackground = text,
        surface = surface, onSurface = text, surfaceVariant = Color(0xFF343431),
        onSurfaceVariant = secondary, outline = Color(0xFF66665F), outlineVariant = Color(0xFF393936),
        secondary = accent, secondaryContainer = Color(0xFF35372F), onSecondaryContainer = text,
        surfaceTint = Color.Transparent, error = Color(0xFFE6AEA4),
    ) else lightColorScheme(
        primary = accent, onPrimary = Color.White, background = background, onBackground = text,
        surface = surface, onSurface = text, surfaceVariant = Color(0xFFEAEAE4),
        onSurfaceVariant = secondary, outline = Color(0xFF91918A), outlineVariant = Color(0xFFE1E1DA),
        secondary = accent, secondaryContainer = Color(0xFFE8EADF), onSecondaryContainer = text,
        surfaceTint = Color.Transparent, error = Color(0xFF994E43),
    )
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let {
            WindowCompat.getInsetsController(it, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    fun style(size: Int, height: Int, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = weight, fontSize = size.sp, lineHeight = height.sp)
    MaterialTheme(colorScheme = scheme, typography = Typography(
        headlineMedium = style(26,32,FontWeight.SemiBold), headlineSmall = style(24,30,FontWeight.SemiBold),
        titleLarge = style(21,27,FontWeight.SemiBold), titleMedium = style(18,24,FontWeight.SemiBold),
        bodyLarge = style(15,22), bodyMedium = style(14,20), bodySmall = style(12,17),
        labelLarge = style(14,20,FontWeight.Medium), labelMedium = style(12,16,FontWeight.Medium),
        labelSmall = style(11,15,FontWeight.Medium),
    )) {
        CompositionLocalProvider(LocalContentColor provides scheme.onBackground, content = content)
    }
}

private fun artworkColor(bitmap: Bitmap?): Color {
    if (bitmap == null || bitmap.isRecycled) return WarmAccent
    var software: Bitmap? = null
    var sample: Bitmap? = null
    return try {
        val input = if (bitmap.config == Bitmap.Config.HARDWARE) {
            software = bitmap.copy(Bitmap.Config.ARGB_8888, false)
            software ?: return WarmAccent
        } else bitmap
        val sampled = Bitmap.createScaledBitmap(input,24,24,true)
        sample = sampled
        val weights = FloatArray(12)
        val red = FloatArray(12); val green = FloatArray(12); val blue = FloatArray(12)
        val hsv = FloatArray(3)
        for (y in 0 until 24) for (x in 0 until 24) {
            val pixel = sampled.getPixel(x,y)
            android.graphics.Color.colorToHSV(pixel,hsv)
            if (android.graphics.Color.alpha(pixel) < 128 || hsv[2] < .12f || hsv[2] > .94f) continue
            val bin = (hsv[0]/30).toInt().coerceIn(0,11)
            val weight = .2f + hsv[1]
            weights[bin] += weight
            red[bin] += android.graphics.Color.red(pixel)*weight
            green[bin] += android.graphics.Color.green(pixel)*weight
            blue[bin] += android.graphics.Color.blue(pixel)*weight
        }
        val bin = weights.indices.maxByOrNull { weights[it] } ?: return WarmAccent
        if (weights[bin] < 1f) WarmAccent else Color(red[bin]/weights[bin]/255,green[bin]/weights[bin]/255,blue[bin]/weights[bin]/255)
    } catch (_: RuntimeException) { WarmAccent }
    finally {
        if (sample !== bitmap && sample !== software) sample?.recycle()
        software?.recycle()
    }
}

enum class KySymbol { SETTINGS, PREVIOUS, NEXT, PLAY, PAUSE, CHEVRON, INFO, CLOSE, CHECK, MUSIC }

@Composable
fun KyIcon(symbol: KySymbol, modifier: Modifier = Modifier.size(24.dp), color: Color = MaterialTheme.colorScheme.onSurface) {
    Canvas(modifier) {
        withTransform({ scale(size.width/24f,size.height/24f,Offset.Zero) }) {
            fun line(x1:Float,y1:Float,x2:Float,y2:Float,width:Float = 1.8f) =
                drawLine(color,Offset(x1,y1),Offset(x2,y2),width,StrokeCap.Round)
            fun triangle(a:Offset,b:Offset,c:Offset) {
                drawPath(Path().apply { moveTo(a.x,a.y); lineTo(b.x,b.y); lineTo(c.x,c.y); close() },color)
            }
            when (symbol) {
                KySymbol.SETTINGS -> {
                    line(3f,6f,21f,6f); line(3f,12f,21f,12f); line(3f,18f,21f,18f)
                    for ((x,y) in listOf(8f to 6f,16f to 12f,10f to 18f)) drawCircle(color,2.4f,Offset(x,y))
                }
                KySymbol.PLAY -> triangle(Offset(8f,4.5f),Offset(20f,12f),Offset(8f,19.5f))
                KySymbol.PAUSE -> {
                    drawRoundRect(color,Offset(6f,4f),Size(4f,16f),CornerRadius(1f))
                    drawRoundRect(color,Offset(14f,4f),Size(4f,16f),CornerRadius(1f))
                }
                KySymbol.PREVIOUS -> { line(5f,5f,5f,19f,2.5f); triangle(Offset(18f,5f),Offset(7f,12f),Offset(18f,19f)) }
                KySymbol.NEXT -> { line(19f,5f,19f,19f,2.5f); triangle(Offset(6f,5f),Offset(17f,12f),Offset(6f,19f)) }
                KySymbol.CHEVRON -> { line(9f,6f,15f,12f); line(15f,12f,9f,18f) }
                KySymbol.CLOSE -> { line(6f,6f,18f,18f); line(18f,6f,6f,18f) }
                KySymbol.CHECK -> { line(5f,12f,10f,17f); line(10f,17f,20f,7f) }
                KySymbol.INFO -> {
                    drawCircle(color,9f,Offset(12f,12f),style = Stroke(1.6f))
                    drawCircle(color,1f,Offset(12f,7.4f)); line(12f,11f,12f,16.5f)
                }
                KySymbol.MUSIC -> {
                    line(10f,5f,10f,17f); line(10f,5f,20f,3f); line(20f,3f,20f,15f)
                    drawOval(color,Offset(4f,15f),Size(6f,4.5f)); drawOval(color,Offset(14f,13f),Size(6f,4.5f))
                }
            }
        }
    }
}
