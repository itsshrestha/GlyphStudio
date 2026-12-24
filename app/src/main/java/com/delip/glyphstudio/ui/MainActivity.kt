package com.delip.glyphstudio.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.delip.glyphstudio.GlyphStudioApp
import com.delip.glyphstudio.data.AudioSourceMode
import com.delip.glyphstudio.data.WaveDisplayMode
import com.delip.glyphstudio.service.LiveVisualizerService
import com.delip.glyphstudio.service.MediaProjectionHolder
import com.delip.glyphstudio.tools.ToolkitController
import com.delip.glyphstudio.ui.screens.LibraryScreen
import com.delip.glyphstudio.ui.screens.LiveScreen
import com.delip.glyphstudio.ui.screens.SettingsScreen
import com.delip.glyphstudio.ui.screens.StudioScreen
import com.delip.glyphstudio.ui.screens.ToolsScreen
import com.delip.glyphstudio.ui.screens.VisualizerScreen
import com.delip.glyphstudio.ui.theme.GlyphStudioTheme
import com.delip.glyphstudio.ui.theme.LocalGlyphPalette
import com.delip.glyphstudio.ui.theme.NothingRed

private enum class AppTab(val label: String, val icon: ImageVector) {
    LIVE("Live", Icons.Rounded.GraphicEq),
    WAVE("Wave", Icons.Rounded.MonitorHeart),
    STUDIO("Studio", Icons.Rounded.MusicNote),
    LIBRARY("Library", Icons.Rounded.LibraryMusic),
    TOOLS("Tools", Icons.Rounded.Build),
    SETTINGS("Config", Icons.Rounded.Tune)
}

class MainActivity : ComponentActivity() {
    private var incomingAudioUri = mutableStateOf<Uri?>(null)
    private var triggerSystemLive = mutableStateOf(false)
    private var openVisualizer = mutableStateOf(false)
    private var requestedWaveMode = mutableStateOf<WaveDisplayMode?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)

        setContent {
            val app = remember { GlyphStudioApp.instance }
            val settings by app.settings.settings.collectAsState()
            val glyphState by app.glyph.state.collectAsState()
            val tracks by app.library.tracks.collectAsState()
            val serviceStatus by LiveVisualizerService.status.collectAsState()
            val toolkit = remember { ToolkitController(applicationContext) }

            DisposableEffect(Unit) {
                onDispose { toolkit.release() }
            }

            GlyphStudioTheme(mode = settings.themeMode) {
                GlyphStudioShell(
                    settings = settings,
                    glyphState = glyphState,
                    tracks = tracks,
                    serviceStatus = serviceStatus,
                    toolkit = toolkit,
                    incomingAudioUri = incomingAudioUri.value,
                    triggerSystemLive = triggerSystemLive.value,
                    openVisualizer = openVisualizer.value,
                    requestedWaveMode = requestedWaveMode.value,
                    onIncomingConsumed = { incomingAudioUri.value = null },
                    onTriggerSystemConsumed = { triggerSystemLive.value = false },
                    onOpenVisualizerConsumed = { openVisualizer.value = false },
                    onRequestedWaveModeConsumed = { requestedWaveMode.value = null },
                    onUpdateSettings = { app.settings.update(it) }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_TRIGGER_SYSTEM_LIVE, false)) {
            triggerSystemLive.value = true
            intent.removeExtra(EXTRA_TRIGGER_SYSTEM_LIVE)
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_VISUALIZER, false)) {
            openVisualizer.value = true
            intent.removeExtra(EXTRA_OPEN_VISUALIZER)
        }
        intent.getStringExtra(EXTRA_WAVE_MODE)?.let { raw ->
            runCatching { WaveDisplayMode.valueOf(raw) }.getOrNull()?.let {
                requestedWaveMode.value = it
            }
            intent.removeExtra(EXTRA_WAVE_MODE)
        }
        when (intent.action) {
            Intent.ACTION_VIEW -> intent.data?.let { incomingAudioUri.value = it }
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                uri?.let { incomingAudioUri.value = it }
            }
        }
    }

    companion object {
        const val EXTRA_TRIGGER_SYSTEM_LIVE = "extra_trigger_system_live"
        const val EXTRA_OPEN_VISUALIZER = "extra_open_visualizer"
        const val EXTRA_WAVE_MODE = "extra_wave_mode"
    }
}

@Composable
private fun GlyphStudioShell(
    settings: com.delip.glyphstudio.data.AppSettings,
    glyphState: com.delip.glyphstudio.glyph.GlyphFrameState,
    tracks: List<com.delip.glyphstudio.data.GlyphTrack>,
    serviceStatus: com.delip.glyphstudio.service.LiveServiceStatus,
    toolkit: ToolkitController,
    incomingAudioUri: Uri?,
    triggerSystemLive: Boolean,
    openVisualizer: Boolean,
    requestedWaveMode: WaveDisplayMode?,
    onIncomingConsumed: () -> Unit,
    onTriggerSystemConsumed: () -> Unit,
    onOpenVisualizerConsumed: () -> Unit,
    onRequestedWaveModeConsumed: () -> Unit,
    onUpdateSettings: ((com.delip.glyphstudio.data.AppSettings) -> com.delip.glyphstudio.data.AppSettings) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalGlyphPalette.current
    var activeTab by remember { mutableStateOf(AppTab.LIVE) }
    var isWaveFullscreen by remember { mutableStateOf(false) }

    // Manage immersive system bars + keep-screen-on during Fullscreen Wave Monitor
    DisposableEffect(isWaveFullscreen) {
        val window = (context as? Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (isWaveFullscreen) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (isWaveFullscreen && window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                WindowCompat.getInsetsController(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val contactsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) LiveVisualizerService.start(context, AudioSourceMode.MIC)
    }

    val projectionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            MediaProjectionHolder.resultCode = res.resultCode
            MediaProjectionHolder.resultData = res.data
            LiveVisualizerService.start(context, AudioSourceMode.SYSTEM)
        }
    }

    fun requestSystemLive() {
        val mpm = context.getSystemService(MediaProjectionManager::class.java)
        projectionLauncher.launch(mpm.createScreenCaptureIntent())
    }

    fun toggleLive() {
        if (serviceStatus.running) {
            LiveVisualizerService.stop(context)
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (settings.audioSource == AudioSourceMode.MIC) {
            val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (hasMic) LiveVisualizerService.start(context, AudioSourceMode.MIC)
            else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            requestSystemLive()
        }
    }

    LaunchedEffect(incomingAudioUri) {
        if (incomingAudioUri != null) activeTab = AppTab.STUDIO
    }

    LaunchedEffect(triggerSystemLive) {
        if (triggerSystemLive) {
            onTriggerSystemConsumed()
            activeTab = AppTab.LIVE
            onUpdateSettings { it.copy(audioSource = AudioSourceMode.SYSTEM) }
            requestSystemLive()
        }
    }

    LaunchedEffect(openVisualizer) {
        if (openVisualizer) {
            onOpenVisualizerConsumed()
            activeTab = AppTab.WAVE
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .then(if (isWaveFullscreen) Modifier else Modifier.statusBarsPadding())
    ) {
        when (activeTab) {
            AppTab.LIVE -> LiveScreen(
                settings = settings,
                glyphState = glyphState,
                serviceStatus = serviceStatus,
                onSelectSource = { mode ->
                    onUpdateSettings { it.copy(audioSource = mode) }
                },
                onUpdateSettings = onUpdateSettings,
                onToggleLive = { toggleLive() }
            )
            AppTab.WAVE -> VisualizerScreen(
                settings = settings,
                serviceStatus = serviceStatus,
                requestedMode = requestedWaveMode,
                onRequestedModeConsumed = onRequestedWaveModeConsumed,
                onFullscreenChange = { isWaveFullscreen = it },
                onSelectSource = { mode ->
                    onUpdateSettings { it.copy(audioSource = mode) }
                },
                onToggleLive = { toggleLive() }
            )
            AppTab.STUDIO -> StudioScreen(
                settings = settings,
                glyphState = glyphState,
                incomingAudioUri = incomingAudioUri,
                onIncomingConsumed = onIncomingConsumed,
                onTrackSaved = { activeTab = AppTab.LIBRARY }
            )
            AppTab.LIBRARY -> LibraryScreen(
                tracks = tracks,
                settings = settings,
                onRequestContactsPermission = {
                    contactsLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS))
                }
            )
            AppTab.TOOLS -> ToolsScreen(toolkit = toolkit)
            AppTab.SETTINGS -> SettingsScreen(
                settings = settings,
                glyphState = glyphState,
                onUpdateSettings = onUpdateSettings
            )
        }

        // Subtle bottom fade scrim so scrolled cards never ghost behind the nav pill
        if (!isWaveFullscreen) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, palette.background.copy(alpha = 0.92f), palette.background)
                        )
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(palette.surface1)
                    .border(1.dp, palette.borderStrong, CircleShape)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppTab.entries.forEach { tab ->
                    val selected = activeTab == tab
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(if (selected) palette.surface2 else palette.surface1)
                            .clickable { activeTab = tab }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Box {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = if (selected) palette.textPrimary else palette.textMuted,
                                modifier = Modifier.size(20.dp)
                            )
                            if (tab == AppTab.LIVE && serviceStatus.running) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(NothingRed)
                                )
                            }
                        }
                        Text(
                            text = tab.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) palette.textPrimary else palette.textMuted,
                            maxLines = 1
                        )
                    }
                }
            }
        }
        }
    }
}
