package dev.kyeq.poc.core.player

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.musicFolderDataStore by preferencesDataStore("kyeq_music_folders")
class MusicFolderStore(context:Context) {
    private val store=context.applicationContext.musicFolderDataStore
    private val key=stringPreferencesKey("sources_v1")
    suspend fun load():List<MusicFolder> = MusicFolderCodec.decode(store.data.first()[key])
    suspend fun save(folders:List<MusicFolder>) {store.edit {it[key]=MusicFolderCodec.encode(folders)}}
}
