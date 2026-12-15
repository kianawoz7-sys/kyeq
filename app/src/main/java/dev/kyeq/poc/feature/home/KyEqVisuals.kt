package dev.kyeq.poc.feature.home

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import dev.kyeq.poc.core.player.AudioMetadataReader
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import dev.kyeq.poc.feature.appearance.AppFont
import dev.kyeq.poc.feature.appearance.ThemePreference
import dev.kyeq.poc.feature.appearance.UI_SCALE_MAX
import dev.kyeq.poc.feature.appearance.UI_SCALE_MIN
import dev.kyeq.poc.feature.appearance.UiPreferences
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.Collections
import kotlin.math.cos
import kotlin.math.sin

private val DefaultEmeraldAccent = Color(0xFF1DB964)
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
fun KyEqTheme(
    theme: ThemePreference,
    artwork: Bitmap?,
    ui: UiPreferences = UiPreferences(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val dark = when (theme) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK, ThemePreference.AMOLED, ThemePreference.PITCH_BLACK -> true
        ThemePreference.CUSTOM -> Color(ui.customBgArgb).luminance() < 0.5f
    }
    val artworkHue by produceState<Color?>(null, artwork, ui.adaptiveArtwork) {
        if (!ui.adaptiveArtwork || artwork == null) {
            value = null
        } else {
            value = withContext(Dispatchers.Default) { artworkColor(artwork) }
        }
    }
    val dynamicBase = if (ui.materialYou && Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else null

    val targetAccent = when {
        ui.adaptiveArtwork && artworkHue != null -> {
            val hue = FloatArray(3).also { android.graphics.Color.colorToHSV(artworkHue!!.toArgb(), it) }[0]
            Color.hsl(hue, if (dark) .46f else .22f, if (dark) .66f else .35f)
        }
        dynamicBase != null -> dynamicBase.primary
        theme == ThemePreference.CUSTOM || ui.customAccentArgb != 0xFF1DB964L -> Color(ui.customAccentArgb)
        dark -> DefaultEmeraldAccent
        else -> WarmAccent
    }
    val accent by animateColorAsState(targetAccent, tween(450), label = "Artwork accent")

    val customBg = Color(ui.customBgArgb)
    val customText = Color(ui.customTextArgb)
    val background = when (theme) {
        ThemePreference.LIGHT -> Color(0xFFF6F5F2)
        ThemePreference.AMOLED, ThemePreference.PITCH_BLACK -> Color(0xFF000000)
        ThemePreference.CUSTOM -> customBg
        else -> if (dark) Color(0xFF0E1311) else Color(0xFFF6F5F2)
    }
    val surface = when (theme) {
        ThemePreference.LIGHT -> Color.White
        ThemePreference.AMOLED -> Color(0xFF121715)
        ThemePreference.PITCH_BLACK -> Color(0xFF000000)
        ThemePreference.CUSTOM -> lerp(customBg, if (dark) Color.White else Color.Black, if (dark) 0.06f else 0.03f)
        else -> if (dark) Color(0xFF18201D) else Color.White
    }
    val surfaceVariant = when (theme) {
        ThemePreference.LIGHT -> Color(0xFFEAEAE4)
        ThemePreference.AMOLED -> Color(0xFF1C2320)
        ThemePreference.PITCH_BLACK -> Color(0xFF0C0F0E)
        ThemePreference.CUSTOM -> lerp(customBg, if (dark) Color.White else Color.Black, if (dark) 0.11f else 0.07f)
        else -> if (dark) Color(0xFF222D29) else Color(0xFFEAEAE4)
    }
    val text = when (theme) {
        ThemePreference.CUSTOM -> customText
        else -> if (dark) Color(0xFFF4F3F1) else Color(0xFF151515)
    }
    val secondary = when (theme) {
        ThemePreference.CUSTOM -> lerp(customText, background, 0.35f)
        else -> if (dark) Color(0xFFA7B2AC) else Color(0xFF68686C)
    }
    val outlineVariant = when (theme) {
        ThemePreference.PITCH_BLACK -> Color(0xFF1F2422)
        ThemePreference.CUSTOM -> lerp(customText, background, 0.80f)
        else -> if (dark) Color(0xFF2B3732) else Color(0xFFE1E1DA)
    }
    val onAccent = if (accent.luminance() > 0.45f) Color(0xFF0B1510) else Color.White
    val scheme = if (dark) darkColorScheme(
        primary = accent, onPrimary = onAccent, background = background, onBackground = text,
        surface = surface, onSurface = text, surfaceVariant = surfaceVariant,
        onSurfaceVariant = secondary, outline = Color(0xFF5D6B64), outlineVariant = outlineVariant,
        secondary = accent, secondaryContainer = accent.copy(alpha = 0.22f), onSecondaryContainer = text,
        surfaceContainerLow = surfaceVariant, surfaceTint = Color.Transparent, error = Color(0xFFE6AEA4),
    ) else lightColorScheme(
        primary = accent, onPrimary = onAccent, background = background, onBackground = text,
        surface = surface, onSurface = text, surfaceVariant = surfaceVariant,
        onSurfaceVariant = secondary, outline = Color(0xFF91918A), outlineVariant = outlineVariant,
        secondary = accent, secondaryContainer = accent.copy(alpha = 0.16f), onSecondaryContainer = text,
        surfaceContainerLow = surfaceVariant, surfaceTint = Color.Transparent, error = Color(0xFF994E43),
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
    val family = when (ui.appFont) {
        AppFont.DEFAULT -> FontFamily.Default
        AppFont.SANS -> FontFamily.SansSerif
        AppFont.SERIF -> FontFamily.Serif
        AppFont.MONO -> FontFamily.Monospace
    }
    fun style(size: Int, height: Int, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = family, fontWeight = weight, fontSize = size.sp, lineHeight = height.sp)
    // DPI Layar Kustom: scales every dp and sp in the app without touching the system setting.
    val baseDensity = androidx.compose.ui.platform.LocalDensity.current
    val scale = ui.uiScalePercent.coerceIn(UI_SCALE_MIN, UI_SCALE_MAX) / 100f
    val scaledDensity = remember(baseDensity, scale) {
        androidx.compose.ui.unit.Density(baseDensity.density * scale, baseDensity.fontScale)
    }
    MaterialTheme(colorScheme = scheme, typography = Typography(
        headlineMedium = style(26,32,FontWeight.SemiBold), headlineSmall = style(24,30,FontWeight.SemiBold),
        titleLarge = style(21,27,FontWeight.SemiBold), titleMedium = style(18,24,FontWeight.SemiBold),
        bodyLarge = style(15,22), bodyMedium = style(14,20), bodySmall = style(12,17),
        labelLarge = style(14,20,FontWeight.Medium), labelMedium = style(12,16,FontWeight.Medium),
        labelSmall = style(11,15,FontWeight.Medium),
    )) {
        CompositionLocalProvider(
            LocalContentColor provides scheme.onBackground,
            androidx.compose.ui.platform.LocalDensity provides scaledDensity,
            content = content,
        )
    }
}

private fun artworkColor(bitmap: Bitmap?): Color? = weightedHuePalette(bitmap).firstOrNull()

fun extractArtworkPalette(bitmap: Bitmap?): Pair<Color, Color>? {
    val palette = weightedHuePalette(bitmap)
    val first = palette.firstOrNull() ?: return null
    val second = palette.getOrNull(1) ?: run {
        val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(first.toArgb(), it) }
        Color.hsl((hsv[0] + 32f) % 360f, (hsv[1] * 0.85f).coerceIn(0.25f, 0.75f), (hsv[2] * 0.55f).coerceIn(0.16f, 0.42f))
    }
    return first to second
}

data class NowPlayingPalette(
    val washTop: Color,
    val washMid: Color,
    val washBottom: Color,
    val glowPrimary: Color,
    val glowSecondary: Color,
    val meshColors: List<Color>,
)

fun rgbToHsl(color: Color): FloatArray {
    val r = color.red.coerceIn(0f, 1f)
    val g = color.green.coerceIn(0f, 1f)
    val b = color.blue.coerceIn(0f, 1f)
    val cMax = max(r, max(g, b))
    val cMin = min(r, min(g, b))
    val delta = cMax - cMin
    val l = (cMax + cMin) / 2f
    val s = if (delta < 1e-5f) 0f else delta / (1f - abs(2f * l - 1f)).coerceAtLeast(1e-5f)
    val h = when {
        delta < 1e-5f -> 0f
        cMax == r -> 60f * (((g - b) / delta) % 6f)
        cMax == g -> 60f * ((b - r) / delta + 2f)
        else -> 60f * ((r - g) / delta + 4f)
    }.let { if (it < 0f) it + 360f else it }
    return floatArrayOf(h, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
}

fun normalizeWashColor(
    color: Color,
    targetLightnessRange: ClosedFloatingPointRange<Float> = 0.24f..0.40f,
): Color {
    val hsl = rgbToHsl(color)
    val sat = if (hsl[1] > 0.06f) hsl[1].coerceIn(0.32f, 0.74f) else 0.14f
    val light = hsl[2].coerceIn(targetLightnessRange.start, targetLightnessRange.endInclusive)
    return Color.hsl(hsl[0], sat, light)
}

fun normalizeGlowColor(color: Color): Color {
    val hsl = rgbToHsl(color)
    val sat = if (hsl[1] > 0.06f) hsl[1].coerceIn(0.48f, 0.86f) else 0.24f
    val light = hsl[2].coerceIn(0.50f, 0.68f)
    return Color.hsl(hsl[0], sat, light)
}

fun defaultNowPlayingPalette(accent: Color): NowPlayingPalette {
    val hsl = rgbToHsl(accent)
    val sec = Color.hsl((hsl[0] + 44f) % 360f, hsl[1].coerceIn(0.40f, 0.80f), hsl[2].coerceIn(0.35f, 0.60f))
    val ter = Color.hsl((hsl[0] + 310f) % 360f, hsl[1].coerceIn(0.40f, 0.80f), hsl[2].coerceIn(0.35f, 0.60f))
    val quad = Color.hsl((hsl[0] + 150f) % 360f, hsl[1].coerceIn(0.35f, 0.75f), hsl[2].coerceIn(0.30f, 0.55f))
    return NowPlayingPalette(
        washTop = normalizeWashColor(accent, 0.30f..0.44f),
        washMid = normalizeWashColor(lerp(accent, sec, 0.35f), 0.22f..0.34f),
        washBottom = normalizeWashColor(sec, 0.14f..0.24f),
        glowPrimary = normalizeGlowColor(accent),
        glowSecondary = normalizeGlowColor(sec),
        meshColors = listOf(
            normalizeGlowColor(accent),
            normalizeGlowColor(sec),
            normalizeGlowColor(ter),
            normalizeGlowColor(quad),
        ),
    )
}

fun extractNowPlayingPalette(bitmap: Bitmap?, fallbackAccent: Color): NowPlayingPalette {
    val base = defaultNowPlayingPalette(fallbackAccent)
    val pair = extractArtworkPalette(bitmap) ?: return base
    val primary = pair.first
    val secondary = pair.second
    val quadrants = sampleQuadrantColors(bitmap)
    val mesh = if (quadrants.size == 4) {
        quadrants.map(::normalizeGlowColor)
    } else {
        val h1 = rgbToHsl(primary)[0]
        listOf(
            normalizeGlowColor(primary),
            normalizeGlowColor(secondary),
            normalizeGlowColor(Color.hsl((h1 + 140f) % 360f, 0.65f, 0.54f)),
            normalizeGlowColor(Color.hsl((h1 + 250f) % 360f, 0.60f, 0.48f)),
        )
    }
    return NowPlayingPalette(
        washTop = normalizeWashColor(primary, 0.30f..0.44f),
        washMid = normalizeWashColor(lerp(primary, secondary, 0.35f), 0.22f..0.34f),
        washBottom = normalizeWashColor(secondary, 0.15f..0.25f),
        glowPrimary = normalizeGlowColor(primary),
        glowSecondary = normalizeGlowColor(secondary),
        meshColors = mesh,
    )
}

private fun sampleQuadrantColors(bitmap: Bitmap?): List<Color> {
    if (bitmap == null || bitmap.isRecycled) return emptyList()
    var software: Bitmap? = null
    var sample: Bitmap? = null
    return try {
        val input = if (bitmap.config == Bitmap.Config.HARDWARE) {
            software = bitmap.copy(Bitmap.Config.ARGB_8888, false)
            software ?: return emptyList()
        } else bitmap
        val sampled = Bitmap.createScaledBitmap(input, 24, 24, true)
        sample = sampled
        val regions = listOf(
            0 until 12 to (0 until 12),
            12 until 24 to (0 until 12),
            0 until 12 to (12 until 24),
            12 until 24 to (12 until 24),
        )
        regions.map { (xs, ys) ->
            var rSum = 0f
            var gSum = 0f
            var bSum = 0f
            var wSum = 0f
            val hsv = FloatArray(3)
            for (y in ys) for (x in xs) {
                val px = sampled.getPixel(x, y)
                if (android.graphics.Color.alpha(px) < 128) continue
                android.graphics.Color.colorToHSV(px, hsv)
                val weight = 0.25f + hsv[1] * 1.4f
                rSum += android.graphics.Color.red(px) * weight
                gSum += android.graphics.Color.green(px) * weight
                bSum += android.graphics.Color.blue(px) * weight
                wSum += weight
            }
            if (wSum <= 0f) Color(0xFF3A4A68L)
            else Color(
                (rSum / wSum / 255f).coerceIn(0f, 1f),
                (gSum / wSum / 255f).coerceIn(0f, 1f),
                (bSum / wSum / 255f).coerceIn(0f, 1f),
            )
        }
    } catch (_: RuntimeException) { emptyList() }
    finally {
        if (sample !== bitmap && sample !== software) sample?.recycle()
        software?.recycle()
    }
}

private fun weightedHuePalette(bitmap: Bitmap?): List<Color> {
    if (bitmap == null || bitmap.isRecycled) return emptyList()
    var software: Bitmap? = null
    var sample: Bitmap? = null
    return try {
        val input = if (bitmap.config == Bitmap.Config.HARDWARE) {
            software = bitmap.copy(Bitmap.Config.ARGB_8888, false)
            software ?: return emptyList()
        } else bitmap
        val sampled = Bitmap.createScaledBitmap(input, 24, 24, true)
        sample = sampled
        val weights = FloatArray(12)
        val red = FloatArray(12); val green = FloatArray(12); val blue = FloatArray(12)
        val hsv = FloatArray(3)
        for (y in 0 until 24) for (x in 0 until 24) {
            val pixel = sampled.getPixel(x, y)
            android.graphics.Color.colorToHSV(pixel, hsv)
            if (android.graphics.Color.alpha(pixel) < 128 || hsv[2] < .12f || hsv[2] > .94f) continue
            val bin = (hsv[0] / 30).toInt().coerceIn(0, 11)
            val weight = .2f + hsv[1]
            weights[bin] += weight
            red[bin] += android.graphics.Color.red(pixel) * weight
            green[bin] += android.graphics.Color.green(pixel) * weight
            blue[bin] += android.graphics.Color.blue(pixel) * weight
        }
        val ranked = weights.indices.filter { weights[it] >= 1f }.sortedByDescending { weights[it] }
        val colors = mutableListOf<Color>()
        val pickedBins = mutableListOf<Int>()
        for (bin in ranked) {
            val tooClose = pickedBins.any { kotlin.math.abs(it - bin).let { d -> minOf(d, 12 - d) } <= 1 }
            if (colors.isNotEmpty() && tooClose) continue
            pickedBins += bin
            colors += Color(red[bin] / weights[bin] / 255f, green[bin] / weights[bin] / 255f, blue[bin] / weights[bin] / 255f)
            if (colors.size == 2) break
        }
        colors
    } catch (_: RuntimeException) { emptyList() }
    finally {
        if (sample !== bitmap && sample !== software) sample?.recycle()
        software?.recycle()
    }
}

/**
 * Two-level thumbnail cache. Memory LRU for scrolling, plus a disk cache in cacheDir so a cold start
 * decodes small WebP files instead of re-extracting every embedded cover from the audio files (that
 * re-extraction, 3 at a time, is what made list items pop in one by one on every launch).
 */
private object ArtworkThumbCache {
    // Sized by bytes (~48 MB) rather than count so a large library doesn't evict on every scroll.
    val lru = object : LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = (value.width * value.height * 4).coerceAtLeast(1)
    }
    val missingKeys: MutableSet<String> = Collections.synchronizedSet(HashSet())
    // Disk reads are cheap; only the slow extract path stays throttled.
    val extractSemaphore = Semaphore(4)

    private const val THUMB_PX = 256
    @Volatile private var dir: java.io.File? = null

    private fun dir(context: android.content.Context): java.io.File =
        dir ?: java.io.File(context.applicationContext.cacheDir, "art-thumbs").also { it.mkdirs(); dir = it }

    private fun hash(key: String): String =
        java.security.MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun thumbFile(context: android.content.Context, key: String) = java.io.File(dir(context), hash(key) + ".webp")
    private fun noneFile(context: android.content.Context, key: String) = java.io.File(dir(context), hash(key) + ".none")

    /** Memory -> disk -> extract (and persist). Safe to call from any IO thread. */
    suspend fun load(context: android.content.Context, cacheKey: String, songUri: String?, artworkUri: String?): ImageBitmap? {
        lru.get(cacheKey)?.let { return it }
        if (missingKeys.contains(cacheKey)) return null
        val file = thumbFile(context, cacheKey)
        if (file.isFile) {
            BitmapFactory.decodeFile(file.path)?.asImageBitmap()?.let { lru.put(cacheKey, it); return it }
        }
        if (artworkUri == null && noneFile(context, cacheKey).isFile) {
            missingKeys.add(cacheKey)
            return null
        }
        return extractSemaphore.withPermit {
            lru.get(cacheKey)?.let { return@withPermit it }
            val bmp = AudioMetadataReader.loadOrExtractCoverBitmap(context, songUri, artworkUri, maxPx = THUMB_PX)
            if (bmp != null) {
                persist(file, bmp)
                val image = bmp.asImageBitmap()
                lru.put(cacheKey, image)
                missingKeys.remove(cacheKey)
                image
            } else {
                missingKeys.add(cacheKey)
                runCatching { noneFile(context, cacheKey).createNewFile() }
                null
            }
        }
    }

    private fun persist(target: java.io.File, bmp: Bitmap) {
        runCatching {
            val tmp = java.io.File(target.parentFile, target.name + ".tmp")
            val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY
            else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
            tmp.outputStream().use { bmp.compress(format, 85, it) }
            if (!tmp.renameTo(target)) tmp.delete()
        }
    }
}

/**
 * Warms the thumbnail cache for the first screenfuls of songs right after the library loads,
 * so the list renders with covers already in memory instead of filling in row by row.
 */
suspend fun prewarmArtworkThumbnails(context: android.content.Context, songs: List<Pair<String?, String?>>) {
    withContext(Dispatchers.IO) {
        songs.forEach { (artworkUri, songUri) ->
            val key = artworkUri ?: songUri ?: return@forEach
            if (ArtworkThumbCache.lru.get(key) == null) runCatching { ArtworkThumbCache.load(context, key, songUri, artworkUri) }
        }
    }
}

@Composable
fun SongArtworkThumbnail(
    artworkUri: String?,
    fallbackText: String,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    songUri: String? = null,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val cacheKey = artworkUri ?: songUri
    val cached = cacheKey?.let { ArtworkThumbCache.lru.get(it) }
    val bitmap by produceState(cached, artworkUri, songUri) {
        if (cacheKey == null) {
            value = null
            return@produceState
        }
        ArtworkThumbCache.lru.get(cacheKey)?.let { value = it; return@produceState }
        if (artworkUri == null && ArtworkThumbCache.missingKeys.contains(cacheKey)) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.IO) { ArtworkThumbCache.load(context, cacheKey, songUri, artworkUri) }
    }
    Box(
        modifier = modifier.clip(shape).background(colors.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val loaded = bitmap
        if (loaded != null) {
            Image(loaded, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            val ch = fallbackText.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString()
            if (ch != null) {
                Text(ch, style = MaterialTheme.typography.titleMedium, color = colors.onSurface.copy(alpha = 0.72f))
            } else {
                KyIcon(KySymbol.MUSIC, Modifier.size(20.dp), colors.primary)
            }
        }
    }
}

enum class KySymbol {
    SETTINGS, PREVIOUS, NEXT, PLAY, PAUSE, CHEVRON, INFO, CLOSE, CHECK, MUSIC,
    MENU, SEARCH, HOME, ARTIST, ALBUM, FOLDER, SHUFFLE, REPEAT, REPEAT_ONE,
    SORT, GRID, LIST, HEART, HEART_FILLED, HISTORY, PLAYLIST, STATS, REFRESH,
    MORE, BACK, SPEAKER, EQ, QUEUE, SPARKLE, PALETTE, BRUSH, SUN, MOON,
    IMAGE, BORDER, WIDTH, CORNER, DELETE, ADD, DOWN, LYRICS, SPOTIFY, MIC
}

@Composable
fun KyIcon(symbol: KySymbol, modifier: Modifier = Modifier.size(24.dp), color: Color = MaterialTheme.colorScheme.onSurface) {
    Canvas(modifier) {
        withTransform({ scale(size.width / 24f, size.height / 24f, Offset.Zero) }) {
            fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float = 1.9f) =
                drawLine(color, Offset(x1, y1), Offset(x2, y2), width, StrokeCap.Round)
            fun triangle(a: Offset, b: Offset, c: Offset) {
                drawPath(Path().apply { moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); close() }, color)
            }
            when (symbol) {
                KySymbol.SETTINGS -> {
                    line(3f, 6f, 21f, 6f); line(3f, 12f, 21f, 12f); line(3f, 18f, 21f, 18f)
                    for ((x, y) in listOf(8f to 6f, 16f to 12f, 10f to 18f)) drawCircle(color, 2.4f, Offset(x, y))
                }
                KySymbol.PLAY -> triangle(Offset(8f, 4.5f), Offset(20f, 12f), Offset(8f, 19.5f))
                KySymbol.PAUSE -> {
                    drawRoundRect(color, Offset(6f, 4f), Size(4f, 16f), CornerRadius(1f))
                    drawRoundRect(color, Offset(14f, 4f), Size(4f, 16f), CornerRadius(1f))
                }
                KySymbol.PREVIOUS -> { line(5f, 5f, 5f, 19f, 2.5f); triangle(Offset(18f, 5f), Offset(7f, 12f), Offset(18f, 19f)) }
                KySymbol.NEXT -> { line(19f, 5f, 19f, 19f, 2.5f); triangle(Offset(6f, 5f), Offset(17f, 12f), Offset(6f, 19f)) }
                KySymbol.CHEVRON -> { line(9f, 6f, 15f, 12f); line(15f, 12f, 9f, 18f) }
                KySymbol.DOWN -> { line(6f, 9f, 12f, 15f); line(12f, 15f, 18f, 9f) }
                KySymbol.BACK -> { line(19f, 12f, 5f, 12f); line(11f, 6f, 5f, 12f); line(5f, 12f, 11f, 18f) }
                KySymbol.CLOSE -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
                KySymbol.CHECK -> { line(5f, 12f, 10f, 17f); line(10f, 17f, 20f, 7f) }
                KySymbol.INFO -> {
                    drawCircle(color, 9f, Offset(12f, 12f), style = Stroke(1.6f))
                    drawCircle(color, 1f, Offset(12f, 7.4f)); line(12f, 11f, 12f, 16.5f)
                }
                KySymbol.MUSIC -> {
                    line(10f, 5f, 10f, 17f); line(10f, 5f, 20f, 3f); line(20f, 3f, 20f, 15f)
                    drawOval(color, Offset(4f, 15f), Size(6f, 4.5f)); drawOval(color, Offset(14f, 13f), Size(6f, 4.5f))
                }
                KySymbol.MENU -> { line(4f, 6.5f, 20f, 6.5f, 2.1f); line(4f, 12f, 20f, 12f, 2.1f); line(4f, 17.5f, 20f, 17.5f, 2.1f) }
                KySymbol.SEARCH -> {
                    drawCircle(color, 6.2f, Offset(10.5f, 10.5f), style = Stroke(2f))
                    line(15.2f, 15.2f, 20f, 20f, 2.2f)
                }
                KySymbol.HOME -> {
                    drawPath(Path().apply {
                        moveTo(4f, 11f); lineTo(12f, 4f); lineTo(20f, 11f)
                        lineTo(20f, 20f); lineTo(14.5f, 20f); lineTo(14.5f, 14f)
                        lineTo(9.5f, 14f); lineTo(9.5f, 20f); lineTo(4f, 20f); close()
                    }, color)
                }
                KySymbol.ARTIST -> {
                    drawCircle(color, 3.8f, Offset(12f, 8f))
                    drawPath(Path().apply {
                        moveTo(5f, 20f); cubicTo(5f, 15.5f, 8.2f, 14f, 12f, 14f)
                        cubicTo(15.8f, 14f, 19f, 15.5f, 19f, 20f); close()
                    }, color)
                }
                KySymbol.ALBUM -> {
                    drawCircle(color, 9f, Offset(12f, 12f), style = Stroke(2.2f))
                    drawCircle(color, 2.8f, Offset(12f, 12f))
                }
                KySymbol.FOLDER -> {
                    drawPath(Path().apply {
                        moveTo(3f, 6f); lineTo(9.5f, 6f); lineTo(11.5f, 8.5f); lineTo(21f, 8.5f)
                        lineTo(21f, 19f); lineTo(3f, 19f); close()
                    }, color)
                }
                KySymbol.SHUFFLE -> {
                    line(4f, 7f, 9f, 7f); line(9f, 7f, 15f, 17f); line(15f, 17f, 20f, 17f)
                    line(4f, 17f, 9f, 17f); line(9f, 17f, 15f, 7f); line(15f, 7f, 20f, 7f)
                    line(17.5f, 4.5f, 20f, 7f); line(17.5f, 9.5f, 20f, 7f)
                    line(17.5f, 14.5f, 20f, 17f); line(17.5f, 19.5f, 20f, 17f)
                }
                KySymbol.REPEAT, KySymbol.REPEAT_ONE -> {
                    line(5f, 7f, 19f, 7f); line(16f, 4.5f, 19f, 7f); line(16f, 9.5f, 19f, 7f)
                    line(5f, 7f, 5f, 12f); line(19f, 17f, 5f, 17f)
                    line(8f, 14.5f, 5f, 17f); line(8f, 19.5f, 5f, 17f); line(19f, 17f, 19f, 12f)
                    if (symbol == KySymbol.REPEAT_ONE) drawCircle(color, 1.8f, Offset(12f, 12f))
                }
                KySymbol.SORT -> { line(4f, 7f, 20f, 7f); line(4f, 12f, 14f, 12f); line(4f, 17f, 9f, 17f) }
                KySymbol.GRID -> {
                    for (x in listOf(4.5f, 13.5f)) for (y in listOf(4.5f, 13.5f)) {
                        drawRoundRect(color, Offset(x, y), Size(6f, 6f), CornerRadius(1.5f))
                    }
                }
                KySymbol.LIST, KySymbol.QUEUE -> {
                    for (y in listOf(7f, 12f, 17f)) { drawCircle(color, 1.3f, Offset(5f, y)); line(9f, y, 20f, y) }
                }
                KySymbol.HEART, KySymbol.HEART_FILLED -> {
                    val path = Path().apply {
                        moveTo(12f, 20f); cubicTo(4f, 14.5f, 3.5f, 8.5f, 7.5f, 5.8f)
                        cubicTo(10f, 4.2f, 12f, 6.2f, 12f, 7.5f)
                        cubicTo(12f, 6.2f, 14f, 4.2f, 16.5f, 5.8f)
                        cubicTo(20.5f, 8.5f, 20f, 14.5f, 12f, 20f); close()
                    }
                    if (symbol == KySymbol.HEART_FILLED) drawPath(path, color)
                    else drawPath(path, color, style = Stroke(1.9f, join = StrokeJoin.Round))
                }
                KySymbol.REFRESH -> {
                    drawArc(color, 35f, 290f, false, Offset(4.5f, 4.5f), Size(15f, 15f), style = Stroke(2f, cap = StrokeCap.Round))
                    line(18.1f, 3.8f, 18.1f, 7.7f, 2f)
                    line(14.2f, 7.7f, 18.1f, 7.7f, 2f)
                }
                KySymbol.HISTORY -> {
                    drawArc(color, -145f, 295f, false, Offset(4.5f, 4.5f), Size(15f, 15f), style = Stroke(2f, cap = StrokeCap.Round))
                    line(5.9f, 3.8f, 5.9f, 7.7f, 2f)
                    line(5.9f, 7.7f, 9.8f, 7.7f, 2f)
                    line(12f, 8.4f, 12f, 12.2f, 1.8f)
                    line(12f, 12.2f, 14.8f, 13.8f, 1.8f)
                }
                KySymbol.PLAYLIST -> {
                    line(4f, 7f, 14f, 7f); line(4f, 12f, 14f, 12f); line(4f, 17f, 10f, 17f)
                    line(17f, 6f, 17f, 16f); line(17f, 6f, 21f, 7.5f); drawCircle(color, 2.3f, Offset(15f, 16.5f))
                }
                KySymbol.STATS -> {
                    drawRoundRect(color, Offset(5f, 12f), Size(3.5f, 8f), CornerRadius(1.2f))
                    drawRoundRect(color, Offset(10.3f, 6f), Size(3.5f, 14f), CornerRadius(1.2f))
                    drawRoundRect(color, Offset(15.6f, 9f), Size(3.5f, 11f), CornerRadius(1.2f))
                }
                KySymbol.MORE -> for (y in listOf(6f, 12f, 18f)) drawCircle(color, 1.8f, Offset(12f, y))
                KySymbol.SPEAKER -> {
                    drawRoundRect(color, Offset(6f, 3.5f), Size(12f, 17f), CornerRadius(2.5f), style = Stroke(1.8f))
                    drawCircle(color, 1.4f, Offset(12f, 8f))
                    drawCircle(color, 3f, Offset(12f, 14.5f), style = Stroke(1.8f))
                }
                KySymbol.EQ -> {
                    line(6f, 4f, 6f, 20f); line(12f, 4f, 12f, 20f); line(18f, 4f, 18f, 20f)
                    drawCircle(color, 2.3f, Offset(6f, 9f)); drawCircle(color, 2.3f, Offset(12f, 15f)); drawCircle(color, 2.3f, Offset(18f, 10f))
                }
                KySymbol.SPARKLE -> {
                    fun star(cx: Float, cy: Float, r: Float) {
                        drawPath(Path().apply {
                            moveTo(cx, cy - r); quadraticTo(cx, cy, cx + r, cy)
                            quadraticTo(cx, cy, cx, cy + r); quadraticTo(cx, cy, cx - r, cy)
                            quadraticTo(cx, cy, cx, cy - r); close()
                        }, color)
                    }
                    star(10.5f, 12f, 6.5f); star(17.5f, 6.5f, 3.2f)
                }
                KySymbol.PALETTE -> {
                    drawCircle(color, 8.5f, Offset(12f, 12f), style = Stroke(1.9f))
                    for ((x, y) in listOf(9f to 9f, 14f to 8.5f, 15.5f to 13f, 10f to 15.5f)) drawCircle(color, 1.4f, Offset(x, y))
                }
                KySymbol.BRUSH -> { line(18f, 5f, 10f, 13f, 2.5f); drawCircle(color, 2.8f, Offset(7.5f, 16.5f)) }
                KySymbol.SUN -> {
                    drawCircle(color, 4.2f, Offset(12f, 12f))
                    for (i in 0 until 8) {
                        val a = i * Math.PI / 4
                        line((12 + 6.5 * cos(a)).toFloat(), (12 + 6.5 * sin(a)).toFloat(), (12 + 9 * cos(a)).toFloat(), (12 + 9 * sin(a)).toFloat())
                    }
                }
                KySymbol.MOON -> {
                    drawPath(Path().apply {
                        addOval(Rect(4.5f, 4.5f, 19.5f, 19.5f))
                    }, color)
                }
                KySymbol.IMAGE -> {
                    drawRoundRect(color, Offset(4f, 5f), Size(16f, 14f), CornerRadius(2.5f), style = Stroke(1.8f))
                    drawCircle(color, 1.6f, Offset(9f, 9.5f))
                    line(6f, 17f, 11f, 12.5f); line(11f, 12.5f, 14.5f, 15f); line(14.5f, 15f, 18f, 11.5f)
                }
                KySymbol.BORDER -> drawRoundRect(color, Offset(4.5f, 4.5f), Size(15f, 15f), CornerRadius(3f), style = Stroke(2f))
                KySymbol.WIDTH -> {
                    line(4f, 12f, 20f, 12f); line(7f, 9f, 4f, 12f); line(4f, 12f, 7f, 15f)
                    line(17f, 9f, 20f, 12f); line(20f, 12f, 17f, 15f)
                }
                KySymbol.CORNER -> {
                    drawPath(Path().apply { moveTo(5f, 17f); lineTo(5f, 8f); quadraticTo(5f, 5f, 8f, 5f); lineTo(17f, 5f) },
                        color, style = Stroke(2.2f, cap = StrokeCap.Round))
                }
                KySymbol.DELETE -> {
                    line(5f, 7f, 19f, 7f); line(9.5f, 4.5f, 14.5f, 4.5f)
                    drawRoundRect(color, Offset(7f, 7f), Size(10f, 12.5f), CornerRadius(1.5f), style = Stroke(1.8f))
                }
                KySymbol.ADD -> { line(12f, 5f, 12f, 19f, 2.2f); line(5f, 12f, 19f, 12f, 2.2f) }
                KySymbol.LYRICS -> {
                    drawRoundRect(color, Offset(4f, 4f), Size(16f, 12.5f), CornerRadius(3f), style = Stroke(1.9f))
                    line(8f, 16.5f, 6.5f, 20f); line(6.5f, 20f, 11.5f, 16.5f)
                    line(7.5f, 8.5f, 16.5f, 8.5f); line(7.5f, 12f, 13.5f, 12f)
                }
                KySymbol.SPOTIFY -> {
                    drawCircle(color, 9.5f, Offset(12f, 12f), style = Stroke(1.8f))
                    drawPath(Path().apply {
                        moveTo(6.8f, 9.6f); quadraticTo(12f, 7.6f, 17.4f, 10.2f)
                    }, color, style = Stroke(1.8f, cap = StrokeCap.Round))
                    drawPath(Path().apply {
                        moveTo(7.6f, 12.7f); quadraticTo(12f, 11.1f, 16.5f, 13.2f)
                    }, color, style = Stroke(1.6f, cap = StrokeCap.Round))
                    drawPath(Path().apply {
                        moveTo(8.5f, 15.6f); quadraticTo(12f, 14.4f, 15.5f, 16.0f)
                    }, color, style = Stroke(1.4f, cap = StrokeCap.Round))
                }
                KySymbol.MIC -> {
                    drawRoundRect(color, Offset(9f, 3.5f), Size(6f, 10.5f), CornerRadius(3f), style = Stroke(1.9f))
                    drawArc(color, 0f, 180f, false, Offset(6.5f, 7.5f), Size(11f, 9.5f), style = Stroke(1.8f, cap = StrokeCap.Round))
                    line(12f, 17f, 12f, 20.5f, 1.9f)
                    line(9f, 20.5f, 15f, 20.5f, 1.9f)
                }
            }
        }
    }
}
