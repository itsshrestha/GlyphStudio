package com.delip.glyphstudio.ui.screens

import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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
import com.delip.glyphstudio.data.AppSettings
import com.delip.glyphstudio.data.GlyphTrack
import com.delip.glyphstudio.integration.RingtoneAssigner
import com.delip.glyphstudio.ui.components.MiniGlyphBars
import com.delip.glyphstudio.ui.components.NothingCard
import com.delip.glyphstudio.ui.components.NothingChip
import com.delip.glyphstudio.ui.components.SpacerH
import com.delip.glyphstudio.ui.components.formatMs
import com.delip.glyphstudio.ui.theme.LocalGlyphPalette
import com.delip.glyphstudio.ui.theme.NothingRed
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    tracks: List<GlyphTrack>,
    settings: AppSettings,
    onRequestContactsPermission: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalGlyphPalette.current
    val app = remember { GlyphStudioApp.instance }
    val haptics = remember { HapticPatternGenerator(context) }

    var playingTrackId by remember { mutableStateOf<String?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playJob by remember { mutableStateOf<Job?>(null) }
    var pendingContactTrack by remember { mutableStateOf<GlyphTrack?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }

    fun stopPlayback() {
        playJob?.cancel()
        playJob = null
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        playingTrackId = null
        app.glyph.turnOff()
    }

    DisposableEffect(Unit) {
        onDispose { stopPlayback() }
    }

    val contactPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val contactUri: Uri? = res.data?.data
        val track = pendingContactTrack
        pendingContactTrack = null
        if (contactUri != null && track != null) {
            val file = track.oggFileName?.let { app.library.fileFor(it) }?.takeIf { it.exists() }
                ?: app.library.fileFor(track.wavFileName)
            RingtoneAssigner.exportToMediaStore(context, file, track.title, asNotification = false)
                .onSuccess { toneUri ->
                    RingtoneAssigner.assignToContact(context, contactUri, toneUri)
                        .onSuccess { name ->
                            app.library.updateTrack(track.id) { it.copy(assignedContactName = name) }
                            feedback = "Assigned \"${track.title}\" to $name"
                        }
                        .onFailure { feedback = "Contact assign failed (grant Contacts permission)" }
                }
                .onFailure { feedback = "Export failed: ${it.message}" }
        }
    }

    fun playTrack(track: GlyphTrack) {
        if (playingTrackId == track.id) {
            stopPlayback()
            return
        }
        stopPlayback()
        val wavFile = app.library.fileFor(track.wavFileName)
        if (!wavFile.exists()) {
            feedback = "Audio file missing."
            return
        }
        val frames = app.library.loadFramesBinary(track.framesFileName)
        val hapEvents = track.hapticsFileName?.let { app.library.loadHapticsJson(it) } ?: emptyList()

        playingTrackId = track.id
        playJob = scope.launch {
            val mp = runCatching {
                MediaPlayer().apply {
                    setDataSource(wavFile.absolutePath)
                    prepare()
                    start()
                }
            }.getOrNull() ?: run {
                feedback = "Playback error."
                stopPlayback()
                return@launch
            }
            player = mp
            var hapIdx = 0
            while (isActive && mp.isPlaying) {
                val posMs = mp.currentPosition.toLong()
                if (frames.isNotEmpty()) {
                    val idx = ((posMs * 60.0) / 1000.0).toInt().coerceIn(0, frames.lastIndex)
                    app.glyph.applyRawFrame(
                        frames[idx],
                        brightnessCap = settings.brightnessCap,
                        useRedHardwareChannel = settings.useRedHardwareChannel
                    )
                }
                if (track.hapticsEnabled && hapIdx < hapEvents.size && posMs >= hapEvents[hapIdx].timeMs) {
                    haptics.triggerBeat(hapEvents[hapIdx].strength, settings.hapticsStrength)
                    hapIdx++
                }
                delay(16L)
            }
            stopPlayback()
        }
    }

    fun setDefault(track: GlyphTrack, asNotification: Boolean) {
        if (!Settings.System.canWrite(context)) {
            val i = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
            context.startActivity(i)
            feedback = "Enable \"Modify system settings\", then tap again."
            return
        }
        val file = track.oggFileName?.let { app.library.fileFor(it) }?.takeIf { it.exists() }
            ?: app.library.fileFor(track.wavFileName)
        RingtoneAssigner.exportToMediaStore(context, file, track.title, asNotification)
            .onSuccess { uri ->
                RingtoneAssigner.setAsDefault(context, uri, asNotification)
                    .onSuccess {
                        app.library.updateTrack(track.id) {
                            if (asNotification) it.copy(isDefaultNotification = true) else it.copy(isDefaultRingtone = true)
                        }
                        feedback = "Set as default ${if (asNotification) "notification" else "ringtone"}!"
                    }
                    .onFailure { feedback = "Failed: ${it.message}" }
            }
            .onFailure { feedback = "Export failed: ${it.message}" }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp)
            .padding(top = 14.dp)
    ) {
        Text(text = "LIBRARY", style = MaterialTheme.typography.displaySmall, color = palette.textPrimary)
        Text(
            text = "${tracks.size} SAVED COMPOSITION${if (tracks.size == 1) "" else "S"}",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary
        )
        feedback?.let {
            SpacerH(8.dp)
            Text(text = it, style = MaterialTheme.typography.bodySmall, color = palette.accentRed)
        }
        SpacerH(14.dp)

        if (tracks.isEmpty()) {
            NothingCard {
                Text(
                    text = "No compositions yet. Head to the Studio tab to import a song, trim it, and generate your first Glyph ringtone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 104.dp)
            ) {
                items(tracks, key = { it.id }) { track ->
                    val isPlaying = playingTrackId == track.id
                    NothingCard(borderColor = if (isPlaying) palette.textPrimary else palette.borderStrong) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MiniGlyphBars(bars = track.previewBars, height = 38.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.textPrimary,
                                    maxLines = 1
                                )
                                Text(
                                    text = "${formatMs(track.durationMs)} · ${track.presetName.uppercase()} · ${if (track.oggFileName != null) "OGG" else "WAV"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textSecondary
                                )
                                track.assignedContactName?.let {
                                    Text(
                                        text = "CONTACT: $it",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.accentRed
                                    )
                                }
                            }
                            NothingChip(
                                label = if (isPlaying) "■" else "▶",
                                selected = isPlaying,
                                onClick = { playTrack(track) }
                            )
                        }
                        SpacerH(10.dp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            NothingChip("Ringtone", track.isDefaultRingtone, onClick = { setDefault(track, false) })
                            NothingChip("Notify", track.isDefaultNotification, onClick = { setDefault(track, true) })
                            NothingChip("Contact", track.assignedContactName != null, onClick = {
                                onRequestContactsPermission()
                                pendingContactTrack = track
                                contactPicker.launch(Intent(Intent.ACTION_PICK, ContactsContract.Contacts.CONTENT_URI))
                            })
                        }
                        SpacerH(6.dp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            NothingChip("Share", false, onClick = {
                                val f = track.oggFileName?.let { app.library.fileFor(it) }?.takeIf { it.exists() }
                                    ?: app.library.fileFor(track.wavFileName)
                                RingtoneAssigner.shareFile(context, f, track.title)
                            })
                            NothingChip("Delete", false, dotColor = NothingRed, onClick = {
                                if (isPlaying) stopPlayback()
                                app.library.deleteTrack(track)
                            })
                        }
                    }
                }
            }
        }
    }
}
