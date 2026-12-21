package me.magnum.melonds.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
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
 * Block 22/23 TV calibration modes: analog CRT white snow + 7 classic broadcast test cards.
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

                val a = x and 0xFF
                val b = (x ushr 8) and 0xFF
                val softLuma = ((a + b) ushr 1)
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
 * Shared android.graphics.Canvas renderer for all 7 authentic classic broadcast TV test cards.
 * Uses aspect-correct 4:3 framing so circles remain true circles on all screen aspect ratios.
 */
class TvTestCardPainter(private val appContext: Context? = null) {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val clipPath = Path()
    private val scratchPath = Path()
    private val scratchRect = RectF()
    private val srcRect = Rect()
    private val textBounds = Rect()
    private var indianHeadBitmap: Bitmap? = null
    private var indianHeadLookupDone: Boolean = false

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
                TvCalibrationMode.UEIT -> drawIn4x3(canvas, width, height, AndroidColor.rgb(64, 64, 64)) { fx, fy, fw, fh ->
                    drawUeit(canvas, fx, fy, fw, fh)
                }
                TvCalibrationMode.TIT_0249 -> drawIn4x3(canvas, width, height, AndroidColor.rgb(42, 42, 42)) { fx, fy, fw, fh ->
                    drawTit0249(canvas, fx, fy, fw, fh)
                }
                TvCalibrationMode.SMPTE -> drawSmpte(canvas, width, height)
                TvCalibrationMode.PM5544 -> drawIn4x3(canvas, width, height, AndroidColor.rgb(64, 64, 64)) { fx, fy, fw, fh ->
                    drawPm5544(canvas, fx, fy, fw, fh)
                }
                TvCalibrationMode.EBU -> drawEbu(canvas, width, height)
                TvCalibrationMode.FUBK -> drawIn4x3(canvas, width, height, AndroidColor.rgb(62, 62, 62)) { fx, fy, fw, fh ->
                    drawFubk(canvas, fx, fy, fw, fh)
                }
                TvCalibrationMode.INDIAN_HEAD -> drawIn4x3(canvas, width, height, AndroidColor.rgb(18, 18, 18)) { fx, fy, fw, fh ->
                    drawIndianHead(canvas, fx, fy, fw, fh)
                }
                TvCalibrationMode.OFF, TvCalibrationMode.WHITE_SNOW -> Unit
            }
        } finally {
            canvas.restoreToCount(saveLayerCount)
        }
    }

    private inline fun drawIn4x3(
        canvas: AndroidCanvas,
        w: Float,
        h: Float,
        letterboxColor: Int,
        drawCard: (fx: Float, fy: Float, fw: Float, fh: Float) -> Unit
    ) {
        fillPaint.color = letterboxColor
        canvas.drawRect(0f, 0f, w, h, fillPaint)
        val targetAspect = 4f / 3f
        val fw: Float
        val fh: Float
        if (w / h > targetAspect) {
            fh = h
            fw = fh * targetAspect
        } else {
            fw = w
            fh = fw / targetAspect
        }
        val fx = (w - fw) * 0.5f
        val fy = (h - fh) * 0.5f
        canvas.save()
        canvas.clipRect(fx, fy, fx + fw, fy + fh)
        drawCard(fx, fy, fw, fh)
        canvas.restore()
    }

    private fun drawUeit(canvas: AndroidCanvas, fx: Float, fy: Float, fw: Float, fh: Float) {
        val gridBg = AndroidColor.rgb(112, 112, 112)
        val gridLine = AndroidColor.rgb(198, 198, 198)
        val circleBg = AndroidColor.rgb(180, 180, 180)
        val darkBlock = AndroidColor.rgb(102, 102, 102)
        val white = AndroidColor.rgb(255, 255, 255)
        val black = AndroidColor.rgb(0, 0, 0)

        fillPaint.color = gridBg
        canvas.drawRect(fx, fy, fx + fw, fy + fh, fillPaint)

        // Authentic medium-dark gray alignment grid
        val cols = 16
        val rows = 12
        val bx = fw * 0.03f
        val by = fh * 0.032f
        val iw = fw - 2f * bx
        val ih = fh - 2f * by
        val cellW = iw / cols
        val cellH = ih / rows

        strokePaint.color = gridLine
        strokePaint.strokeWidth = max(1.1f, fw * 0.0024f)
        for (c in 0..cols) {
            val x = fx + bx + c * cellW
            canvas.drawLine(x, fy + by, x, fy + by + ih, strokePaint)
        }
        for (r in 0..rows) {
            val y = fy + by + r * cellH
            canvas.drawLine(fx + bx, y, fx + bx + iw, y, strokePaint)
        }

        // B/W castellated outer border matching reference ticks
        for (c in 0 until cols) {
            val x = fx + bx + c * cellW
            val x2 = x + cellW
            fillPaint.color = if (c % 2 == 0) white else black
            canvas.drawRect(x, fy, x2, fy + by * 0.55f, fillPaint)
            canvas.drawRect(x, fy + fh - by * 0.55f, x2, fy + fh, fillPaint)
            fillPaint.color = if (c % 2 == 0) black else white
            canvas.drawRect(x, fy + by * 0.55f, x2, fy + by, fillPaint)
            canvas.drawRect(x, fy + fh - by, x2, fy + fh - by * 0.55f, fillPaint)
        }
        for (r in 0 until rows) {
            val y = fy + by + r * cellH
            val y2 = y + cellH
            fillPaint.color = if (r % 2 == 0) white else black
            canvas.drawRect(fx, y, fx + bx * 0.55f, y2, fillPaint)
            canvas.drawRect(fx + fw - bx * 0.55f, y, fx + fw, y2, fillPaint)
            fillPaint.color = if (r % 2 == 0) black else white
            canvas.drawRect(fx + bx * 0.55f, y, fx + bx, y2, fillPaint)
            canvas.drawRect(fx + fw - bx, y, fx + fw - bx * 0.55f, y2, fillPaint)
        }
        // Solid white corner caps
        fillPaint.color = white
        canvas.drawRect(fx, fy, fx + bx, fy + by, fillPaint)
        canvas.drawRect(fx + fw - bx, fy, fx + fw, fy + by, fillPaint)
        canvas.drawRect(fx, fy + fh - by, fx + bx, fy + fh, fillPaint)
        canvas.drawRect(fx + fw - bx, fy + fh - by, fx + fw, fy + fh, fillPaint)

        // Large central light-gray circle
        val cx = fx + fw * 0.5f
        val cy = fy + fh * 0.5f
        val mainR = fh * 0.415f
        fillPaint.color = circleBg
        canvas.drawCircle(cx, cy, mainR, fillPaint)

        // Top and bottom dark tile blocks inside center circle
        val topTileY = fy + fh * 0.112f
        val botTileY = fy + fh * 0.838f
        val tileH = fh * 0.024f
        val tileGap = fw * 0.004f
        for (rowIdx in 0..1) {
            val ryTop = topTileY + rowIdx * (tileH + tileGap)
            val ryBot = botTileY + rowIdx * (tileH + tileGap)
            val totalW = fw * 0.156f
            val tw = (totalW - tileGap * 2f) / 3f
            fillPaint.color = darkBlock
            for (k in 0..2) {
                val tx = cx - totalW * 0.5f + k * (tw + tileGap)
                canvas.drawRect(tx, ryTop, tx + tw, ryTop + tileH, fillPaint)
                canvas.drawRect(tx, ryBot, tx + tw, ryBot + tileH, fillPaint)
            }
        }
        // Wider row of 10 dark squares just above pastel bars
        val sqY = fy + fh * 0.192f
        val sqH = fh * 0.042f
        val sqW = fw * 0.036f
        val sqGap = fw * 0.005f
        val totalSqW = 10f * sqW + 9f * sqGap
        fillPaint.color = darkBlock
        for (k in 0 until 10) {
            val sx = cx - totalSqW * 0.5f + k * (sqW + sqGap)
            canvas.drawRect(sx, sqY, sx + sqW, sqY + sqH, fillPaint)
        }

        // Row 1: Pastel 6 color bars + flanking light/dark gray blocks
        val pastelTop = fy + fh * 0.242f
        val pastelBot = fy + fh * 0.340f
        drawColorBarStrip(canvas, fx + bx, pastelTop, iw, pastelBot - pastelTop, UEIT_PASTEL_COLORS)

        // Row 2: 10-step grayscale row (black to white + flanking black caps)
        val grayTop = fy + fh * 0.340f
        val grayBot = fy + fh * 0.398f
        fillPaint.color = black
        canvas.drawRect(fx + bx, grayTop, fx + bx + iw, grayBot, fillPaint)
        val gsLeft = fx + fw * 0.148f
        val gsWidth = fw * 0.704f
        drawGrayscaleStepsRaw(canvas, gsLeft, grayTop, gsWidth, grayBot - grayTop, 9)

        // Row 3: Chroma alternating strips (clipped cleanly inside circle width)
        canvas.save()
        clipPath.reset()
        clipPath.addCircle(cx, cy, mainR, Path.Direction.CW)
        canvas.clipPath(clipPath)

        val chromaTop = fy + fh * 0.398f
        val chromaBot = fy + fh * 0.448f
        val chromaLeft = fx + fw * 0.188f
        val chromaRight = fx + fw * 0.812f
        val chromaW = chromaRight - chromaLeft
        val stripCount = 30
        val stripW = chromaW / stripCount
        val sec1 = intArrayOf(AndroidColor.rgb(96, 191, 96), AndroidColor.rgb(191, 96, 191))
        val sec2 = intArrayOf(AndroidColor.rgb(191, 191, 96), AndroidColor.rgb(96, 96, 191))
        val sec3 = intArrayOf(AndroidColor.rgb(191, 96, 96), AndroidColor.rgb(96, 191, 191))
        for (i in 0 until stripCount) {
            val sx = chromaLeft + i * stripW
            fillPaint.color = when {
                i < 10 -> sec1[i % 2]
                i < 20 -> sec2[(i - 10) % 2]
                else -> sec3[(i - 20) % 2]
            }
            canvas.drawRect(sx, chromaTop, sx + stripW + 0.5f, chromaBot, fillPaint)
        }

        // Row 4: Center linearity ramps + 4 dark gray square blocks
        val linTop = fy + fh * 0.450f
        val linBot = fy + fh * 0.552f
        val linMidY = (linTop + linBot) * 0.5f
        val leftZoneR = fx + fw * 0.386f
        val rightZoneL = fx + fw * 0.614f
        // Left upper light-gray, lower black with white diagonal ramp
        fillPaint.color = AndroidColor.rgb(191, 191, 191)
        canvas.drawRect(fx + fw * 0.18f, linTop, leftZoneR, linMidY, fillPaint)
        fillPaint.color = black
        canvas.drawRect(fx + fw * 0.18f, linMidY, leftZoneR, linBot, fillPaint)
        strokePaint.color = white
        strokePaint.strokeWidth = max(1.2f, fh * 0.004f)
        canvas.drawLine(fx + fw * 0.21f, linBot - 1f, leftZoneR - fw * 0.02f, linMidY + 1f, strokePaint)
        // Small vertical reference tick on far left
        fillPaint.color = black
        canvas.drawRect(fx + fw * 0.203f, linTop, fx + fw * 0.209f, linMidY, fillPaint)
        // Right upper black with white diagonal ramp, lower light-gray
        fillPaint.color = black
        canvas.drawRect(rightZoneL, linTop, fx + fw * 0.82f, linMidY, fillPaint)
        fillPaint.color = AndroidColor.rgb(191, 191, 191)
        canvas.drawRect(rightZoneL, linMidY, fx + fw * 0.82f, linBot, fillPaint)
        strokePaint.color = white
        canvas.drawLine(rightZoneL + fw * 0.02f, linMidY - 1f, fx + fw * 0.79f, linTop + 1f, strokePaint)
        // Central 2 solid dark blocks with thin white cross inside middle
        fillPaint.color = darkBlock
        val blockW = fw * 0.072f
        canvas.drawRect(leftZoneR, linTop, leftZoneR + blockW, linBot, fillPaint)
        canvas.drawRect(rightZoneL - blockW, linTop, rightZoneL, linBot, fillPaint)
        strokePaint.color = white
        strokePaint.strokeWidth = max(1f, fw * 0.002f)
        canvas.drawLine(cx - fw * 0.045f, linMidY, cx + fw * 0.045f, linMidY, strokePaint)
        canvas.drawLine(cx, linTop, cx, linBot, strokePaint)
        // Tiny white dots inside dark blocks
        fillPaint.color = white
        canvas.drawRect(leftZoneR + blockW * 0.48f, linMidY - 1f, leftZoneR + blockW * 0.52f, linMidY + 1f, fillPaint)
        canvas.drawRect(rightZoneL - blockW * 0.52f, linMidY - 1f, rightZoneL - blockW * 0.48f, linMidY + 1f, fillPaint)

        // Row 5: Smooth green-to-magenta gradient
        val gradTop = fy + fh * 0.552f
        val gradBot = fy + fh * 0.605f
        fillPaint.shader = LinearGradient(
            fx + fw * 0.18f, gradTop, fx + fw * 0.82f, gradTop,
            AndroidColor.rgb(0, 232, 0), AndroidColor.rgb(255, 0, 255),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(fx + fw * 0.18f, gradTop, fx + fw * 0.82f, gradBot, fillPaint)
        fillPaint.shader = null

        canvas.restore()

        // Row 6: Full-width multiburst band labeled "2 3 4 5 4 3 2"
        val mbTop = fy + fh * 0.605f
        val mbBot = fy + fh * 0.660f
        val mbLeft = fx + bx
        val mbSegs = intArrayOf(12, 18, 26, 36, 26, 18, 12, 10)
        val mbLabels = arrayOf("2", "3", "4", "5", "4", "3", "2", "")
        val mbSegW = iw / mbSegs.size
        for (i in mbSegs.indices) {
            val sx = mbLeft + i * mbSegW
            drawVerticalGrill(
                canvas, sx, mbTop, mbSegW, mbBot - mbTop, mbSegs[i],
                AndroidColor.rgb(188, 188, 188), AndroidColor.rgb(48, 48, 48)
            )
            if (mbLabels[i].isNotEmpty()) {
                fillPaint.color = AndroidColor.rgb(112, 112, 112)
                canvas.drawRect(sx + mbSegW * 0.02f, mbTop + (mbBot - mbTop) * 0.16f, sx + mbSegW * 0.18f, mbBot - (mbBot - mbTop) * 0.14f, fillPaint)
                textPaint.color = white
                textPaint.textSize = (mbBot - mbTop) * 0.60f
                drawCenteredText(canvas, mbLabels[i], sx + mbSegW * 0.10f, (mbTop + mbBot) * 0.5f)
            }
        }

        // Row 7: Full 75% color bars (75% Gray/Yellow/Cyan/Green/Magenta/Red/Blue/Black)
        val fullTop = fy + fh * 0.660f
        val fullBot = fy + fh * 0.760f
        drawColorBarStrip(canvas, fx + bx, fullTop, iw, fullBot - fullTop, UEIT_FULL_COLORS)

        // Row 8: Bottom alternating black / light-gray squares
        val sqBotTop = fy + fh * 0.760f
        val sqBotBot = fy + fh * 0.812f
        val botCount = 15
        val botStepW = iw / botCount
        fillPaint.color = AndroidColor.rgb(198, 198, 198)
        canvas.drawRect(fx + bx, sqBotTop, fx + bx + iw, sqBotBot, fillPaint)
        fillPaint.color = black
        for (i in 0 until botCount) {
            if (i % 2 == 1) {
                val sx = fx + bx + i * botStepW
                canvas.drawRect(sx + botStepW * 0.1f, sqBotTop + 1f, sx + botStepW * 0.9f, sqBotBot - 1f, fillPaint)
            }
        }

        // 4 corner light-gray circles with "3" / "4" multiburst blocks
        val cR = fh * 0.102f
        drawUeitCornerCircle(canvas, fx + fw * 0.150f, fy + fh * 0.140f, cR, "3", "4", circleBg, darkBlock, black)
        drawUeitCornerCircle(canvas, fx + fw * 0.850f, fy + fh * 0.140f, cR, "3", "4", circleBg, darkBlock, black)
        drawUeitCornerCircle(canvas, fx + fw * 0.150f, fy + fh * 0.860f, cR, "4", "3", circleBg, darkBlock, black)
        drawUeitCornerCircle(canvas, fx + fw * 0.850f, fy + fh * 0.860f, cR, "4", "3", circleBg, darkBlock, black)
    }

    private fun drawUeitCornerCircle(
        canvas: AndroidCanvas,
        cx: Float,
        cy: Float,
        r: Float,
        topLabel: String,
        botLabel: String,
        circleBg: Int,
        darkBlock: Int,
        black: Int
    ) {
        fillPaint.color = circleBg
        canvas.drawCircle(cx, cy, r, fillPaint)

        val bx = cx - r * 0.34f
        val bw = r * 0.82f
        val bh = r * 0.34f
        val topY = cy - r * 0.48f
        val botY = cy + r * 0.14f

        // Top and bottom fine multiburst grills
        drawVerticalGrill(canvas, bx, topY, bw, bh, 14, AndroidColor.rgb(210, 210, 210), AndroidColor.rgb(42, 42, 42))
        drawVerticalGrill(canvas, bx, botY, bw, bh, 14, AndroidColor.rgb(210, 210, 210), AndroidColor.rgb(42, 42, 42))
        // Solid gray midline inside each corner grill
        fillPaint.color = darkBlock
        canvas.drawRect(bx, topY + bh * 0.62f, bx + bw * 0.46f, topY + bh, fillPaint)
        canvas.drawRect(bx + bw * 0.54f, topY + bh * 0.62f, bx + bw, topY + bh, fillPaint)
        canvas.drawRect(bx, botY, bx + bw * 0.46f, botY + bh * 0.38f, fillPaint)
        canvas.drawRect(bx + bw * 0.54f, botY, bx + bw, botY + bh * 0.38f, fillPaint)

        textPaint.color = black
        textPaint.textSize = r * 0.32f
        drawCenteredText(canvas, topLabel, cx - r * 0.52f, topY + bh * 0.5f)
        drawCenteredText(canvas, botLabel, cx - r * 0.52f, botY + bh * 0.5f)
    }

    private fun drawTit0249(canvas: AndroidCanvas, fx: Float, fy: Float, fw: Float, fh: Float) {
        val white = AndroidColor.rgb(248, 248, 248)
        val gray = AndroidColor.rgb(112, 112, 112)
        val black = AndroidColor.rgb(10, 10, 10)

        fillPaint.color = white
        canvas.drawRect(fx, fy, fx + fw, fy + fh, fillPaint)

        val colW = fw / 8f
        val rowH = fh / 6f

        // Gray outer border blocks
        fillPaint.color = gray
        canvas.drawRect(fx, fy, fx + fw, fy + rowH, fillPaint)
        canvas.drawRect(fx, fy + fh - rowH, fx + fw, fy + fh, fillPaint)
        canvas.drawRect(fx, fy + rowH, fx + colW, fy + fh - rowH, fillPaint)
        canvas.drawRect(fx + fw - colW, fy + rowH, fx + fw, fy + fh - rowH, fillPaint)

        // Corner extended gray blocks (2x1.8 area around corner circles)
        canvas.drawRect(fx, fy, fx + colW * 2f, fy + rowH * 1.82f, fillPaint)
        canvas.drawRect(fx + fw - colW * 2f, fy, fx + fw, fy + rowH * 1.82f, fillPaint)
        canvas.drawRect(fx, fy + fh - rowH * 1.82f, fx + colW * 2f, fy + fh, fillPaint)
        canvas.drawRect(fx + fw - colW * 2f, fy + fh - rowH * 1.82f, fx + fw, fy + fh, fillPaint)

        // Crisp inner white grid cells
        fillPaint.color = white
        canvas.drawRect(fx + colW, fy + rowH, fx + fw - colW, fy + fh - rowH, fillPaint)
        // Re-fill gray corner blocks inside 1..2 cols
        fillPaint.color = gray
        canvas.drawRect(fx + colW, fy + rowH, fx + colW * 2f, fy + rowH * 1.82f, fillPaint)
        canvas.drawRect(fx + fw - colW * 2f, fy + rowH, fx + fw - colW, fy + rowH * 1.82f, fillPaint)
        canvas.drawRect(fx + colW, fy + fh - rowH * 1.82f, fx + colW * 2f, fy + fh - rowH, fillPaint)
        canvas.drawRect(fx + fw - colW * 2f, fy + fh - rowH * 1.82f, fx + fw - colW, fy + fh - rowH, fillPaint)

        // Black frame grid lines
        strokePaint.color = black
        strokePaint.strokeWidth = max(1.6f, fw * 0.0052f)
        for (c in 0..8) {
            val x = fx + c * colW
            if (c == 0 || c == 8) {
                canvas.drawLine(x, fy, x, fy + fh, strokePaint)
            } else if (c == 1 || c == 7) {
                canvas.drawLine(x, fy + rowH, x, fy + fh - rowH, strokePaint)
            } else {
                canvas.drawLine(x, fy, x, fy + rowH, strokePaint)
                canvas.drawLine(x, fy + fh - rowH, x, fy + fh, strokePaint)
            }
        }
        for (r in 0..6) {
            val y = fy + r * rowH
            canvas.drawLine(fx, y, fx + fw, y, strokePaint)
        }
        // Extra inner square borders separating the side resolution boxes
        canvas.drawLine(fx + colW * 2f, fy + rowH, fx + colW * 2f, fy + fh - rowH, strokePaint)
        canvas.drawLine(fx + fw - colW * 2f, fy + rowH, fx + fw - colW * 2f, fy + fh - rowH, strokePaint)
        // Diagonal corner cross lines
        canvas.drawLine(fx + colW * 2f, fy + rowH, fx + colW * 3.1f, fy + rowH * 2.1f, strokePaint)
        canvas.drawLine(fx + fw - colW * 2f, fy + rowH, fx + fw - colW * 3.1f, fy + rowH * 2.1f, strokePaint)
        canvas.drawLine(fx + colW * 2f, fy + fh - rowH, fx + colW * 3.1f, fy + fh - rowH * 2.1f, strokePaint)
        canvas.drawLine(fx + fw - colW * 2f, fy + fh - rowH, fx + fw - colW * 3.1f, fy + fh - rowH * 2.1f, strokePaint)

        // Side label glyphs kept for post-circle foreground pass
        val sideLabels = arrayOf("\u0411", "\u0412", "\u0413", "\u0414")

        // Small side resolution bar boxes (200/300, 350/400, 450/500, 550/600)
        drawTitSideResBox(canvas, fx + colW * 1.5f, fy + rowH * 2.5f, colW * 0.8f, rowH * 0.8f, "200", "300", 3, black)
        drawTitSideResBox(canvas, fx + colW * 1.5f, fy + rowH * 3.5f, colW * 0.8f, rowH * 0.8f, "350", "400", 5, black)
        drawTitSideResBox(canvas, fx + fw - colW * 1.5f, fy + rowH * 2.5f, colW * 0.8f, rowH * 0.8f, "450", "500", 6, black)
        drawTitSideResBox(canvas, fx + fw - colW * 1.5f, fy + rowH * 3.5f, colW * 0.8f, rowH * 0.8f, "550", "600", 7, black)

        // Main central white circle with thick black outline
        val cx = fx + fw * 0.5f
        val cy = fy + fh * 0.5f
        val mainR = fh * 0.345f
        fillPaint.color = white
        canvas.drawCircle(cx, cy, mainR, fillPaint)
        strokePaint.color = black
        strokePaint.strokeWidth = max(2.2f, fh * 0.0085f)
        canvas.drawCircle(cx, cy, mainR, strokePaint)

        // 4 corner small concentric bullseyes
        val br = fh * 0.028f
        drawBullseyeRings(canvas, fx + colW * 1.76f, fy + rowH * 1.72f, br, white, black, 4)
        drawBullseyeRings(canvas, fx + fw - colW * 1.76f, fy + rowH * 1.72f, br, white, black, 4)
        drawBullseyeRings(canvas, fx + colW * 1.76f, fy + fh - rowH * 1.72f, br, white, black, 4)
        drawBullseyeRings(canvas, fx + fw - colW * 1.76f, fy + fh - rowH * 1.72f, br, white, black, 4)

        // 4 corner white circles with "3 4 5 6" wedges (sized so border labels 2, 7, B, D remain 100% visible)
        val cr = fh * 0.118f
        drawTitCornerCircle(canvas, fx + fw * 0.140f, fy + fh * 0.152f, cr, 0f, white, black)
        drawTitCornerCircle(canvas, fx + fw * 0.860f, fy + fh * 0.152f, cr, 90f, white, black)
        drawTitCornerCircle(canvas, fx + fw * 0.140f, fy + fh * 0.848f, cr, -90f, white, black)
        drawTitCornerCircle(canvas, fx + fw * 0.860f, fy + fh * 0.848f, cr, 180f, white, black)

        // Draw border labels and triangle markers above corner circles so 2, 7, B, D are never obscured
        textPaint.color = black
        textPaint.textSize = fh * 0.052f
        for (i in 0 until 6) {
            val baseX = fx + (i + 1.5f) * colW
            val tx = when (i) {
                0 -> baseX + colW * 0.24f
                5 -> baseX - colW * 0.24f
                else -> baseX
            }
            val lbl = (i + 2).toString()
            drawCenteredText(canvas, lbl, tx, fy + rowH * 0.34f)
            drawCenteredText(canvas, lbl, tx, fy + fh - rowH * 0.28f)
        }
        for (i in 0 until 4) {
            val ty = fy + (i + 1.5f) * rowH
            drawCenteredText(canvas, sideLabels[i], fx + colW * 0.28f, ty)
            drawCenteredText(canvas, sideLabels[i], fx + fw - colW * 0.28f, ty)
        }
        drawTriangleMarker(canvas, fx + colW * 1.48f, fy + rowH * 0.06f, fh * 0.022f, -90f, white, black)
        drawTriangleMarker(canvas, fx + fw - colW * 1.48f, fy + rowH * 0.06f, fh * 0.022f, -90f, white, black)
        drawTriangleMarker(canvas, fx + colW * 1.48f, fy + fh - rowH * 0.06f, fh * 0.022f, 90f, white, black)
        drawTriangleMarker(canvas, fx + fw - colW * 1.48f, fy + fh - rowH * 0.06f, fh * 0.022f, 90f, white, black)
        drawTriangleMarker(canvas, fx + colW * 0.06f, fy + rowH * 1.5f, fh * 0.022f, 180f, white, black)
        drawTriangleMarker(canvas, fx + fw - colW * 0.06f, fy + rowH * 1.5f, fh * 0.022f, 0f, white, black)
        drawTriangleMarker(canvas, fx + colW * 0.06f, fy + rowH * 4.5f, fh * 0.022f, 180f, white, black)
        drawTriangleMarker(canvas, fx + fw - colW * 0.06f, fy + rowH * 4.5f, fh * 0.022f, 0f, white, black)

        // Center interior: 4 grayscale scales labeled 3..8
        val topGsW = fw * 0.23f
        val topGsH = fh * 0.055f
        drawTitGrayscaleH(canvas, cx - fw * 0.105f, cy - fh * 0.258f, topGsW, topGsH, black)
        drawTitGrayscaleH(canvas, cx - fw * 0.105f, cy + fh * 0.215f, topGsW, topGsH, black)
        drawTitGrayscaleV(canvas, cx - fw * 0.195f, cy - fh * 0.130f, fw * 0.036f, fh * 0.295f, true, black)
        drawTitGrayscaleV(canvas, cx + fw * 0.159f, cy - fh * 0.130f, fw * 0.036f, fh * 0.295f, false, black)

        // "Таблица 0249 бис" text inside upper-left quadrant with crisp margins
        textPaint.color = black
        textPaint.textSize = fh * 0.036f
        drawCenteredText(canvas, "\u0422\u0430\u0431\u043b\u0438\u0446\u0430", cx - fw * 0.095f, cy - fh * 0.125f)
        drawCenteredText(canvas, "0249", cx - fw * 0.105f, cy - fh * 0.074f)
        textPaint.textSize = fh * 0.022f
        drawCenteredText(canvas, "\u0431\u0438\u0441", cx - fw * 0.050f, cy - fh * 0.090f)

        // Central bullseye
        drawBullseyeRings(canvas, cx, cy, fh * 0.028f, white, black, 4)

        // Central vertical wedge (300..600) + left/right horizontal wedges
        drawTitLinearWedgeV(canvas, cx, cy - fh * 0.185f, cy - fh * 0.036f, fw * 0.056f, fw * 0.020f, black)
        textPaint.color = black
        textPaint.textSize = fh * 0.028f
        drawCenteredText(canvas, "300", cx + fw * 0.058f, cy - fh * 0.175f)
        drawCenteredText(canvas, "400", cx + fw * 0.058f, cy - fh * 0.122f)
        drawCenteredText(canvas, "500", cx + fw * 0.058f, cy - fh * 0.072f)
        drawCenteredText(canvas, "600", cx + fw * 0.058f, cy - fh * 0.040f)

        drawTitLinearWedgeH(canvas, cx - fw * 0.152f, cx - fw * 0.028f, cy, fh * 0.064f, fh * 0.020f, black)
        drawTitLinearWedgeH(canvas, cx + fw * 0.152f, cx + fw * 0.028f, cy, fh * 0.064f, fh * 0.020f, black)

        // Center black horizontal bar with end caps
        val barTop = cy + fh * 0.072f
        val barH = fh * 0.032f
        fillPaint.color = black
        canvas.drawRect(cx - fw * 0.060f, barTop, cx + fw * 0.060f, barTop + barH, fillPaint)
        canvas.drawRect(cx - fw * 0.062f, barTop - fh * 0.008f, cx - fw * 0.055f, barTop + barH + fh * 0.008f, fillPaint)
        canvas.drawRect(cx + fw * 0.055f, barTop - fh * 0.008f, cx + fw * 0.062f, barTop + barH + fh * 0.008f, fillPaint)

        // Bottom multiburst 450 500 550 600
        val mbW = fw * 0.244f
        val mbSegW = mbW / 4f
        val mbTop = cy + fh * 0.174f
        val mbH = fh * 0.026f
        val mbLeft = cx - mbW * 0.5f
        val mbFreqs = intArrayOf(6, 9, 12, 16)
        val mbNames = arrayOf("450", "500", "550", "600")
        textPaint.textSize = fh * 0.030f
        for (i in 0 until 4) {
            val sx = mbLeft + i * mbSegW
            drawVerticalGrill(canvas, sx + 1f, mbTop, mbSegW - 2f, mbH, mbFreqs[i], white, black)
            drawCenteredText(canvas, mbNames[i], sx + mbSegW * 0.5f, mbTop - fh * 0.020f)
        }
    }

    private fun drawTitCornerCircle(
        canvas: AndroidCanvas,
        cx: Float,
        cy: Float,
        r: Float,
        rotDeg: Float,
        white: Int,
        black: Int
    ) {
        fillPaint.color = white
        canvas.drawCircle(cx, cy, r, fillPaint)
        strokePaint.color = black
        strokePaint.strokeWidth = max(1.5f, r * 0.04f)
        canvas.drawCircle(cx, cy, r, strokePaint)

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(rotDeg)
        // Tapered optical resolution wedge
        strokePaint.color = black
        strokePaint.strokeWidth = max(0.8f, r * 0.018f)
        val x0 = -r * 0.68f
        val x1 = r * 0.62f
        for (i in 0 until 8) {
            val t = (i / 7f) - 0.5f
            canvas.drawLine(x0, t * r * 0.52f, x1, t * r * 0.20f, strokePaint)
        }
        // Ticks below wedge
        for (k in 0..4) {
            val tx = x0 + k * (x1 - x0) / 4f
            canvas.drawLine(tx, r * 0.26f, tx, r * 0.52f, strokePaint)
        }
        canvas.restore()

        // Number labels 3 4 5 6
        textPaint.color = black
        textPaint.textSize = r * 0.24f
        val lbls = arrayOf("3", "4", "5", "6")
        for (k in 0..3) {
            val ox = (k - 1.5f) * r * 0.34f
            when (rotDeg.roundToInt()) {
                0 -> drawCenteredText(canvas, lbls[k], cx + ox, cy - r * 0.42f)
                90 -> drawCenteredText(canvas, lbls[k], cx + r * 0.42f, cy + ox)
                -90 -> drawCenteredText(canvas, lbls[k], cx - r * 0.42f, cy - ox)
                else -> drawCenteredText(canvas, lbls[k], cx - ox, cy + r * 0.42f)
            }
        }
    }

    private fun drawTitSideResBox(
        canvas: AndroidCanvas,
        cx: Float,
        cy: Float,
        w: Float,
        h: Float,
        topLabel: String,
        botLabel: String,
        bars: Int,
        black: Int
    ) {
        textPaint.color = black
        textPaint.textSize = h * 0.24f
        drawCenteredText(canvas, topLabel, cx, cy - h * 0.32f)
        drawCenteredText(canvas, botLabel, cx, cy + h * 0.14f)
        val bw = w * 0.42f
        val bh = h * 0.24f
        drawVerticalGrill(canvas, cx - bw * 0.5f, cy - h * 0.20f, bw, bh, bars, black, AndroidColor.WHITE)
        drawVerticalGrill(canvas, cx - bw * 0.5f, cy + h * 0.26f, bw, bh, bars + 1, black, AndroidColor.WHITE)
    }

    private fun drawTitGrayscaleH(canvas: AndroidCanvas, x: Float, y: Float, w: Float, h: Float, black: Int) {
        val steps = 6
        val sw = w / steps
        textPaint.color = black
        textPaint.textSize = h * 0.72f
        for (i in 0 until steps) {
            val v = (232f * (steps - 1 - i) / (steps - 1)).roundToInt()
            fillPaint.color = AndroidColor.rgb(v, v, v)
            canvas.drawRect(x + i * sw, y, x + (i + 1) * sw + 0.5f, y + h, fillPaint)
            drawCenteredText(canvas, (i + 3).toString(), x + (i + 0.5f) * sw, y - h * 0.48f)
        }
    }

    private fun drawTitGrayscaleV(
        canvas: AndroidCanvas,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        labelOnLeft: Boolean,
        black: Int
    ) {
        val steps = 6
        val sh = h / steps
        textPaint.color = black
        textPaint.textSize = w * 0.90f
        for (i in 0 until steps) {
            val v = (232f * (steps - 1 - i) / (steps - 1)).roundToInt()
            fillPaint.color = AndroidColor.rgb(v, v, v)
            canvas.drawRect(x, y + i * sh, x + w, y + (i + 1) * sh + 0.5f, fillPaint)
            val lx = if (labelOnLeft) x - w * 0.52f else x + w * 1.52f
            drawCenteredText(canvas, (i + 3).toString(), lx, y + (i + 0.5f) * sh)
        }
    }

    private fun drawTitLinearWedgeV(canvas: AndroidCanvas, cx: Float, y0: Float, y1: Float, w0: Float, w1: Float, black: Int) {
        strokePaint.color = black
        strokePaint.strokeWidth = max(0.8f, absFloat(w0) * 0.045f)
        for (i in 0 until 9) {
            val t = (i / 8f) - 0.5f
            canvas.drawLine(cx + t * w0, y0, cx + t * w1, y1, strokePaint)
        }
    }

    private fun drawTitLinearWedgeH(canvas: AndroidCanvas, x0: Float, x1: Float, cy: Float, h0: Float, h1: Float, black: Int) {
        strokePaint.color = black
        strokePaint.strokeWidth = max(0.8f, absFloat(h0) * 0.045f)
        for (i in 0 until 9) {
            val t = (i / 8f) - 0.5f
            canvas.drawLine(x0, cy + t * h0, x1, cy + t * h1, strokePaint)
        }
    }

    private fun absFloat(v: Float): Float = if (v < 0f) -v else v

    private fun drawTriangleMarker(
        canvas: AndroidCanvas,
        cx: Float,
        cy: Float,
        size: Float,
        dirDeg: Float,
        fill: Int,
        stroke: Int
    ) {
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(dirDeg)
        scratchPath.reset()
        scratchPath.moveTo(size, 0f)
        scratchPath.lineTo(-size * 0.7f, -size * 0.75f)
        scratchPath.lineTo(-size * 0.7f, size * 0.75f)
        scratchPath.close()
        fillPaint.color = fill
        canvas.drawPath(scratchPath, fillPaint)
        strokePaint.color = stroke
        strokePaint.strokeWidth = max(1f, size * 0.16f)
        canvas.drawPath(scratchPath, strokePaint)
        canvas.restore()
    }

    private fun drawSmpte(canvas: AndroidCanvas, w: Float, h: Float) {
        val topH = h * 0.67f
        val midH = h * 0.75f

        drawColorBarStrip(canvas, 0f, 0f, w, topH, SMPTE_75_COLORS)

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

        val unit = w / 28f
        var x = 0f

        fillPaint.color = AndroidColor.rgb(0, 33, 76)
        canvas.drawRect(x, midH, x + unit * 5f, h, fillPaint)
        x += unit * 5f

        fillPaint.color = AndroidColor.rgb(255, 255, 255)
        canvas.drawRect(x, midH, x + unit * 5f, h, fillPaint)
        x += unit * 5f

        fillPaint.color = AndroidColor.rgb(50, 0, 106)
        canvas.drawRect(x, midH, x + unit * 5f, h, fillPaint)
        x += unit * 5f

        fillPaint.color = AndroidColor.rgb(16, 16, 16)
        canvas.drawRect(x, midH, x + unit * 5f, h, fillPaint)
        x += unit * 5f

        val plugeW = unit * (4f / 3f)
        fillPaint.color = AndroidColor.rgb(6, 6, 6)
        canvas.drawRect(x, midH, x + plugeW, h, fillPaint)
        fillPaint.color = AndroidColor.rgb(16, 16, 16)
        canvas.drawRect(x + plugeW, midH, x + plugeW * 2f, h, fillPaint)
        fillPaint.color = AndroidColor.rgb(28, 28, 28)
        canvas.drawRect(x + plugeW * 2f, midH, x + unit * 4f, h, fillPaint)
        x += unit * 4f

        fillPaint.color = AndroidColor.rgb(16, 16, 16)
        canvas.drawRect(x, midH, w, h, fillPaint)
    }

    private fun drawPm5544(canvas: AndroidCanvas, fx: Float, fy: Float, fw: Float, fh: Float) {
        val bgGray = AndroidColor.rgb(128, 128, 128)
        val white = AndroidColor.rgb(255, 255, 255)
        val black = AndroidColor.rgb(0, 0, 0)

        fillPaint.color = bgGray
        canvas.drawRect(fx, fy, fx + fw, fy + fh, fillPaint)

        // Authentic square grid matching reference 28px/500px cell pitch
        val cell = fw * (28f / 500f)
        val cx = fx + fw * 0.5f
        val cy = fy + fh * 0.5f

        strokePaint.color = white
        strokePaint.strokeWidth = max(1.2f, fw * 0.0038f)
        var gx = cx
        while (gx >= fx) {
            canvas.drawLine(gx, fy, gx, fy + fh, strokePaint)
            gx -= cell
        }
        gx = cx + cell
        while (gx <= fx + fw) {
            canvas.drawLine(gx, fy, gx, fy + fh, strokePaint)
            gx += cell
        }
        var gy = cy
        while (gy >= fy) {
            canvas.drawLine(fx, gy, fx + fw, gy, strokePaint)
            gy -= cell
        }
        gy = cy + cell
        while (gy <= fy + fh) {
            canvas.drawLine(fx, gy, fx + fw, gy, strokePaint)
            gy += cell
        }

        // B/W castellated outer border
        val bThick = cell * 0.34f
        var cIdx = 0
        var bx = cx - 9f * cell
        while (bx < fx + fw + cell) {
            fillPaint.color = if (cIdx % 2 == 0) white else black
            canvas.drawRect(bx, fy, bx + cell, fy + bThick, fillPaint)
            canvas.drawRect(bx, fy + fh - bThick, bx + cell, fy + fh, fillPaint)
            bx += cell
            cIdx++
        }
        var rIdx = 0
        var by = cy - 7f * cell
        while (by < fy + fh + cell) {
            fillPaint.color = if (rIdx % 2 == 0) white else black
            canvas.drawRect(fx, by, fx + bThick, by + cell, fillPaint)
            canvas.drawRect(fx + fw - bThick, by, fx + fw, by + cell, fillPaint)
            by += cell
            rIdx++
        }

        // Left & right PAL chroma phase side bars (exact 4-corner L-shapes from reference)
        val sideW = cell * 1.0f
        val barTopY = cy - 5.5f * cell
        val barMidY = cy
        val barBotY = cy + 5.5f * cell
        val lOutX = cx - 7.5f * cell
        val lInX = cx - 6.5f * cell
        val rInX = cx + 5.5f * cell
        val rOutX = cx + 6.5f * cell

        fillPaint.color = AndroidColor.rgb(54, 157, 122)
        canvas.drawRect(lOutX, barTopY, lOutX + sideW, barMidY, fillPaint)
        fillPaint.color = AndroidColor.rgb(81, 122, 233)
        canvas.drawRect(lInX, barTopY, lInX + sideW, barTopY + 2f * cell, fillPaint)
        fillPaint.color = AndroidColor.rgb(189, 88, 122)
        canvas.drawRect(lOutX, barMidY, lOutX + sideW, barBotY, fillPaint)
        fillPaint.color = AndroidColor.rgb(164, 122, 13)
        canvas.drawRect(lInX, barBotY - 2f * cell, lInX + sideW, barBotY, fillPaint)

        fillPaint.color = AndroidColor.rgb(81, 122, 231)
        canvas.drawRect(rInX, barTopY, rInX + sideW, barTopY + 2f * cell, fillPaint)
        fillPaint.color = AndroidColor.rgb(122, 146, 1)
        canvas.drawRect(rOutX, barTopY, rOutX + sideW, barMidY, fillPaint)
        fillPaint.color = AndroidColor.rgb(122, 99, 243)
        canvas.drawRect(rOutX, barMidY, rOutX + sideW, barBotY, fillPaint)
        fillPaint.color = AndroidColor.rgb(164, 123, 11)
        canvas.drawRect(rInX, barBotY - 2f * cell, rInX + sideW, barBotY, fillPaint)

        // Authentic central circle (radius = 6 grid cells)
        val radius = 6f * cell
        canvas.save()
        clipPath.reset()
        clipPath.addCircle(cx, cy, radius, Path.Direction.CW)
        canvas.clipPath(clipPath)

        // Solid white base inside circle
        fillPaint.color = white
        canvas.drawRect(cx - radius, cy - radius, cx + radius, cy + radius, fillPaint)

        // Top solid black ID box (zero fake text)
        fillPaint.color = black
        canvas.drawRect(cx - 2f * cell, cy - 5.5f * cell, cx + 2f * cell, cy - 4.4f * cell, fillPaint)

        // Side black shoulders flanking white center zone + thin vertical needle pulse
        fillPaint.color = black
        canvas.drawRect(cx - 6f * cell, cy - 4.5f * cell, cx - 3f * cell, cy - 3.5f * cell, fillPaint)
        canvas.drawRect(cx + 3f * cell, cy - 4.5f * cell, cx + 6f * cell, cy - 3.5f * cell, fillPaint)
        canvas.drawRect(cx - 2.5f * cell, cy - 4.3f * cell, cx - 2.4f * cell, cy - 3.4f * cell, fillPaint)

        // B/W/gray castellations row
        val castTop = cy - 3.5f * cell
        val castBot = cy - 2.5f * cell
        val castStart = cx - 6f * cell
        val castStep = cell
        for (i in 0 until 12) {
            fillPaint.color = when (i % 4) {
                0 -> AndroidColor.rgb(188, 188, 188)
                1 -> black
                2 -> white
                else -> black
            }
            canvas.drawRect(castStart + i * castStep, castTop, castStart + (i + 1) * castStep + 0.5f, castBot, fillPaint)
        }

        // 6 color bars (Yellow, Cyan, Green, Magenta, Red, Blue)
        drawColorBarStrip(canvas, cx - radius, cy - 2.5f * cell, radius * 2f, 2f * cell, PM5544_COLORS)

        // Black equator crosshair band with crisp white grid ticks
        fillPaint.color = black
        canvas.drawRect(cx - radius, cy - 0.5f * cell, cx + radius, cy + 0.5f * cell, fillPaint)
        strokePaint.color = white
        strokePaint.strokeWidth = max(1.1f, fw * 0.0028f)
        canvas.drawLine(cx - radius, cy, cx + radius, cy, strokePaint)
        for (k in -5..5) {
            val tx = cx + k * cell
            canvas.drawLine(tx, cy - 0.5f * cell, tx, cy + 0.5f * cell, strokePaint)
        }

        // Vertical black center bar cutting into color bars & multiburst
        fillPaint.color = black
        canvas.drawRect(cx - 0.5f * cell, cy - 1.5f * cell, cx + 0.5f * cell, cy + 1.5f * cell, fillPaint)
        strokePaint.color = white
        canvas.drawLine(cx, cy - 1.5f * cell, cx, cy + 1.5f * cell, strokePaint)
        canvas.drawLine(cx - 0.5f * cell, cy, cx + 0.5f * cell, cy, strokePaint)

        // 5-band sinusoidal multiburst row
        val mbTop = cy + 0.5f * cell
        val mbBot = cy + 2.5f * cell
        fillPaint.color = black
        canvas.drawRect(cx - radius, mbTop, cx + radius, mbBot, fillPaint)
        val bandLeft = cx - 5f * cell
        val bandW = 2f * cell
        val freqs = intArrayOf(6, 12, 18, 25, 34)
        for (i in 0 until 5) {
            val bStart = bandLeft + i * bandW
            val bWidth = if (i == 2) bandW else bandW
            drawSinusoidalGrill(canvas, bStart, mbTop, bWidth, mbBot - mbTop, freqs[i])
        }
        // Re-overlay central black vertical bar above middle multiburst
        fillPaint.color = black
        canvas.drawRect(cx - 0.5f * cell, cy + 0.5f * cell, cx + 0.5f * cell, cy + 1.5f * cell, fillPaint)
        strokePaint.color = white
        canvas.drawLine(cx, cy - 1.5f * cell, cx, cy + 1.5f * cell, strokePaint)

        // 6-step grayscale row
        val gsTop = cy + 2.5f * cell
        val gsBot = cy + 3.5f * cell
        drawGrayscaleStepsRaw(canvas, cx - 5f * cell, gsTop, 10f * cell, gsBot - gsTop, 5)

        // Bottom white band with solid black ID box + white needle pulse
        fillPaint.color = white
        canvas.drawRect(cx - radius, cy + 3.5f * cell, cx + radius, cy + 4.5f * cell, fillPaint)
        fillPaint.color = black
        canvas.drawRect(cx - 3f * cell, cy + 3.5f * cell, cx + 3f * cell, cy + 4.5f * cell, fillPaint)
        fillPaint.color = white
        canvas.drawRect(cx - 2.55f * cell, cy + 3.5f * cell, cx - 2.40f * cell, cy + 4.5f * cell, fillPaint)

        // Yellow bottom segment with centered red rectangle
        val botTop = cy + 4.5f * cell
        fillPaint.color = AndroidColor.rgb(192, 192, 0)
        canvas.drawRect(cx - radius, botTop, cx + radius, cy + radius, fillPaint)
        fillPaint.color = AndroidColor.rgb(191, 0, 0)
        canvas.drawRect(cx - 0.5f * cell, botTop, cx + 0.5f * cell, cy + radius, fillPaint)

        canvas.restore()
    }

    private fun drawEbu(canvas: AndroidCanvas, w: Float, h: Float) {
        // Pure full-height 8 vertical bars: White, Yellow, Cyan, Green, Magenta, Red, Blue, Black
        drawColorBarStrip(canvas, 0f, 0f, w, h, EBU_75_COLORS_PURE)
    }

    private fun drawFubk(canvas: AndroidCanvas, fx: Float, fy: Float, fw: Float, fh: Float) {
        val bg = AndroidColor.rgb(62, 62, 62)
        val white = AndroidColor.rgb(255, 255, 255)
        val black = AndroidColor.rgb(0, 0, 0)
        val grayMid = AndroidColor.rgb(128, 128, 128)
        val ochre = AndroidColor.rgb(177, 128, 0)

        fillPaint.color = bg
        canvas.drawRect(fx, fy, fx + fw, fy + fh, fillPaint)

        // Square grid matching reference 26px/500px cell pitch
        val cell = fw * (26f / 500f)
        val cx = fx + fw * 0.5f
        val cy = fy + fh * 0.5f

        strokePaint.color = white
        strokePaint.strokeWidth = max(1.1f, fw * 0.0032f)
        var gx = cx
        while (gx >= fx) {
            canvas.drawLine(gx, fy, gx, fy + fh, strokePaint)
            gx -= cell
        }
        gx = cx + cell
        while (gx <= fx + fw) {
            canvas.drawLine(gx, fy, gx, fy + fh, strokePaint)
            gx += cell
        }
        var gy = cy
        while (gy >= fy) {
            canvas.drawLine(fx, gy, fx + fw, gy, strokePaint)
            gy -= cell
        }
        gy = cy + cell
        while (gy <= fy + fh) {
            canvas.drawLine(fx, gy, fx + fw, gy, strokePaint)
            gy += cell
        }

        // Inner rect: 12 cells wide x 10 cells tall centered
        val rLeft = cx - 6f * cell
        val rRight = cx + 6f * cell
        val rTop = cy - 5f * cell
        val rBot = cy + 5f * cell
        val rW = rRight - rLeft

        // Row 1 (3 cells): 8 color bars (75% light gray first bar matching reference)
        drawColorBarStrip(canvas, rLeft, rTop, rW, 3f * cell, UEIT_FULL_COLORS)

        // Row 2 (2 cells): 5-step grayscale split by white center line
        val gsTop = rTop + 3f * cell
        val gsH = 2f * cell
        val gsColors = intArrayOf(
            black,
            AndroidColor.rgb(62, 62, 62),
            grayMid,
            AndroidColor.rgb(191, 191, 191),
            white
        )
        val gsWidths = floatArrayOf(2.4f, 2.4f, 2.4f, 2.4f, 2.4f)
        var curX = rLeft
        for (i in gsColors.indices) {
            val bw = gsWidths[i] * cell
            fillPaint.color = gsColors[i]
            canvas.drawRect(curX, gsTop, curX + bw + 0.5f, gsTop + gsH, fillPaint)
            curX += bw
        }

        // Rows 3..5 (3 cells): white background field
        val wTop = rTop + 5f * cell
        fillPaint.color = white
        canvas.drawRect(rLeft, wTop, rRight, wTop + 3f * cell, fillPaint)

        // Twin black bars (row 3)
        fillPaint.color = black
        canvas.drawRect(cx - 3.6f * cell, wTop, cx - 0.04f * cell, wTop + cell, fillPaint)
        canvas.drawRect(cx + 0.04f * cell, wTop, cx + 3.6f * cell, wTop + cell, fillPaint)

        // Multiburst + ochre bar row (row 4)
        val mbTop = wTop + cell
        val mbBot = mbTop + cell
        fillPaint.color = grayMid
        canvas.drawRect(cx - 4.6f * cell, mbTop, rRight, mbBot, fillPaint)
        drawSinusoidalGrill(canvas, cx - 4.3f * cell, mbTop, 1.8f * cell, cell, 6)
        drawSinusoidalGrill(canvas, cx - 2.2f * cell, mbTop, 1.7f * cell, cell, 10)
        drawSinusoidalGrill(canvas, cx + 0.5f * cell, mbTop, 1.7f * cell, cell, 14)
        fillPaint.color = ochre
        canvas.drawRect(cx + 2.5f * cell, mbTop, cx + 5.5f * cell, mbBot, fillPaint)

        // Downward black triangle marker (row 5)
        scratchPath.reset()
        scratchPath.moveTo(cx - 0.2f * cell, mbBot)
        scratchPath.lineTo(cx + 0.2f * cell, mbBot)
        scratchPath.lineTo(cx - 0.2f * cell, mbBot + cell)
        scratchPath.close()
        fillPaint.color = black
        canvas.drawPath(scratchPath, fillPaint)

        // Crisp white vertical center line across grayscale & twin black bars
        strokePaint.color = white
        strokePaint.strokeWidth = max(1.2f, fw * 0.0032f)
        canvas.drawLine(cx, gsTop, cx, mbBot, strokePaint)

        // Bottom 2 cells: red-to-black & blue-to-black chroma ramps + R/G and B/Y scanlines
        val cTop = rTop + 8f * cell
        val cMid = cTop + cell
        val rampEnd = cx + 2f * cell
        val rampW = rampEnd - rLeft

        fillPaint.shader = LinearGradient(
            rLeft, cTop, rampEnd, cTop,
            AndroidColor.rgb(254, 13, 94), black,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(rLeft, cTop, rampEnd, cMid, fillPaint)
        fillPaint.shader = LinearGradient(
            rLeft, cMid, rampEnd, cMid,
            AndroidColor.rgb(95, 64, 255), black,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(rLeft, cMid, rampEnd, rBot, fillPaint)
        fillPaint.shader = null

        val midScanX = cx + 4f * cell
        val lineH = max(1f, cell / 18f)
        var sy = cTop
        var toggle = false
        while (sy < rBot) {
            val endY = min(sy + lineH, rBot)
            fillPaint.color = if (toggle) AndroidColor.rgb(220, 20, 70) else AndroidColor.rgb(0, 180, 110)
            canvas.drawRect(rampEnd, sy, midScanX, endY, fillPaint)
            fillPaint.color = if (toggle) AndroidColor.rgb(70, 50, 255) else AndroidColor.rgb(160, 180, 0)
            canvas.drawRect(midScanX, sy, rRight, endY, fillPaint)
            toggle = !toggle
            sy += lineH
        }

        // Large thin white circle wrapping inner rect
        strokePaint.color = white
        strokePaint.strokeWidth = max(1.5f, fw * 0.0040f)
        canvas.drawCircle(cx, cy, 6.72f * cell, strokePaint)
    }

    private fun resolveIndianHeadBitmap(): Bitmap? {
        if (indianHeadLookupDone) return indianHeadBitmap
        indianHeadLookupDone = true
        val ctx = appContext ?: return null
        val resId = runCatching {
            ctx.resources.getIdentifier("tv_card_indian_head", "drawable", ctx.packageName)
        }.getOrDefault(0)
        if (resId != 0) {
            indianHeadBitmap = runCatching {
                BitmapFactory.decodeResource(ctx.resources, resId)
            }.getOrNull()
        }
        return indianHeadBitmap
    }

    private fun drawIndianHead(canvas: AndroidCanvas, fx: Float, fy: Float, fw: Float, fh: Float) {
        val bmp = resolveIndianHeadBitmap()
        if (bmp != null && !bmp.isRecycled) {
            srcRect.set(0, 0, bmp.width, bmp.height)
            scratchRect.set(fx, fy, fx + fw, fy + fh)
            bitmapPaint.alpha = 255
            canvas.drawBitmap(bmp, srcRect, scratchRect, bitmapPaint)
            return
        }

        // Safe procedural monochrome fallback only if drawable asset is missing (no fake brand text)
        val bg = AndroidColor.rgb(42, 42, 42)
        val bright = AndroidColor.rgb(220, 218, 206)
        val mid = AndroidColor.rgb(138, 136, 128)
        val dark = AndroidColor.rgb(22, 22, 22)

        fillPaint.color = bg
        canvas.drawRect(fx, fy, fx + fw, fy + fh, fillPaint)

        val cx = fx + fw * 0.5f
        val cy = fy + fh * 0.5f
        val outerR = fh * 0.45f
        val innerR = fh * 0.25f

        fillPaint.color = mid
        canvas.drawCircle(cx, cy, outerR, fillPaint)
        strokePaint.color = bright
        strokePaint.strokeWidth = max(2f, fh * 0.006f)
        canvas.drawCircle(cx, cy, outerR, strokePaint)
        fillPaint.color = dark
        canvas.drawCircle(cx, cy, innerR, fillPaint)
        strokePaint.color = bright
        canvas.drawCircle(cx, cy, innerR, strokePaint)
        drawBullseyeRings(canvas, cx - fw * 0.36f, cy - fh * 0.32f, fh * 0.11f, bright, dark, 4)
        drawBullseyeRings(canvas, cx + fw * 0.36f, cy - fh * 0.32f, fh * 0.11f, bright, dark, 4)
        drawBullseyeRings(canvas, cx - fw * 0.36f, cy + fh * 0.32f, fh * 0.11f, bright, dark, 4)
        drawBullseyeRings(canvas, cx + fw * 0.36f, cy + fh * 0.32f, fh * 0.11f, bright, dark, 4)
        textPaint.color = bright
        textPaint.textSize = fh * 0.075f
        drawCenteredText(canvas, "PLEASE STAND BY", cx, cy)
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

    private fun drawGrayscaleStepsRaw(
        canvas: AndroidCanvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        steps: Int
    ) {
        val stepW = width / steps
        for (i in 0 until steps) {
            val v = (255f * i / max(1, steps - 1)).roundToInt().coerceIn(0, 255)
            fillPaint.color = AndroidColor.rgb(v, v, v)
            canvas.drawRect(left + i * stepW, top, left + (i + 1) * stepW + 0.5f, top + height, fillPaint)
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
            val v = (128f + 124f * sin(phase)).roundToInt().coerceIn(0, 255)
            fillPaint.color = AndroidColor.rgb(v, v, v)
            canvas.drawRect(left + i * dx, top, left + (i + 1) * dx + 0.5f, top + height, fillPaint)
        }
    }

    private fun drawBullseyeRings(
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

        private val UEIT_PASTEL_COLORS = intArrayOf(
            AndroidColor.rgb(191, 191, 191),
            AndroidColor.rgb(191, 191, 96),
            AndroidColor.rgb(96, 191, 191),
            AndroidColor.rgb(96, 191, 96),
            AndroidColor.rgb(191, 96, 191),
            AndroidColor.rgb(191, 96, 96),
            AndroidColor.rgb(96, 96, 191),
            AndroidColor.rgb(96, 96, 96)
        )

        private val PM5544_COLORS = intArrayOf(
            AndroidColor.rgb(191, 191, 0),
            AndroidColor.rgb(0, 191, 191),
            AndroidColor.rgb(0, 191, 0),
            AndroidColor.rgb(191, 0, 191),
            AndroidColor.rgb(191, 0, 0),
            AndroidColor.rgb(0, 0, 191)
        )

        private val UEIT_FULL_COLORS = intArrayOf(
            AndroidColor.rgb(191, 191, 191),
            AndroidColor.rgb(192, 192, 0),
            AndroidColor.rgb(0, 192, 192),
            AndroidColor.rgb(0, 192, 0),
            AndroidColor.rgb(192, 0, 192),
            AndroidColor.rgb(192, 0, 0),
            AndroidColor.rgb(0, 0, 192),
            AndroidColor.rgb(0, 0, 0)
        )

        private val EBU_75_COLORS_PURE = intArrayOf(
            AndroidColor.rgb(255, 255, 255),
            AndroidColor.rgb(192, 192, 0),
            AndroidColor.rgb(0, 192, 192),
            AndroidColor.rgb(0, 192, 0),
            AndroidColor.rgb(192, 0, 192),
            AndroidColor.rgb(192, 0, 0),
            AndroidColor.rgb(0, 0, 192),
            AndroidColor.rgb(0, 0, 0)
        )
    }
}

/**
 * Background calibration layer placed behind Home/Settings/menus with readability scrim.
 * E307 default opacity: 0.52f dark / 0.38f light; scrim: 0.22f dark / 0.30f light.
 */
@Composable
fun StormTvCalibrationBackgroundLayer(
    mode: TvCalibrationMode,
    enabled: Boolean,
    opacity: Float = -1f,
    isDarkTheme: Boolean = true,
    modifier: Modifier = Modifier
) {
    if (!enabled || mode == TvCalibrationMode.OFF) return

    val context = LocalContext.current
    val snowRenderer = remember { WhiteSnowNoiseRenderer() }
    val cardPainter = remember(context) { TvTestCardPainter(context.applicationContext) }
    var frameTick by remember { mutableIntStateOf(0) }
    val effectiveOpacity = if (opacity < 0f) {
        if (isDarkTheme) 0.52f else 0.38f
    } else {
        opacity.coerceIn(0.05f, 0.90f)
    }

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
            val tickSnapshot = frameTick
            if (tickSnapshot >= 0) {
                drawIntoCanvas { canvas ->
                    cardPainter.draw(
                        canvas = canvas.nativeCanvas,
                        mode = mode,
                        width = size.width,
                        height = size.height,
                        alpha = effectiveOpacity,
                        snowRenderer = snowRenderer
                    )
                }
            }
        }

        // Lightened readability scrim preserving vivid authentic test card details
        val scrimColor = if (isDarkTheme) {
            Color(0xFF0A0C12).copy(alpha = 0.22f)
        } else {
            Color(0xFFF6F7FA).copy(alpha = 0.30f)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimColor)
        )
    }
}

/**
 * Fullscreen interactive TV calibration screen supporting touch and gamepad.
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

    val context = LocalContext.current
    val snowRenderer = remember { WhiteSnowNoiseRenderer() }
    val cardPainter = remember(context) { TvTestCardPainter(context.applicationContext) }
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
                                    if (checked) {
                                        onSelectMode(currentMode)
                                        onToggleBackground(true)
                                    } else {
                                        onToggleBackground(false)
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

    var overlayOpacity: Float = 0.52f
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
    private val cardPainter = TvTestCardPainter(context.applicationContext)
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
                AndroidColor.argb(56, 10, 12, 18)
            } else {
                AndroidColor.argb(77, 246, 247, 250)
            }
            canvas.drawRect(0f, 0f, w, h, scrimPaint)
        }
    }
}
