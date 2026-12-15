package dev.kyeq.poc.core.player

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class CachedFolderIndex(val files:List<IndexedAudioFile> = emptyList(),val lastScanMs:Long?=null,
    val error:String?=null,val recursive:Boolean=true) {
    val songs:List<LocalSong> get()=files.mapNotNull {it.song}
}

/** App-private, durable index, separate from queue/preset storage and the bounded artwork files. */
class LibraryIndexStore(context:Context,databaseName:String="kyeq_library.db") {
    private val helper=object:SQLiteOpenHelper(context.applicationContext,databaseName,null,4) {
        override fun onConfigure(db:SQLiteDatabase) {db.setForeignKeyConstraintsEnabled(true)}
        override fun onCreate(db:SQLiteDatabase) {
            db.execSQL("CREATE TABLE roots (id TEXT PRIMARY KEY, last_scan INTEGER, error TEXT, recursive INTEGER NOT NULL)")
            db.execSQL("""CREATE TABLE files (
                root_id TEXT NOT NULL REFERENCES roots(id) ON DELETE CASCADE, document_id TEXT NOT NULL,
                file_name TEXT NOT NULL, source_mime TEXT, file_size INTEGER, modified INTEGER,
                song_id TEXT, uri TEXT, title TEXT, artist TEXT, album TEXT, album_artist TEXT,
                duration INTEGER, track_number INTEGER, disc_number INTEGER, folder_path TEXT,
                audio_mime TEXT, sample_rate INTEGER, bit_depth INTEGER, artwork_uri TEXT, album_key TEXT,
                genre TEXT, year INTEGER, bitrate_kbps INTEGER,
                PRIMARY KEY (root_id, document_id))""")
            createCollectionTables(db)
        }
        override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int) {
            if(oldVersion<2) {
                db.execSQL("ALTER TABLE files ADD COLUMN genre TEXT")
                db.execSQL("ALTER TABLE files ADD COLUMN year INTEGER")
                createCollectionTables(db)
            }
            if(oldVersion<3) {
                db.execSQL("ALTER TABLE files ADD COLUMN bitrate_kbps INTEGER")
            }
            if(oldVersion<4) {
                db.execSQL("ALTER TABLE playlists ADD COLUMN cover_uri TEXT")
            }
        }
        private fun createCollectionTables(db:SQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS play_stats (song_id TEXT PRIMARY KEY, play_count INTEGER NOT NULL DEFAULT 0, play_time_ms INTEGER NOT NULL DEFAULT 0, last_played_ms INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("CREATE TABLE IF NOT EXISTS play_history (id INTEGER PRIMARY KEY AUTOINCREMENT, song_id TEXT NOT NULL, played_at_ms INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS favorites (song_id TEXT PRIMARY KEY, added_at_ms INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS playlists (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, created_at_ms INTEGER NOT NULL, cover_uri TEXT)")
            db.execSQL("CREATE TABLE IF NOT EXISTS playlist_items (playlist_id INTEGER NOT NULL REFERENCES playlists(id) ON DELETE CASCADE, song_id TEXT NOT NULL, position INTEGER NOT NULL, PRIMARY KEY (playlist_id, position))")
        }
    }.apply {setWriteAheadLoggingEnabled(true)}

    /** Two database queries; zero document-provider calls or audio reads. */
    suspend fun load(rootIds:Set<String>):Map<String,CachedFolderIndex> = withContext(Dispatchers.IO) {
        val roots=linkedMapOf<String,CachedFolderIndex>();val files=mutableMapOf<String,MutableList<IndexedAudioFile>>()
        val db=helper.readableDatabase
        db.query("roots",null,null,null,null,null,null).use {c ->
            while(c.moveToNext()) {
                val id=c.string("id")!!
                if(id in rootIds)roots[id]=CachedFolderIndex(lastScanMs=c.long("last_scan"),error=c.string("error"),
                    recursive=c.int("recursive")==1)
            }
        }
        db.query("files",null,null,null,null,null,null).use {c ->
            while(c.moveToNext()) {
                val id=c.string("root_id")!!
                if(id !in roots)continue
                val signature=FileSignature(c.string("document_id")!!,c.string("file_name")!!,
                    c.string("source_mime"),c.long("file_size"),c.long("modified"))
                val song=c.string("song_id")?.let {songId ->
                    LocalSong(songId,c.string("uri")!!,signature.name,c.string("title"),c.string("artist"),c.string("album"),
                        c.string("album_artist"),c.long("duration"),c.int("track_number"),c.int("disc_number"),
                        c.string("folder_path"),c.string("audio_mime"),c.int("sample_rate"),c.int("bit_depth"),
                        c.string("artwork_uri"),c.string("album_key"),c.string("genre"),c.int("year"),c.int("bitrate_kbps"))
                }
                files.getOrPut(id) {mutableListOf()}.add(IndexedAudioFile(signature,song))
            }
        }
        roots.mapValues {(id,root)->root.copy(files=files[id].orEmpty())}
    }

    /** Commit only deltas and the successful scan timestamp in one transaction. Unchanged rows stay intact. */
    suspend fun save(folder:MusicFolder,previous:CachedFolderIndex?,result:FolderScanResult,scannedAt:Long) = withContext(Dispatchers.IO) {
        val db=helper.writableDatabase
        db.beginTransaction()
        try {
            root(db,folder,result.errors.take(3).joinToString("\n").ifEmpty {null},scannedAt)
            val old=previous?.files.orEmpty().associateBy {it.signature.documentId}
            val current=result.files.associateBy {it.signature.documentId}
            old.keys.filter {it !in current}.forEach {id ->
                db.delete("files","root_id=? AND document_id=?",arrayOf(folder.id,id))
            }
            current.forEach {(id,file) ->
                if(old[id]!=file)db.insertWithOnConflict("files",null,values(folder.id,file),SQLiteDatabase.CONFLICT_REPLACE).also {
                    check(it!=-1L) {"Couldn't persist a library entry."}
                }
            }
            db.setTransactionSuccessful()
        } finally {db.endTransaction()}
    }
    suspend fun failure(folder:MusicFolder,message:String) = withContext(Dispatchers.IO) {
        // Keep the previous index and last successful timestamp when storage is temporarily unavailable.
        val db=helper.writableDatabase
        db.insertWithOnConflict("roots",null,ContentValues().apply {
            put("id",folder.id);put("recursive",if(folder.scanSubfolders)1 else 0)
        },SQLiteDatabase.CONFLICT_IGNORE)
        db.update("roots",ContentValues().apply {put("error",message)},"id=?",arrayOf(folder.id))
        Unit
    }
    suspend fun remove(id:String) = withContext(Dispatchers.IO) {
        helper.writableDatabase.delete("roots","id=?",arrayOf(id));Unit
    }

    suspend fun loadStats():PlaybackStatsState = withContext(Dispatchers.IO) {
        val db=helper.readableDatabase
        var totalMs=0L;var totalPlays=0
        val counts=mutableMapOf<String,Int>()
        db.query("play_stats",null,null,null,null,null,null).use {c ->
            while(c.moveToNext()) {
                val id=c.string("song_id")!!
                val count=c.int("play_count") ?: 0
                val time=c.long("play_time_ms") ?: 0L
                totalPlays+=count;totalMs+=time
                if(count>0)counts[id]=count
            }
        }
        val recent=mutableListOf<String>()
        db.query("play_history",arrayOf("song_id"),null,null,null,null,"id DESC","100").use {c ->
            while(c.moveToNext()) { c.string("song_id")?.let(recent::add) }
        }
        val favorites=linkedSetOf<String>()
        db.query("favorites",arrayOf("song_id"),null,null,null,null,"added_at_ms DESC").use {c ->
            while(c.moveToNext()) { c.string("song_id")?.let(favorites::add) }
        }
        val itemsByPlaylist=mutableMapOf<Long,MutableList<String>>()
        db.query("playlist_items",arrayOf("playlist_id","song_id"),null,null,null,null,"playlist_id ASC, position ASC").use {c ->
            while(c.moveToNext()) {
                val pid=c.long("playlist_id") ?: continue
                c.string("song_id")?.let { itemsByPlaylist.getOrPut(pid) { mutableListOf() }.add(it) }
            }
        }
        val playlists=mutableListOf<LocalPlaylist>()
        db.query("playlists",arrayOf("id","name","cover_uri"),null,null,null,null,"created_at_ms DESC").use {c ->
            while(c.moveToNext()) {
                val pid=c.long("id") ?: continue
                val name=c.string("name") ?: continue
                playlists+=LocalPlaylist(pid,name,itemsByPlaylist[pid].orEmpty(),c.string("cover_uri"))
            }
        }
        PlaybackStatsState(totalMs,totalPlays,counts,recent.distinct(),favorites,playlists)
    }

    suspend fun recordPlay(songId:String,nowMs:Long=System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        val db=helper.writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("INSERT OR IGNORE INTO play_stats(song_id,play_count,play_time_ms,last_played_ms) VALUES(?,0,0,?)",
                arrayOf<Any>(songId,nowMs))
            db.execSQL("UPDATE play_stats SET play_count=play_count+1, last_played_ms=? WHERE song_id=?",
                arrayOf<Any>(nowMs,songId))
            db.insert("play_history",null,ContentValues().apply {put("song_id",songId);put("played_at_ms",nowMs)})
            db.execSQL("DELETE FROM play_history WHERE id NOT IN (SELECT id FROM play_history ORDER BY id DESC LIMIT 200)")
            db.setTransactionSuccessful()
        } finally {db.endTransaction()}
    }

    suspend fun addPlayTime(songId:String,deltaMs:Long,nowMs:Long=System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        if(deltaMs<=0)return@withContext
        val db=helper.writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("INSERT OR IGNORE INTO play_stats(song_id,play_count,play_time_ms,last_played_ms) VALUES(?,0,0,?)",
                arrayOf<Any>(songId,nowMs))
            db.execSQL("UPDATE play_stats SET play_time_ms=play_time_ms+?, last_played_ms=? WHERE song_id=?",
                arrayOf<Any>(deltaMs,nowMs,songId))
            db.setTransactionSuccessful()
        } finally {db.endTransaction()}
    }

    suspend fun toggleFavorite(songId:String,nowMs:Long=System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        val db=helper.writableDatabase
        val removed=db.delete("favorites","song_id=?",arrayOf(songId))
        if(removed==0) db.insertWithOnConflict("favorites",null,
            ContentValues().apply {put("song_id",songId);put("added_at_ms",nowMs)},SQLiteDatabase.CONFLICT_REPLACE)
        Unit
    }

    suspend fun createPlaylist(name:String,nowMs:Long=System.currentTimeMillis()):Long = withContext(Dispatchers.IO) {
        val clean=name.trim().take(64); require(clean.isNotEmpty()) { "Nama playlist tidak boleh kosong." }
        helper.writableDatabase.insert("playlists",null,ContentValues().apply {put("name",clean);put("created_at_ms",nowMs)})
    }

    suspend fun deletePlaylist(id:Long) = withContext(Dispatchers.IO) {
        helper.writableDatabase.delete("playlists","id=?",arrayOf(id.toString()));Unit
    }

    suspend fun renamePlaylist(id:Long,name:String) = withContext(Dispatchers.IO) {
        val clean=name.trim().take(64); require(clean.isNotEmpty()) { "Nama playlist tidak boleh kosong." }
        helper.writableDatabase.update("playlists",ContentValues().apply {put("name",clean)},"id=?",arrayOf(id.toString()));Unit
    }

    suspend fun updatePlaylistCover(id:Long,coverUri:String?) = withContext(Dispatchers.IO) {
        helper.writableDatabase.update("playlists",ContentValues().apply {put("cover_uri",coverUri)},"id=?",arrayOf(id.toString()));Unit
    }

    suspend fun addToPlaylist(playlistId:Long,songId:String) = withContext(Dispatchers.IO) {
        val db=helper.writableDatabase
        val nextPos=db.rawQuery("SELECT COALESCE(MAX(position),-1)+1 FROM playlist_items WHERE playlist_id=?",
            arrayOf(playlistId.toString())).use { if(it.moveToFirst()) it.getInt(0) else 0 }
        db.insertWithOnConflict("playlist_items",null,ContentValues().apply {
            put("playlist_id",playlistId);put("song_id",songId);put("position",nextPos)
        },SQLiteDatabase.CONFLICT_REPLACE)
        Unit
    }

    suspend fun removeFromPlaylist(playlistId:Long,songId:String) = withContext(Dispatchers.IO) {
        helper.writableDatabase.delete("playlist_items","playlist_id=? AND song_id=?",arrayOf(playlistId.toString(),songId));Unit
    }

    fun close()=helper.close()

    private fun root(db:SQLiteDatabase,folder:MusicFolder,error:String?,scannedAt:Long) {
        val values=ContentValues().apply {
            put("id",folder.id);put("recursive",if(folder.scanSubfolders)1 else 0);put("last_scan",scannedAt);put("error",error)
        }
        // REPLACE would cascade-delete all unchanged file rows. Insert-or-update preserves them.
        db.insertWithOnConflict("roots",null,values,SQLiteDatabase.CONFLICT_IGNORE)
        db.update("roots",values,"id=?",arrayOf(folder.id))
    }
    private fun values(rootId:String,file:IndexedAudioFile)=ContentValues().apply {
        val s=file.signature
        put("root_id",rootId);put("document_id",s.documentId);put("file_name",s.name);put("source_mime",s.mime)
        put("file_size",s.size);put("modified",s.lastModifiedMs)
        file.song?.let {song ->
            put("song_id",song.id);put("uri",song.uri);put("title",song.title);put("artist",song.artist);put("album",song.album)
            put("album_artist",song.albumArtist);put("duration",song.durationMs);put("track_number",song.trackNumber)
            put("disc_number",song.discNumber);put("folder_path",song.folder);put("audio_mime",song.mimeType)
            put("sample_rate",song.sampleRateHz);put("bit_depth",song.bitDepth);put("artwork_uri",song.artworkUri);put("album_key",song.albumKey)
            put("genre",song.genre);put("year",song.year);put("bitrate_kbps",song.bitrateKbps)
        }
    }
    private fun Cursor.string(column:String):String?=getColumnIndexOrThrow(column).let {if(isNull(it))null else getString(it)}
    private fun Cursor.long(column:String):Long?=getColumnIndexOrThrow(column).let {if(isNull(it))null else getLong(it)}
    private fun Cursor.int(column:String):Int?=getColumnIndexOrThrow(column).let {if(isNull(it))null else getInt(it)}
}