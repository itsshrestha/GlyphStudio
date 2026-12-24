package com.delip.glyphstudio.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.BatteryManager
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.delip.glyphstudio.GlyphStudioApp
import com.delip.glyphstudio.R
import com.delip.glyphstudio.audio.capture.MicAudioSource
import com.delip.glyphstudio.audio.capture.PcmAudioSource
import com.delip.glyphstudio.audio.capture.PlaybackAudioSource
import com.delip.glyphstudio.audio.dsp.HapticPatternGenerator
import com.delip.glyphstudio.audio.dsp.VisualizerEngine
import com.delip.glyphstudio.audio.dsp.WaveTelemetryBus
import com.delip.glyphstudio.data.AudioSourceMode
import com.delip.glyphstudio.integration.GlyphQsTileHelper
import com.delip.glyphstudio.integration.GlyphWidgetUpdater
import com.delip.glyphstudio.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class LiveServiceStatus(
    val running: Boolean = false,
    val paused: Boolean = false,
    val source: AudioSourceMode = AudioSourceMode.MIC,
    val drmSilenceWarning: Boolean = false,
    val fps: Int = 0,
    val error: String? = null
)

class LiveVisualizerService : Service() {
    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var captureJob: Job? = null
    private var mediaProjection: MediaProjection? = null
    private var audioSource: PcmAudioSource? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var haptics: HapticPatternGenerator

    override fun onCreate() {
        super.onCreate()
        haptics = HapticPatternGenerator(this)
        createChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVisualizer()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_PAUSE -> {
                val cur = _status.value
                _status.value = cur.copy(paused = !cur.paused)
                if (!cur.paused) GlyphStudioApp.instance.glyph.turnOff()
                updateNotification()
                return START_STICKY
            }
            ACTION_NEXT_PRESET -> {
                GlyphStudioApp.instance.settings.cyclePreset()
                updateNotification()
                syncSystemAffordances()
                return START_STICKY
            }
            ACTION_START -> {
                val modeName = intent.getStringExtra(EXTRA_SOURCE) ?: AudioSourceMode.MIC.name
                val mode = runCatching { AudioSourceMode.valueOf(modeName) }.getOrDefault(AudioSourceMode.MIC)
                startVisualizer(mode)
                return START_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private fun startVisualizer(mode: AudioSourceMode) {
        stopVisualizer()
        GlyphStudioApp.instance.settings.update { it.copy(audioSource = mode) }

        val fgsType = if (mode == AudioSourceMode.SYSTEM) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }

        val notif = buildNotification(mode, paused = false)
        startForeground(NOTIF_ID, notif, fgsType)

        val source: PcmAudioSource = if (mode == AudioSourceMode.SYSTEM) {
            val consent = MediaProjectionHolder.consume()
            if (consent == null) {
                _status.value = LiveServiceStatus(
                    running = false,
                    source = mode,
                    error = "Screen capture permission required for System audio."
                )
                stopSelf()
                return
            }
            val mpm = getSystemService(MediaProjectionManager::class.java)
            val mp = mpm.getMediaProjection(consent.first, consent.second)
            mp.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stopVisualizer()
                    stopSelf()
                }
            }, null)
            mediaProjection = mp
            PlaybackAudioSource(mp, sampleRate = SAMPLE_RATE, chunkSize = CHUNK_SIZE)
        } else {
            MicAudioSource(sampleRate = SAMPLE_RATE, chunkSize = CHUNK_SIZE)
        }

        audioSource = source
        val started = runCatching { source.start() }.onFailure {
            Log.e(TAG, "Failed to start audio source: ${it.message}", it)
            _status.value = LiveServiceStatus(running = false, source = mode, error = it.message)
            stopVisualizer()
            stopSelf()
        }.isSuccess
        if (!started) return

        acquireWakeLock()
        GlyphStudioApp.instance.glyph.connect()
        GlyphStudioApp.instance.glyph.ensureSession()

        _status.value = LiveServiceStatus(running = true, paused = false, source = mode)
        syncSystemAffordances()

        captureJob = serviceScope.launch {
            val engine = VisualizerEngine(fftSize = CHUNK_SIZE, sampleRate = SAMPLE_RATE)
            WaveTelemetryBus.reset()
            val pm = getSystemService(PowerManager::class.java)
            val buf = FloatArray(CHUNK_SIZE)
            var frameCounter = 0
            var fpsWindowStart = System.currentTimeMillis()
            var lastBatteryCheckMs = 0L
            var lastWaveWidgetMs = 0L
            val app = GlyphStudioApp.instance

            while (isActive) {
                val read = source.readInto(buf)
                if (read <= 0) continue

                val now = System.currentTimeMillis()
                // Battery guard check every 15s
                if (now - lastBatteryCheckMs > 15_000L) {
                    lastBatteryCheckMs = now
                    val guard = app.settings.current.batteryGuardPercent
                    if (guard > 0 && readBatteryLevel() in 1..guard) {
                        _status.value = LiveServiceStatus(
                            running = false,
                            source = mode,
                            error = "Paused automatically by Battery Guard ($guard%)."
                        )
                        stopVisualizer()
                        stopSelf()
                        break
                    }
                }

                if (_status.value.paused) continue

                val cfg = app.settings.current
                val vf = engine.processFrame(
                    samples = buf,
                    offset = 0,
                    timeMs = now,
                    preset = cfg.preset,
                    sensitivity = cfg.sensitivity,
                    smoothness = cfg.smoothness,
                    gamma = cfg.gamma,
                    invertBars = cfg.invertBars,
                    redLedReactive = cfg.redLedReactive
                )

                app.glyph.applyLevels(
                    zones = vf.zones,
                    redLed = vf.redLed,
                    brightnessCap = cfg.brightnessCap,
                    useRedHardwareChannel = cfg.useRedHardwareChannel
                )

                WaveTelemetryBus.pushFrame(buf, vf, now, isLive = true)

                if (cfg.hapticsEnabled && vf.beatStrength > 0f) {
                    haptics.triggerBeat(vf.beatStrength, cfg.hapticsStrength)
                }

                // Push lean partial widget update only while screen is ON at user-selected FPS
                if (pm.isInteractive && (now - lastWaveWidgetMs) >= cfg.waveWidgetFps.intervalMs) {
                    lastWaveWidgetMs = now
                    GlyphWidgetUpdater.updateLiveWaveWidgets(this@LiveVisualizerService)
                }

                frameCounter++
                val drmWarning = (source as? PlaybackAudioSource)?.let { it.silentFrameStreak > 120 } ?: false
                if (now - fpsWindowStart >= 1000L) {
                    _status.value = _status.value.copy(
                        fps = frameCounter,
                        drmSilenceWarning = drmWarning
                    )
                    frameCounter = 0
                    fpsWindowStart = now
                }
            }
        }
    }

    private fun stopVisualizer() {
        captureJob?.cancel()
        captureJob = null
        runCatching { audioSource?.stop() }
        audioSource = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        releaseWakeLock()
        GlyphStudioApp.instance.glyph.turnOff()
        _status.value = LiveServiceStatus(running = false, source = GlyphStudioApp.instance.settings.current.audioSource)
        syncSystemAffordances()
    }

    private fun syncSystemAffordances() {
        GlyphQsTileHelper.requestAllUpdates(this)
        GlyphWidgetUpdater.updateAll(this)
    }

    private fun readBatteryLevel(): Int {
        val bm = getSystemService(BatteryManager::class.java)
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GlyphStudio::LiveViz").apply {
            setReferenceCounted(false)
            acquire(6 * 60 * 60 * 1000L) // Safety 6h max timeout
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_live),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
            description = "Controls for real-time Glyph Bar visualization"
        }
        nm.createNotificationChannel(ch)
    }

    private fun updateNotification() {
        val st = _status.value
        if (!st.running) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, buildNotification(st.source, st.paused))
    }

    private fun buildNotification(mode: AudioSourceMode, paused: Boolean): Notification {
        val presetLabel = GlyphStudioApp.instance.settings.current.preset.label
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val pauseIntent = PendingIntent.getService(
            this, 1,
            Intent(this, LiveVisualizerService::class.java).setAction(ACTION_TOGGLE_PAUSE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val nextIntent = PendingIntent.getService(
            this, 2,
            Intent(this, LiveVisualizerService::class.java).setAction(ACTION_NEXT_PRESET),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 3,
            Intent(this, LiveVisualizerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val modeTitle = if (mode == AudioSourceMode.MIC) "Party Mode (Mic)" else "Live Mode (System)"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_glyph_tile)
            .setContentTitle(if (paused) "$modeTitle · Paused" else modeTitle)
            .setContentText("Preset: $presetLabel")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .addAction(0, if (paused) "Resume" else "Pause", pauseIntent)
            .addAction(0, "Next", nextIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    override fun onDestroy() {
        stopVisualizer()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "LiveVisualizerService"
        private const val CHANNEL_ID = "glyph_live_channel"
        private const val NOTIF_ID = 4011
        private const val SAMPLE_RATE = 48_000
        private const val CHUNK_SIZE = 1024

        const val ACTION_START = "com.delip.glyphstudio.ACTION_START_LIVE"
        const val ACTION_STOP = "com.delip.glyphstudio.ACTION_STOP_LIVE"
        const val ACTION_TOGGLE_PAUSE = "com.delip.glyphstudio.ACTION_PAUSE_LIVE"
        const val ACTION_NEXT_PRESET = "com.delip.glyphstudio.ACTION_NEXT_PRESET"
        const val EXTRA_SOURCE = "extra_source"

        private val _status = MutableStateFlow(LiveServiceStatus())
        val status: StateFlow<LiveServiceStatus> = _status.asStateFlow()

        fun start(context: Context, mode: AudioSourceMode) {
            val intent = Intent(context, LiveVisualizerService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_SOURCE, mode.name)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, LiveVisualizerService::class.java)
                .setAction(ACTION_STOP)
            context.startService(intent)
        }
    }
}
