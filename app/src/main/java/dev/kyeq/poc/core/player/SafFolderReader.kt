package dev.kyeq.poc.core.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.CancellationSignal
import android.provider.DocumentsContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Only traverses the user-granted tree. No MediaStore query, raw filesystem path or write access. */
class SafFolderReader(private val context:Context,private val metadata:AudioMetadataReader):FolderDocumentReader {
    private val resolver=context.contentResolver
    private val columns=arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,DocumentsContract.Document.COLUMN_FLAGS,
        DocumentsContract.Document.COLUMN_SIZE,DocumentsContract.Document.COLUMN_LAST_MODIFIED)
    suspend fun selection(value:String):MusicFolder=withContext(Dispatchers.IO) {
        val uri=Uri.parse(value)
        require(uri.scheme=="content" && DocumentsContract.isTreeUri(uri)) {"Choose a music folder."}
        val id=DocumentsContract.getTreeDocumentId(uri)
        val provisional=MusicFolder(SafIdentity.key(requireNotNull(uri.authority),id),value,"Folder","Folder")
        val root=root(provisional)
        require(root.directory) {"Choose a folder, not an individual file."}
        resolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
        provisional.copy(name=root.name,path=SafIdentity.path(uri.authority!!,id,root.name))
    }
    override suspend fun root(folder:MusicFolder):FolderDocument=withContext(Dispatchers.IO) {
        val tree=Uri.parse(folder.treeUri)
        val uri=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree))
        query(uri).singleOrNull() ?: error("Folder access is unavailable. Re-select the folder or reconnect its storage.")
    }
    override suspend fun children(folder:MusicFolder,directory:FolderDocument):List<FolderDocument> = withContext(Dispatchers.IO) {
        query(DocumentsContract.buildChildDocumentsUriUsingTree(Uri.parse(folder.treeUri),directory.id))
    }
    private suspend fun query(uri:Uri):List<FolderDocument> = suspendCancellableCoroutine {continuation ->
        val cancellation=CancellationSignal()
        continuation.invokeOnCancellation {cancellation.cancel()}
        try {
            val result=mutableListOf<FolderDocument>()
            val cursor=resolver.query(uri,columns,null,null,null,cancellation)
                ?: error("The storage provider couldn't read this folder.")
            cursor.use {c ->
                check(!c.extras.getBoolean(DocumentsContract.EXTRA_LOADING,false)) {"The storage provider is still loading. Try Rescan again."}
                fun string(column:String):String?=c.getColumnIndex(column).let {if(it<0||c.isNull(it))null else c.getString(it)}
                fun long(column:String):Long?=c.getColumnIndex(column).let {if(it<0||c.isNull(it))null else c.getLong(it)}
                while(c.moveToNext()) {
                    if(!continuation.isActive)throw CancellationException("Folder query cancelled")
                    val mime=string(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    result+=FolderDocument(requireNotNull(string(DocumentsContract.Document.COLUMN_DOCUMENT_ID)),
                        string(DocumentsContract.Document.COLUMN_DISPLAY_NAME) ?: "Document",mime,
                        mime==DocumentsContract.Document.MIME_TYPE_DIR,
                        (long(DocumentsContract.Document.COLUMN_FLAGS) ?: 0).toInt() and DocumentsContract.Document.FLAG_VIRTUAL_DOCUMENT!=0,
                        long(DocumentsContract.Document.COLUMN_SIZE),long(DocumentsContract.Document.COLUMN_LAST_MODIFIED))
                }
            }
            continuation.resume(result)
        } catch(e:Exception) {
            if(continuation.isActive)continuation.resumeWithException(e)
        }
    }
    private fun source(folder:MusicFolder,file:FolderDocument,parent:FolderDocument):LocalSong {
        val tree=Uri.parse(folder.treeUri)
        val uri=DocumentsContract.buildDocumentUriUsingTree(tree,file.id)
        val key=SafIdentity.key(requireNotNull(tree.authority),file.id)
        return LocalSong(key,uri.toString(),file.name,folder=SafIdentity.path(tree.authority!!,parent.id,parent.name),mimeType=file.mime)
    }
    override suspend fun audio(folder:MusicFolder,file:FolderDocument,parent:FolderDocument):LocalSong?=metadata.index(source(folder,file,parent))
    override fun coverUri(folder:MusicFolder,imageFile:FolderDocument):String =
        DocumentsContract.buildDocumentUriUsingTree(Uri.parse(folder.treeUri),imageFile.id).toString()
    override fun rebind(folder:MusicFolder,file:FolderDocument,parent:FolderDocument,song:LocalSong):LocalSong {
        val source=source(folder,file,parent)
        return song.copy(uri=source.uri,folder=source.folder)
    }
    suspend fun imported(value:String):LocalSong?=withContext(Dispatchers.IO) {
        val uri=Uri.parse(value)
        require(uri.scheme=="content")
        val document=if(DocumentsContract.isDocumentUri(context,uri))query(uri).singleOrNull() else null
        val name=document?.name ?: resolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use {
            if(it.moveToFirst())it.getString(0) else null
        } ?: "Audio file"
        val key=if(document!=null)SafIdentity.key(requireNotNull(uri.authority),document.id) else uri.toString()
        if(document?.directory==true || document?.virtual==true || AudioFilePolicy.ignored(name))return@withContext null
        val mime=document?.mime ?: resolver.getType(uri)
        if(!AudioFilePolicy.candidate(name,mime))return@withContext null
        metadata.index(LocalSong(key,value,name,folder="Imported files",mimeType=mime))
    }
}
