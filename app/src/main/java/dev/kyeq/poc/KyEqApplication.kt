package dev.kyeq.poc

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import dev.kyeq.poc.core.storage.FoundationRepository
import dev.kyeq.poc.core.player.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.*

/** Single-process composition root; Compose never constructs or owns Android audio effects. */
object KyEqGraph {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    lateinit var repository: FoundationRepository
        private set
    val localRuntime=MutableStateFlow(PlayerSnapshot())
    lateinit var playbackPersistence:PlaybackPersistence
        private set
    lateinit var library:LibraryRepository
        private set
    lateinit var usbMixer:dev.kyeq.poc.core.player.usb.UsbMixerController
        private set
    @android.annotation.SuppressLint("StaticFieldLeak") // Controller retains only applicationContext, never an Activity.
    lateinit var player:Media3PlayerController
        private set
    fun initialize(application: Application) {
        repository = FoundationRepository(application, scope)
        playbackPersistence=PlaybackPersistence(application)
        library=AndroidLibraryRepository(application,scope,playbackPersistence)
        usbMixer=dev.kyeq.poc.core.player.usb.UsbMixerController(application)
        player=Media3PlayerController(application,localRuntime,localRuntime,playbackPersistence,library,scope)
    }
    fun persistPlayback(saved:SavedPlayback) { scope.launch { runCatching { playbackPersistence.save(saved) } } }
}
class KyEqApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        KyEqGraph.initialize(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("audio_probe", "kyEQ audio service", NotificationManager.IMPORTANCE_LOW)
        )
    }
}
