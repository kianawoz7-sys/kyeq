package dev.kyeq.poc.feature.player

import android.app.Application
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.kyeq.poc.KyEqGraph
import dev.kyeq.poc.core.audio.OutputCategory
import dev.kyeq.poc.core.audio.OutputDeviceRepository
import dev.kyeq.poc.core.player.AudioMetadataReader
import dev.kyeq.poc.core.player.dsp.DspSettings
import dev.kyeq.poc.core.player.lyrics.LyricsRepository
import dev.kyeq.poc.core.player.lyrics.LyricsUiState
import dev.kyeq.poc.feature.appearance.AppearanceRepository
import dev.kyeq.poc.feature.appearance.ThemePreference
import dev.kyeq.poc.feature.appearance.UiPreferences
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModel(application: Application) : AndroidViewModel(application) {
    private val controller = KyEqGraph.player
    private val outputs = OutputDeviceRepository(application)
    private val audioManager = application.getSystemService(AudioManager::class.java)
    private val appearanceRepository = KyEqGraph.appearanceRepository
    private val lyricsRepository = LyricsRepository(application)

    val appearance = appearanceRepository.state
    val dsp = KyEqGraph.dspRepository.state
    val playback = controller.state
    val library = KyEqGraph.library.state
    val stats = KyEqGraph.library.stats
    private val mutableError = MutableStateFlow<String?>(null)
    val error = mutableError.asStateFlow()
    private val mutableLyrics = MutableStateFlow(LyricsUiState())
    val lyrics = mutableLyrics.asStateFlow()
    private var lyricsJob: Job? = null
    private val mutableOutput = MutableStateFlow(resolveOutputLabel())
    val outputDeviceLabel = mutableOutput.asStateFlow()

    val artwork = playback.map { it.current?.let { s -> Triple(s.id, s.uri, s.artworkUri) } }
        .distinctUntilChanged()
        .mapLatest { triple ->
            if (triple == null) null
            else withContext(Dispatchers.IO) {
                AudioMetadataReader.loadOrExtractCoverBitmap(application, triple.second, triple.third, maxPx = 720)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) { mutableOutput.value = resolveOutputLabel() }
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) { mutableOutput.value = resolveOutputLabel() }
    }

    init {
        controller.connect()
        runCatching { audioManager?.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper())) }
    }

    private fun resolveOutputLabel(): String {
        val devices = outputs.read().devices
        val usb = devices.firstOrNull { it.category == OutputCategory.USB_AUDIO }
        if (usb != null) return usb.name.ifBlank { "USB DAC" }
        val bt = devices.firstOrNull { it.category == OutputCategory.BLUETOOTH }
        if (bt != null) return bt.name.ifBlank { "Bluetooth" }
        return "Phone Speaker"
    }

    fun setTheme(theme: ThemePreference) { viewModelScope.launch { appearanceRepository.setTheme(theme) } }
    fun updateUi(transform: (UiPreferences) -> UiPreferences) { viewModelScope.launch { appearanceRepository.updateUi(transform) } }
    fun updateDspRealtime(transform: (DspSettings) -> DspSettings) = KyEqGraph.dspRepository.updateRealtime(transform)
    fun updateDsp(transform: (DspSettings) -> DspSettings) = KyEqGraph.dspRepository.update(transform)
    fun reportError(message: String) { mutableError.value = message }

    fun scan() = KyEqGraph.library.scan()
    private fun libraryAction(action: suspend () -> Unit) {
        viewModelScope.launch {
            try { action(); mutableError.value = null }
            catch (e: Exception) {
                if (e is CancellationException) throw e
                mutableError.value = e.message ?: "Couldn't update music sources. Try again."
            }
        }
    }

    fun addFolder(uri: String) = libraryAction { KyEqGraph.library.addFolder(uri) }
    fun removeFolder(id: String) = libraryAction { KyEqGraph.library.removeFolder(id) }
    fun rescanFolder(id: String) = libraryAction { KyEqGraph.library.rescanFolder(id) }
    fun scanSubfolders(id: String, enabled: Boolean) = libraryAction { KyEqGraph.library.scanSubfolders(id, enabled) }
    fun importFiles(uris: List<String>) { if (uris.isNotEmpty()) libraryAction { KyEqGraph.library.importFiles(uris) } }
    fun toggleFavorite(songId: String) = libraryAction { KyEqGraph.library.toggleFavorite(songId) }
    fun createPlaylist(name: String) = libraryAction { KyEqGraph.library.createPlaylist(name) }
    fun createPlaylistAndOpen(name: String, onCreated: (Long) -> Unit) = libraryAction {
        val id = KyEqGraph.library.createPlaylist(name)
        if (id >= 0L) onCreated(id)
    }
    fun renamePlaylist(id: Long, name: String) = libraryAction { KyEqGraph.library.renamePlaylist(id, name) }
    fun setPlaylistCover(playlistId: Long, sourceUri: Uri) = libraryAction {
        val app = getApplication<Application>()
        val savedUri = withContext(Dispatchers.IO) {
            val bmp = AudioMetadataReader.decodeCoverUri(app, sourceUri.toString(), maxPx = 720)
                ?: error("Foto tidak dapat dibaca.")
            val dir = java.io.File(app.filesDir, "covers").apply { mkdirs() }
            dir.listFiles { f -> f.name.startsWith("playlist_${playlistId}_") }?.forEach { it.delete() }
            val outFile = java.io.File(dir, "playlist_${playlistId}_${System.currentTimeMillis()}.jpg")
            try {
                outFile.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
            } finally {
                bmp.recycle()
            }
            Uri.fromFile(outFile).toString()
        }
        KyEqGraph.library.updatePlaylistCover(playlistId, savedUri)
    }
    fun deletePlaylist(id: Long) = libraryAction { KyEqGraph.library.deletePlaylist(id) }
    fun addToPlaylist(playlistId: Long, songId: String) = libraryAction { KyEqGraph.library.addToPlaylist(playlistId, songId) }
    fun removeFromPlaylist(playlistId: Long, songId: String) = libraryAction { KyEqGraph.library.removeFromPlaylist(playlistId, songId) }
    fun dismissError() { mutableError.value = null }
    val actions: dev.kyeq.poc.core.player.PlayerController get() = controller

    fun loadLyricsForCurrent(forceOnline: Boolean = false) {
        val song = playback.value.current ?: return
        val existing = mutableLyrics.value
        if (!forceOnline && existing.songId == song.id && (existing.loading || existing.document != null)) return
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            mutableLyrics.value = LyricsUiState(songId = song.id, loading = true)
            val doc = runCatching {
                lyricsRepository.load(song, allowOnline = appearance.value.ui.autoFetchLyrics, forceOnline = forceOnline)
            }.getOrNull()
            mutableLyrics.value = LyricsUiState(
                songId = song.id,
                loading = false,
                document = doc,
                error = if (doc == null && forceOnline) "Lirik tidak ditemukan di LRCLIB." else null,
            )
        }
    }

    fun refetchLyrics() = loadLyricsForCurrent(forceOnline = true)

    fun importLyrics(uri: Uri) {
        val song = playback.value.current ?: return
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            val doc = lyricsRepository.importLrc(song, uri)
            if (doc != null) {
                mutableLyrics.value = LyricsUiState(songId = song.id, loading = false, document = doc)
            } else {
                mutableError.value = "File lirik .lrc tidak dapat dibaca."
            }
        }
    }

    fun adjustLyricsOffset(deltaMs: Long) = updateOffset { it + deltaMs }
    fun resetLyricsOffset() = updateOffset { 0L }

    private fun updateOffset(transform: (Long) -> Long) {
        val state = mutableLyrics.value
        val doc = state.document ?: return
        val nextOffset = transform(doc.offsetMs).coerceIn(-15_000L, 15_000L)
        mutableLyrics.value = state.copy(document = doc.copy(offsetMs = nextOffset))
        viewModelScope.launch { lyricsRepository.setOffset(doc.songId, nextOffset) }
    }

    fun clearLyrics() {
        val song = playback.value.current ?: return
        viewModelScope.launch {
            lyricsRepository.clear(song.id)
            mutableLyrics.value = LyricsUiState(songId = song.id)
        }
    }

    override fun onCleared() {
        runCatching { audioManager?.unregisterAudioDeviceCallback(deviceCallback) }
        super.onCleared()
    }
}
