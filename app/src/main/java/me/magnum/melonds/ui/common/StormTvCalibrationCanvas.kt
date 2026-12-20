package me.magnum.melonds.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.Choreographer
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Block 22 TV calibration modes: analog CRT white snow + 7 classic broadcast test cards.
 */
enum class TvCalibrationMode(val id: String) {
    OFF("off"),
    WHITE_SNOW("white_snow"),
    UEIT("ueit"),
    TIT_0249("tit_0249"),
    SMPTE("smpte"),
    PM5544("pm5544"),
    EBU("ebu"),
    FUBK("fubk"),
    INDIAN_HEAD("indian_head");

    companion object {
        fun fromId(id: String?): TvCalibrationMode {
            return values().firstOrNull { it.id == id } ?: OFF
        }

        val selectableModes: List<TvCalibrationMode>
            get() = values().filter { it != OFF }

        fun nextPattern(current: TvCalibrationMode): TvCalibrationMode {
            val list = selectableModes
            val idx = list.indexOf(current)
            return if (idx < 0) list.first() else list[(idx + 1) % list.size]
        }

        fun prevPattern(current: TvCalibrationMode): TvCalibrationMode {
            val list = selectableModes
            val idx = list.indexOf(current)
            return if (idx < 0) list.last() else list[(idx - 1 + list.size) % list.size]
        }
    }
}

/**
 * Zero-allocation-per-frame analog CRT white snow (Analog White Snow) generator using xorshift32.
 */
class WhiteSnowNoiseRenderer(
    private val noiseWidth: Int = 320,
    private val noiseHeight: Int = 180,
    warmTone: Float = 0.24f
) {
    private val pixelCount: Int = noiseWidth * noiseHeight
    private val pixels = IntArray(pixelCount)
    private val bitmap: Bitmap = Bitmap.createBitmap(noiseWidth, noiseHeight, Bitmap.Config.ARGB_8888)
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val scanlinePaint = Paint().apply {
        style = Paint.Style.FILL
        color = AndroidColor.argb(38, 0, 0, 0)
    }
    private val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val dstRect = RectF()
    private val srcRect = Rect(0, 0, noiseWidth, noiseHeight)

    private var rngState: Int = 0x5A17C391
    private var cachedWidth: Float = -1f
    private var cachedHeight: Float = -1f
    private var tone: Float = warmTone.coerceIn(-1f, 1f)

    init {
        advanceFrame()
    }

    fun setTone(warmTone: Float) {
        tone = warmTone.coerceIn(-1f, 1f)
    }

    /**
     * Advances the noise buffer by one frame with zero heap allocations.
     */
    fun advanceFrame() {
        var x = rngState
        if (x == 0) {
            x = 0x6D2B79F5
        }
        val rScale = 1.0f + tone * 0.08f
        val gScale = 1.0f + tone * 0.02f
        val bScale = 1.0f - tone * 0.07f

        var rowOffset = 0
        for (y in 0 until noiseHeight) {
            val scanFactor = if ((y and 1) == 0) 0.91f else 1.04f
            for (px in 0 until noiseWidth) {
                x = x xor (x shl 13)
                x = x xor (x ushr 17)
                x = x xor (x shl 5)

                // Triangular soft phosphor distribution from two independent 8-bit taps
                val a = x and 0xFF
                val b = (x ushr 8) and 0xFF
                val softLuma = ((a + b) ushr 1)
                // Gentle lift above deep black to keep CRT phosphor glow natural
                val luma = 18f + softLuma * 0.88f * scanFactor

                val r = (luma * rScale).toInt().coerceIn(0, 255)
                val g = (luma * gScale).toInt().coerceIn(0, 255)
                val bl = (luma * bScale).toInt().coerceIn(0, 255)
                pixels[rowOffset + px] = (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
            }
            rowOffset += noiseWidth
        }
        rngState = x
        bitmap.setPixels(pixels, 0, noiseWidth, 0, 0, noiseWidth, noiseHeight)
    }

    fun draw(canvas: AndroidCanvas, width: Float, height: Float, alpha: Float = 1f) {
        if (width <= 1f || height <= 1f) return
        val clampedAlpha = alpha.coerceIn(0f, 1f)
        if (clampedAlpha <= 0.001f) return

        dstRect.set(0f, 0f, width, height)
        bitmapPaint.alpha = (clampedAlpha * 255f).roundToInt()
        canvas.drawBitmap(bitmap, srcRect, dstRect, bitmapPaint)

        // Gentle horizontal CRT scanlines
        val lineAlpha = (38f * clampedAlpha).roundToInt()
        if (lineAlpha > 0) {
            scanlinePaint.alpha = lineAlpha
            val step = max(3f, height / 140f)
            var y = 0f
            while (y < height) {
                canvas.drawRect(0f, y, width, y + step * 0.38f, scanlinePaint)
                y += step
            }
        }

        // Subtle CRT curvature vignette cached by dimensions
        if (cachedWidth != width || cachedHeight != height) {
            cachedWidth = width
            cachedHeight = height
            val cx = width * 0.5f
            val cy = height * 0.5f
            val radius = max(width, height) * 0.72f
            vignettePaint.shader = RadialGradient(
                cx,
                cy,
                radius,
                intArrayOf(
                    AndroidColor.argb(0, 0, 0, 0),
                    AndroidColor.argb(24, 0, 0, 0),
                    AndroidColor.argb(135, 0, 0, 0)
                ),
                floatArrayOf(0.55f, 0.82f, 1.0f),
                Shader.TileMode.CLAMP
            )
        }
        vignettePaint.alpha = (clampedAlpha * 255f).roundToInt()
        canvas.drawRect(dstRect, vignettePaint)
    }
}

/**
 * Shared android.graphics.Canvas renderer for all 7 classic TV test cards.
 * Used identically by Compose Canvas and StormTvCalibrationOverlayView.
 */
class TvTestCardPainter {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val clipPath = Path()
    private val scratchPath = Path()
    private val scratchRect = RectF()
    private val textBounds = Rect()

    fun draw(
        canvas: AndroidCanvas,
        mode: TvCalibrationMode,
        width: Float,
        height: Float,
        alpha: Float = 1f,
        snowRenderer: WhiteSnowNoiseRenderer? = null
    ) {
        if (width <= 1f || height <= 1f || mode == TvCalibrationMode.OFF) return
        if (mode == TvCalibrationMode.WHITE_SNOW) {
            snowRenderer?.draw(canvas, width, height, alpha)
            return
        }

        val clampedAlpha = alpha.coerceIn(0f, 1f)
        if (clampedAlpha <= 0.001f) return

        val saveLayerCount = if (clampedAlpha < 0.999f) {
            canvas.saveLayerAlpha(0f, 0f, width, height, (clampedAlpha * 255f).roundToInt())
        } else {
            canvas.save()
        }

        try {
            when (mode) {
                TvCalibrationMode.UEIT -> drawUeit(canvas, width, height)
                TvCalibrationMode.TIT_0249 -> drawTit0249(canvas, width, height)
                TvCalibrationMode.SMPTE -> drawSmpte(canvas, width, height)
                TvCalibrationMode.PM5544 -> drawPm5544(canvas, width, height)
                TvCalibrationMode.EBU -> drawEbu(canvas, width, height)
                TvCalibrationMode.FUBK -> drawFubk(canvas, width, height)
                TvCalibrationMode.INDIAN_HEAD -> drawIndianHead(canvas, width, height)
                TvCalibrationMode.OFF, TvCalibrationMode.WHITE_SNOW -> Unit
            }
        } finally {
            canvas.restoreToCount(saveLayerCount)
        }
    }

    private fun drawUeit(canvas: AndroidCanvas, w: Float, h: Float) {
        val bg = AndroidColor.rgb(22, 22, 22)
        val white = AndroidColor.rgb(235, 235, 235)
        val gray = AndroidColor.rgb(122, 122, 122)
        val black = AndroidColor.rgb(14, 14, 14)

        fillPaint.color = bg
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        // Outer alternating black/white grid border (castellations)
        val cols = 20
        val rows = 14
        val cellW = w / cols
        val cellH = h / rows
        for (c in 0 until cols) {
            fillPaint.color = if (c % 2 == 0) white else black
            canvas.drawRect(c * cellW, 0f, (c + 1) * cellW, cellH * 0.45f, fillPaint)
            canvas.drawRect(c * cellW, h - cellH * 0.45f, (c + 1) * cellW, h, fillPaint)
        }
        for (r in 0 until rows) {
            fillPaint.color = if (r % 2 == 0) white else black
            canvas.drawRect(0f, r * cellH, cellW * 0.45f, (r + 1) * cellH, fillPaint)
            canvas.drawRect(w - cellW * 0.45f, r * cellH, w, (r + 1) * cellH, fillPaint)
        }

        // Full alignment grid
        strokePaint.color = AndroidColor.argb(190, 220, 220, 220)
        strokePaint.strokeWidth = max(1f, min(w, h) * 0.0022f)
        for (c in 1 until cols) {
            val x = c * cellW
            canvas.drawLine(x, cellH * 0.45f, x, h - cellH * 0.45f, strokePaint)
        }
        for (r in 1 until rows) {
            val y = r * cellH
            canvas.drawLine(cellW * 0.45f, y, w - cellW * 0.45f, y, strokePaint)
        }

        // Diagonal alignment markers in corners
        val diagLen = min(w, h) * 0.14f
        strokePaint.color = white
        strokePaint.strokeWidth = max(1.5f, min(w, h) * 0.0035f)
        canvas.drawLine(cellW * 0.6f, cellH * 0.6f, cellW * 0.6f + diagLen, cellH * 0.6f + diagLen, strokePaint)
        canvas.drawLine(w - cellW * 0.6f, cellH * 0.6f, w - cellW * 0.6f - diagLen, cellH * 0.6f + diagLen, strokePaint)
        canvas.drawLine(cellW * 0.6f, h - cellH * 0.6f, cellW * 0.6f + diagLen, h - cellH * 0.6f - diagLen, strokePaint)
        canvas.drawLine(w - cellW * 0.6f, h - cellH * 0.6f, w - cellW * 0.6f - diagLen, h - cellH * 0.6f - diagLen, strokePaint)

        // Aspect-correct center circle
        val cx = w * 0.5f
        val cy = h * 0.5f
        val radius = min(w, h) * 0.41f

        canvas.save()
        clipPath.reset()
        clipPath.addCircle(cx, cy, radius, Path.Direction.CW)
        canvas.clipPath(clipPath)

        fillPaint.color = gray
        canvas.drawRect(cx - radius, cy - radius, cx + radius, cy + radius, fillPaint)

        // Header box (UEIT / STORM)
        val headerTop = cy - radius * 0.84f
        val headerBot = cy - radius * 0.56f
        fillPaint.color = black
        canvas.drawRect(cx - radius * 0.58f, headerTop, cx + radius * 0.58f, headerBot, fillPaint)
        textPaint.color = white
        textPaint.textSize = (headerBot - headerTop) * 0.54f
        drawCenteredText(canvas, "\u0423\u042d\u0418\u0422 / STORM", cx, (headerTop + headerBot) * 0.5f)

        // Top grayscale wedge (8 steps)
        val topGrayTop = cy - radius * 0.54f
        val topGrayBot = cy - radius * 0.36f
        drawGrayscaleSteps(canvas, cx - radius * 0.88f, topGrayTop, radius * 1.76f, topGrayBot - topGrayTop, 8, false)

        // 75% SMPTE/SECAM color bar band
        val colorTop = cy - radius * 0.33f
        val colorBot = cy + radius * 0.03f
        drawColorBarStrip(canvas, cx - radius * 0.94f, colorTop, radius * 1.88f, colorBot - colorTop, SMPTE_75_COLORS)

        // 4-frequency vertical resolution bars (200/300/400/500 TVL)
        val resTop = cy + radius * 0.06f
        val resBot = cy + radius * 0.48f
        val bandLeft = cx - radius * 0.86f
        val bandW = radius * 1.72f / 4f
        val tvlFrequencies = intArrayOf(12, 18, 26, 36)
        val tvlLabels = arrayOf("200", "300", "400", "500")
        for (i in 0 until 4) {
            val bx = bandLeft + i * bandW
            drawVerticalGrill(canvas, bx, resTop, bandW, resBot - resTop, tvlFrequencies[i], white, black)
            fillPaint.color = black
            canvas.drawRect(bx + bandW * 0.2f, resBot - (resBot - resTop) * 0.26f, bx + bandW * 0.8f, resBot - 2f, fillPaint)
            textPaint.color = white
            textPaint.textSize = (resBot - resTop) * 0.17f
            drawCenteredText(canvas, tvlLabels[i], bx + bandW * 0.5f, resBot - (resBot - resTop) * 0.13f)
        }

        // Bottom grayscale wedge (reversed)
        val botGrayTop = cy + radius * 0.51f
        val botGrayBot = cy + radius * 0.72f
        drawGrayscaleSteps(canvas, cx - radius * 0.82f, botGrayTop, radius * 1.64f, botGrayBot - botGrayTop, 8, true)

        // Bottom solid black pulse box
        fillPaint.color = black
        canvas.drawRect(cx - radius * 0.45f, cy + radius * 0.74f, cx + radius * 0.45f, cy + radius * 0.96f, fillPaint)
        fillPaint.color = white
        canvas.drawRect(cx - radius * 0.08f, cy + radius * 0.76f, cx + radius * 0.08f, cy + radius * 0.94f, fillPaint)

        // Center crosshair
        strokePaint.color = white
        strokePaint.strokeWidth = max(1.5f, radius * 0.009f)
        canvas.drawLine(cx - radius * 0.22f, cy, cx + radius * 0.22f, cy, strokePaint)
        canvas.drawLine(cx, cy - radius * 0.22f, cx, cy + radius * 0.22f, strokePaint)

        canvas.restore()

        // Crisp circle rim
        strokePaint.color = white
        strokePaint.strokeWidth = max(2f, min(w, h) * 0.005f)
        canvas.drawCircle(cx, cy, radius, strokePaint)
    }

    private fun drawTit0249(canvas: AndroidCanvas, w: Float, h: Float) {
        val bg = AndroidColor.rgb(26, 26, 26)
        val light = AndroidColor.rgb(232, 232, 232)
        val mid = AndroidColor.rgb(128, 128, 128)
        val dark = AndroidColor.rgb(18, 18, 18)

        fillPaint.color = bg
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        val cx = w * 0.5f
        val cy = h * 0.5f
        val minDim = min(w, h)

        // Outer border frame + calibration scales
        val pad = minDim * 0.05f
        strokePaint.color = light
        strokePaint.strokeWidth = max(1.8f, minDim * 0.004f)
        canvas.drawRect(pad, pad, w - pad, h - pad, strokePaint)

        // Crisp diagonal axes
        strokePaint.color = AndroidColor.rgb(175, 175, 175)
        strokePaint.strokeWidth = max(1.2f, minDim * 0.0025f)
        canvas.drawLine(pad, pad, w - pad, h - pad, strokePaint)
        canvas.drawLine(w - pad, pad, pad, h - pad, strokePaint)

        // Horizontal and vertical calibration scale ticks
        val hSteps = 24
        val vSteps = 16
        for (i in 1 until hSteps) {
            val x = pad + (w - 2f * pad) * (i.toFloat() / hSteps)
            val tick = if (i % 4 == 0) minDim * 0.032f else minDim * 0.016f
            canvas.drawLine(x, pad, x, pad + tick, strokePaint)
            canvas.drawLine(x, h - pad - tick, x, h - pad, strokePaint)
        }
        for (i in 1 until vSteps) {
            val y = pad + (h - 2f * pad) * (i.toFloat() / vSteps)
            val tick = if (i % 4 == 0) minDim * 0.032f else minDim * 0.016f
            canvas.drawLine(pad, y, pad + tick, y, strokePaint)
            canvas.drawLine(w - pad - tick, y, w - pad, y, strokePaint)
        }

        // 4 corner resolution circles
        val cornerR = minDim * 0.135f
        val cornerOffsetX = w * 0.34f
        val cornerOffsetY = h * 0.30f
        drawBullseye(canvas, cx - cornerOffsetX, cy - cornerOffsetY, cornerR, light, dark, 5)
        drawBullseye(canvas, cx + cornerOffsetX, cy - cornerOffsetY, cornerR, light, dark, 5)
        drawBullseye(canvas, cx - cornerOffsetX, cy + cornerOffsetY, cornerR, light, dark, 5)
        drawBullseye(canvas, cx + cornerOffsetX, cy + cornerOffsetY, cornerR, light, dark, 5)

        // 4 converging optical resolution wedges (top, bottom, left, right)
        val wedgeOuter = minDim * 0.43f
        val wedgeInner = minDim * 0.15f
        drawResolutionWedge(canvas, cx, cy, -90f, wedgeInner, wedgeOuter, 17, 13, light, dark)
        drawResolutionWedge(canvas, cx, cy, 90f, wedgeInner, wedgeOuter, 17, 13, light, dark)
        drawResolutionWedge(canvas, cx, cy, 180f, wedgeInner, wedgeOuter, 17, 13, light, dark)
        drawResolutionWedge(canvas, cx, cy, 0f, wedgeInner, wedgeOuter, 17, 13, light, dark)

        // Central large bullseye
        val centerR = minDim * 0.19f
        fillPaint.color = mid
        canvas.drawCircle(cx, cy, centerR, fillPaint)
        drawBullseye(canvas, cx, cy, centerR * 0.94f, light, dark, 7)

        // 10-step contrast grayscale bar across lower third
        val barW = minDim * 0.72f
        val barH = minDim * 0.068f
        val barLeft = cx - barW * 0.5f
        val barTop = h - pad - barH * 1.65f
        drawGrayscaleSteps(canvas, barLeft, barTop, barW, barH, 10, false)
        strokePaint.color = light
        strokePaint.strokeWidth = max(1.2f, minDim * 0.0025f)
        canvas.drawRect(barLeft, barTop, barLeft + barW, barTop + barH, strokePaint)

        // Crisp chart badge
        fillPaint.color = dark
        val labelW = minDim * 0.24f
        val labelH = minDim * 0.055f
        canvas.drawRect(cx - labelW * 0.5f, pad + minDim * 0.025f, cx + labelW * 0.5f, pad + minDim * 0.025f + labelH, fillPaint)
        textPaint.color = light
        textPaint.textSize = labelH * 0.62f
        drawCenteredText(canvas, "\u0422\u0418\u0422-0249", cx, pad + minDim * 0.025f + labelH * 0.5f)
    }

    private fun drawSmpte(canvas: AndroidCanvas, w: Float, h: Float) {
        val topH = h * 0.67f
        val midH = h * 0.75f

        // Top 67%: 75%-intensity bars
        drawColorBarStrip(canvas, 0f, 0f, w, topH, SMPTE_75_COLORS)

        // Middle 8%: reverse castellations
        val midColors = intArrayOf(
            AndroidColor.rgb(0, 0, 191),
            AndroidColor.rgb(16, 16, 16),
            AndroidColor.rgb(191, 0, 191),
            AndroidColor.rgb(16, 16, 16),
            AndroidColor.rgb(0, 191, 191),
            AndroidColor.rgb(16, 16, 16),
            AndroidColor.rgb(191, 191, 191)
        )
        drawColorBarStrip(canvas, 0f, topH, w, midH - topH, midColors)

        // Bottom 25%: -I, White 100%, +Q, Black, PLUGE (-4%/0%/+4%), Black
        val unit = w / 28f
        var x = 0f

        fillPaint.color = AndroidColor.rgb(0, 33, 76) // -I
        canvas.drawRect(x, midH, x + unit * 5f, h, fillPaint)
        x += unit * 5f

        fillPaint.color = AndroidColor.rgb(255, 255, 255) // White 100%
        canvas.drawRect(x, midH, x + unit * 5f, h, fillPaint)
        x += unit * 5f

        fillPaint.color = AndroidColor.rgb(50, 0, 106) // +Q
        canvas.drawRect(x, midH, x + unit * 5f, h, fillPaint)
        x += unit * 5f

        fillPaint.color = AndroidColor.rgb(16, 16, 16) // Black
        canvas.drawRect(x, midH, x + unit * 5f, h, fillPaint)
        x += unit * 5f

        // PLUGE (-4%, 0%, +4%)
        val plugeW = unit * (4f / 3f)
        fillPaint.color = AndroidColor.rgb(6, 6, 6)
        canvas.drawRect(x, midH, x + plugeW, h, fillPaint)
        fillPaint.color = AndroidColor.rgb(16, 16, 16)
        canvas.drawRect(x + plugeW, midH, x + plugeW * 2f, h, fillPaint)
        fillPaint.color = AndroidColor.rgb(28, 28, 28)
        canvas.drawRect(x + plugeW * 2f, midH, x + unit * 4f, h, fillPaint)
        x += unit * 4f

        fillPaint.color = AndroidColor.rgb(16, 16, 16) // Trailing Black
        canvas.drawRect(x, midH, w, h, fillPaint)
    }

    private fun drawPm5544(canvas: AndroidCanvas, w: Float, h: Float) {
        val bgGray = AndroidColor.rgb(88, 88, 88)
        val white = AndroidColor.rgb(235, 235, 235)
        val black = AndroidColor.rgb(16, 16, 16)

        fillPaint.color = bgGray
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        // Dark gray background grid + white border castellations
        val cols = 18
        val rows = 14
        val cellW = w / cols
        val cellH = h / rows

        strokePaint.color = white
        strokePaint.strokeWidth = max(1.2f, min(w, h) * 0.0028f)
        for (c in 1 until cols) {
            canvas.drawLine(c * cellW, 0f, c * cellW, h, strokePaint)
        }
        for (r in 1 until rows) {
            canvas.drawLine(0f, r * cellH, w, r * cellH, strokePaint)
        }

        for (c in 0 until cols) {
            fillPaint.color = if (c % 2 == 0) white else black
            canvas.drawRect(c * cellW, 0f, (c + 1) * cellW, cellH * 0.42f, fillPaint)
            canvas.drawRect(c * cellW, h - cellH * 0.42f, (c + 1) * cellW, h, fillPaint)
        }
        for (r in 0 until rows) {
            fillPaint.color = if (r % 2 == 0) white else black
            canvas.drawRect(0f, r * cellH, cellW * 0.42f, (r + 1) * cellH, fillPaint)
            canvas.drawRect(w - cellW * 0.42f, r * cellH, w, (r + 1) * cellH, fillPaint)
        }

        // Corner PAL phase accent blocks
        val cornerBoxW = cellW * 1.8f
        val cornerBoxH = cellH * 1.4f
        fillPaint.color = AndroidColor.rgb(191, 191, 0)
        canvas.drawRect(cellW * 0.8f, cellH * 0.8f, cellW * 0.8f + cornerBoxW, cellH * 0.8f + cornerBoxH, fillPaint)
        fillPaint.color = AndroidColor.rgb(0, 191, 191)
        canvas.drawRect(w - cellW * 0.8f - cornerBoxW, cellH * 0.8f, w - cellW * 0.8f, cellH * 0.8f + cornerBoxH, fillPaint)
        fillPaint.color = AndroidColor.rgb(191, 0, 191)
        canvas.drawRect(cellW * 0.8f, h - cellH * 0.8f - cornerBoxH, cellW * 0.8f + cornerBoxW, h - cellH * 0.8f, fillPaint)
        fillPaint.color = AndroidColor.rgb(191, 0, 0)
        canvas.drawRect(w - cellW * 0.8f - cornerBoxW, h - cellH * 0.8f - cornerBoxH, w - cellW * 0.8f, h - cellH * 0.8f, fillPaint)

        // Big center circle
        val cx = w * 0.5f
        val cy = h * 0.5f
        val radius = min(w, h) * 0.42f

        canvas.save()
        clipPath.reset()
        clipPath.addCircle(cx, cy, radius, Path.Direction.CW)
        canvas.clipPath(clipPath)

        fillPaint.color = white
        canvas.drawRect(cx - radius, cy - radius, cx + radius, cy + radius, fillPaint)

        // Top black/white field
        fillPaint.color = white
        canvas.drawRect(cx - radius, cy - radius, cx + radius, cy - radius * 0.68f, fillPaint)
        fillPaint.color = black
        canvas.drawRect(cx - radius * 0.42f, cy - radius, cx + radius * 0.42f, cy - radius * 0.72f, fillPaint)

        // Station text box ("STORM TV")
        val idTop = cy - radius * 0.68f
        val idBot = cy - radius * 0.44f
        fillPaint.color = black
        canvas.drawRect(cx - radius * 0.68f, idTop, cx + radius * 0.68f, idBot, fillPaint)
        textPaint.color = white
        textPaint.textSize = (idBot - idTop) * 0.58f
        drawCenteredText(canvas, "STORM TV", cx, (idTop + idBot) * 0.5f)

        // 75% color bars (Yellow, Cyan, Green, Magenta, Red, Blue)
        val cbTop = cy - radius * 0.44f
        val cbBot = cy - radius * 0.14f
        drawColorBarStrip(canvas, cx - radius, cbTop, radius * 2f, cbBot - cbTop, PM5544_COLORS)

        // Center black cross band with white vertical reference ticks
        val crossTop = cy - radius * 0.14f
        val crossBot = cy + radius * 0.14f
        fillPaint.color = black
        canvas.drawRect(cx - radius, crossTop, cx + radius, crossBot, fillPaint)
        strokePaint.color = white
        strokePaint.strokeWidth = max(1.6f, radius * 0.01f)
        canvas.drawLine(cx - radius, cy, cx + radius, cy, strokePaint)
        canvas.drawLine(cx, crossTop, cx, crossBot, strokePaint)
        for (k in -4..4) {
            val tx = cx + k * (radius * 0.18f)
            canvas.drawLine(tx, cy - radius * 0.06f, tx, cy + radius * 0.06f, strokePaint)
        }

        // 6-step grayscale
        val grayTop = cy + radius * 0.14f
        val grayBot = cy + radius * 0.34f
        drawGrayscaleSteps(canvas, cx - radius, grayTop, radius * 2f, grayBot - grayTop, 6, false)

        // Multi-frequency sinusoidal grill (0.8 .. 4.8 MHz)
        val grillTop = cy + radius * 0.34f
        val grillBot = cy + radius * 0.66f
        val grillBands = 5
        val bandW = (radius * 2f) / grillBands
        val cycles = intArrayOf(6, 11, 18, 26, 36)
        for (b in 0 until grillBands) {
            drawSinusoidalGrill(
                canvas,
                cx - radius + b * bandW,
                grillTop,
                bandW,
                grillBot - grillTop,
                cycles[b]
            )
        }

        // Yellow-Red-Yellow bottom bar
        val botTop = cy + radius * 0.66f
        val botBot = cy + radius
        fillPaint.color = AndroidColor.rgb(225, 225, 0)
        canvas.drawRect(cx - radius, botTop, cx + radius, botBot, fillPaint)
        fillPaint.color = AndroidColor.rgb(210, 16, 16)
        canvas.drawRect(cx - radius * 0.28f, botTop, cx + radius * 0.28f, botBot, fillPaint)
        fillPaint.color = black
        canvas.drawRect(cx - radius * 0.05f, botTop, cx + radius * 0.05f, cy + radius * 0.86f, fillPaint)

        canvas.restore()

        strokePaint.color = white
        strokePaint.strokeWidth = max(2f, min(w, h) * 0.005f)
        canvas.drawCircle(cx, cy, radius, strokePaint)
    }

    private fun drawEbu(canvas: AndroidCanvas, w: Float, h: Float) {
        // Full-frame 8 vertical color bars (75% primary body + 100% top/bottom reference bands)
        drawColorBarStrip(canvas, 0f, 0f, w, h * 0.12f, EBU_100_COLORS)
        drawColorBarStrip(canvas, 0f, h * 0.12f, w, h * 0.76f, EBU_75_COLORS)
        drawColorBarStrip(canvas, 0f, h * 0.88f, w, h * 0.12f, EBU_100_COLORS)

        // Crisp broadcast edge markers
        val markerLen = min(w, h) * 0.032f
        val white = AndroidColor.rgb(245, 245, 245)
        strokePaint.color = white
        strokePaint.strokeWidth = max(1.8f, min(w, h) * 0.004f)
        val barW = w / 8f
        for (i in 1 until 8) {
            val bx = i * barW
            canvas.drawLine(bx, h * 0.12f - markerLen * 0.45f, bx, h * 0.12f + markerLen * 0.45f, strokePaint)
            canvas.drawLine(bx, h * 0.88f - markerLen * 0.45f, bx, h * 0.88f + markerLen * 0.45f, strokePaint)
        }
        canvas.drawRect(1f, 1f, w - 1f, h - 1f, strokePaint)
    }

    private fun drawFubk(canvas: AndroidCanvas, w: Float, h: Float) {
        val bgDark = AndroidColor.rgb(90, 90, 90)
        val bgLight = AndroidColor.rgb(118, 118, 118)
        val white = AndroidColor.rgb(236, 236, 236)
        val black = AndroidColor.rgb(16, 16, 16)

        // Gray checkerboard grid
        val cols = 16
        val rows = 12
        val cellW = w / cols
        val cellH = h / rows
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                fillPaint.color = if ((r + c) % 2 == 0) bgLight else bgDark
                canvas.drawRect(c * cellW, r * cellH, (c + 1) * cellW, (r + 1) * cellH, fillPaint)
            }
        }

        // Crisp grid lines
        strokePaint.color = AndroidColor.argb(140, 235, 235, 235)
        strokePaint.strokeWidth = max(1f, min(w, h) * 0.002f)
        for (c in 1 until cols) canvas.drawLine(c * cellW, 0f, c * cellW, h, strokePaint)
        for (r in 1 until rows) canvas.drawLine(0f, r * cellH, w, r * cellH, strokePaint)

        // 45-degree diagonal resolution stripes on side panels
        val cx = w * 0.5f
        val cy = h * 0.5f
        val radius = min(w, h) * 0.41f
        drawDiagonalResolutionBox(canvas, cellW * 0.6f, cy - radius * 0.55f, max(cellW * 1.6f, cx - radius - cellW * 0.9f), radius * 1.1f, white, black)
        drawDiagonalResolutionBox(canvas, w - cellW * 0.6f - max(cellW * 1.6f, cx - radius - cellW * 0.9f), cy - radius * 0.55f, max(cellW * 1.6f, cx - radius - cellW * 0.9f), radius * 1.1f, white, black)

        // Central circle
        canvas.save()
        clipPath.reset()
        clipPath.addCircle(cx, cy, radius, Path.Direction.CW)
        canvas.clipPath(clipPath)

        fillPaint.color = AndroidColor.rgb(128, 128, 128)
        canvas.drawRect(cx - radius, cy - radius, cx + radius, cy + radius, fillPaint)

        // Upper color bars
        drawColorBarStrip(canvas, cx - radius, cy - radius * 0.86f, radius * 2f, radius * 0.36f, PM5544_COLORS)

        // Grayscale steps
        drawGrayscaleSteps(canvas, cx - radius, cy - radius * 0.50f, radius * 2f, radius * 0.24f, 6, false)

        // Mid reference field + cross
        fillPaint.color = AndroidColor.rgb(128, 128, 128)
        canvas.drawRect(cx - radius, cy - radius * 0.26f, cx + radius, cy + radius * 0.26f, fillPaint)

        // Lower complementary chroma bars
        val lowerColors = intArrayOf(
            AndroidColor.rgb(0, 191, 191),
            AndroidColor.rgb(191, 0, 191),
            AndroidColor.rgb(191, 191, 0),
            AndroidColor.rgb(0, 0, 191),
            AndroidColor.rgb(0, 191, 0),
            AndroidColor.rgb(191, 0, 0)
        )
        drawColorBarStrip(canvas, cx - radius, cy + radius * 0.26f, radius * 2f, radius * 0.34f, lowerColors)

        // Bottom resolution grill + FuBK tag
        drawVerticalGrill(canvas, cx - radius, cy + radius * 0.60f, radius * 2f, radius * 0.40f, 28, white, black)
        fillPaint.color = black
        canvas.drawRect(cx - radius * 0.35f, cy - radius * 0.99f, cx + radius * 0.35f, cy - radius * 0.78f, fillPaint)
        textPaint.color = white
        textPaint.textSize = radius * 0.14f
        drawCenteredText(canvas, "FuBK / STORM", cx, cy - radius * 0.885f)

        // Central reference cross
        strokePaint.color = white
        strokePaint.strokeWidth = max(2f, radius * 0.014f)
        canvas.drawLine(cx - radius * 0.45f, cy, cx + radius * 0.45f, cy, strokePaint)
        canvas.drawLine(cx, cy - radius * 0.45f, cx, cy + radius * 0.45f, strokePaint)

        canvas.restore()

        strokePaint.color = white
        strokePaint.strokeWidth = max(2f, min(w, h) * 0.005f)
        canvas.drawCircle(cx, cy, radius, strokePaint)
    }

    private fun drawIndianHead(canvas: AndroidCanvas, w: Float, h: Float) {
        // 1940s-70s RCA Monoscope monochrome aesthetic
        val bg = AndroidColor.rgb(42, 42, 42)
        val bright = AndroidColor.rgb(228, 224, 212)
        val mid = AndroidColor.rgb(138, 136, 128)
        val dark = AndroidColor.rgb(20, 20, 20)

        fillPaint.color = bg
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        val cx = w * 0.5f
        val cy = h * 0.5f
        val minDim = min(w, h)

        // Outer concentric calibration rings
        val outerR = minDim * 0.46f
        val midR = minDim * 0.39f
        val innerR = minDim * 0.27f

        fillPaint.color = mid
        canvas.drawCircle(cx, cy, outerR, fillPaint)
        strokePaint.color = bright
        strokePaint.strokeWidth = max(2f, minDim * 0.005f)
        canvas.drawCircle(cx, cy, outerR, strokePaint)
        canvas.drawCircle(cx, cy, midR, strokePaint)

        fillPaint.color = dark
        canvas.drawCircle(cx, cy, innerR, fillPaint)
        strokePaint.color = bright
        canvas.drawCircle(cx, cy, innerR, strokePaint)

        // Four directional frequency resolution wedges
        drawResolutionWedge(canvas, cx, cy, -90f, innerR * 0.96f, outerR * 0.98f, 15, 11, bright, dark)
        drawResolutionWedge(canvas, cx, cy, 90f, innerR * 0.96f, outerR * 0.98f, 15, 11, bright, dark)
        drawResolutionWedge(canvas, cx, cy, 180f, innerR * 0.96f, outerR * 0.98f, 15, 11, bright, dark)
        drawResolutionWedge(canvas, cx, cy, 0f, innerR * 0.96f, outerR * 0.98f, 15, 11, bright, dark)

        // Contrast step strips left & right of inner ring
        val stripW = minDim * 0.055f
        val stripH = innerR * 1.15f
        drawVerticalGrayscaleSteps(canvas, cx - innerR * 1.32f, cy - stripH * 0.5f, stripW, stripH, 6)
        drawVerticalGrayscaleSteps(canvas, cx + innerR * 1.32f - stripW, cy - stripH * 0.5f, stripW, stripH, 6)

        // Numbered corner resolution circles (200, 300, 400, 500)
        val cR = minDim * 0.11f
        val cDx = w * 0.36f
        val cDy = h * 0.32f
        drawNumberedCornerCircle(canvas, cx - cDx, cy - cDy, cR, "200", bright, dark)
        drawNumberedCornerCircle(canvas, cx + cDx, cy - cDy, cR, "300", bright, dark)
        drawNumberedCornerCircle(canvas, cx - cDx, cy + cDy, cR, "400", bright, dark)
        drawNumberedCornerCircle(canvas, cx + cDx, cy + cDy, cR, "500", bright, dark)

        // Stylized monochrome geometric broadcast crest in upper-center
        val crestCy = cy - innerR * 0.10f
        val crestR = innerR * 0.52f
        strokePaint.color = bright
        strokePaint.strokeWidth = max(1.8f, minDim * 0.004f)
        canvas.drawCircle(cx, crestCy, crestR, strokePaint)

        // Feathered geometric crown arcs
        fillPaint.color = bright
        for (i in -4..4) {
            val angleDeg = -90f + i * 16f
            val rad = angleDeg * (PI.toFloat() / 180f)
            val x1 = cx + cos(rad) * (crestR * 0.52f)
            val y1 = crestCy + sin(rad) * (crestR * 0.52f)
            val x2 = cx + cos(rad) * (crestR * 0.94f)
            val y2 = crestCy + sin(rad) * (crestR * 0.94f)
            strokePaint.strokeWidth = max(2.2f, crestR * 0.09f)
            canvas.drawLine(x1, y1, x2, y2, strokePaint)
        }

        // Geometric profile medallion silhouette
        scratchPath.reset()
        scratchPath.moveTo(cx - crestR * 0.24f, crestCy + crestR * 0.44f)
        scratchPath.lineTo(cx - crestR * 0.26f, crestCy - crestR * 0.05f)
        scratchPath.lineTo(cx - crestR * 0.04f, crestCy - crestR * 0.30f)
        scratchPath.lineTo(cx + crestR * 0.22f, crestCy - crestR * 0.12f)
        scratchPath.lineTo(cx + crestR * 0.28f, crestCy + crestR * 0.08f)
        scratchPath.lineTo(cx + crestR * 0.18f, crestCy + crestR * 0.22f)
        scratchPath.lineTo(cx + crestR * 0.20f, crestCy + crestR * 0.44f)
        scratchPath.close()
        fillPaint.color = bright
        canvas.drawPath(scratchPath, fillPaint)

        fillPaint.color = dark
        canvas.drawCircle(cx + crestR * 0.06f, crestCy - crestR * 0.04f, crestR * 0.065f, fillPaint)

        // Monoscope label banner
        textPaint.color = bright
        textPaint.textSize = innerR * 0.19f
        drawCenteredText(canvas, "RCA STORM", cx, cy + innerR * 0.64f)
    }

    private fun drawColorBarStrip(
        canvas: AndroidCanvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        colors: IntArray
    ) {
        if (colors.isEmpty()) return
        val barW = width / colors.size
        for (i in colors.indices) {
            fillPaint.color = colors[i]
            canvas.drawRect(left + i * barW, top, left + (i + 1) * barW + 0.5f, top + height, fillPaint)
        }
    }

    private fun drawGrayscaleSteps(
        canvas: AndroidCanvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        steps: Int,
        reverse: Boolean
    ) {
        val stepW = width / steps
        for (i in 0 until steps) {
            val idx = if (reverse) (steps - 1 - i) else i
            val v = (16f + (222f * idx / max(1, steps - 1))).roundToInt().coerceIn(0, 255)
            fillPaint.color = AndroidColor.rgb(v, v, v)
            canvas.drawRect(left + i * stepW, top, left + (i + 1) * stepW + 0.5f, top + height, fillPaint)
        }
    }

    private fun drawVerticalGrayscaleSteps(
        canvas: AndroidCanvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        steps: Int
    ) {
        val stepH = height / steps
        for (i in 0 until steps) {
            val v = (20f + (215f * i / max(1, steps - 1))).roundToInt().coerceIn(0, 255)
            fillPaint.color = AndroidColor.rgb(v, v, v)
            canvas.drawRect(left, top + i * stepH, left + width, top + (i + 1) * stepH + 0.5f, fillPaint)
        }
    }

    private fun drawVerticalGrill(
        canvas: AndroidCanvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        pairs: Int,
        c1: Int,
        c2: Int
    ) {
        val totalStripes = max(2, pairs * 2)
        val stripeW = width / totalStripes
        for (i in 0 until totalStripes) {
            fillPaint.color = if (i % 2 == 0) c1 else c2
            canvas.drawRect(left + i * stripeW, top, left + (i + 1) * stripeW + 0.4f, top + height, fillPaint)
        }
    }

    private fun drawSinusoidalGrill(
        canvas: AndroidCanvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        cycles: Int
    ) {
        val steps = max(16, cycles * 6)
        val dx = width / steps
        for (i in 0 until steps) {
            val phase = (i.toFloat() / steps) * cycles * 2f * PI.toFloat()
            val v = (128f + 106f * sin(phase)).roundToInt().coerceIn(0, 255)
            fillPaint.color = AndroidColor.rgb(v, v, v)
            canvas.drawRect(left + i * dx, top, left + (i + 1) * dx + 0.5f, top + height, fillPaint)
        }
    }

    private fun drawDiagonalResolutionBox(
        canvas: AndroidCanvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        light: Int,
        dark: Int
    ) {
        canvas.save()
        scratchRect.set(left, top, left + width, top + height)
        canvas.clipRect(scratchRect)
        fillPaint.color = dark
        canvas.drawRect(scratchRect, fillPaint)
        strokePaint.color = light
        val step = max(6f, min(width, height) * 0.08f)
        strokePaint.strokeWidth = step * 0.45f
        var offset = -height
        while (offset < width + height) {
            canvas.drawLine(left + offset, top, left + offset + height, top + height, strokePaint)
            offset += step
        }
        canvas.restore()
    }

    private fun drawBullseye(
        canvas: AndroidCanvas,
        cx: Float,
        cy: Float,
        maxR: Float,
        light: Int,
        dark: Int,
        rings: Int
    ) {
        for (i in rings downTo 1) {
            val r = maxR * (i.toFloat() / rings)
            fillPaint.color = if (i % 2 == 0) light else dark
            canvas.drawCircle(cx, cy, r, fillPaint)
        }
    }

    private fun drawNumberedCornerCircle(
        canvas: AndroidCanvas,
        cx: Float,
        cy: Float,
        r: Float,
        label: String,
        light: Int,
        dark: Int
    ) {
        drawBullseye(canvas, cx, cy, r, light, dark, 4)
        fillPaint.color = dark
        canvas.drawRect(cx - r * 0.55f, cy - r * 0.28f, cx + r * 0.55f, cy + r * 0.28f, fillPaint)
        textPaint.color = light
        textPaint.textSize = r * 0.42f
        drawCenteredText(canvas, label, cx, cy)
    }

    private fun drawResolutionWedge(
        canvas: AndroidCanvas,
        cx: Float,
        cy: Float,
        centerAngleDeg: Float,
        innerR: Float,
        outerR: Float,
        spreadDeg: Int,
        lines: Int,
        light: Int,
        dark: Int
    ) {
        val halfSpread = spreadDeg.toFloat()
        val aStart = (centerAngleDeg - halfSpread) * (PI.toFloat() / 180f)
        val aEnd = (centerAngleDeg + halfSpread) * (PI.toFloat() / 180f)

        scratchPath.reset()
        scratchPath.moveTo(cx + cos(aStart) * innerR, cy + sin(aStart) * innerR)
        scratchPath.lineTo(cx + cos(aStart) * outerR, cy + sin(aStart) * outerR)
        scratchPath.lineTo(cx + cos(aEnd) * outerR, cy + sin(aEnd) * outerR)
        scratchPath.lineTo(cx + cos(aEnd) * innerR, cy + sin(aEnd) * innerR)
        scratchPath.close()
        fillPaint.color = dark
        canvas.drawPath(scratchPath, fillPaint)

        strokePaint.color = light
        strokePaint.strokeWidth = max(1.2f, (outerR - innerR) * 0.012f)
        for (i in 0 until lines) {
            val t = i.toFloat() / max(1, lines - 1)
            val angle = (centerAngleDeg - halfSpread + t * 2f * halfSpread) * (PI.toFloat() / 180f)
            canvas.drawLine(
                cx + cos(angle) * innerR,
                cy + sin(angle) * innerR,
                cx + cos(angle) * outerR,
                cy + sin(angle) * outerR,
                strokePaint
            )
        }
    }

    private fun drawCenteredText(canvas: AndroidCanvas, text: String, cx: Float, cy: Float) {
        textPaint.getTextBounds(text, 0, text.length, textBounds)
        val y = cy - textBounds.exactCenterY()
        canvas.drawText(text, cx, y, textPaint)
    }

    companion object {
        private val SMPTE_75_COLORS = intArrayOf(
            AndroidColor.rgb(191, 191, 191),
            AndroidColor.rgb(191, 191, 0),
            AndroidColor.rgb(0, 191, 191),
            AndroidColor.rgb(0, 191, 0),
            AndroidColor.rgb(191, 0, 191),
            AndroidColor.rgb(191, 0, 0),
            AndroidColor.rgb(0, 0, 191)
        )

        private val PM5544_COLORS = intArrayOf(
            AndroidColor.rgb(191, 191, 0),
            AndroidColor.rgb(0, 191, 191),
            AndroidColor.rgb(0, 191, 0),
            AndroidColor.rgb(191, 0, 191),
            AndroidColor.rgb(191, 0, 0),
            AndroidColor.rgb(0, 0, 191)
        )

        private val EBU_75_COLORS = intArrayOf(
            AndroidColor.rgb(191, 191, 191),
            AndroidColor.rgb(191, 191, 0),
            AndroidColor.rgb(0, 191, 191),
            AndroidColor.rgb(0, 191, 0),
            AndroidColor.rgb(191, 0, 191),
            AndroidColor.rgb(191, 0, 0),
            AndroidColor.rgb(0, 0, 191),
            AndroidColor.rgb(16, 16, 16)
        )

        private val EBU_100_COLORS = intArrayOf(
            AndroidColor.rgb(255, 255, 255),
            AndroidColor.rgb(255, 255, 0),
            AndroidColor.rgb(0, 255, 255),
            AndroidColor.rgb(0, 255, 0),
            AndroidColor.rgb(255, 0, 255),
            AndroidColor.rgb(255, 0, 0),
            AndroidColor.rgb(0, 0, 255),
            AndroidColor.rgb(0, 0, 0)
        )
    }
}

/**
 * Background calibration layer placed behind Home/Settings/menus with readability scrim.
 */
@Composable
fun StormTvCalibrationBackgroundLayer(
    mode: TvCalibrationMode,
    enabled: Boolean,
    opacity: Float = 0.24f,
    isDarkTheme: Boolean = true,
    modifier: Modifier = Modifier
) {
    if (!enabled || mode == TvCalibrationMode.OFF) return

    val snowRenderer = remember { WhiteSnowNoiseRenderer() }
    val cardPainter = remember { TvTestCardPainter() }
    var frameTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(mode, enabled) {
        if (enabled && mode == TvCalibrationMode.WHITE_SNOW) {
            var lastStepNanos = 0L
            while (true) {
                withFrameNanos { frameNanos ->
                    if (lastStepNanos == 0L || frameNanos - lastStepNanos >= 42_000_000L) {
                        lastStepNanos = frameNanos
                        snowRenderer.advanceFrame()
                        frameTick++
                    }
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Read frameTick inside draw scope for invalidation on ~24fps snow frames
            val tickSnapshot = frameTick
            if (tickSnapshot >= 0) {
                drawIntoCanvas { canvas ->
                    cardPainter.draw(
                        canvas = canvas.nativeCanvas,
                        mode = mode,
                        width = size.width,
                        height = size.height,
                        alpha = opacity.coerceIn(0.05f, 0.85f),
                        snowRenderer = snowRenderer
                    )
                }
            }
        }

        // Readability scrim to guarantee 100% foreground UI legibility
        val scrimColor = if (isDarkTheme) {
            Color(0xFF0A0C12).copy(alpha = 0.42f)
        } else {
            Color(0xFFF6F7FA).copy(alpha = 0.56f)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimColor)
        )
    }
}

/**
 * Fullscreen interactive TV calibration screen (TV Calibration) supporting touch and gamepad.
 */
@Composable
fun StormTvCalibrationFullscreenDialog(
    initialMode: TvCalibrationMode,
    backgroundEnabled: Boolean,
    onSelectMode: (TvCalibrationMode) -> Unit,
    onToggleBackground: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    modeLabel: (TvCalibrationMode) -> String = { defaultTvModeLabel(it) },
    titleText: String = "TV Calibration",
    backgroundToggleLabel: String = "Use as App Background",
    hudHintText: String = "L1/R1 or Left/Right - change pattern | A/OK - hide HUD | B/Back - exit",
    closeLabel: String = "Close"
) {
    val startMode = if (initialMode == TvCalibrationMode.OFF) {
        TvCalibrationMode.WHITE_SNOW
    } else {
        initialMode
    }

    var currentMode by remember(startMode) { mutableStateOf(startMode) }
    var bgActive by remember(backgroundEnabled) { mutableStateOf(backgroundEnabled) }
    var hudVisible by remember { mutableStateOf(true) }
    var frameTick by remember { mutableIntStateOf(0) }

    val snowRenderer = remember { WhiteSnowNoiseRenderer() }
    val cardPainter = remember { TvTestCardPainter() }
    val rootFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { rootFocusRequester.requestFocus() }
    }

    LaunchedEffect(currentMode) {
        if (currentMode == TvCalibrationMode.WHITE_SNOW) {
            var lastStepNanos = 0L
            while (true) {
                withFrameNanos { frameNanos ->
                    if (lastStepNanos == 0L || frameNanos - lastStepNanos >= 42_000_000L) {
                        lastStepNanos = frameNanos
                        snowRenderer.advanceFrame()
                        frameTick++
                    }
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .focusRequester(rootFocusRequester)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionLeft, Key.ButtonL1 -> {
                            val prev = TvCalibrationMode.prevPattern(currentMode)
                            currentMode = prev
                            onSelectMode(prev)
                            true
                        }
                        Key.DirectionRight, Key.ButtonR1 -> {
                            val next = TvCalibrationMode.nextPattern(currentMode)
                            currentMode = next
                            onSelectMode(next)
                            true
                        }
                        Key.DirectionCenter, Key.ButtonA, Key.Enter, Key.Spacebar -> {
                            hudVisible = !hudVisible
                            true
                        }
                        Key.Back, Key.ButtonB, Key.Escape -> {
                            onDismiss()
                            true
                        }
                        else -> false
                    }
                }
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null
                ) {
                    hudVisible = !hudVisible
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val tickSnapshot = frameTick
                if (tickSnapshot >= 0) {
                    drawIntoCanvas { canvas ->
                        cardPainter.draw(
                            canvas = canvas.nativeCanvas,
                            mode = currentMode,
                            width = size.width,
                            height = size.height,
                            alpha = 1f,
                            snowRenderer = snowRenderer
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = hudVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 16.dp, start = 16.dp, end = 16.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xCC111622))
                        .border(1.dp, Color(0x5538BDF8), RoundedCornerShape(14.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            BasicText(
                                text = "$titleText - ${modeLabel(currentMode)}",
                                style = TextStyle(
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                            BasicText(
                                text = hudHintText,
                                style = TextStyle(
                                    color = Color(0xFFB8C4D9),
                                    fontSize = 11.sp
                                )
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF2B354B))
                                .border(1.dp, Color(0x6638BDF8), RoundedCornerShape(10.dp))
                                .clickable(onClick = onDismiss)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            BasicText(
                                text = closeLabel,
                                style = TextStyle(
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = hudVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                        .background(Color(0xD8111622))
                        .border(1.dp, Color(0x4438BDF8), RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TvCalibrationMode.selectableModes.forEach { item ->
                                val selected = item == currentMode
                                val bgColor = if (selected) {
                                    Color(0xFF00B4D8)
                                } else {
                                    Color(0xFF232B3D)
                                }
                                val borderColor = if (selected) {
                                    Color.White
                                } else {
                                    Color(0xFF3A4660)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(bgColor)
                                        .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                                        .clickable {
                                            currentMode = item
                                            onSelectMode(item)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    BasicText(
                                        text = modeLabel(item),
                                        style = TextStyle(
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    val checked = !bgActive
                                    bgActive = checked
                                    onToggleBackground(checked)
                                    if (checked) {
                                        onSelectMode(currentMode)
                                    }
                                }
                                .padding(vertical = 4.dp)
                        ) {
                            BasicText(
                                text = backgroundToggleLabel,
                                style = TextStyle(
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Box(
                                modifier = Modifier
                                    .width(46.dp)
                                    .height(26.dp)
                                    .clip(CircleShape)
                                    .background(if (bgActive) Color(0xFF00D4FF) else Color(0xFF334155))
                                    .border(1.dp, if (bgActive) Color.White else Color(0xFF64748B), CircleShape)
                                    .padding(3.dp),
                                contentAlignment = if (bgActive) Alignment.CenterEnd else Alignment.CenterStart
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun defaultTvModeLabel(mode: TvCalibrationMode): String {
    return when (mode) {
        TvCalibrationMode.OFF -> "Off"
        TvCalibrationMode.WHITE_SNOW -> "White Snow"
        TvCalibrationMode.UEIT -> "UEIT-0167"
        TvCalibrationMode.TIT_0249 -> "TIT-0249"
        TvCalibrationMode.SMPTE -> "SMPTE"
        TvCalibrationMode.PM5544 -> "Philips PM5544"
        TvCalibrationMode.EBU -> "EBU"
        TvCalibrationMode.FUBK -> "Telefunken FuBK"
        TvCalibrationMode.INDIAN_HEAD -> "RCA Indian Head"
    }
}

/**
 * Pure Android View drawing the exact same WHITE_SNOW + 7 TV test cards on android.graphics.Canvas
 * for Template C XML SettingsActivity / RomListActivity without requiring Compose root rewrites.
 */
class StormTvCalibrationOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var mode: TvCalibrationMode = TvCalibrationMode.OFF
        set(value) {
            if (field != value) {
                field = value
                updateAnimationState()
                invalidate()
            }
        }

    var overlayEnabled: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateAnimationState()
                invalidate()
            }
        }

    var overlayOpacity: Float = 0.24f
        set(value) {
            val clamped = value.coerceIn(0.05f, 1.0f)
            if (field != clamped) {
                field = clamped
                invalidate()
            }
        }

    var isDarkTheme: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var showReadabilityScrim: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val snowRenderer = WhiteSnowNoiseRenderer()
    private val cardPainter = TvTestCardPainter()
    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var attached = false
    private var animRunning = false
    private var lastFrameNanos = 0L

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!animRunning) return
            if (lastFrameNanos == 0L || frameTimeNanos - lastFrameNanos >= 42_000_000L) {
                lastFrameNanos = frameTimeNanos
                snowRenderer.advanceFrame()
                invalidate()
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        updateAnimationState()
    }

    override fun onDetachedFromWindow() {
        attached = false
        stopAnimation()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateAnimationState()
    }

    private fun updateAnimationState() {
        val shouldAnimate = attached &&
            visibility == VISIBLE &&
            overlayEnabled &&
            mode == TvCalibrationMode.WHITE_SNOW
        if (shouldAnimate && !animRunning) {
            animRunning = true
            lastFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        } else if (!shouldAnimate && animRunning) {
            stopAnimation()
        }
    }

    private fun stopAnimation() {
        if (animRunning) {
            animRunning = false
            Choreographer.getInstance().removeFrameCallback(frameCallback)
        }
    }

    override fun onDraw(canvas: AndroidCanvas) {
        super.onDraw(canvas)
        if (!overlayEnabled || mode == TvCalibrationMode.OFF) return

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 1f || h <= 1f) return

        cardPainter.draw(
            canvas = canvas,
            mode = mode,
            width = w,
            height = h,
            alpha = overlayOpacity,
            snowRenderer = snowRenderer
        )

        if (showReadabilityScrim) {
            scrimPaint.color = if (isDarkTheme) {
                AndroidColor.argb(108, 10, 12, 18)
            } else {
                AndroidColor.argb(142, 246, 247, 250)
            }
            canvas.drawRect(0f, 0f, w, h, scrimPaint)
        }
    }
}
