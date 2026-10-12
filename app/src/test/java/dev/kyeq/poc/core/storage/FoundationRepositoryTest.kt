package dev.kyeq.poc.core.storage

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.kyeq.poc.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class FoundationRepositoryTest {
    @Test fun committedEqAndPresetCrudSurviveRepositoryAndDataStoreRecreation() = runBlocking {
        val root = File("D:/kyEQ-build/tmp")
        check(root.isDirectory)
        val file = File(root, "foundation-test-${UUID.randomUUID()}.preferences_pb")
        check(file.canonicalPath.startsWith(root.canonicalPath + File.separator))
        suspend fun open(block: suspend (FoundationRepository) -> Unit) {
            val job = SupervisorJob()
            val scope = CoroutineScope(job + Dispatchers.IO)
            val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
            val repo = FoundationRepository(store, scope)
            try {
                withTimeout(5000) { repo.state.first { it.loaded } }
                block(repo)
            } finally { job.cancelAndJoin() }
        }
        try {
            open { repo ->
                repo.update { it.copy(enabled = false, graphic = GraphicEqSettings(List(10) { 6f }, PreampSettings(3f,2f)), currentPresetId = null) }
                repo.update { PresetCatalog.save(it, "Daily", "saved") }
                repo.update { PresetCatalog.rename(it, "saved", "Travel") }
                withTimeout(5000) { repo.state.first { it.settings.customPresets.firstOrNull()?.name == "Travel" } }
                assertTrue(file.length() > 0)
            }
            open { repo ->
                val saved = repo.state.value.settings
                assertFalse(saved.enabled); assertEquals(List(10) { 6f }, saved.graphic.gainsDb)
                assertEquals(2f, saved.graphic.preamp.extraAttenuationDb, 0f)
                assertEquals("saved", saved.currentPresetId); assertEquals("Travel", saved.customPresets.single().name)
                repo.update { PresetCatalog.load(it, "builtin:flat") }
                repo.update { PresetCatalog.load(it, "saved") }
                withTimeout(5000) { repo.state.first { it.settings.currentPresetId == "saved" } }
                repo.update { PresetCatalog.delete(it, "saved") }
                withTimeout(5000) { repo.state.first { it.settings.customPresets.isEmpty() } }
            }
            open { repo ->
                assertTrue(repo.state.value.settings.customPresets.isEmpty())
                assertNull(repo.state.value.settings.currentPresetId)
                assertEquals(List(10) { 6f }, repo.state.value.settings.graphic.gainsDb)
            }
        } finally { file.delete() }
    }
    @Test fun rejectedPresetWriteKeepsLastCommittedStateAndExposesError() = runBlocking {
        val root = File("D:/kyEQ-build/tmp")
        val file = File(root, "foundation-error-${UUID.randomUUID()}.preferences_pb")
        check(file.canonicalPath.startsWith(root.canonicalPath + File.separator))
        val job = SupervisorJob(); val scope = CoroutineScope(job + Dispatchers.IO)
        val repo = FoundationRepository(PreferenceDataStoreFactory.create(scope = scope, produceFile = { file }), scope)
        try {
            withTimeout(5000) { repo.state.first { it.loaded } }
            repo.update { PresetCatalog.save(it, "Daily", "one") }
            withTimeout(5000) { repo.state.first { it.settings.customPresets.size == 1 } }
            repo.update { PresetCatalog.save(it, "DAILY", "two") }
            assertNotNull(repo.state.value.error)
            assertEquals("one", repo.state.value.settings.customPresets.single().id)
        } finally { job.cancelAndJoin(); file.delete() }
    }
}
