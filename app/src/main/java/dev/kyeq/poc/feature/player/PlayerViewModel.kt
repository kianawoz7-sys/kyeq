package dev.kyeq.poc.feature.player

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.kyeq.poc.KyEqGraph
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModel(application:Application):AndroidViewModel(application) {
    private val controller=KyEqGraph.player
    val playback=controller.state
    val source=controller.source
    val library=KyEqGraph.library.state
    private val mutableError=MutableStateFlow<String?>(null)
    val error=mutableError.asStateFlow()
    val artwork=playback.map { it.current?.artworkUri }.distinctUntilChanged().mapLatest { uri ->
        withContext(Dispatchers.IO) {
            runCatching { uri?.let { application.contentResolver.openInputStream(Uri.parse(it))?.use(BitmapFactory::decodeStream) } }.getOrNull()
        }
    }.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),null)
    init { controller.connect() }
    fun scan()=KyEqGraph.library.scan()
    private fun libraryAction(action:suspend ()->Unit) {viewModelScope.launch {
        try {action();mutableError.value=null}
        catch(e:Exception) {if(e is CancellationException)throw e;mutableError.value=e.message ?: "Couldn't update music sources. Try again."}
    }}
    fun addFolder(uri:String)=libraryAction {KyEqGraph.library.addFolder(uri)}
    fun removeFolder(id:String)=libraryAction {KyEqGraph.library.removeFolder(id)}
    fun rescanFolder(id:String)=libraryAction {KyEqGraph.library.rescanFolder(id)}
    fun scanSubfolders(id:String,enabled:Boolean)=libraryAction {KyEqGraph.library.scanSubfolders(id,enabled)}
    fun importFiles(uris:List<String>) {if(uris.isNotEmpty())libraryAction {KyEqGraph.library.importFiles(uris)}}
    fun dismissError() { mutableError.value=null }
    val actions:dev.kyeq.poc.core.player.PlayerController get()=controller
}
