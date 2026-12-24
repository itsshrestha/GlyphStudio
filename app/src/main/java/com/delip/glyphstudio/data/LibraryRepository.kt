package com.delip.glyphstudio.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

class LibraryRepository(private val context: Context) {
    private val indexFile = File(context.filesDir, "library.json")
    val tracksDir = File(context.filesDir, "tracks").apply { mkdirs() }

    private val _tracks = MutableStateFlow(loadTracks())
    val tracks: StateFlow<List<GlyphTrack>> = _tracks.asStateFlow()

    @Synchronized
    fun addTrack(track: GlyphTrack) {
        val updated = listOf(track) + _tracks.value.filterNot { it.id == track.id }
        saveTracks(updated)
    }

    @Synchronized
    fun updateTrack(id: String, transform: (GlyphTrack) -> GlyphTrack) {
        val updated = _tracks.value.map { if (it.id == id) transform(it) else it }
        saveTracks(updated)
    }

    @Synchronized
    fun deleteTrack(track: GlyphTrack) {
        fileFor(track.wavFileName).delete()
        track.oggFileName?.let { fileFor(it).delete() }
        fileFor(track.framesFileName).delete()
        track.hapticsFileName?.let { fileFor(it).delete() }
        saveTracks(_tracks.value.filterNot { it.id == track.id })
    }

    fun fileFor(fileName: String): File = File(tracksDir, fileName)

    fun saveFramesBinary(fileName: String, frames: List<IntArray>) {
        val file = fileFor(fileName)
        DataOutputStream(file.outputStream().buffered()).use { out ->
            out.writeInt(frames.size)
            val cols = frames.firstOrNull()?.size ?: 7
            out.writeInt(cols)
            for (row in frames) {
                for (c in 0 until cols) {
                    out.writeShort(if (c < row.size) row[c].coerceIn(0, 4095) else 0)
                }
            }
        }
    }

    fun loadFramesBinary(fileName: String): List<IntArray> {
        val file = fileFor(fileName)
        if (!file.exists()) return emptyList()
        return runCatching {
            DataInputStream(file.inputStream().buffered()).use { inp ->
                val count = inp.readInt()
                val cols = inp.readInt()
                List(count) {
                    IntArray(cols) { inp.readUnsignedShort() }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveHapticsJson(fileName: String, events: List<HapticEvent>) {
        val arr = JSONArray()
        for (e in events) {
            arr.put(JSONObject().put("t", e.timeMs).put("s", e.strength.toDouble()))
        }
        fileFor(fileName).writeText(arr.toString())
    }

    fun loadHapticsJson(fileName: String): List<HapticEvent> {
        val file = fileFor(fileName)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                HapticEvent(o.getLong("t"), o.getDouble("s").toFloat())
            }
        }.getOrDefault(emptyList())
    }

    private fun saveTracks(list: List<GlyphTrack>) {
        _tracks.value = list
        val arr = JSONArray()
        for (t in list) {
            val bars = JSONArray().apply { t.previewBars.forEach { put(it.toDouble()) } }
            arr.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("title", t.title)
                    put("sourceName", t.sourceName)
                    put("durationMs", t.durationMs)
                    put("trimStartMs", t.trimStartMs)
                    put("trimEndMs", t.trimEndMs)
                    put("presetName", t.presetName)
                    put("frameCount", t.frameCount)
                    put("previewBars", bars)
                    put("wavFileName", t.wavFileName)
                    put("oggFileName", t.oggFileName ?: JSONObject.NULL)
                    put("framesFileName", t.framesFileName)
                    put("hapticsFileName", t.hapticsFileName ?: JSONObject.NULL)
                    put("hapticsEnabled", t.hapticsEnabled)
                    put("createdAt", t.createdAt)
                    put("isDefaultRingtone", t.isDefaultRingtone)
                    put("isDefaultNotification", t.isDefaultNotification)
                    put("assignedContactName", t.assignedContactName ?: JSONObject.NULL)
                }
            )
        }
        indexFile.writeText(arr.toString())
    }

    private fun loadTracks(): List<GlyphTrack> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(indexFile.readText())
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                val barsArr = o.optJSONArray("previewBars")
                val bars = if (barsArr != null) {
                    List(barsArr.length()) { idx -> barsArr.optDouble(idx, 0.0).toFloat() }
                } else {
                    List(6) { 0f }
                }
                GlyphTrack(
                    id = o.getString("id"),
                    title = o.getString("title"),
                    sourceName = o.optString("sourceName", ""),
                    durationMs = o.getLong("durationMs"),
                    trimStartMs = o.optLong("trimStartMs", 0L),
                    trimEndMs = o.optLong("trimEndMs", o.getLong("durationMs")),
                    presetName = o.optString("presetName", VisualizerPreset.EQ_BARS.label),
                    frameCount = o.optInt("frameCount", 0),
                    previewBars = bars,
                    wavFileName = o.getString("wavFileName"),
                    oggFileName = o.optString("oggFileName").takeIf { it.isNotBlank() && it != "null" },
                    framesFileName = o.getString("framesFileName"),
                    hapticsFileName = o.optString("hapticsFileName").takeIf { it.isNotBlank() && it != "null" },
                    hapticsEnabled = o.optBoolean("hapticsEnabled", false),
                    createdAt = o.optLong("createdAt", 0L),
                    isDefaultRingtone = o.optBoolean("isDefaultRingtone", false),
                    isDefaultNotification = o.optBoolean("isDefaultNotification", false),
                    assignedContactName = o.optString("assignedContactName").takeIf { it.isNotBlank() && it != "null" }
                )
            }
        }.getOrDefault(emptyList())
    }
}
