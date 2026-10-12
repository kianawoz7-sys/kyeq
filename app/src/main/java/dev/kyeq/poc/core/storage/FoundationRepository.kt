package dev.kyeq.poc.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.kyeq.poc.core.model.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val Context.foundationDataStore by preferencesDataStore(name = "kyeq_foundation")
data class StoredFoundation(
    val settings: FoundationSettings = FoundationSettings(),
    val loaded: Boolean = false,
    val warning: String? = null,
    val error: String? = null,
    val gainsPendingPersistence: Boolean = false,
)
class FoundationRepository(private val store: DataStore<Preferences>, private val scope: CoroutineScope) {
    constructor(context: Context, scope: CoroutineScope) : this(context.applicationContext.foundationDataStore, scope)
    private val key: Preferences.Key<String> = stringPreferencesKey("settings_v1")
    private val mutable = MutableStateFlow(StoredFoundation())
    private val lock = Any()
    private val writes = Mutex()
    private var committed = StoredFoundation()
    private var revision = 0L
    private data class GainDraft(
        val revision: Long,
        val graphic: GraphicEqSettings? = null,
        val native: NativeEqSettings? = null,
        val expectedCommit: FoundationSettings? = null,
    ) {
        fun applyTo(settings: FoundationSettings) = settings.copy(
            graphic = graphic ?: settings.graphic, native = native ?: settings.native,
            currentPresetId = if (graphic != null) null else settings.currentPresetId,
        )
    }
    private var draft: GainDraft? = null
    val state = mutable.asStateFlow()
    private fun publishLocked() {
        mutable.value = committed.copy(settings = draft?.applyTo(committed.settings) ?: committed.settings,
            gainsPendingPersistence = draft != null)
    }
    init {
        scope.launch {
            store.data.catch { e ->
                synchronized(lock) {
                    committed = committed.copy(loaded = true, error = "Cannot read local storage: ${e.message}")
                    publishLocked()
                }
            }.collect { prefs ->
                val decoded = FoundationSettingsCodec.decode(prefs[key])
                synchronized(lock) {
                    committed = StoredFoundation(decoded.settings, true, decoded.warning)
                    // An older disk emission cannot overwrite a newer drag's immediate values.
                    draft?.expectedCommit?.let { expected ->
                        if (decoded.settings == expected) draft = null
                    }
                    publishLocked()
                }
            }
        }
    }
    /** Memory-only realtime state. No coroutine, codec, disk transaction or Android effect on this path. */
    fun previewGraphicGain(index: Int, gainDb: Float) = synchronized(lock) {
        require(index in 0..9)
        if (!committed.loaded) return@synchronized
        val current = draft?.applyTo(committed.settings) ?: committed.settings
        val graphic = current.graphic.copy(gainsDb = current.graphic.gainsDb.toMutableList().also { it[index] = gainDb })
        if (graphic == current.graphic) return@synchronized
        draft = GainDraft(++revision, graphic, draft?.native)
        publishLocked()
    }
    fun previewNativeGain(centers: List<Int>, initialGains: List<Float>, index: Int, gainDb: Float) = synchronized(lock) {
        require(index in centers.indices)
        if (!committed.loaded) return@synchronized
        val current = draft?.applyTo(committed.settings) ?: committed.settings
        val gains = (if (current.native.centersMilliHz == centers) current.native.gainsDb else initialGains).toMutableList()
        gains[index] = gainDb
        val native = NativeEqSettings(centers, gains)
        if (native == current.native) return@synchronized
        draft = GainDraft(++revision, draft?.graphic, native)
        publishLocked()
    }
    /** Capture the release value now; application scope completes its single commit across UI recreation. */
    fun finishGainEdit() {
        val released = synchronized(lock) { draft } ?: return
        scope.launch { write({ it }, released) }
    }
    suspend fun update(transform: (FoundationSettings) -> FoundationSettings) =
        write(transform, synchronized(lock) { draft })

    private suspend fun write(transform: (FoundationSettings) -> FoundationSettings, captured: GainDraft?) = writes.withLock {
        try {
            val saved = store.edit { prefs ->
                val before = FoundationSettingsCodec.decode(prefs[key]).settings
                val next = transform(captured?.applyTo(before) ?: before)
                synchronized(lock) {
                    if (draft?.revision == captured?.revision && captured != null)
                        draft = captured.copy(expectedCommit = next)
                }
                prefs[key] = FoundationSettingsCodec.encode(next)
            }
            val savedSettings = FoundationSettingsCodec.decode(saved[key]).settings
            synchronized(lock) {
                // No-op DataStore edits emit nothing; clear a finished draft already present on disk too.
                if (draft?.revision == captured?.revision && draft?.expectedCommit == committed.settings &&
                    savedSettings == committed.settings) {
                    draft = null
                    publishLocked()
                }
            }
            // Preset/catalog success still comes from canonical committed state, not a gain preview.
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            synchronized(lock) {
                committed = committed.copy(error = e.message ?: "Local storage write failed.")
                publishLocked()
            }
        }
    }
}
