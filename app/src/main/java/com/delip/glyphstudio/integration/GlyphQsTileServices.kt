package com.delip.glyphstudio.integration

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import com.delip.glyphstudio.GlyphStudioApp
import com.delip.glyphstudio.data.AudioSourceMode
import com.delip.glyphstudio.service.LiveVisualizerService
import com.delip.glyphstudio.ui.MainActivity

object GlyphQsTileHelper {
    fun requestAllUpdates(context: Context) {
        runCatching {
            TileService.requestListeningState(context, ComponentName(context, GlyphLiveTileService::class.java))
            TileService.requestListeningState(context, ComponentName(context, GlyphMicTileService::class.java))
        }
    }
}

class GlyphLiveTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        syncTile()
    }

    override fun onClick() {
        super.onClick()
        val status = LiveVisualizerService.status.value
        if (status.running && status.source == AudioSourceMode.SYSTEM) {
            LiveVisualizerService.stop(this)
        } else {
            // System audio requires fresh MediaProjection consent; open app to Live tab
            val intent = Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_TRIGGER_SYSTEM_LIVE, true)
            startActivityAndCollapse(
                android.app.PendingIntent.getActivity(
                    this, 10, intent,
                    android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
        }
        syncTile()
    }

    private fun syncTile() {
        val tile = qsTile ?: return
        val status = LiveVisualizerService.status.value
        val active = status.running && status.source == AudioSourceMode.SYSTEM
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = if (active) GlyphStudioApp.instance.settings.current.preset.shortLabel else "System"
        tile.updateTile()
    }
}

class GlyphMicTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        syncTile()
    }

    override fun onClick() {
        super.onClick()
        val status = LiveVisualizerService.status.value
        if (status.running && status.source == AudioSourceMode.MIC) {
            LiveVisualizerService.stop(this)
        } else {
            val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                LiveVisualizerService.start(this, AudioSourceMode.MIC)
            } else {
                val intent = Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                startActivityAndCollapse(
                    android.app.PendingIntent.getActivity(
                        this, 11, intent,
                        android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
                    )
                )
            }
        }
        syncTile()
    }

    private fun syncTile() {
        val tile = qsTile ?: return
        val status = LiveVisualizerService.status.value
        val active = status.running && status.source == AudioSourceMode.MIC
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = if (active) GlyphStudioApp.instance.settings.current.preset.shortLabel else "Mic"
        tile.updateTile()
    }
}
