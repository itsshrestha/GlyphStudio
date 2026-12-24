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
import android.graphics.RectF
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.delip.glyphstudio.GlyphStudioApp
import com.delip.glyphstudio.R
import com.delip.glyphstudio.data.AudioSourceMode
import com.delip.glyphstudio.data.VisualizerPreset
import com.delip.glyphstudio.data.WidgetStyle
import com.delip.glyphstudio.audio.dsp.WaveSnapshot
import com.delip.glyphstudio.audio.dsp.WaveTelemetryBus
import com.delip.glyphstudio.service.LiveVisualizerService
import com.delip.glyphstudio.ui.MainActivity
import kotlin.math.roundToInt

object GlyphWidgetActions {
    const val TOGGLE_LIVE = "com.delip.glyphstudio.ACTION_WIDGET_TOGGLE_LIVE"
    const val TOGGLE_MIC = "com.delip.glyphstudio.ACTION_WIDGET_TOGGLE_MIC"
    const val TOGGLE_TORCH = "com.delip.glyphstudio.ACTION_WIDGET_TOGGLE_TORCH"
    const val BATTERY_PEEK = "com.delip.glyphstudio.ACTION_WIDGET_BATTERY_PEEK"
    const val ROLL_DICE = "com.delip.glyphstudio.ACTION_WIDGET_ROLL_DICE"
    const val ALL_OFF = "com.delip.glyphstudio.ACTION_WIDGET_ALL_OFF"
    const val NEXT_PRESET = "com.delip.glyphstudio.ACTION_WIDGET_NEXT_PRESET"
}

/**
 * Renders crisp anti-aliased frosted-glass / OLED-solid / dot-grid widget cards
 * and Phone (4a) mini 6+1 Glyph Bar previews directly to Bitmaps for RemoteViews.
 */
object GlyphWidgetRenderer {
    private val NOTHING_RED = Color.rgb(215, 25, 33)

    fun isDarkText(style: WidgetStyle, active: Boolean): Boolean = when {
        active -> true
        style == WidgetStyle.LIGHT_GLASS -> true
        else -> false
    }

    fun foregroundColor(style: WidgetStyle, active: Boolean): Int =
        if (isDarkText(style, active)) Color.BLACK else Color.WHITE

    fun secondaryColor(style: WidgetStyle): Int =
        if (style == WidgetStyle.LIGHT_GLASS) Color.argb(175, 0, 0, 0) else Color.argb(165, 255, 255, 255)

    fun makeCardBitmap(
        widthPx: Int,
        heightPx: Int,
        radiusPx: Float,
        style: WidgetStyle,
        opacity: Float,
        showDotGrid: Boolean,
        active: Boolean = false
    ): Bitmap {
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

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor }
        canvas.drawRoundRect(rect, radiusPx, radiusPx, fillPaint)

        // Subtle top glass sheen in translucent modes
        if (!active && style != WidgetStyle.SOLID) {
            val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (style == WidgetStyle.TRANSLUCENT) Color.argb(26, 255, 255, 255)
                else Color.argb(45, 255, 255, 255)
            }
            val sheenRect = RectF(rect.left + 2f, rect.top + 2f, rect.right - 2f, rect.top + heightPx * 0.42f)
            canvas.save()
            val clipPath = android.graphics.Path().apply { addRoundRect(rect, radiusPx, radiusPx, android.graphics.Path.Direction.CW) }
            canvas.clipPath(clipPath)
            canvas.drawRect(sheenRect, sheen)
            canvas.restore()
        }

        // Signature Nothing dot-matrix background texture
        if (showDotGrid && !active) {
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (style == WidgetStyle.LIGHT_GLASS) Color.argb(28, 0, 0, 0) else Color.argb(30, 255, 255, 255)
            }
            canvas.save()
            val clipPath = android.graphics.Path().apply { addRoundRect(rect, radiusPx, radiusPx, android.graphics.Path.Direction.CW) }
            canvas.clipPath(clipPath)
            val step = 22f
            var y = step / 2f
            while (y < heightPx) {
                var x = step / 2f
                while (x < widthPx) {
                    canvas.drawCircle(x, y, 1.8f, dotPaint)
                    x += step
                }
                y += step
            }
            canvas.restore()
        }

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderColor
            this.style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        canvas.drawRoundRect(rect, radiusPx, radiusPx, strokePaint)
        return bmp
    }

    fun makePillButtonBitmap(
        widthPx: Int,
        heightPx: Int,
        style: WidgetStyle,
        active: Boolean,
        accentRed: Boolean = false
    ): Bitmap {
        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val rect = RectF(1.5f, 1.5f, widthPx - 1.5f, heightPx - 1.5f)
        val r = 28f
        val fill = when {
            active && accentRed -> NOTHING_RED
            active -> if (style == WidgetStyle.LIGHT_GLASS) Color.BLACK else Color.WHITE
            style == WidgetStyle.SOLID -> Color.rgb(24, 24, 24)
            style == WidgetStyle.TRANSLUCENT -> Color.argb(90, 255, 255, 255)
            else -> Color.argb(75, 0, 0, 0)
        }
        val stroke = when {
            active && accentRed -> NOTHING_RED
            active -> fill
            style == WidgetStyle.LIGHT_GLASS -> Color.argb(75, 0, 0, 0)
            else -> Color.argb(70, 255, 255, 255)
        }
        canvas.drawRoundRect(rect, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill })
        canvas.drawRoundRect(rect, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = stroke
            this.style = Paint.Style.STROKE
            strokeWidth = 2f
        })
        return bmp
    }

    /**
     * Renders a crisp vertical Phone (4a) mini Glyph Bar graphic representing the active preset/state.
     */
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

    /**
     * Renders an ECG heartbeat monitor trace bitmap for the 4×2 Wave Beat widget.
     */
    fun makeEcgWaveBitmap(
        widthPx: Int,
        heightPx: Int,
        wave: WaveSnapshot,
        style: WidgetStyle
    ): Bitmap {
        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val w = widthPx.toFloat()
        val h = heightPx.toFloat()
        val midY = h * 0.60f

        // Subtle ECG calibration grid
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (style == WidgetStyle.LIGHT_GLASS) Color.argb(24, 0, 0, 0) else Color.argb(30, 255, 255, 255)
            strokeWidth = 1f
        }
        val step = 34f
        var x = 0f
        while (x <= w) {
            canvas.drawLine(x, 0f, x, h, gridPaint); x += step
        }
        var y = 0f
        while (y <= h) {
            canvas.drawLine(0f, y, w, y, gridPaint); y += step
        }
        canvas.drawLine(0f, midY, w, midY, Paint().apply {
            color = if (style == WidgetStyle.LIGHT_GLASS) Color.argb(55, 0, 0, 0) else Color.argb(65, 255, 255, 255)
            strokeWidth = 1.6f
        })

        // If idle (all zeros), draw iconic resting cardiac silhouette
        val hasSignal = wave.ecg.any { kotlin.math.abs(it) > 0.02f }
        val samples: FloatArray
        val mask: BooleanArray
        if (hasSignal) {
            samples = wave.ecg
            mask = wave.beatMask
        } else {
            samples = FloatArray(60) { i ->
                when (i) {
                    18 -> -0.14f; 19 -> 0.85f; 20 -> -0.35f; 21 -> 0.06f; 23 -> 0.22f
                    42 -> -0.16f; 43 -> 0.96f; 44 -> -0.38f; 45 -> 0.08f; 47 -> 0.24f
                    else -> 0f
                }
            }
            mask = BooleanArray(60) { i -> i in 18..20 || i in 42..44 }
        }

        val dx = w / (samples.size - 1).coerceAtLeast(1)
        val amp = h * 0.46f
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val baseColor = if (style == WidgetStyle.LIGHT_GLASS) Color.BLACK else Color.WHITE

        for (i in 1 until samples.size) {
            val x0 = (i - 1) * dx
            val y0 = (midY - samples[i - 1] * amp).coerceIn(4f, h - 4f)
            val x1 = i * dx
            val y1 = (midY - samples[i] * amp).coerceIn(4f, h - 4f)
            val beatSeg = mask.getOrNull(i) == true || mask.getOrNull(i - 1) == true
            val alpha = ((0.30f + 0.70f * (i.toFloat() / samples.size)) * 255).roundToInt().coerceIn(50, 255)

            if (beatSeg) {
                linePaint.color = Color.argb((alpha * 0.35f).roundToInt(), 215, 25, 33)
                linePaint.strokeWidth = 10f
                canvas.drawLine(x0, y0, x1, y1, linePaint)
            }
            linePaint.color = if (beatSeg) Color.argb(alpha, 215, 25, 33)
            else Color.argb(alpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
            linePaint.strokeWidth = if (beatSeg) 4.6f else 3.0f
            canvas.drawLine(x0, y0, x1, y1, linePaint)
        }
        return bmp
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
    }

    fun updateWaveOnly(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        val ids = mgr.getAppWidgetIds(ComponentName(context, GlyphWaveWidgetProvider::class.java))
        if (ids.isNotEmpty()) GlyphWaveWidgetProvider.render(context, mgr, ids)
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
        openVisualizer: Boolean = false
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (triggerSystemLive) intent.putExtra(MainActivity.EXTRA_TRIGGER_SYSTEM_LIVE, true)
        if (openVisualizer) intent.putExtra(MainActivity.EXTRA_OPEN_VISUALIZER, true)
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
        }
    }
}

class GlyphLiveWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) = render(context, mgr, ids)
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == GlyphWidgetActions.TOGGLE_LIVE) {
            GlyphWidgetActionReceiver().onReceive(context, intent)
        }
    }

    companion object {
        fun render(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val cfg = GlyphStudioApp.instance.settings.current
            val st = LiveVisualizerService.status.value
            val active = st.running && st.source == AudioSourceMode.SYSTEM
            val bg = GlyphWidgetRenderer.makeCardBitmap(220, 220, 56f, cfg.widgetStyle, cfg.widgetOpacity, cfg.widgetShowDotGrid, active)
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
        if (intent.action == GlyphWidgetActions.TOGGLE_MIC) {
            GlyphWidgetActionReceiver().onReceive(context, intent)
        }
    }

    companion object {
        fun render(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val cfg = GlyphStudioApp.instance.settings.current
            val st = LiveVisualizerService.status.value
            val active = st.running && st.source == AudioSourceMode.MIC
            val bg = GlyphWidgetRenderer.makeCardBitmap(220, 220, 56f, cfg.widgetStyle, cfg.widgetOpacity, cfg.widgetShowDotGrid, active)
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
            val bg = GlyphWidgetRenderer.makeCardBitmap(220, 220, 56f, cfg.widgetStyle, cfg.widgetOpacity, cfg.widgetShowDotGrid, active)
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
            val bg = GlyphWidgetRenderer.makeCardBitmap(720, 150, 68f, cfg.widgetStyle, cfg.widgetOpacity, cfg.widgetShowDotGrid, active = false)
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
            val bg = GlyphWidgetRenderer.makeCardBitmap(340, 340, 56f, cfg.widgetStyle, cfg.widgetOpacity, cfg.widgetShowDotGrid, active = false)
            val fg = GlyphWidgetRenderer.foregroundColor(cfg.widgetStyle, false)
            val sub = GlyphWidgetRenderer.secondaryColor(cfg.widgetStyle)
            val barBmp = GlyphWidgetRenderer.makeMiniBarBitmap(56, 140, cfg.preset, st.running, q.torchOn, cfg.widgetStyle)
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

            val bg = GlyphWidgetRenderer.makeCardBitmap(720, 320, 56f, cfg.widgetStyle, cfg.widgetOpacity, cfg.widgetShowDotGrid, active = false)
            val fg = GlyphWidgetRenderer.foregroundColor(cfg.widgetStyle, false)
            val sub = GlyphWidgetRenderer.secondaryColor(cfg.widgetStyle)
            val barBmp = GlyphWidgetRenderer.makeMiniBarBitmap(44, 96, cfg.preset, st.running, q.torchOn, cfg.widgetStyle)

            val liveBtnBg = GlyphWidgetRenderer.makePillButtonBitmap(160, 120, cfg.widgetStyle, activeLive, accentRed = true)
            val micBtnBg = GlyphWidgetRenderer.makePillButtonBitmap(160, 120, cfg.widgetStyle, activeMic, accentRed = true)
            val torchBtnBg = GlyphWidgetRenderer.makePillButtonBitmap(160, 120, cfg.widgetStyle, q.torchOn, accentRed = false)
            val nextBtnBg = GlyphWidgetRenderer.makePillButtonBitmap(160, 120, cfg.widgetStyle, active = false)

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
            val activeMic = st.running && st.source == AudioSourceMode.MIC

            val bg = GlyphWidgetRenderer.makeCardBitmap(720, 320, 56f, cfg.widgetStyle, cfg.widgetOpacity, cfg.widgetShowDotGrid, active = false)
            val ecgBmp = GlyphWidgetRenderer.makeEcgWaveBitmap(660, 165, wave, cfg.widgetStyle)
            val fg = GlyphWidgetRenderer.foregroundColor(cfg.widgetStyle, false)
            val sub = GlyphWidgetRenderer.secondaryColor(cfg.widgetStyle)
            val bpmText = if (wave.bpm > 0) "${wave.bpm} BPM" else "-- BPM"
            val partyBg = if (activeMic) Color.rgb(215, 25, 33) else if (cfg.widgetStyle == WidgetStyle.LIGHT_GLASS) Color.BLACK else Color.WHITE
            val partyFg = if (activeMic) Color.WHITE else if (cfg.widgetStyle == WidgetStyle.LIGHT_GLASS) Color.WHITE else Color.BLACK

            for (id in ids) {
                mgr.updateAppWidget(id, RemoteViews(context.packageName, R.layout.widget_glyph_wave).apply {
                    setImageViewBitmap(R.id.widget_bg, bg)
                    setImageViewBitmap(R.id.wave_canvas, ecgBmp)
                    setTextColor(R.id.wave_title, fg)
                    setTextColor(R.id.wave_bpm, if (wave.beatActive) Color.rgb(215, 25, 33) else fg)
                    setTextViewText(R.id.wave_bpm, bpmText)
                    setViewVisibility(R.id.wave_dot, if (st.running || wave.beatActive) View.VISIBLE else View.INVISIBLE)
                    setTextColor(R.id.wave_mode, sub)
                    setTextViewText(
                        R.id.wave_mode,
                        if (st.running) "${st.source.label.uppercase()} · LIVE" else "IDLE · TAP WAVE"
                    )
                    setInt(R.id.wave_party_btn, "setBackgroundColor", partyBg)
                    setTextColor(R.id.wave_party_btn, partyFg)
                    setTextViewText(R.id.wave_party_btn, if (activeMic) "■ STOP" else "● PARTY")

                    setOnClickPendingIntent(R.id.wave_canvas, GlyphWidgetUpdater.openAppPendingIntent(context, 240, openVisualizer = true))
                    setOnClickPendingIntent(R.id.wave_title, GlyphWidgetUpdater.openAppPendingIntent(context, 241, openVisualizer = true))
                    setOnClickPendingIntent(R.id.wave_party_btn, GlyphWidgetUpdater.actionPendingIntent(context, GlyphWidgetActions.TOGGLE_MIC, 242))
                })
            }
        }
    }
}
