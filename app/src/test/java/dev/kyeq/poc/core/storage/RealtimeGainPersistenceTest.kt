package dev.kyeq.poc.core.storage

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import dev.kyeq.poc.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test

class RealtimeGainPersistenceTest {
    private class MemoryStore : DataStore<Preferences> {
        val prefs = MutableStateFlow<Preferences>(emptyPreferences())
        override val data = prefs.asStateFlow()
        var writes = 0
        var gate: CompletableDeferred<Unit>? = null
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            gate?.await()
            val next = transform(prefs.value)
            writes++
            prefs.value = next
            return next
        }
        fun saved() = FoundationSettingsCodec.decode(prefs.value[stringPreferencesKey("settings_v1")]).settings
    }
    private suspend fun withRepo(block: suspend (FoundationRepository, MemoryStore) -> Unit) {
        val job = SupervisorJob()
        val store = MemoryStore()
        val repo = FoundationRepository(store, CoroutineScope(job + Dispatchers.Unconfined))
        try {
            withTimeout(5000) { repo.state.first { it.loaded } }
            block(repo, store)
        } finally { job.cancelAndJoin() }
    }
    @Test fun draggingPublishesImmediatelyButOnlyReleasePersistsFinalValue() = runBlocking {
        withRepo { repo, store ->
            repeat(120) { repo.previewGraphicGain(5, (it % 25) * .5f - 6f) }
            repo.previewGraphicGain(5, 6f)
            assertEquals(6f, repo.state.value.settings.graphic.gainsDb[5], 0f)
            assertTrue(repo.state.value.gainsPendingPersistence)
            assertEquals(0, store.writes)
            assertEquals(0f, store.saved().graphic.gainsDb[5], 0f)
            repo.finishGainEdit()
            withTimeout(5000) { repo.state.first { !it.gainsPendingPersistence } }
            assertEquals(1, store.writes)
            assertEquals(6f, store.saved().graphic.gainsDb[5], 0f)
            assertTrue(store.saved().graphic.gainsDb.filterIndexed { i, _ -> i != 5 }.all { it == 0f })
        }
    }
    @Test fun olderDiskCommitCannotSnapBackANewerDragAndBothReleaseValuesAreCaptured() = runBlocking {
        withRepo { repo, store ->
            store.gate = CompletableDeferred()
            repo.previewGraphicGain(5, 6f); repo.finishGainEdit()
            repo.previewGraphicGain(5, 8f)
            store.gate!!.complete(Unit)
            yield()
            assertEquals(6f, store.saved().graphic.gainsDb[5], 0f)
            assertEquals(8f, repo.state.value.settings.graphic.gainsDb[5], 0f)
            assertTrue(repo.state.value.gainsPendingPersistence)
            repo.finishGainEdit()
            withTimeout(5000) { repo.state.first { !it.gainsPendingPersistence } }
            assertEquals(8f, store.saved().graphic.gainsDb[5], 0f)
            assertEquals(2, store.writes)
        }
    }
    @Test fun returnToAlreadyPersistedValueClearsDraftEvenWhenDataStoreEmitsNothing() = runBlocking {
        withRepo { repo, store ->
            repo.update { it.copy(currentPresetId = null) }
            repo.previewGraphicGain(1, 6f); repo.previewGraphicGain(1, 0f)
            repo.finishGainEdit()
            withTimeout(5000) { repo.state.first { !it.gainsPendingPersistence } }
            assertEquals(0f, store.saved().graphic.gainsDb[1], 0f)
        }
    }
    @Test fun presetActionsUseCurrentGainsAndLoadingPresetReplacesDraft() = runBlocking {
        withRepo { repo, store ->
            repo.previewGraphicGain(8, 4f)
            repo.update { PresetCatalog.save(it, "Realtime", "custom") }
            assertEquals(4f, store.saved().customPresets.single().graphic.gainsDb[8], 0f)
            repo.previewGraphicGain(8, 8f)
            repo.update { PresetCatalog.load(it, "builtin:flat") }
            withTimeout(5000) { repo.state.first { !it.gainsPendingPersistence } }
            assertEquals("builtin:flat", repo.state.value.settings.currentPresetId)
            assertEquals(List(10) { 0f }, repo.state.value.settings.graphic.gainsDb)
        }
    }
    @Test fun nativePreviewAlsoWaitsForReleaseAndKeepsActualLayout() = runBlocking {
        withRepo { repo, store ->
            val centers = listOf(60_000, 230_000, 910_000, 3_600_000, 14_000_000)
            repeat(20) { repo.previewNativeGain(centers, List(5) { 0f }, 2, it * .5f) }
            assertEquals(0, store.writes)
            repo.finishGainEdit()
            withTimeout(5000) { repo.state.first { !it.gainsPendingPersistence } }
            assertEquals(centers, store.saved().native.centersMilliHz)
            assertEquals(listOf(0f, 0f, 9.5f, 0f, 0f), store.saved().native.gainsDb)
            assertEquals(1, store.writes)
        }
    }
}
