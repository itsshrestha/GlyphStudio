package com.delip.glyphstudio.integration

import android.Manifest
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RectF
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.delip.glyphstudio.GlyphStudioApp
import com.delip.glyphstudio.R
import com.delip.glyphstudio.audio.dsp.WaveSnapshot
import com.delip.glyphstudio.audio.dsp.WaveTelemetryBus
import com.delip.glyphstudio.data.AudioSourceMode
import com.delip.glyphstudio.data.VisualizerPreset
import com.delip.glyphstudio.data.WaveDisplayMode
import com.delip.glyphstudio.data.WidgetStyle
import com.delip.glyphstudio.service.LiveVisualizerService
import com.delip.glyphstudio.ui.MainActivity
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

object GlyphWidgetActions {
    const val TOGGLE_LIVE = "com.delip.glyphstudio.ACTION_WIDGET_TOGGLE_LIVE"
    const val TOGGLE_MIC = "com.delip.glyphstudio.ACTION_WIDGET_TOGGLE_MIC"
    const val TOGGLE_TORCH = "com.delip.glyphstudio.ACTION_WIDGET_TOGGLE_TORCH"
    const val BATTERY_PEEK = "com.delip.glyphstudio.ACTION_WIDGET_BATTERY_PEEK"
    const val ROLL_DICE = "com.delip.glyphstudio.ACTION_WIDGET_ROLL_DICE"
    const val ALL_OFF = "com.delip.glyphstudio.ACTION_WIDGET_ALL_OFF"
    const val NEXT_PRESET = "com.delip.glyphstudio.ACTION_WIDGET_NEXT_PRESET"
    const val CYCLE_WAVE_MODE = "com.delip.glyphstudio.ACTION_WIDGET_CYCLE_WAVE_MODE"
}

/**
 * Memory-cached, Binder-lean widget renderer:
 * - Static card/button Bitmaps are cached so they are never regenerated unnecessarily.
 * - Live waveform rendering reuses dedicated Bitmaps, Canvas, Paint, and Path objects
 *   (zero per-tick allocations) and uses compact dimensions (440×104) to stay far below
 *   Android's 1 MB Binder IPC transaction limit.
 */
object GlyphWidgetRenderer {
    private val NOTHING_RED = Color.rgb(215, 25, 33)
    private const val WAVE_W = 440
    private const val WAVE_H = 104

    // Card bitmap cache keyed by visual configuration
    private val cardCache = HashMap<String, Bitmap>(16)

    // Pre-allocated reusable buffers for live Wave & Scope widgets
    private val waveBitmap = Bitmap.createBitmap(WAVE_W, WAVE_H, Bitmap.Config.ARGB_8888)
    private val waveCanvas = Canvas(waveBitmap)
    private val scopeBitmap = Bitmap.createBitmap(WAVE_W, WAVE_H, Bitmap.Config.ARGB_8888)
    private val scopeCanvas = Canvas(scopeBitmap)

    private val gridPaint = Paint().apply { strokeWidth = 1f }
    private val baselinePaint = Paint().apply { strokeWidth = 1.4f }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 7f
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scopePath = Path()

    // Cached idle silhouettes so idle widgets still look sharp
    private val idleEcg = FloatArray(64) { i ->
        when (i) {
            16 -> -0.15f; 17 -> 0.88f; 18 -> -0.36f; 19 -> 0.06f; 21 -> 0.22f
            44 -> -0.16f; 45 -> 0.96f; 46 -> -0.38f; 47 -> 0.08f; 49 -> 0.24f
            else -> 0f
        }
    }
    private val idleEcgMask = BooleanArray(64) { i -> i in 16..18 || i in 44..46 }
    private val idleScope = FloatArray(96) { i ->
        val x = i.toFloat() / 95f
        val env = sin(x * Math.PI).toFloat()
        (sin(x * 18.0) * env * 0.55f).toFloat()
    }

    fun isDarkText(style: WidgetStyle, active: Boolean): Boolean = active || style == WidgetStyle.LIGHT_GLASS

    fun foregroundColor(style: WidgetStyle, active: Boolean): Int =
        if (isDarkText(style, active)) Color.BLACK else Color.WHITE

    fun secondaryColor(style: WidgetStyle): Int =
        if (style == WidgetStyle.LIGHT_GLASS) Color.argb(175, 0, 0, 0) else Color.argb(165, 255, 255, 255)

    @Synchronized
    fun makeCardBitmap(
        widthPx: Int,
        heightPx: Int,
        radiusPx: Float,
        style: WidgetStyle,
        opacity: Float,
        showDotGrid: Boolean,
        active: Boolean = false
    ): Bitmap {
        val alphaPct = (opacity.coerceIn(0.18f, 0.95f) * 100f).roundToInt()
        val key = "$widthPx:$heightPx:${radiusPx.roundToInt()}:${style.name}:$alphaPct:$showDotGrid:$active"
        cardCache[key]?.let { if (!it.isRecycled) return it }
        if (cardCache.size >= 24) cardCache.clear()

        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val rect = RectF(1.5f, 1.5f, widthPx - 1.5f, heightPx - 1.5f)
        val alpha = (opacity.coerceIn(0.18f, 0.95f) * 255f).roundToInt()

        val fillColor = when {
            active -> Color.argb(if (style == WidgetStyle.SOLID) 255 else maxOf(225, alpha), 255, 255, 255)
            style == WidgetStyle.SOLID -> Color.BLACK
            style == WidgetStyle.TRANSLUCENT -> Color.argb(alpha, 10, 10, 12)
            style == WidgetStyle.LIGHT_GLASS -> Color.argb(alpha, 244, 244, 248)
            else -> Color.BLACK
        }

        val borderColor = when {
            active -> NOTHING_RED
            style == WidgetStyle.SOLID -> Color.rgb(46, 46, 46)
            style == WidgetStyle.TRANSLUCENT -> Color.argb(95, 255, 255, 255)
            style == WidgetStyle.LIGHT_GLASS -> Color.argb(130, 255, 255, 255)
            else -> Color.rgb(46, 46, 46)
        }

        canvas.drawRoundRect(rect, radiusPx, radiusPx, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor })

        val clipPath = Path().apply { addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW) }
        if (!active && style != WidgetStyle.SOLID) {
            canvas.save()
            canvas.clipPath(clipPath)
            val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (style == WidgetStyle.TRANSLUCENT) Color.argb(24, 255, 255, 255)
                else Color.argb(44, 255, 255, 255)
            }
            canvas.drawRect(rect.left, rect.top, rect.right, rect.top + heightPx * 0.42f, sheen)
            canvas.restore()
        }

        if (showDotGrid && !active) {
            val dp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (style == WidgetStyle.LIGHT_GLASS) Color.argb(26, 0, 0, 0) else Color.argb(28, 255, 255, 255)
            }
            canvas.save()
            canvas.clipPath(clipPath)
            val step = 18f
            var y = step / 2f
            while (y < heightPx) {
                var x = step / 2f
                while (x < widthPx) {
                    canvas.drawCircle(x, y, 1.4f, dp)
                    x += step
                }
                y += step
            }
            canvas.restore()
        }

        canvas.drawRoundRect(rect, radiusPx, radiusPx, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderColor
            this.style = Paint.Style.STROKE
            strokeWidth = 2f
        })
        cardCache[key] = bmp
        return bmp
    }

    fun makePillButtonBitmap(
        widthPx: Int,
        heightPx: Int,
        style: WidgetStyle,
        active: Boolean,
        accentRed: Boolean = false
    ): Bitmap {
        val key = "pill:$widthPx:$heightPx:${style.name}:$active:$accentRed"
        cardCache[key]?.let { if (!it.isRecycled) return it }

        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val rect = RectF(1.5f, 1.5f, widthPx - 1.5f, heightPx - 1.5f)
        val r = 24f
        val fill = when {
            active && accentRed -> NOTHING_RED
            active -> if (style == WidgetStyle.LIGHT_GLASS) Color.BLACK else Color.WHITE
            style == WidgetStyle.SOLID -> Color.rgb(24, 24, 24)
            style == WidgetStyle.TRANSLUCENT -> Color.argb(85, 255, 255, 255)
            else -> Color.argb(72, 0, 0, 0)
        }
        val stroke = when {
            active && accentRed -> NOTHING_RED
            active -> fill
            style == WidgetStyle.LIGHT_GLASS -> Color.argb(70, 0, 0, 0)
            else -> Color.argb(65, 255, 255, 255)
        }
        canvas.drawRoundRect(rect, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill })
        canvas.drawRoundRect(rect, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = stroke
            this.style = Paint.Style.STROKE
            strokeWidth = 1.6f
        })
        cardCache[key] = bmp
        return bmp
    }

    fun makeMiniBarBitmap(
        widthPx: Int,
        heightPx: Int,
        preset: VisualizerPreset,
        active: Boolean,
        torchOn: Boolean,
        style: WidgetStyle
    ): Bitmap {
        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val levels = when {
            torchOn -> floatArrayOf(1f, 1f, 1f, 1f, 1f, 1f)
            else -> when (preset) {
                VisualizerPreset.EQ_BARS -> floatArrayOf(0.35f, 0.65f, 0.90f, 0.72f, 0.95f, 0.55f)
                VisualizerPreset.VU_METER -> floatArrayOf(0.15f, 0.35f, 0.75f, 1f, 1f, 1f)
                VisualizerPreset.CENTER_OUT -> floatArrayOf(0.25f, 0.65f, 1f, 1f, 0.65f, 0.25f)
                VisualizerPreset.BEAT_WAVE -> floatArrayOf(0.2f, 0.45f, 0.95f, 0.5f, 0.25f, 0.15f)
                VisualizerPreset.STROBE_DROP -> floatArrayOf(1f, 1f, 1f, 1f, 1f, 1f)
                VisualizerPreset.DUAL_SPLIT -> floatArrayOf(0.9f, 0.5f, 0.25f, 0.25f, 0.5f, 0.9f)
                VisualizerPreset.AMBIENT_BREATHE -> floatArrayOf(0.35f, 0.55f, 0.8f, 0.8f, 0.55f, 0.35f)
            }
        }
        val sq = (widthPx * 0.56f).coerceAtMost(heightPx / 8.5f)
        val gap = (heightPx - sq * 7f) / 6f
        val left = (widthPx - sq) / 2f
        val onBase = if (style == WidgetStyle.LIGHT_GLASS) Color.BLACK else Color.WHITE
        val offBase = if (style == WidgetStyle.LIGHT_GLASS) Color.argb(45, 0, 0, 0) else Color.argb(48, 255, 255, 255)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        for (i in 0 until 7) {
            val y = i * (sq + gap)
            val isRed = i == 6
            paint.color = when {
                isRed && active -> NOTHING_RED
                isRed -> Color.argb(110, 215, 25, 33)
                else -> {
                    val lvl = levels[i]
                    if (lvl > 0.22f) {
                        val a = ((0.30f + 0.70f * lvl) * (if (active || torchOn) 255 else 210)).roundToInt().coerceIn(40, 255)
                        Color.argb(a, Color.red(onBase), Color.green(onBase), Color.blue(onBase))
                    } else offBase
                }
            }
            canvas.drawRoundRect(RectF(left, y, left + sq, y + sq), sq * 0.2f, sq * 0.2f, paint)
        }
        return bmp
    }

    @Synchronized
    fun renderWaveModeBitmap(wave: WaveSnapshot, mode: WaveDisplayMode, style: WidgetStyle): Bitmap {
        waveCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        drawCalibrationGrid(waveCanvas, WAVE_W.toFloat(), WAVE_H.toFloat(), style, midRatio = if (mode == WaveDisplayMode.DUAL) 0.34f else 0.60f)

        val baseColor = if (style == WidgetStyle.LIGHT_GLASS) Color.BLACK else Color.WHITE
        when (mode) {
            WaveDisplayMode.ECG -> drawEcg(waveCanvas, WAVE_W.toFloat(), WAVE_H.toFloat(), wave, baseColor, midRatio = 0.60f, ampRatio = 0.48f)
            WaveDisplayMode.SCOPE -> drawScope(waveCanvas, WAVE_W.toFloat(), WAVE_H.toFloat(), wave, baseColor, midRatio = 0.50f, ampRatio = 0.42f)
            WaveDisplayMode.DUAL -> {
                drawEcg(waveCanvas, WAVE_W.toFloat(), WAVE_H.toFloat(), wave, baseColor, midRatio = 0.35f, ampRatio = 0.28f)
                drawScope(waveCanvas, WAVE_W.toFloat(), WAVE_H.toFloat(), wave, baseColor, midRatio = 0.77f, ampRatio = 0.19f)
            }
        }
        return waveBitmap
    }

    @Synchronized
    fun renderScopeOnlyBitmap(wave: WaveSnapshot, style: WidgetStyle): Bitmap {
        scopeCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        drawCalibrationGrid(scopeCanvas, WAVE_W.toFloat(), WAVE_H.toFloat(), style, midRatio = 0.50f)
        val baseColor = if (style == WidgetStyle.LIGHT_GLASS) Color.BLACK else Color.WHITE
        drawScope(scopeCanvas, WAVE_W.toFloat(), WAVE_H.toFloat(), wave, baseColor, midRatio = 0.50f, ampRatio = 0.44f)
        return scopeBitmap
    }

    private fun drawCalibrationGrid(canvas: Canvas, w: Float, h: Float, style: WidgetStyle, midRatio: Float) {
        gridPaint.color = if (style == WidgetStyle.LIGHT_GLASS) Color.argb(22, 0, 0, 0) else Color.argb(26, 255, 255, 255)
        var x = 0f
        while (x <= w) {
            canvas.drawLine(x, 0f, x, h, gridPaint); x += 28f
        }
        var y = 0f
        while (y <= h) {
            canvas.drawLine(0f, y, w, y, gridPaint); y += 26f
        }
        baselinePaint.color = if (style == WidgetStyle.LIGHT_GLASS) Color.argb(55, 0, 0, 0) else Color.argb(65, 255, 255, 255)
        canvas.drawLine(0f, h * midRatio, w, h * midRatio, baselinePaint)
    }

    private fun drawEcg(
        canvas: Canvas, w: Float, h: Float,
        wave: WaveSnapshot, baseColor: Int,
        midRatio: Float, ampRatio: Float
    ) {
        val midY = h * midRatio
        val amp = h * ampRatio
        val hasSignal = wave.ecg.any { abs(it) > 0.02f }
        val samples = if (hasSignal) wave.ecg else idleEcg
        val mask = if (hasSignal) wave.beatMask else idleEcgMask
        val dx = w / (samples.size - 1).coerceAtLeast(1)

        var lastY = midY
        for (i in 1 until samples.size) {
            val x0 = (i - 1) * dx
            val y0 = (midY - samples[i - 1] * amp).coerceIn(3f, h - 3f)
            val x1 = i * dx
            val y1 = (midY - samples[i] * amp).coerceIn(3f, h - 3f)
            lastY = y1
            val beatSeg = mask.getOrNull(i) == true || mask.getOrNull(i - 1) == true
            val alpha = ((0.28f + 0.72f * (i.toFloat() / samples.size)) * 255).roundToInt().coerceIn(50, 255)
            if (beatSeg) {
                glowPaint.color = Color.argb((alpha * 0.35f).roundToInt(), 215, 25, 33)
                canvas.drawLine(x0, y0, x1, y1, glowPaint)
                strokePaint.color = Color.argb(alpha, 215, 25, 33)
                strokePaint.strokeWidth = 3.4f
            } else {
                strokePaint.color = Color.argb(alpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                strokePaint.strokeWidth = 2.2f
            }
            canvas.drawLine(x0, y0, x1, y1, strokePaint)
        }
        dotPaint.color = if (wave.beatActive) NOTHING_RED else baseColor
        canvas.drawCircle(w - 3f, lastY, if (wave.beatActive) 4.8f else 3f, dotPaint)
    }

    private fun drawScope(
        canvas: Canvas, w: Float, h: Float,
        wave: WaveSnapshot, baseColor: Int,
        midRatio: Float, ampRatio: Float
    ) {
        val midY = h * midRatio
        val amp = h * ampRatio
        val hasSignal = wave.scope.any { abs(it) > 0.01f }
        val samples = if (hasSignal) wave.scope else idleScope
        val dx = w / (samples.size - 1).coerceAtLeast(1)

        scopePath.reset()
        scopePath.moveTo(0f, (midY - samples[0] * amp).coerceIn(3f, h - 3f))
        // Quadratic Bézier midpoint smoothing makes lower-FPS widget traces look fluid
        for (i in 1 until samples.size - 1) {
            val cx = i * dx
            val cy = (midY - samples[i] * amp).coerceIn(3f, h - 3f)
            val nx = (i + 1) * dx
            val ny = (midY - samples[i + 1] * amp).coerceIn(3f, h - 3f)
            scopePath.quadTo(cx, cy, (cx + nx) * 0.5f, (cy + ny) * 0.5f)
        }
        val endY = (midY - samples.last() * amp).coerceIn(3f, h - 3f)
        scopePath.lineTo(w, endY)

        if (wave.beatActive) {
            glowPaint.color = Color.argb(85, 215, 25, 33)
            canvas.drawPath(scopePath, glowPaint)
            strokePaint.color = NOTHING_RED
        } else {
            strokePaint.color = baseColor
        }
        strokePaint.strokeWidth = 2.6f
        canvas.drawPath(scopePath, strokePaint)
    }
}

object GlyphWidgetUpdater {
    fun updateAll(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        fun ids(cls: Class<*>) = mgr.getAppWidgetIds(ComponentName(context, cls))

        ids(GlyphLiveWidgetProvider::class.java).takeIf { it.isNotEmpty() }?.let {
            GlyphLiveWidgetProvider.render(context, mgr, it)
        }
        ids(GlyphMicWidgetProvider::class.java).takeIf { it.isNotEmpty() }?.let {
            GlyphMicWidgetProvider.render(context, mgr, it)
        }
        ids(GlyphTorchWidgetProvider::class.java).takeIf { it.isNotEmpty() }?.let {
            GlyphTorchWidgetProvider.render(context, mgr, it)
        }
        ids(GlyphStripWidgetProvider::class.java).takeIf { it.isNotEmpty() }?.let {
            GlyphStripWidgetProvider.render(context, mgr, it)
        }
        ids(GlyphPresetWidgetProvider::class.java).takeIf { it.isNotEmpty() }?.let {
            GlyphPresetWidgetProvider.render(context, mgr, it)
        }
        ids(GlyphDeckWidgetProvider::class.java).takeIf { it.isNotEmpty() }?.let {
            GlyphDeckWidgetProvider.render(context, mgr, it)
        }
        ids(GlyphWaveWidgetProvider::class.java).takeIf { it.isNotEmpty() }?.let {
            GlyphWaveWidgetProvider.render(context, mgr, it)
        }
        ids(GlyphScopeWidgetProvider::class.java).takeIf { it.isNotEmpty() }?.let {
            GlyphScopeWidgetProvider.render(context, mgr, it)
        }
    }

    /**
     * Ultra-lean live fast path: sends ONLY the updated waveform bitmap and telemetry readout
     * via partiallyUpdateAppWidget — never re-uploads backgrounds or button layouts!
     */
    fun updateLiveWaveWidgets(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        val waveIds = mgr.getAppWidgetIds(ComponentName(context, GlyphWaveWidgetProvider::class.java))
        if (waveIds.isNotEmpty()) GlyphWaveWidgetProvider.partialUpdate(context, mgr, waveIds)
        val scopeIds = mgr.getAppWidgetIds(ComponentName(context, GlyphScopeWidgetProvider::class.java))
        if (scopeIds.isNotEmpty()) GlyphScopeWidgetProvider.partialUpdate(context, mgr, scopeIds)
    }

    fun actionPendingIntent(context: Context, action: String, reqCode: Int): PendingIntent {
        val intent = Intent(context, GlyphWidgetActionReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            context, reqCode, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    fun openAppPendingIntent(
        context: Context,
        reqCode: Int,
        triggerSystemLive: Boolean = false,
        openVisualizer: Boolean = false,
        visualizerMode: WaveDisplayMode? = null
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (triggerSystemLive) intent.putExtra(MainActivity.EXTRA_TRIGGER_SYSTEM_LIVE, true)
        if (openVisualizer) intent.putExtra(MainActivity.EXTRA_OPEN_VISUALIZER, true)
        if (visualizerMode != null) intent.putExtra(MainActivity.EXTRA_WAVE_MODE, visualizerMode.name)
        return PendingIntent.getActivity(
            context, reqCode, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}

class GlyphWidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = GlyphStudioApp.instance
        when (intent.action) {
            GlyphWidgetActions.TOGGLE_LIVE -> {
                val status = LiveVisualizerService.status.value
                if (status.running && status.source == AudioSourceMode.SYSTEM) {
                    LiveVisualizerService.stop(context)
                } else {
                    context.startActivity(
                        Intent(context, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            .putExtra(MainActivity.EXTRA_TRIGGER_SYSTEM_LIVE, true)
                    )
                }
                GlyphWidgetUpdater.updateAll(context)
            }

            GlyphWidgetActions.TOGGLE_MIC -> {
                val status = LiveVisualizerService.status.value
                if (status.running && status.source == AudioSourceMode.MIC) {
                    LiveVisualizerService.stop(context)
                } else {
                    val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    if (hasMic) {
                        LiveVisualizerService.start(context, AudioSourceMode.MIC)
                    } else {
                        context.startActivity(
                            Intent(context, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        )
                    }
                }
                GlyphWidgetUpdater.updateAll(context)
            }

            GlyphWidgetActions.TOGGLE_TORCH -> {
                app.quick.toggleTorch { GlyphWidgetUpdater.updateAll(context) }
                GlyphWidgetUpdater.updateAll(context)
            }

            GlyphWidgetActions.BATTERY_PEEK -> {
                val pending = goAsync()
                app.quick.triggerBatteryPeek(durationMs = 3000L) {
                    GlyphWidgetUpdater.updateAll(context)
                    pending.finish()
                }
                GlyphWidgetUpdater.updateAll(context)
            }

            GlyphWidgetActions.ROLL_DICE -> {
                val pending = goAsync()
                app.quick.rollDice(
                    onFinished = {
                        GlyphWidgetUpdater.updateAll(context)
                        pending.finish()
                    }
                )
                GlyphWidgetUpdater.updateAll(context)
            }

            GlyphWidgetActions.ALL_OFF -> {
                app.quick.turnAllOff { GlyphWidgetUpdater.updateAll(context) }
                GlyphWidgetUpdater.updateAll(context)
            }

            GlyphWidgetActions.NEXT_PRESET -> {
                app.settings.cyclePreset()
                GlyphWidgetUpdater.updateAll(context)
                GlyphQsTileHelper.requestAllUpdates(context)
            }

            GlyphWidgetActions.CYCLE_WAVE_MODE -> {
                app.settings.cycleWaveWidgetMode()
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, GlyphWaveWidgetProvider::class.java))
                if (ids.isNotEmpty()) GlyphWaveWidgetProvider.render(context, mgr, ids)
            }
        }
    }
}

class GlyphLiveWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) = render(context, mgr, ids)
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == GlyphWidgetActions.TOGGLE_LIVE) GlyphWidgetActionReceiver().onReceive(context, intent)
    }

    companion object {
        fun render(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val cfg = GlyphStudioApp.instance.settings.current
            val st = LiveVisualizerService.status.value
            val active = st.running && st.source == AudioSourceMode.SYSTEM
            val bg = GlyphWidgetRenderer.makeCardBitmap(160, 160, 40f, cfg.widgetStyle, cfg.widgetOpacity, cfg.widgetShowDotGrid, active)
            val fg = GlyphWidgetRenderer.foregroundColor(cfg.widgetStyle, active)
            val pi = GlyphWidgetUpdater.actionPendingIntent(context, GlyphWidgetActions.TOGGLE_LIVE, 201)
            for (id in ids) {
                mgr.updateAppWidget(id, RemoteViews(context.packageName, R.layout.widget_glyph_live).apply {
                    setImageViewBitmap(R.id.widget_bg, bg)
                    setInt(R.id.widget_icon, "setColorFilter", fg)
                    setTextColor(R.id.widget_title, fg)
                    setViewVisibility(R.id.widget_dot, if (active) View.VISIBLE else View.INVISIBLE)
                    setOnClickPendingIntent(R.id.widget_root, pi)
                })
            }
        }
    }
}

class GlyphMicWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) = render(context, mgr, ids)
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == GlyphWidgetActions.TOGGLE_MIC) GlyphWidgetActionReceiver().onReceive(context, intent)
    }

    companion object {
        fun render(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val cfg = GlyphStudioApp.instance.settings.current
            val st = LiveVisualizerService.status.value
            val active = st.running && st.source == AudioSourceMode.MIC
            val bg = GlyphWidgetRenderer.makeCardBitmap(160, 160, 40f, cfg.widgetStyle, cfg.widgetOpacity, cfg.widgetShowDotGrid, active)
            val fg = GlyphWidgetRenderer.foregroundColor(cfg.widgetStyle, active)
            val pi = GlyphWidgetUpdater.actionPendingIntent(context, GlyphWidgetActions.TOGGLE_MIC, 202)
            for (id in ids) {
                mgr.updateAppWidget(id, RemoteViews(context.packageName, R.layout.widget_glyph_mic).apply {
                    setImageViewBitmap(R.id.widget_bg, bg)
                    setInt(R.id.widget_icon, "setColorFilter", fg)
                    setTextColor(R.id.widget_title, fg)
                    setViewVisibility(R.id.widget_dot, if (active) View.VISIBLE else View.INVISIBLE)
                    setOnClickPendingIntent(R.id.widget_root, pi)
                })
            }
        }
    }
}

class GlyphTorchWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) = render(context, mgr, ids)

    companion object {
        fun render(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val cfg = GlyphStudioApp.instance.settings.current
            val active = GlyphStudioApp.instance.quick.state.value.torchOn
            val bg = GlyphWidgetRenderer.makeCardBitmap(160, 160, 40f, cfg.widgetStyle, cfg.widgetOpacity, cfg.widgetShowDotGrid, active)
            val fg = GlyphWidgetRenderer.foregroundColor(cfg.widgetStyle, active)
            val pi = GlyphWidgetUpdater.actionPendingIntent(context, GlyphWidgetActions.TOGGLE_TORCH, 203)
            for (id in ids) {
                mgr.updateAppWidget(id, RemoteViews(context.packageName, R.layout.widget_glyph_torch).apply {
                    setImageViewBitmap(R.id.widget_bg, bg)
                    setInt(R.id.widget_icon, "setColorFilter", fg)
                    setTextColor(R.id.widget_title, fg)
                    setViewVisibility(R.id.widget_dot, if (active) View.VISIBLE else View.INVISIBLE)
                    setOnClickPendingIntent(R.id.widget_root, pi)
                })
            }
        }
    }
}

class GlyphStripWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) = render(context, mgr, ids)

    companion object {
        fun render(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val cfg = GlyphStudioApp.instance.settings.current
            val q = GlyphStudioApp.instance.quick.state.value
            val bg = GlyphWidgetRenderer.makeCardBitmap(480, 100, 46f, cfg.widgetStyle, cfg.widgetOpacity, cfg.widgetShowDotGrid, active = false)
            val fg = GlyphWidgetRenderer.foregroundColor(cfg.widgetStyle, false)
            val activeRed = Color.rgb(215, 25, 33)

            for (id in ids) {
                mgr.updateAppWidget(id, RemoteViews(context.packageName, R.layout.widget_glyph_strip).apply {
                    setImageViewBitmap(R.id.widget_bg, bg)
                    setInt(R.id.strip_torch_icon, "setColorFilter", if (q.torchOn) activeRed else fg)
                    setTextColor(R.id.strip_torch_label, if (q.torchOn) activeRed else fg)
                    setInt(R.id.strip_batt_icon, "setColorFilter", if (q.batteryPeekActive) activeRed else fg)
                    setTextColor(R.id.strip_batt_label, if (q.batteryPeekActive) activeRed else fg)
                    setInt(R.id.strip_dice_icon, "setColorFilter", if (q.diceRolling) activeRed else fg)
                    setTextColor(R.id.strip_dice_label, if (q.diceRolling) activeRed else fg)
                    setTextViewText(R.id.strip_dice_label, if (q.lastDiceValue > 0) "DICE ${q.lastDiceValue}" else "DICE")
                    setInt(R.id.strip_off_icon, "setColorFilter", activeRed)
                    setTextColor(R.id.strip_off_label, fg)

                    setOnClickPendingIntent(R.id.strip_torch, GlyphWidgetUpdater.actionPendingIntent(context, GlyphWidgetActions.TOGGLE_TORCH, 210))
                    setOnClickPendingIntent(R.id.strip_batt, GlyphWidgetUpdater.actionPendingIntent(context, GlyphWidgetActions.BATTERY_PEEK, 211))
                    setOnClickPendingIntent(R.id.strip_dice, GlyphWidgetUpdater.actionPendingIntent(context, GlyphWidgetActions.ROLL_DICE, 212))
                    setOnClickPendingIntent(R.id.strip_off, GlyphWidgetUpdater.actionPendingIntent(context, GlyphWidgetActions.ALL_OFF, 213))
                })
            }
        }
    }
}

class GlyphPresetWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) = render(context, mgr, ids)

    companion object {
        fun render(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val cfg = GlyphStudioApp.instance.settings.current
            val st = LiveVisualizerService.status.value
            val q = GlyphStudioApp.instance.quick.state.value
            val activeMic = st.running && st.source == AudioSourceMode.MIC
            val bg = GlyphWidgetRenderer.makeCardBitmap(240, 240, 40f, cfg.widgetStyle, cfg.widgetOpacity, cfg.widgetShowDotGrid, active = false)
            val fg = GlyphWidgetRenderer.foregroundColor(cfg.widgetStyle, false)
            val sub = GlyphWidgetRenderer.secondaryColor(cfg.widgetStyle)
            val barBmp = GlyphWidgetRenderer.makeMiniBarBitmap(44, 110, cfg.preset, st.running, q.torchOn, cfg.widgetStyle)
            val partyBg = if (activeMic) Color.rgb(215, 25, 33) else if (cfg.widgetStyle == WidgetStyle.LIGHT_GLASS) Color.BLACK else Color.WHITE
            val partyFg = if (activeMic) Color.WHITE else if (cfg.widgetStyle == WidgetStyle.LIGHT_GLASS) Color.WHITE else Color.BLACK

            for (id in ids) {
                mgr.updateAppWidget(id, RemoteViews(context.packageName, R.layout.widget_glyph_preset).apply {
                    setImageViewBitmap(R.id.widget_bg, bg)
                    setTextColor(R.id.preset_tag, sub)
                    setTextColor(R.id.preset_name, fg)
                    setTextColor(R.id.preset_hint, sub)
                    setTextViewText(R.id.preset_name, cfg.preset.shortLabel.uppercase())
                    setImageViewBitmap(R.id.preset_mini_bar, barBmp)
                    setViewVisibility(R.id.preset_dot, if (st.running || q.torchOn) View.VISIBLE else View.INVISIBLE)
                    setInt(R.id.preset_party_btn, "setBackgroundColor", partyBg)
                    setTextColor(R.id.preset_party_label, partyFg)
                    setTextViewText(R.id.preset_party_label, if (activeMic) "■  STOP PARTY" else "●  PARTY MIC")

                    setOnClickPendingIntent(R.id.preset_cycle_area, GlyphWidgetUpdater.actionPendingIntent(context, GlyphWidgetActions.NEXT_PRESET, 220))
                    setOnClickPendingIntent(R.id.preset_party_btn, GlyphWidgetUpdater.actionPendingIntent(context, GlyphWidgetActions.TOGGLE_MIC, 221))
                })
            }
        }
    }
}

class GlyphDeckWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) = render(context, mgr, ids)

    companion object {
        fun render(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val cfg = GlyphStudioApp.instance.settings.current
            val st = LiveVisualizerService.status.value
            val q = GlyphStudioApp.instance.quick.state.value
            val activeLive = st.running && st.source == AudioSourceMode.SYSTEM
            val activeMic = st.running && st.source == AudioSourceMode.MIC
            val anyActive = st.running || q.torchOn

            val bg = GlyphWidgetRenderer.makeCardBitmap(480, 214, 38f, cfg.widgetStyle, cfg.widgetOpacity, cfg.widgetShowDotGrid, active = false)
            val fg = GlyphWidgetRenderer.foregroundColor(cfg.widgetStyle, false)
            val sub = GlyphWidgetRenderer.secondaryColor(cfg.widgetStyle)
            val barBmp = GlyphWidgetRenderer.makeMiniBarBitmap(36, 78, cfg.preset, st.running, q.torchOn, cfg.widgetStyle)

            val liveBtnBg = GlyphWidgetRenderer.makePillButtonBitmap(112, 82, cfg.widgetStyle, activeLive, accentRed = true)
            val micBtnBg = GlyphWidgetRenderer.makePillButtonBitmap(112, 82, cfg.widgetStyle, activeMic, accentRed = true)
            val torchBtnBg = GlyphWidgetRenderer.makePillButtonBitmap(112, 82, cfg.widgetStyle, q.torchOn, accentRed = false)
            val nextBtnBg = GlyphWidgetRenderer.makePillButtonBitmap(112, 82, cfg.widgetStyle, active = false)

            fun btnFg(on: Boolean, red: Boolean): Int = when {
                on && red -> Color.WHITE
                on && cfg.widgetStyle == WidgetStyle.LIGHT_GLASS -> Color.WHITE
                on -> Color.BLACK
                else -> fg
            }

            val statusLabel = when {
                activeLive -> "LIVE"
                activeMic -> "PARTY"
                q.torchOn -> "TORCH"
                else -> "READY"
            }

            for (id in ids) {
                mgr.updateAppWidget(id, RemoteViews(context.packageName, R.layout.widget_glyph_deck).apply {
                    setImageViewBitmap(R.id.widget_bg, bg)
                    setTextColor(R.id.deck_title, fg)
                    setTextColor(R.id.deck_subtitle, sub)
                    setTextViewText(R.id.deck_subtitle, "4a · PRESET: ${cfg.preset.shortLabel.uppercase()}")
                    setTextColor(R.id.deck_status, if (anyActive) Color.rgb(215, 25, 33) else sub)
                    setTextViewText(R.id.deck_status, statusLabel)
                    setViewVisibility(R.id.deck_dot, if (anyActive) View.VISIBLE else View.INVISIBLE)
                    setImageViewBitmap(R.id.deck_mini_bar, barBmp)

                    setImageViewBitmap(R.id.deck_btn_live_bg, liveBtnBg)
                    setInt(R.id.deck_btn_live_icon, "setColorFilter", btnFg(activeLive, true))
                    setTextColor(R.id.deck_btn_live_text, btnFg(activeLive, true))

                    setImageViewBitmap(R.id.deck_btn_mic_bg, micBtnBg)
                    setInt(R.id.deck_btn_mic_icon, "setColorFilter", btnFg(activeMic, true))
                    setTextColor(R.id.deck_btn_mic_text, btnFg(activeMic, true))

                    setImageViewBitmap(R.id.deck_btn_torch_bg, torchBtnBg)
                    setInt(R.id.deck_btn_torch_icon, "setColorFilter", btnFg(q.torchOn, false))
                    setTextColor(R.id.deck_btn_torch_text, btnFg(q.torchOn, false))

                    setImageViewBitmap(R.id.deck_btn_next_bg, nextBtnBg)
                    setInt(R.id.deck_btn_next_icon, "setColorFilter", fg)
                    setTextColor(R.id.deck_btn_next_text, fg)

                    setOnClickPendingIntent(R.id.deck_header, GlyphWidgetUpdater.openAppPendingIntent(context, 230))
                    setOnClickPendingIntent(R.id.deck_btn_live, GlyphWidgetUpdater.actionPendingIntent(context, GlyphWidgetActions.TOGGLE_LIVE, 231))
                    setOnClickPendingIntent(R.id.deck_btn_mic, GlyphWidgetUpdater.actionPendingIntent(context, GlyphWidgetActions.TOGGLE_MIC, 232))
                    setOnClickPendingIntent(R.id.deck_btn_torch, GlyphWidgetUpdater.actionPendingIntent(context, GlyphWidgetActions.TOGGLE_TORCH, 233))
                    setOnClickPendingIntent(R.id.deck_btn_next, GlyphWidgetUpdater.actionPendingIntent(context, GlyphWidgetActions.NEXT_PRESET, 234))
                })
            }
        }
    }
}

class GlyphWaveWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) = render(context, mgr, ids)

    companion object {
        fun render(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val cfg = GlyphStudioApp.instance.settings.current
            val st = LiveVisualizerService.status.value
            val wave = WaveTelemetryBus.snapshot.value
            val mode = cfg.waveWidgetMode

            val bg = GlyphWidgetRenderer.makeCardBitmap(480, 214, 38f, cfg.widgetStyle, cfg.widgetOpacity, cfg.widgetShowDotGrid, active = false)
            val waveBmp = GlyphWidgetRenderer.renderWaveModeBitmap(wave, mode, cfg.widgetStyle)
            val openPi = GlyphWidgetUpdater.openAppPendingIntent(context, 240, openVisualizer = true, visualizerMode = mode)

            for (id in ids) {
                mgr.updateAppWidget(id, RemoteViews(context.packageName, R.layout.widget_glyph_wave).apply {
                    setImageViewBitmap(R.id.widget_bg, bg)
                    setImageViewBitmap(R.id.wave_canvas, waveBmp)
                    setViewVisibility(R.id.wave_dot, if (st.running || wave.beatActive) View.VISIBLE else View.INVISIBLE)
                    setOnClickPendingIntent(R.id.widget_root, openPi)
                })
            }
        }

        /** Ultra-lean partial IPC update: sends ONLY the wave bitmap + pulse dot. */
        fun partialUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val cfg = GlyphStudioApp.instance.settings.current
            val wave = WaveTelemetryBus.snapshot.value
            val waveBmp = GlyphWidgetRenderer.renderWaveModeBitmap(wave, cfg.waveWidgetMode, cfg.widgetStyle)
            val partial = RemoteViews(context.packageName, R.layout.widget_glyph_wave).apply {
                setImageViewBitmap(R.id.wave_canvas, waveBmp)
                setViewVisibility(R.id.wave_dot, if (wave.beatActive || wave.isLive) View.VISIBLE else View.INVISIBLE)
            }
            mgr.partiallyUpdateAppWidget(ids, partial)
        }
    }
}

class GlyphScopeWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) = render(context, mgr, ids)

    companion object {
        fun render(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val cfg = GlyphStudioApp.instance.settings.current
            val st = LiveVisualizerService.status.value
            val wave = WaveTelemetryBus.snapshot.value

            val bg = GlyphWidgetRenderer.makeCardBitmap(480, 214, 38f, cfg.widgetStyle, cfg.widgetOpacity, cfg.widgetShowDotGrid, active = false)
            val scopeBmp = GlyphWidgetRenderer.renderScopeOnlyBitmap(wave, cfg.widgetStyle)
            val openPi = GlyphWidgetUpdater.openAppPendingIntent(context, 250, openVisualizer = true, visualizerMode = WaveDisplayMode.SCOPE)

            for (id in ids) {
                mgr.updateAppWidget(id, RemoteViews(context.packageName, R.layout.widget_glyph_scope).apply {
                    setImageViewBitmap(R.id.widget_bg, bg)
                    setImageViewBitmap(R.id.scope_canvas, scopeBmp)
                    setViewVisibility(R.id.scope_dot, if (st.running || wave.beatActive) View.VISIBLE else View.INVISIBLE)
                    setOnClickPendingIntent(R.id.widget_root, openPi)
                })
            }
        }

        /** Ultra-lean partial IPC update: sends ONLY the scope bitmap + pulse dot. */
        fun partialUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val cfg = GlyphStudioApp.instance.settings.current
            val wave = WaveTelemetryBus.snapshot.value
            val scopeBmp = GlyphWidgetRenderer.renderScopeOnlyBitmap(wave, cfg.widgetStyle)
            val partial = RemoteViews(context.packageName, R.layout.widget_glyph_scope).apply {
                setImageViewBitmap(R.id.scope_canvas, scopeBmp)
                setViewVisibility(R.id.scope_dot, if (wave.beatActive || wave.isLive) View.VISIBLE else View.INVISIBLE)
            }
            mgr.partiallyUpdateAppWidget(ids, partial)
        }
    }
}
