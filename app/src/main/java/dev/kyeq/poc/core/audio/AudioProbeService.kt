package dev.kyeq.poc.core.audio

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.media.audiofx.AudioEffect
import android.os.*
import dev.kyeq.poc.MainActivity
import dev.kyeq.poc.KyEqGraph
import dev.kyeq.poc.R
import dev.kyeq.poc.core.media.MediaRepository
import dev.kyeq.poc.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect

/** Foreground Android boundary; lifecycle and DSP decisions live in testable domain classes. */
class AudioProbeService : Service() {
    private val sessions = AudioSessionManager(PreferredAudioEngine { kind ->
        when (kind) {
            EngineKind.DYNAMICS_PROCESSING -> DynamicsProcessingAudioEngine { AndroidDynamicsPort(it) }
            EngineKind.NATIVE_EQUALIZER -> NativeEqualizerAudioEngine { AndroidEqualizerPort(it) }
        }
    }, event = { ProbeStore.event(it) })
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var workerThread: HandlerThread
    private lateinit var worker: Handler
    private lateinit var media: MediaRepository
    private lateinit var outputs: OutputDeviceRepository
    private lateinit var settingsWrites: CoalescingDispatcher<FoundationSettings>
    private var hydrated = false
    @Volatile private var destroyed = false
    private val pending = ArrayDeque<() -> Unit>()
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1)
            val owner = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME) ?: ""
            when (intent.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> submit {
                    publish(sessions.open(SessionTarget(id, owner, SessionSource.PLAYER_BROADCAST)))
                }
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> submit { publish(sessions.close(id, owner)) }
            }
        }
    }
    private fun submit(block: () -> Unit) {
        if (destroyed) return
        worker.post {
            if (destroyed) return@post
            if (hydrated) block()
            else if (pending.size < 100) pending.addLast(block)
            else ProbeStore.event("Startup command queue full; restart player playback after storage loads.")
        }
    }
    private val tick = object : Runnable {
        override fun run() {
            if (destroyed) return
            val player = media.refresh()
            val access = media.hasAccess()
            val inventory = outputs.read()
            AudioRuntimeStore.update { it.copy(player = player, mediaAccess = access, outputs = inventory) }
            ProbeStore.update { it.copy(player = player, mediaAccess = access, outputContext = inventory.description(),
                lastObservation = if (it.player.packageName != player.packageName ||
                    it.outputContext != inventory.description()) "Not tested" else it.lastObservation) }
            if (hydrated) {
                publish(if (player.discoveryReliable) sessions.playerChanged(player.packageName, player.playing)
                    else sessions.metadataUnavailable())
                val before = sessions.state.engine
                val after = sessions.refresh()
                publish(after)
                if (before != after.engine) ProbeStore.event("Audio engine readback changed")
            }
            worker.postDelayed(this, 1000)
        }
    }
    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        workerThread = HandlerThread("kyEQ-audio").apply { start() }
        worker = Handler(workerThread.looper)
        settingsWrites = CoalescingDispatcher(
            schedule = { delay, block -> worker.postDelayed({ block() }, delay) },
            consume = { settings ->
                if (!destroyed) {
                    publish(sessions.settingsChanged(settings))
                    if (!hydrated) {
                        hydrated = true
                        KyEqGraph.repository.state.value.warning?.let { ProbeStore.event(it) }
                        KyEqGraph.repository.state.value.error?.let { ProbeStore.event(it) }
                        while (pending.isNotEmpty()) pending.removeFirst().invoke()
                    }
                }
            },
        )
        media = MediaRepository(this)
        outputs = OutputDeviceRepository(this)
        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(receiver, filter)
        }
        AudioRuntimeStore.update { it.copy(running = true) }
        ProbeStore.update { it.copy(running = true, sessions = emptyList(), lastObservation = "Not tested") }
        ProbeStore.event("Audio service started; waiting for local settings and fresh player OPEN.")
        scope.launch {
            KyEqGraph.repository.state.collect { stored ->
                if (stored.loaded) settingsWrites.offer(stored.settings)
            }
        }
        worker.post(tick)
    }
    private fun startForegroundNotification() {
        val openUi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, 1, Intent(this, AudioProbeService::class.java).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = Notification.Builder(this, "audio_probe")
            .setSmallIcon(R.drawable.ic_equalizer).setContentTitle("kyEQ audio service")
            .setContentText("Listening for player sessions; EQ follows saved settings.")
            .setContentIntent(openUi).setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop & release", stop).build()).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, notification)
    }
    private fun publish(session: SessionState) {
        AudioRuntimeStore.update { it.copy(session = session) }
        val snapshot = session.engine
        ProbeStore.update {
            it.copy(engine = snapshot, sessions = session.sessions,
                activeComparison = it.activeComparison?.takeIf { comparison ->
                    comparison.matchesContext(snapshot, it.player.packageName, it.outputContext)
                },
                lastObservation = if (snapshot.target != it.engine.target || snapshot.engineKind != it.engine.engineKind ||
                    snapshot.attachmentGeneration != it.engine.attachmentGeneration || snapshot.channels != it.engine.channels ||
                    snapshot.capabilities.bands != it.engine.capabilities.bands || snapshot.enabled != it.engine.enabled)
                    "Not tested" else it.lastObservation)
        }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { stopSelf(); return START_NOT_STICKY }
        if (intent == null || intent.action == START) return START_NOT_STICKY
        val action = intent.action
        submit {
            when (action) {
                RESTORE -> { publish(sessions.restoreSettings()); ProbeStore.event("Restored persisted application EQ after diagnostics.") }
                SELECT_NATIVE, SELECT_DP -> {
                    publish(sessions.diagnosticSelect(if (action == SELECT_DP) BackendPreference.PREFER_DYNAMICS else BackendPreference.NATIVE_COMPATIBILITY))
                    ProbeStore.event("Diagnostic backend override; leaving diagnostics restores saved preference.")
                }
                GRAPHIC_SINGLE -> {
                    val band = intent.getIntExtra("band", -1)
                    publish(sessions.diagnostic { it.isolatedGraphicTest(band) })
                    ProbeStore.beginComparison(band)
                    ProbeStore.event("Diagnostic isolated range $band +6 dB; other nine zero; upstream input -9 dB.")
                }
                MATCHED_FLAT -> publish(sessions.diagnostic { it.matchedFlat() })
                DP_BYPASS -> if (sessions.state.engine.engineKind == EngineKind.DYNAMICS_PROCESSING)
                    publish(sessions.diagnostic { it.enable(false) })
                BOOST -> publish(sessions.diagnostic { it.setTestGain(1000) })
                FLAT -> publish(sessions.diagnostic { it.setTestGain(0) })
                TOGGLE -> publish(sessions.diagnostic { it.enable(!sessions.state.engine.enabled) })
                ATTACH -> publish(sessions.diagnosticAttach(intent.getIntExtra("session", -1)))
                MANUAL, PANEL -> publish(sessions.open(SessionTarget(intent.getIntExtra("session", -1),
                    intent.getStringExtra("owner") ?: "",
                    if (action == PANEL) SessionSource.PLAYER_PANEL else SessionSource.MANUAL_DIAGNOSTIC)))
                TRANSPORT -> {
                    val command = intent.getStringExtra("command") ?: ""
                    val position = if (intent.hasExtra("positionMs")) intent.getLongExtra("positionMs", -1) else null
                    val accepted = media.command(command, position)
                    AudioRuntimeStore.update { it.copy(transportError = if (accepted) null else "Player action unsupported or unavailable.") }
                    ProbeStore.event("Transport $command: ${if (accepted) "sent to current media controller" else "unsupported or failed"}")
                }
            }
        }
        return START_NOT_STICKY
    }
    override fun onDestroy() {
        destroyed = true
        scope.cancel()
        settingsWrites.close()
        unregisterReceiver(receiver)
        worker.removeCallbacksAndMessages(null)
        worker.post {
            pending.clear()
            publish(sessions.stop())
            media.release()
            AudioRuntimeStore.update { it.copy(running = false, player = PlayerSnapshot()) }
            ProbeStore.update { it.copy(running = false, sessions = emptyList()) }
            ProbeStore.event("Audio service stopped; effects released.")
            workerThread.quitSafely()
        }
        // Bound teardown wait so a new service cannot normally race an old shared effect.
        workerThread.join(2000)
        super.onDestroy()
    }
    override fun onBind(intent: Intent?) = null
    companion object {
        const val RESTORE = "dev.kyeq.poc.RESTORE"
        const val SELECT_NATIVE = "dev.kyeq.poc.SELECT_NATIVE"
        const val SELECT_DP = "dev.kyeq.poc.SELECT_DP"
        const val DP_BYPASS = "dev.kyeq.poc.DP_BYPASS"
        const val GRAPHIC_SINGLE = "dev.kyeq.poc.GRAPHIC_SINGLE"
        const val MATCHED_FLAT = "dev.kyeq.poc.MATCHED_FLAT"
        const val START = "dev.kyeq.poc.START"
        const val STOP = "dev.kyeq.poc.STOP"
        const val BOOST = "dev.kyeq.poc.BOOST"
        const val FLAT = "dev.kyeq.poc.FLAT"
        const val TOGGLE = "dev.kyeq.poc.TOGGLE"
        const val ATTACH = "dev.kyeq.poc.ATTACH"
        const val MANUAL = "dev.kyeq.poc.MANUAL"
        const val PANEL = "dev.kyeq.poc.PANEL"
        const val TRANSPORT = "dev.kyeq.poc.TRANSPORT"
    }
}
