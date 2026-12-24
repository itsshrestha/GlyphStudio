package com.delip.glyphstudio.ui.screens

import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.delip.glyphstudio.GlyphStudioApp
import com.delip.glyphstudio.audio.dsp.HapticPatternGenerator
import com.delip.glyphstudio.audio.export.AudioDecoder
import com.delip.glyphstudio.audio.export.DecodedAudio
import com.delip.glyphstudio.audio.export.OggCompositionExporter
import com.delip.glyphstudio.data.AppSettings
import com.delip.glyphstudio.data.GlyphTrack
import com.delip.glyphstudio.data.VisualizerPreset
import com.delip.glyphstudio.glyph.GlyphFrameState
import com.delip.glyphstudio.integration.RingtoneAssigner
import com.delip.glyphstudio.ui.components.NothingCard
import com.delip.glyphstudio.ui.components.NothingChip
import com.delip.glyphstudio.ui.components.NothingPillButton
import com.delip.glyphstudio.ui.components.NothingSlider
import com.delip.glyphstudio.ui.components.Phone4aPreviewCanvas
import com.delip.glyphstudio.ui.components.SectionLabel
import com.delip.glyphstudio.ui.components.SpacerH
import com.delip.glyphstudio.ui.components.WaveformTrimmer
import com.delip.glyphstudio.ui.components.formatMs
import com.delip.glyphstudio.ui.theme.LocalGlyphPalette
import com.delip.glyphstudio.ui.theme.NothingRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
fun StudioScreen(
    settings: AppSettings,
    glyphState: GlyphFrameState,
    incomingAudioUri: Uri?,
    onIncomingConsumed: () -> Unit,
    onTrackSaved: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalGlyphPalette.current
    val app = remember { GlyphStudioApp.instance }
    val haptics = remember { HapticPatternGenerator(context) }

    var decoded by remember { mutableStateOf<DecodedAudio?>(null) }
    var trackTitle by remember { mutableStateOf("") }
    var trimStartMs by remember { mutableLongStateOf(0L) }
    var trimEndMs by remember { mutableLongStateOf(15_000L) }
    var zoomLevel by remember { mutableIntStateOf(1) }
    var preset by remember { mutableStateOf(settings.preset) }
    var sensitivity by remember { mutableStateOf(settings.sensitivity) }
    var smoothness by remember { mutableStateOf(settings.smoothness) }
    var fadeEdges by remember { mutableStateOf(true) }
    var syncHaptics by remember { mutableStateOf(true) }
    var alsoExportToMediaStore by remember { mutableStateOf(true) }
    var asNotification by remember { mutableStateOf(false) }

    var busy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isPreviewing by remember { mutableStateOf(false) }
    var playheadMs by remember { mutableLongStateOf(0L) }

    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var previewJob by remember { mutableStateOf<Job?>(null) }

    fun stopPreview() {
        previewJob?.cancel()
        previewJob = null
        runCatching { previewPlayer?.stop() }
        runCatching { previewPlayer?.release() }
        previewPlayer = null
        isPreviewing = false
        app.glyph.turnOff()
    }

    fun loadUri(uri: Uri) {
        stopPreview()
        busy = true
        errorMessage = null
        statusMessage = "Decoding audio..."
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) { AudioDecoder.decodeToMonoPcm(context, uri) }
            }.onSuccess { audio ->
                decoded = audio
                trackTitle = audio.displayName.substringBeforeLast('.').take(40)
                trimStartMs = 0L
                trimEndMs = minOf(audio.durationMs, 15_000L)
                playheadMs = 0L
                zoomLevel = 1
                statusMessage = "Loaded ${formatMs(audio.durationMs)} @ ${audio.sampleRate} Hz"
            }.onFailure {
                errorMessage = "Could not decode file: ${it.message}"
                statusMessage = null
            }
            busy = false
        }
    }

    LaunchedEffect(incomingAudioUri) {
        if (incomingAudioUri != null) {
            loadUri(incomingAudioUri)
            onIncomingConsumed()
        }
    }

    DisposableEffect(Unit) {
        onDispose { stopPreview() }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) loadUri(uri)
    }

    fun startPreview() {
        val audio = decoded ?: return
        stopPreview()
        busy = true
        statusMessage = "Generating preview..."
        previewJob = scope.launch {
            val (trimmed, frames, hapticEvents, tempWav) = withContext(Dispatchers.Default) {
                val slice = AudioDecoder.trimAndFade(audio.monoPcm, audio.sampleRate, trimStartMs, trimEndMs, fadeEdges)
                val (fr, hap) = HapticPatternGenerator.generateFromPcm(slice, audio.sampleRate, preset, sensitivity, smoothness)
                val wav = File(context.cacheDir, "studio_preview.wav")
                AudioDecoder.writeWavMono16(wav, slice, audio.sampleRate)
                QuadPreview(slice, fr, hap, wav)
            }
            busy = false
            if (trimmed.isEmpty()) return@launch
            statusMessage = "Previewing ${frames.size} frames @ 60 FPS"
            isPreviewing = true
            val mp = MediaPlayer().apply {
                setDataSource(tempWav.absolutePath)
                prepare()
                start()
            }
            previewPlayer = mp
            var nextHapticIdx = 0
            while (isActive && mp.isPlaying) {
                val posMs = mp.currentPosition.toLong()
                playheadMs = trimStartMs + posMs
                val frameIdx = ((posMs * 60.0) / 1000.0).toInt().coerceIn(0, (frames.size - 1).coerceAtLeast(0))
                if (frames.isNotEmpty()) {
                    app.glyph.applyRawFrame(
                        frames[frameIdx],
                        brightnessCap = settings.brightnessCap,
                        useRedHardwareChannel = settings.useRedHardwareChannel
                    )
                }
                if (syncHaptics && nextHapticIdx < hapticEvents.size && posMs >= hapticEvents[nextHapticIdx].timeMs) {
                    haptics.triggerBeat(hapticEvents[nextHapticIdx].strength, settings.hapticsStrength)
                    nextHapticIdx++
                }
                delay(16L)
            }
            stopPreview()
        }
    }

    fun generateAndSave() {
        val audio = decoded ?: return
        stopPreview()
        busy = true
        errorMessage = null
        statusMessage = "Rendering frames & encoding OGG..."
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val id = UUID.randomUUID().toString()
                    val title = trackTitle.trim().ifBlank { "Glyph_${System.currentTimeMillis() % 10000}" }
                    val slice = AudioDecoder.trimAndFade(audio.monoPcm, audio.sampleRate, trimStartMs, trimEndMs, fadeEdges)
                    val (frames, hapticEvents) = HapticPatternGenerator.generateFromPcm(
                        slice, audio.sampleRate, preset, sensitivity, smoothness
                    )

                    val wavName = "$id.wav"
                    val oggName = "$id.ogg"
                    val framesName = "$id.frames"
                    val hapticsName = "$id.haptics.json"

                    val wavFile = app.library.fileFor(wavName)
                    val oggFile = app.library.fileFor(oggName)
                    AudioDecoder.writeWavMono16(wavFile, slice, audio.sampleRate)
                    app.library.saveFramesBinary(framesName, frames)
                    app.library.saveHapticsJson(hapticsName, hapticEvents)

                    val oggRes = OggCompositionExporter.exportOggWithGlyphTags(wavFile, oggFile, title, frames)
                    val savedOggName = if (oggRes.isSuccess) oggName else null

                    // 6-bar summary thumbnail from frame averages
                    val avgBars = List(6) { z ->
                        if (frames.isEmpty()) 0f
                        else frames.map { (it.getOrNull(z) ?: 0) / 4095f }.average().toFloat()
                    }

                    if (alsoExportToMediaStore) {
                        val exportFile = if (oggRes.isSuccess) oggFile else wavFile
                        RingtoneAssigner.exportToMediaStore(context, exportFile, title, asNotification)
                    }

                    val track = GlyphTrack(
                        id = id,
                        title = title,
                        sourceName = audio.displayName,
                        durationMs = ((slice.size.toDouble() / audio.sampleRate) * 1000.0).toLong(),
                        trimStartMs = trimStartMs,
                        trimEndMs = trimEndMs,
                        presetName = preset.label,
                        frameCount = frames.size,
                        previewBars = avgBars,
                        wavFileName = wavName,
                        oggFileName = savedOggName,
                        framesFileName = framesName,
                        hapticsFileName = hapticsName,
                        hapticsEnabled = syncHaptics,
                        createdAt = System.currentTimeMillis()
                    )
                    app.library.addTrack(track)
                    savedOggName != null
                }
            }
            busy = false
            result.onSuccess { hadOgg ->
                statusMessage = if (hadOgg) {
                    "Saved OGG + Glyph metadata to Library" + if (alsoExportToMediaStore) " & storage!" else "!"
                } else {
                    "Saved to Library (WAV fallback — check logcat for FFmpeg OGG status)."
                }
                onTrackSaved()
            }.onFailure {
                errorMessage = "Export failed: ${it.message}"
                statusMessage = null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 14.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "STUDIO",
            style = MaterialTheme.typography.displaySmall,
            color = palette.textPrimary
        )
        Text(
            text = "AUDIO → 60 FPS GLYPH RINGTONE (.OGG)",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary
        )

        if (busy) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = palette.textPrimary,
                trackColor = palette.surface2
            )
        }

        statusMessage?.let {
            Text(text = it, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        }
        errorMessage?.let {
            Text(text = it, style = MaterialTheme.typography.bodySmall, color = NothingRed)
        }

        NothingPillButton(
            text = if (decoded == null) "IMPORT AUDIO FILE (MP3 / M4A / WAV)" else "CHANGE AUDIO FILE",
            onClick = { picker.launch(arrayOf("audio/*")) },
            primary = decoded == null,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        )

        val audio = decoded
        if (audio != null) {
            // Compact preview + track title
            NothingCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Phone4aPreviewCanvas(
                        zones = glyphState.zones,
                        redLed = glyphState.redLed,
                        showZoneLabels = false,
                        compact = true
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionLabel("Track Title")
                        OutlinedTextField(
                            value = trackTitle,
                            onValueChange = { trackTitle = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = palette.textPrimary,
                                unfocusedBorderColor = palette.borderStrong,
                                focusedTextColor = palette.textPrimary,
                                unfocusedTextColor = palette.textPrimary,
                                cursorColor = palette.accentRed
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "${audio.sampleRate} Hz · ${formatMs(audio.durationMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                    }
                }
            }

            // Waveform trimmer + zoom + quick lengths
            NothingCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionLabel("Trim Waveform", modifier = Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 2, 4, 8).forEach { z ->
                            NothingChip(
                                label = "${z}x",
                                selected = zoomLevel == z,
                                onClick = { zoomLevel = z }
                            )
                        }
                    }
                }
                SpacerH(10.dp)
                WaveformTrimmer(
                    peaks = audio.waveformPeaks,
                    durationMs = audio.durationMs,
                    trimStartMs = trimStartMs,
                    trimEndMs = trimEndMs,
                    playheadMs = playheadMs,
                    zoomLevel = zoomLevel,
                    onTrimChange = { s, e ->
                        trimStartMs = s
                        trimEndMs = e
                    }
                )
                SpacerH(10.dp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("3s" to 3_000L, "10s" to 10_000L, "15s" to 15_000L, "30s" to 30_000L, "Full" to audio.durationMs).forEach { (lbl, len) ->
                        NothingChip(
                            label = lbl,
                            selected = (trimEndMs - trimStartMs) == minOf(len, audio.durationMs - trimStartMs),
                            onClick = { trimEndMs = (trimStartMs + len).coerceAtMost(audio.durationMs) }
                        )
                    }
                }
            }

            // Preset + tuning
            NothingCard {
                SectionLabel("Preset", trailing = preset.shortLabel.uppercase())
                SpacerH(8.dp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VisualizerPreset.entries.forEach { p ->
                        NothingChip(label = p.shortLabel, selected = preset == p, onClick = { preset = p })
                    }
                }
                SpacerH(10.dp)
                NothingSlider("Sensitivity", sensitivity, { sensitivity = it }, valueRange = 0.1f..1f)
                NothingSlider("Smoothness", smoothness, { smoothness = it }, valueRange = 0f..0.92f)
                SpacerH(8.dp)
                ToggleRow("Fade In / Out (200ms)", "Smooth audio edges", fadeEdges) { fadeEdges = it }
                SpacerH(8.dp)
                ToggleRow("Generate Synced Haptics", "Beat-matched vibration pulses", syncHaptics, accent = true) { syncHaptics = it }
                SpacerH(8.dp)
                ToggleRow(
                    title = if (asNotification) "Save as Notification" else "Save as Ringtone",
                    subtitle = if (asNotification) "Exports to Notifications/" else "Exports to Ringtones/Compositions/",
                    checked = asNotification
                ) { asNotification = it }
                SpacerH(8.dp)
                ToggleRow("Also Export to Phone Storage", "Visible in Android ringtone pickers", alsoExportToMediaStore) { alsoExportToMediaStore = it }
            }

            // Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NothingPillButton(
                    text = if (isPreviewing) "■ STOP" else "▶ PREVIEW",
                    onClick = { if (isPreviewing) stopPreview() else startPreview() },
                    primary = false,
                    activeRed = isPreviewing,
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                )
                NothingPillButton(
                    text = "EXPORT .OGG",
                    onClick = { generateAndSave() },
                    primary = true,
                    enabled = !busy,
                    modifier = Modifier.weight(1.2f)
                )
            }
        } else {
            NothingCard {
                Text(
                    text = "Import any MP3, M4A, WAV, or FLAC track (or share directly into Glyph Studio from your files app). Trim with surgical zoom, preview lights & haptics live on your Phone (4a), and export a 60 FPS .ogg composition.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary
                )
            }
        }
    }
}

private data class QuadPreview(
    val pcm: FloatArray,
    val frames: List<IntArray>,
    val haptics: List<com.delip.glyphstudio.data.HapticEvent>,
    val wav: File
)
