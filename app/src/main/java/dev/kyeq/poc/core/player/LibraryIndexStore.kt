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
    private val helper=object:SQLiteOpenHelper(context.applicationContext,databaseName,null,1) {
        override fun onConfigure(db:SQLiteDatabase) {db.setForeignKeyConstraintsEnabled(true)}
        override fun onCreate(db:SQLiteDatabase) {
            db.execSQL("CREATE TABLE roots (id TEXT PRIMARY KEY, last_scan INTEGER, error TEXT, recursive INTEGER NOT NULL)")
            db.execSQL("""CREATE TABLE files (
                root_id TEXT NOT NULL REFERENCES roots(id) ON DELETE CASCADE, document_id TEXT NOT NULL,
                file_name TEXT NOT NULL, source_mime TEXT, file_size INTEGER, modified INTEGER,
                song_id TEXT, uri TEXT, title TEXT, artist TEXT, album TEXT, album_artist TEXT,
                duration INTEGER, track_number INTEGER, disc_number INTEGER, folder_path TEXT,
                audio_mime TEXT, sample_rate INTEGER, bit_depth INTEGER, artwork_uri TEXT, album_key TEXT,
                PRIMARY KEY (root_id, document_id))""")
        }
        override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int) {
            error("Unsupported library index migration: $oldVersion to $newVersion")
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
                        c.string("artwork_uri"),c.string("album_key"))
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
        }
    }
    private fun Cursor.string(column:String):String?=getColumnIndexOrThrow(column).let {if(isNull(it))null else getString(it)}
    private fun Cursor.long(column:String):Long?=getColumnIndexOrThrow(column).let {if(isNull(it))null else getLong(it)}
    private fun Cursor.int(column:String):Int?=getColumnIndexOrThrow(column).let {if(isNull(it))null else getInt(it)}
}
