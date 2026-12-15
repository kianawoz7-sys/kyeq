package dev.kyeq.poc.feature.appearance

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.StringReader
import java.io.StringWriter
import java.util.Properties

/** Presentation preference only; no theme value is part of the audio configuration. */
enum class ThemePreference(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
    AMOLED("AMOLED"),
    PITCH_BLACK("Pitch Black"),
    CUSTOM("Kustom"),
}

enum class PlayerTab(val label: String) {
    HOME("Beranda"),
    SONGS("Lagu"),
    ARTISTS("Artis"),
    ALBUMS("Album"),
    FOLDERS("Folder"),
    COLLECTION("Koleksi"),
}

val DEFAULT_NAV_TABS: List<PlayerTab> = listOf(
    PlayerTab.HOME,
    PlayerTab.SONGS,
    PlayerTab.ARTISTS,
    PlayerTab.ALBUMS,
    PlayerTab.FOLDERS,
)

enum class NowPlayingTheme(val label: String) {
    DEFAULT("Default"),
    COLORED("Warna"),
    TRANSPARENT("Transparan"),
    BLUR("Blur"),
    GLOW("Glow"),
    MESH("Mesh"),
}

enum class PlaybackControlStyle(val label: String) {
    DEFAULT("Default"),
    EXPRESSIVE("Expressive"),
    MATERIAL3("Material 3"),
    SIMPLE("Simple"),
}

enum class TextAlignmentPref(val label: String) {
    LEFT("Kiri"),
    CENTER("Tengah"),
    RIGHT("Kanan"),
}

enum class LyricsAlignmentPref(val label: String) {
    AUTO("Auto"),
    LEFT("Kiri"),
    CENTER("Tengah"),
    RIGHT("Kanan"),
}

data class ThemePreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val theme: ThemePreference,
    val accentArgb: Long,
    val bgArgb: Long,
    val textArgb: Long,
)

object ThemePresets {
    val all: List<ThemePreset> = listOf(
        ThemePreset("emerald_dark", "Emerald Dark", "Gelap klasik dengan aksen zamrud", ThemePreference.DARK, 0xFF1DB964L, 0xFF0E1311L, 0xFFF4F3F1L),
        ThemePreset("sky_cyan", "Sky Cyan", "Biru langit cerah di kanvas gelap", ThemePreference.CUSTOM, 0xFF47C2FFL, 0xFF0D1418L, 0xFFF4F6F8L),
        ThemePreset("midnight_indigo", "Midnight Indigo", "Indigo lembut dengan latar malam", ThemePreference.CUSTOM, 0xFF7B8CFFL, 0xFF0B0E1AL, 0xFFEEF1FFL),
        ThemePreset("crimson_rose", "Crimson Rose", "Sorotan mawar pada kanvas gelap hangat", ThemePreference.CUSTOM, 0xFFFF5C8AL, 0xFF160B10L, 0xFFFFF0F4L),
        ThemePreset("amber_sunset", "Amber Sunset", "Kuning senja kontras tinggi", ThemePreference.CUSTOM, 0xFFFFA73BL, 0xFF16100AL, 0xFFFFF5EBL),
        ThemePreset("amoled_mint", "AMOLED Mint", "Hitam murni dengan aksen mint terang", ThemePreference.AMOLED, 0xFF2EE696L, 0xFF000000L, 0xFFF4F3F1L),
        ThemePreset("warm_paper", "Warm Paper", "Terang hangat dengan teks tinta gelap", ThemePreference.LIGHT, 0xFF1F6E4BL, 0xFFF6F5F2L, 0xFF151515L),
        ThemePreset("soft_lavender", "Soft Lavender", "Terang pastel lavender yang tenang", ThemePreference.CUSTOM, 0xFF7D58C8L, 0xFFF4F1FAL, 0xFF1B1626L),
    )
}

enum class ArtworkStyle(val label: String) {
    DEFAULT("Default"),
    CIRCLE("Lingkaran"),
    FULL("Penuh"),
    SHAPE("Bentuk"),
}

enum class ProgressBarStyle(val label: String) {
    BAR("Batang"),
    CAPSULE("Kapsul"),
    LINE("Garis"),
    WAVEFORM("Gelombang"),
}

enum class BackgroundStyle(val label: String) {
    DEFAULT("Default"),
    IMAGE("Gambar Latar Kustom"),
    GRADIENT("Gradasi Latar Kustom"),
    MESH("Animasi Latar Kustom"),
}

enum class BackgroundAnimation(val label: String, val subtitle: String) {
    CIRCLES("Lingkaran", "Bola warna mengambang"),
    RINGS("Cincin", "Riak air konsentris"),
    MESH("Mesh", "Gelombang 3D rendah poli"),
    SPACE("Angkasa", "Bintang 3D & nebula"),
    SHAPES("Bentuk", "Polihedra 3D berputar"),
    SNOW("Salju", "Hujan salju lembut"),
    GRID("Grid", "Riak titik berombak"),
    PARTICLES("Partikel", "Titik debu terbang"),
    RANDOM("Acak", "Gaya baru setiap sesi"),
    NONE("Tidak ada", "Matikan animasi"),
}

data class UiPreferences(
    val materialYou: Boolean = false,
    val adaptiveArtwork: Boolean = true,
    val customAccentArgb: Long = 0xFF1DB964L,
    val customBgArgb: Long = 0xFF0E1311L,
    val customTextArgb: Long = 0xFFF4F3F1L,
    val playerTheme: NowPlayingTheme = NowPlayingTheme.TRANSPARENT,
    val artworkStyle: ArtworkStyle = ArtworkStyle.DEFAULT,
    val progressStyle: ProgressBarStyle = ProgressBarStyle.BAR,
    val controlStyle: PlaybackControlStyle = PlaybackControlStyle.DEFAULT,
    val songInfoAlign: TextAlignmentPref = TextAlignmentPref.LEFT,
    val lyricsAlign: LyricsAlignmentPref = LyricsAlignmentPref.AUTO,
    val autoFetchLyrics: Boolean = true,
    val backgroundStyle: BackgroundStyle = BackgroundStyle.MESH,
    val backgroundAnimation: BackgroundAnimation = BackgroundAnimation.MESH,
    val backgroundImageUri: String? = null,
    val gradientTopArgb: Long = 0xFF0E1D18L,
    val gradientBottomArgb: Long = 0xFF0A0F0EL,
    val liquidGlass: Boolean = false,
    val navGlassOpacity: Int = 52,
    val navGlassRefraction: Int = 60,
    val showNavLabels: Boolean = true,
    val showTabPill: Boolean = true,
    val navCornerDp: Int = 36,
    val navWidthPercent: Int = 100,
    val navBorder: Boolean = false,
    val showSongCodec: Boolean = false,
    val showSongFavorite: Boolean = false,
    val showSongFileName: Boolean = false,
    val activeTabs: List<PlayerTab> = DEFAULT_NAV_TABS,
    /** Custom display density, percent of the system density (DPI Layar Kustom). */
    val uiScalePercent: Int = 100,
    val appFont: AppFont = AppFont.DEFAULT,
    val miniGlass: Boolean = true,
    val miniCornerDp: Int = 28,
    val miniArtStyle: MiniArtStyle = MiniArtStyle.DEFAULT,
    val miniCustomShape: MiniArtworkShape = MiniArtworkShape.COOKIE_7,
    val miniBorder: Boolean = false,
    val miniBorderWidthDp: Float = 1.0f,
    val miniProgress: Boolean = true,
    val keepScreenOnNowPlaying: Boolean = false,
)

enum class AppFont(val label: String) {
    DEFAULT("Default"),
    SANS("Sans"),
    SERIF("Serif"),
    MONO("Monospace"),
}

enum class MiniArtStyle(val label: String) {
    DEFAULT("Default"),
    ROUNDED("Membulat"),
    CUSTOM("Kustom"),
    EXPRESSIVE("Ekspresif"),
}

enum class MiniArtworkShape(val label: String) {
    SLANTED("Slanted"),
    ARCH("Arch"),
    SEMI_CIRCLE("Semi-Circle"),
    OVAL("Oval"),
    PILL("Pill"),
    TRIANGLE("Triangle"),
    DIAMOND("Diamond"),
    CLAM_SHELL("Clam Shell"),
    PENTAGON("Pentagon"),
    GEM("Gem"),
    SUNNY("Sunny"),
    VERY_SUNNY("Very Sunny"),
    FAN("Fan"),
    ARROW("Arrow"),
    COOKIE_4("4-Sided Cookie"),
    COOKIE_6("6-Sided Cookie"),
    COOKIE_7("7-Sided Cookie"),
    COOKIE_9("9-Sided Cookie"),
    COOKIE_12("12-Sided Cookie"),
    CLOVER_4("4-Leaf Clover"),
    CLOVER_8("8-Leaf Clover"),
    BURST("Burst"),
    SOFT_BURST("Soft Burst"),
    BOOM("Boom"),
    SOFT_BOOM("Soft Boom"),
    FLOWER("Flower"),
    PUFFY("Puffy"),
    PUFFY_DIAMOND("Puffy Diamond"),
    GHOSTISH("Ghostish"),
    PIXEL_CIRCLE("Pixel Circle"),
}

const val UI_SCALE_MIN = 80
const val UI_SCALE_MAX = 120

object UiPreferencesCodec {
    fun encode(ui: UiPreferences): String {
        val safeTabs = ui.activeTabs.filterNot { it == PlayerTab.COLLECTION }.distinct()
            .ifEmpty { DEFAULT_NAV_TABS }.let {
                if (it.size >= 2) it else DEFAULT_NAV_TABS
            }
        val p = Properties()
        p.setProperty("schema", "1")
        p.setProperty("materialYou", ui.materialYou.toString())
        p.setProperty("adaptiveArtwork", ui.adaptiveArtwork.toString())
        p.setProperty("customAccentArgb", ui.customAccentArgb.toString())
        p.setProperty("customBgArgb", ui.customBgArgb.toString())
        p.setProperty("customTextArgb", ui.customTextArgb.toString())
        p.setProperty("playerTheme", ui.playerTheme.name)
        p.setProperty("artworkStyle", ui.artworkStyle.name)
        p.setProperty("progressStyle", ui.progressStyle.name)
        p.setProperty("controlStyle", ui.controlStyle.name)
        p.setProperty("songInfoAlign", ui.songInfoAlign.name)
        p.setProperty("lyricsAlign", ui.lyricsAlign.name)
        p.setProperty("autoFetchLyrics", ui.autoFetchLyrics.toString())
        p.setProperty("backgroundStyle", ui.backgroundStyle.name)
        p.setProperty("backgroundAnimation", ui.backgroundAnimation.name)
        p.setProperty("backgroundImageUri", ui.backgroundImageUri ?: "")
        p.setProperty("gradientTopArgb", ui.gradientTopArgb.toString())
        p.setProperty("gradientBottomArgb", ui.gradientBottomArgb.toString())
        p.setProperty("liquidGlass", ui.liquidGlass.toString())
        p.setProperty("navGlassOpacity", ui.navGlassOpacity.coerceIn(25, 85).toString())
        p.setProperty("navGlassRefraction", ui.navGlassRefraction.coerceIn(0, 100).toString())
        p.setProperty("showNavLabels", ui.showNavLabels.toString())
        p.setProperty("showTabPill", ui.showTabPill.toString())
        p.setProperty("navCornerDp", ui.navCornerDp.coerceIn(0, 40).toString())
        p.setProperty("navWidthPercent", ui.navWidthPercent.coerceIn(75, 100).toString())
        p.setProperty("navBorder", ui.navBorder.toString())
        p.setProperty("showSongCodec", ui.showSongCodec.toString())
        p.setProperty("showSongFavorite", ui.showSongFavorite.toString())
        p.setProperty("showSongFileName", ui.showSongFileName.toString())
        p.setProperty("activeTabs", safeTabs.joinToString(",") { it.name })
        p.setProperty("uiScalePercent", ui.uiScalePercent.toString())
        p.setProperty("appFont", ui.appFont.name)
        p.setProperty("miniGlass", ui.miniGlass.toString())
        p.setProperty("miniCornerDp", ui.miniCornerDp.coerceIn(0, 36).toString())
        p.setProperty("miniArtStyle", ui.miniArtStyle.name)
        p.setProperty("miniCustomShape", ui.miniCustomShape.name)
        p.setProperty("miniBorder", ui.miniBorder.toString())
        p.setProperty("miniBorderWidthDp", ui.miniBorderWidthDp.coerceIn(0.5f, 3.0f).toString())
        p.setProperty("miniProgress", ui.miniProgress.toString())
        p.setProperty("keepScreenOnNowPlaying", ui.keepScreenOnNowPlaying.toString())
        return StringWriter().also { p.store(it, "kyEQ ui preferences") }.toString()
    }

    fun decode(raw: String?): UiPreferences {
        if (raw.isNullOrBlank()) return UiPreferences()
        return runCatching {
            val p = Properties().apply { load(StringReader(raw)) }
            val defaults = UiPreferences()
            if (p.getProperty("schema") != "1") return defaults
            fun bool(key: String, def: Boolean) = p.getProperty(key)?.toBooleanStrictOrNull() ?: def
            fun longVal(key: String, def: Long) = p.getProperty(key)?.toLongOrNull() ?: def
            fun intVal(key: String, def: Int) = p.getProperty(key)?.toIntOrNull() ?: def
            fun <T : Enum<T>> enumOr(key: String, values: List<T>, def: T): T =
                values.firstOrNull { it.name == p.getProperty(key) } ?: def
            val parsedTabs = p.getProperty("activeTabs").orEmpty().split(",")
                .mapNotNull { token -> PlayerTab.entries.firstOrNull { it.name == token.trim() } }
                .filterNot { it == PlayerTab.COLLECTION }
                .distinct()
            val safeTabs = if (parsedTabs.size >= 2) parsedTabs else defaults.activeTabs
            val rawMiniArt = p.getProperty("miniArtStyle")
            val decodedMiniArt = when (rawMiniArt) {
                "CIRCLE" -> MiniArtStyle.DEFAULT
                "SQUARE" -> MiniArtStyle.ROUNDED
                else -> enumOr("miniArtStyle", MiniArtStyle.entries, defaults.miniArtStyle)
            }
            UiPreferences(
                materialYou = bool("materialYou", defaults.materialYou),
                adaptiveArtwork = bool("adaptiveArtwork", defaults.adaptiveArtwork),
                customAccentArgb = longVal("customAccentArgb", defaults.customAccentArgb),
                customBgArgb = longVal("customBgArgb", defaults.customBgArgb),
                customTextArgb = longVal("customTextArgb", defaults.customTextArgb),
                playerTheme = enumOr("playerTheme", NowPlayingTheme.entries, defaults.playerTheme),
                artworkStyle = enumOr("artworkStyle", ArtworkStyle.entries, defaults.artworkStyle),
                progressStyle = enumOr("progressStyle", ProgressBarStyle.entries, defaults.progressStyle),
                controlStyle = enumOr("controlStyle", PlaybackControlStyle.entries, defaults.controlStyle),
                songInfoAlign = enumOr("songInfoAlign", TextAlignmentPref.entries, defaults.songInfoAlign),
                lyricsAlign = enumOr("lyricsAlign", LyricsAlignmentPref.entries, defaults.lyricsAlign),
                autoFetchLyrics = bool("autoFetchLyrics", defaults.autoFetchLyrics),
                backgroundStyle = enumOr("backgroundStyle", BackgroundStyle.entries, defaults.backgroundStyle),
                backgroundAnimation = enumOr("backgroundAnimation", BackgroundAnimation.entries, defaults.backgroundAnimation),
                backgroundImageUri = p.getProperty("backgroundImageUri")?.takeIf { it.isNotBlank() },
                gradientTopArgb = longVal("gradientTopArgb", defaults.gradientTopArgb),
                gradientBottomArgb = longVal("gradientBottomArgb", defaults.gradientBottomArgb),
                liquidGlass = bool("liquidGlass", defaults.liquidGlass),
                navGlassOpacity = intVal("navGlassOpacity", defaults.navGlassOpacity).coerceIn(25, 85),
                navGlassRefraction = intVal("navGlassRefraction", defaults.navGlassRefraction).coerceIn(0, 100),
                showNavLabels = bool("showNavLabels", defaults.showNavLabels),
                showTabPill = bool("showTabPill", defaults.showTabPill),
                navCornerDp = intVal("navCornerDp", defaults.navCornerDp).coerceIn(0, 40),
                navWidthPercent = intVal("navWidthPercent", defaults.navWidthPercent).coerceIn(75, 100),
                navBorder = bool("navBorder", defaults.navBorder),
                showSongCodec = bool("showSongCodec", defaults.showSongCodec),
                showSongFavorite = bool("showSongFavorite", defaults.showSongFavorite),
                showSongFileName = bool("showSongFileName", defaults.showSongFileName),
                activeTabs = safeTabs,
                uiScalePercent = intVal("uiScalePercent", defaults.uiScalePercent).coerceIn(UI_SCALE_MIN, UI_SCALE_MAX),
                appFont = enumOr("appFont", AppFont.entries, defaults.appFont),
                miniGlass = bool("miniGlass", defaults.miniGlass),
                miniCornerDp = intVal("miniCornerDp", defaults.miniCornerDp).coerceIn(0, 36),
                miniArtStyle = decodedMiniArt,
                miniCustomShape = enumOr("miniCustomShape", MiniArtworkShape.entries, defaults.miniCustomShape),
                miniBorder = bool("miniBorder", defaults.miniBorder),
                miniBorderWidthDp = p.getProperty("miniBorderWidthDp")?.toFloatOrNull()?.coerceIn(0.5f, 3.0f)
                    ?: defaults.miniBorderWidthDp,
                miniProgress = bool("miniProgress", defaults.miniProgress),
                keepScreenOnNowPlaying = bool("keepScreenOnNowPlaying", defaults.keepScreenOnNowPlaying),
            )
        }.getOrDefault(UiPreferences())
    }
}

data class AppearanceState(
    val theme: ThemePreference = ThemePreference.DARK,
    val loaded: Boolean = false,
    val error: String? = null,
    val ui: UiPreferences = UiPreferences(),
)

// The context delegate owns a single DataStore instance even across activity recreation.
private val Context.appearanceDataStore by preferencesDataStore(name = "kyeq_appearance")

class AppearanceRepository(
    private val store: DataStore<Preferences>,
    scope: CoroutineScope,
    private val snapshotPrefs: SharedPreferences? = null,
) {
    constructor(context: Context, scope: CoroutineScope) : this(
        store = context.applicationContext.appearanceDataStore,
        scope = scope,
        snapshotPrefs = context.applicationContext.getSharedPreferences("kyeq_appearance_snap", Context.MODE_PRIVATE),
    )

    private val key = stringPreferencesKey("theme_v1")
    private val uiKey = stringPreferencesKey("ui_prefs_v1")
    private val mutable = MutableStateFlow(readSnapshot())
    val state = mutable.asStateFlow()

    private fun readSnapshot(): AppearanceState {
        val prefs = snapshotPrefs ?: return AppearanceState()
        val storedTheme = prefs.getString("theme_v1", null)
        val storedUi = prefs.getString("ui_prefs_v1", null)
        if (storedTheme == null && storedUi == null) return AppearanceState()
        val theme = ThemePreference.entries.firstOrNull { it.name == storedTheme } ?: ThemePreference.DARK
        val ui = UiPreferencesCodec.decode(storedUi)
        return AppearanceState(theme = theme, loaded = true, ui = ui)
    }

    private fun writeSnapshot(theme: ThemePreference, ui: UiPreferences) {
        snapshotPrefs?.edit()
            ?.putString("theme_v1", theme.name)
            ?.putString("ui_prefs_v1", UiPreferencesCodec.encode(ui))
            ?.apply()
    }

    init {
        scope.launch {
            store.data.catch { error ->
                if (error is CancellationException) throw error
                mutable.update { it.copy(loaded = true, error = "Couldn't read your appearance preference.") }
            }.collect { preferences ->
                val stored = preferences[key]
                val theme = ThemePreference.entries.firstOrNull { it.name == stored } ?: ThemePreference.DARK
                val ui = UiPreferencesCodec.decode(preferences[uiKey])
                writeSnapshot(theme, ui)
                mutable.value = AppearanceState(theme = theme, loaded = true, ui = ui)
            }
        }
    }

    suspend fun setTheme(theme: ThemePreference) {
        try {
            writeSnapshot(theme, mutable.value.ui)
            store.edit { it[key] = theme.name }
            // Also allows a committed change to recover the UI after an earlier read error.
            mutable.update { it.copy(theme = theme, loaded = true, error = null) }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            mutable.update { it.copy(error = "Couldn't save your appearance preference. Please try again.") }
        }
    }

    suspend fun updateUi(transform: (UiPreferences) -> UiPreferences) {
        try {
            var next = mutable.value.ui
            store.edit { prefs ->
                val current = UiPreferencesCodec.decode(prefs[uiKey])
                next = UiPreferencesCodec.decode(UiPreferencesCodec.encode(transform(current)))
                prefs[uiKey] = UiPreferencesCodec.encode(next)
            }
            writeSnapshot(mutable.value.theme, next)
            mutable.update { it.copy(ui = next, loaded = true, error = null) }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            mutable.update { it.copy(error = "Couldn't save your UI preference. Please try again.") }
        }
    }
}
