package me.magnum.melonds.ui.emulator.bezel

import androidx.compose.ui.geometry.Rect
import kotlin.math.min
import kotlin.math.roundToInt

/** Normalized cutout rectangle inside a bezel graphic (0f..1f). */
data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0.01f)
    val height: Float get() = (bottom - top).coerceAtLeast(0.01f)

    companion object {
        val DEFAULT_4_3 = NormalizedRect(0.125f, 0.0f, 0.875f, 1.0f)
    }
}

enum class BezelAdaptMode {
    LANDSCAPE_FIT,
    PORTRAIT_DEDICATED,
    PORTRAIT_AUTO_SPLIT,
}

data class BezelRenderPlan(
    val mode: BezelAdaptMode,
    val viewportRect: Rect,
    val bezelDrawRect: Rect,
    val leftStripSrcNorm: NormalizedRect? = null,
    val rightStripSrcNorm: NormalizedRect? = null,
    val leftStripDst: Rect? = null,
    val rightStripDst: Rect? = null,
    val topFrameDst: Rect? = null,
    val bottomFrameDst: Rect? = null,
    val leftPillarColorArgb: Int = 0xFF0A0D14.toInt(),
    val rightPillarColorArgb: Int = 0xFF0A0D14.toInt(),
)

object BezelLayoutMath {

    fun detectCutoutFromAlpha(pixels: IntArray, width: Int, height: Int): NormalizedRect {
        if (width <= 0 || height <= 0 || pixels.size < width * height) {
            return NormalizedRect.DEFAULT_4_3
        }
        val cx = width / 2
        val cy = height / 2
        val centerAlpha = (pixels[cy * width + cx] ushr 24) and 0xFF
        if (centerAlpha >= 48) {
            return if (width >= height) {
                NormalizedRect(0.125f, 0.0f, 0.875f, 1.0f)
            } else {
                NormalizedRect(0.04f, 0.08f, 0.96f, 0.92f)
            }
        }

        var left = cx
        while (left > 0 && ((pixels[cy * width + (left - 1)] ushr 24) and 0xFF) < 48) {
            left--
        }
        var right = cx
        while (right < width - 1 && ((pixels[cy * width + (right + 1)] ushr 24) and 0xFF) < 48) {
            right++
        }
        var top = cy
        while (top > 0 && ((pixels[(top - 1) * width + cx] ushr 24) and 0xFF) < 48) {
            top--
        }
        var bottom = cy
        while (bottom < height - 1 && ((pixels[(bottom + 1) * width + cx] ushr 24) and 0xFF) < 48) {
            bottom++
        }

        return NormalizedRect(
            left = (left.toFloat() / width).coerceIn(0f, 0.45f),
            top = (top.toFloat() / height).coerceIn(0f, 0.45f),
            right = ((right + 1).toFloat() / width).coerceIn(0.55f, 1f),
            bottom = ((bottom + 1).toFloat() / height).coerceIn(0.55f, 1f),
        )
    }

    fun sampleEdgePillarColors(pixels: IntArray, width: Int, height: Int): Pair<Int, Int> {
        if (width <= 4 || height <= 4 || pixels.size < width * height) {
            val def = 0xFF0A0D14.toInt()
            return def to def
        }
        val midY = height / 2
        val lx = (width * 0.03f).roundToInt().coerceIn(0, width - 1)
        val rx = (width * 0.97f).roundToInt().coerceIn(0, width - 1)
        val lPx = pixels[midY * width + lx]
        val rPx = pixels[midY * width + rx]
        val lCol = if (((lPx ushr 24) and 0xFF) > 64) (0xFF000000.toInt() or (lPx and 0x00FFFFFF)) else 0xFF0A0D14.toInt()
        val rCol = if (((rPx ushr 24) and 0xFF) > 64) (0xFF000000.toInt() or (rPx and 0x00FFFFFF)) else 0xFF0A0D14.toInt()
        return lCol to rCol
    }

    fun computePlan(
        containerW: Float,
        containerH: Float,
        imgW: Int,
        imgH: Int,
        cutout: NormalizedRect,
        hasDedicatedPortrait: Boolean,
        portraitAutoAdapt: Boolean,
        showVirtualControls: Boolean,
        nativeW: Int,
        nativeH: Int,
        aspectMode: Int,
        leftPillarColorArgb: Int = 0xFF0A0D14.toInt(),
        rightPillarColorArgb: Int = 0xFF0A0D14.toInt(),
    ): BezelRenderPlan {
        val safeW = containerW.coerceAtLeast(1f)
        val safeH = containerH.coerceAtLeast(1f)
        val isLandscape = safeW >= safeH
        return if (isLandscape) {
            computeLandscapePlan(
                containerW = safeW,
                containerH = safeH,
                imgW = imgW,
                imgH = imgH,
                cutout = cutout,
                nativeW = nativeW,
                nativeH = nativeH,
                aspectMode = aspectMode,
                leftPillarColorArgb = leftPillarColorArgb,
                rightPillarColorArgb = rightPillarColorArgb,
            )
        } else {
            computePortraitPlan(
                containerW = safeW,
                containerH = safeH,
                imgW = imgW,
                imgH = imgH,
                cutout = cutout,
                hasDedicatedPortrait = hasDedicatedPortrait || (imgH > imgW),
                portraitAutoAdapt = portraitAutoAdapt,
                showVirtualControls = showVirtualControls,
                nativeW = nativeW,
                nativeH = nativeH,
                aspectMode = aspectMode,
                leftPillarColorArgb = leftPillarColorArgb,
                rightPillarColorArgb = rightPillarColorArgb,
            )
        }
    }

    fun computeLandscapePlan(
        containerW: Float,
        containerH: Float,
        imgW: Int,
        imgH: Int,
        cutout: NormalizedRect,
        nativeW: Int,
        nativeH: Int,
        aspectMode: Int,
        leftPillarColorArgb: Int = 0xFF0A0D14.toInt(),
        rightPillarColorArgb: Int = 0xFF0A0D14.toInt(),
    ): BezelRenderPlan {
        val bw = imgW.coerceAtLeast(1).toFloat()
        val bh = imgH.coerceAtLeast(1).toFloat()
        val bezelAspect = bw / bh
        val containerAspect = containerW / containerH

        val drawW: Float
        val drawH: Float
        if (containerAspect >= bezelAspect) {
            drawH = containerH
            drawW = containerH * bezelAspect
        } else {
            drawW = containerW
            drawH = containerW / bezelAspect
        }
        val bx = (containerW - drawW) * 0.5f
        val by = (containerH - drawH) * 0.5f
        val bezelRect = Rect(bx, by, bx + drawW, by + drawH)

        val pad = 2f
        val holeLeft = (bx + cutout.left * drawW - pad).coerceAtLeast(0f)
        val holeTop = (by + cutout.top * drawH - pad).coerceAtLeast(0f)
        val holeRight = (bx + cutout.right * drawW + pad).coerceAtMost(containerW)
        val holeBottom = (by + cutout.bottom * drawH + pad).coerceAtMost(containerH)

        val vpRect = fitNativeInsideHole(
            hole = Rect(holeLeft, holeTop, holeRight, holeBottom),
            nativeW = nativeW,
            nativeH = nativeH,
            aspectMode = aspectMode,
        )

        return BezelRenderPlan(
            mode = BezelAdaptMode.LANDSCAPE_FIT,
            viewportRect = vpRect,
            bezelDrawRect = bezelRect,
            leftStripDst = if (bx > 0.5f) Rect(0f, 0f, bx + 1f, containerH) else null,
            rightStripDst = if (bx + drawW < containerW - 0.5f) Rect(bx + drawW - 1f, 0f, containerW, containerH) else null,
            leftPillarColorArgb = leftPillarColorArgb,
            rightPillarColorArgb = rightPillarColorArgb,
        )
    }

    fun computePortraitPlan(
        containerW: Float,
        containerH: Float,
        imgW: Int,
        imgH: Int,
        cutout: NormalizedRect,
        hasDedicatedPortrait: Boolean,
        portraitAutoAdapt: Boolean,
        showVirtualControls: Boolean,
        nativeW: Int,
        nativeH: Int,
        aspectMode: Int,
        leftPillarColorArgb: Int = 0xFF0A0D14.toInt(),
        rightPillarColorArgb: Int = 0xFF0A0D14.toInt(),
    ): BezelRenderPlan {
        val zoneTop = containerH * 0.068f
        val zoneBottom = containerH * if (showVirtualControls) 0.555f else 0.96f
        val zoneH = (zoneBottom - zoneTop).coerceAtLeast(100f)

        if (hasDedicatedPortrait || !portraitAutoAdapt) {
            val bw = imgW.coerceAtLeast(1).toFloat()
            val bh = imgH.coerceAtLeast(1).toFloat()
            val aspect = bw / bh
            val zoneAspect = containerW / zoneH
            val drawW: Float
            val drawH: Float
            if (hasDedicatedPortrait) {
                val contAspect = containerW / containerH
                if (contAspect >= aspect) {
                    drawH = containerH
                    drawW = containerH * aspect
                } else {
                    drawW = containerW
                    drawH = containerW / aspect
                }
                val bx = (containerW - drawW) * 0.5f
                val by = (containerH - drawH) * 0.5f
                val bezelRect = Rect(bx, by, bx + drawW, by + drawH)
                val hole = Rect(
                    (bx + cutout.left * drawW - 2f).coerceAtLeast(0f),
                    (by + cutout.top * drawH - 2f).coerceAtLeast(0f),
                    (bx + cutout.right * drawW + 2f).coerceAtMost(containerW),
                    (by + cutout.bottom * drawH + 2f).coerceAtMost(containerH),
                )
                return BezelRenderPlan(
                    mode = BezelAdaptMode.PORTRAIT_DEDICATED,
                    viewportRect = fitNativeInsideHole(hole, nativeW, nativeH, aspectMode),
                    bezelDrawRect = bezelRect,
                    leftPillarColorArgb = leftPillarColorArgb,
                    rightPillarColorArgb = rightPillarColorArgb,
                )
            } else {
                if (zoneAspect >= aspect) {
                    drawH = zoneH
                    drawW = zoneH * aspect
                } else {
                    drawW = containerW
                    drawH = containerW / aspect
                }
                val bx = (containerW - drawW) * 0.5f
                val by = zoneTop + (zoneH - drawH) * 0.5f
                val bezelRect = Rect(bx, by, bx + drawW, by + drawH)
                val hole = Rect(
                    (bx + cutout.left * drawW - 2f).coerceAtLeast(0f),
                    (by + cutout.top * drawH - 2f).coerceAtLeast(0f),
                    (bx + cutout.right * drawW + 2f).coerceAtMost(containerW),
                    (by + cutout.bottom * drawH + 2f).coerceAtMost(containerH),
                )
                return BezelRenderPlan(
                    mode = BezelAdaptMode.PORTRAIT_DEDICATED,
                    viewportRect = fitNativeInsideHole(hole, nativeW, nativeH, aspectMode),
                    bezelDrawRect = bezelRect,
                    leftPillarColorArgb = leftPillarColorArgb,
                    rightPillarColorArgb = rightPillarColorArgb,
                )
            }
        }

        val leftStripWidthNorm = cutout.left.coerceIn(0.06f, 0.25f)
        val rightStripStartNorm = cutout.right.coerceIn(0.75f, 0.94f)
        val sidePad = (containerW * 0.085f).coerceIn(24f, 64f)
        val rimV = 14f

        val availW = (containerW - sidePad * 2f).coerceAtLeast(80f)
        val availH = (zoneH - rimV * 2f).coerceAtLeast(60f)
        val rawHole = Rect(sidePad, zoneTop + rimV, sidePad + availW, zoneTop + rimV + availH)
        val vpRect = fitNativeInsideHole(rawHole, nativeW, nativeH, aspectMode)

        val stripW = vpRect.left.coerceAtLeast(16f)
        val rStripW = (containerW - vpRect.right).coerceAtLeast(16f)
        val topBandBottom = vpRect.top.coerceAtLeast(zoneTop)
        val bottomBandTop = vpRect.bottom.coerceAtMost(zoneBottom)

        return BezelRenderPlan(
            mode = BezelAdaptMode.PORTRAIT_AUTO_SPLIT,
            viewportRect = vpRect,
            bezelDrawRect = Rect(0f, zoneTop, containerW, zoneBottom),
            leftStripSrcNorm = NormalizedRect(0f, 0f, leftStripWidthNorm, 1f),
            rightStripSrcNorm = NormalizedRect(rightStripStartNorm, 0f, 1f, 1f),
            leftStripDst = Rect(0f, zoneTop, stripW + 2f, zoneBottom),
            rightStripDst = Rect(containerW - rStripW - 2f, zoneTop, containerW, zoneBottom),
            topFrameDst = if (topBandBottom > zoneTop) Rect(stripW, zoneTop, containerW - rStripW, topBandBottom + 2f) else null,
            bottomFrameDst = if (zoneBottom > bottomBandTop) Rect(stripW, bottomBandTop - 2f, containerW - rStripW, zoneBottom) else null,
            leftPillarColorArgb = leftPillarColorArgb,
            rightPillarColorArgb = rightPillarColorArgb,
        )
    }

    fun fitNativeInsideHole(hole: Rect, nativeW: Int, nativeH: Int, aspectMode: Int): Rect {
        val hw = hole.width.coerceAtLeast(1f)
        val hh = hole.height.coerceAtLeast(1f)
        if (aspectMode == 2) return hole
        val nw = nativeW.coerceAtLeast(1).toFloat()
        val nh = nativeH.coerceAtLeast(1).toFloat()
        if (aspectMode == 1) {
            val scale = min(hw / nw, hh / nh).toInt().coerceAtLeast(1)
            val dw = nw * scale
            val dh = nh * scale
            val left = hole.left + (hw - dw) * 0.5f
            val top = hole.top + (hh - dh) * 0.5f
            return Rect(left, top, left + dw, top + dh)
        }
        val targetAspect = nw / nh
        val holeAspect = hw / hh
        val dw: Float
        val dh: Float
        if (holeAspect >= targetAspect) {
            dh = hh
            dw = hh * targetAspect
        } else {
            dw = hw
            dh = hw / targetAspect
        }
        val left = hole.left + (hw - dw) * 0.5f
        val top = hole.top + (hh - dh) * 0.5f
        return Rect(left, top, left + dw, top + dh)
    }
}
