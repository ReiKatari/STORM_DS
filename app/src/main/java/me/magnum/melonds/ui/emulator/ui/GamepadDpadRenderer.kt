package me.magnum.melonds.ui.emulator.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import me.magnum.melonds.domain.model.Input
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
internal fun Modern3DDpad(
    center: Offset,
    radius: Float,
    style: StormOverlayButtonStyle,
    pressedInputs: Set<Input>,
    dpadStyle: DpadStyle = DpadStyle.CROSS,
    floatingActive: Boolean = false,
    floatingOrigin: Offset? = null,
    stickOffset: Offset = Offset.Zero,
) {
    when (dpadStyle) {
        DpadStyle.STICK -> {
            ModernAnalogStick(
                center = center,
                radius = radius,
                stickOffset = stickOffset,
                style = style,
                pressedInputs = pressedInputs,
                isFloating = false,
            )
            return
        }
        DpadStyle.FLOATING -> {
            if (!floatingActive || floatingOrigin == null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        color = style.dpadBorder.copy(alpha = 0.16f),
                        radius = radius * 0.20f,
                        center = center,
                        style = Stroke(width = 1.6f),
                    )
                }
            } else {
                ModernAnalogStick(
                    center = floatingOrigin,
                    radius = radius,
                    stickOffset = stickOffset,
                    style = style,
                    pressedInputs = pressedInputs,
                    isFloating = true,
                )
            }
            return
        }
        DpadStyle.CROSS -> Unit
    }

    val density = LocalDensity.current
    val upPressed = Input.UP in pressedInputs
    val downPressed = Input.DOWN in pressedInputs
    val leftPressed = Input.LEFT in pressedInputs
    val rightPressed = Input.RIGHT in pressedInputs

    val dpadSpring = remember { spring<Float>(stiffness = 780f, dampingRatio = 0.72f) }
    val upAnim by animateFloatAsState(if (upPressed) 1f else 0f, dpadSpring, label = "dsDpadUp")
    val downAnim by animateFloatAsState(if (downPressed) 1f else 0f, dpadSpring, label = "dsDpadDown")
    val leftAnim by animateFloatAsState(if (leftPressed) 1f else 0f, dpadSpring, label = "dsDpadLeft")
    val rightAnim by animateFloatAsState(if (rightPressed) 1f else 0f, dpadSpring, label = "dsDpadRight")

    val skirtDepthPx = with(density) { 5.5.dp.toPx() }.coerceAtMost(radius * 0.085f)
    val armWidth = radius * 0.56f
    val armLen = radius * 1.72f
    val outerCornerR = armWidth * 0.21f
    val innerFilletR = armWidth * 0.16f
    val bevelInsetPx = with(density) { 2.8.dp.toPx() }.coerceAtMost(armWidth * 0.14f)
    val boxHalf = radius * 1.18f
    val boxDp = with(density) { (boxHalf * 2f).toDp() }
    val normalStrokePx = with(density) { 1.4.dp.toPx() }
    val pressedStrokePx = with(density) { 2.3.dp.toPx() }

    val crossPathLocal = remember(boxHalf, armWidth, armLen, outerCornerR, innerFilletR) {
        buildUnifiedCrossPath(boxHalf, boxHalf, armWidth, armLen, outerCornerR, innerFilletR)
    }
    val innerCrossPathLocal = remember(boxHalf, armWidth, armLen, outerCornerR, innerFilletR, bevelInsetPx) {
        buildUnifiedCrossPath(
            cx = boxHalf,
            cy = boxHalf,
            armWidth = (armWidth - bevelInsetPx * 2f).coerceAtLeast(8f),
            armLen = (armLen - bevelInsetPx * 2f).coerceAtLeast(16f),
            outerCornerRadius = (outerCornerR - bevelInsetPx * 0.4f).coerceAtLeast(1f),
            innerFilletRadius = (innerFilletR + bevelInsetPx * 0.3f).coerceAtLeast(1f),
        )
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val tiltX = rightAnim - leftAnim
        val tiltY = downAnim - upAnim
        val press = maxOf(upAnim, downAnim, leftAnim, rightAnim)

        drawCrossSocketHousing(center, armWidth, armLen, outerCornerR, innerFilletR, style, press)

        val capAnchor = Offset(
            center.x + tiltX * skirtDepthPx * 0.14f,
            center.y + press * skirtDepthPx * 0.36f + tiltY * skirtDepthPx * 0.22f,
        )
        val skirtBase = Offset(
            center.x - tiltX * skirtDepthPx * 0.24f,
            center.y + skirtDepthPx * (1f - 0.30f * downAnim + 0.22f * upAnim),
        )
        val skirtDark = lerp(style.dpadBgBottom, Color.Black, 0.62f)
        val skirtMid = lerp(style.dpadBgBottom, Color.Black, 0.38f)

        drawPath(
            buildUnifiedCrossPath(skirtBase.x, skirtBase.y + 3f, armWidth, armLen, outerCornerR, innerFilletR),
            Color.Black.copy(alpha = 0.56f),
        )
        for (step in 5 downTo 1) {
            val t = step / 5f
            val lx = skirtBase.x + (capAnchor.x - skirtBase.x) * (1f - t)
            val ly = skirtBase.y + (capAnchor.y - skirtBase.y) * (1f - t)
            drawPath(
                buildUnifiedCrossPath(lx, ly, armWidth, armLen, outerCornerR, innerFilletR),
                lerp(skirtMid, skirtDark, t),
            )
        }
    }

    Box(
        modifier = Modifier
            .offset { IntOffset((center.x - boxHalf).roundToInt(), (center.y - boxHalf).roundToInt()) }
            .size(boxDp)
            .graphicsLayer {
                val tiltX = rightAnim - leftAnim
                val tiltY = downAnim - upAnim
                val press = maxOf(upAnim, downAnim, leftAnim, rightAnim)
                rotationX = -tiltY * 8.5f
                rotationY = tiltX * 8.5f
                cameraDistance = 28f * density.density
                scaleX = 1f - 0.015f * press
                scaleY = 1f - 0.015f * press
                translationX = tiltX * skirtDepthPx * 0.14f
                translationY = press * skirtDepthPx * 0.36f + tiltY * skirtDepthPx * 0.22f
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(boxHalf, boxHalf)
            val tiltX = rightAnim - leftAnim
            val tiltY = downAnim - upAnim
            val press = maxOf(upAnim, downAnim, leftAnim, rightAnim)
            val strokeW = normalStrokePx + (pressedStrokePx - normalStrokePx) * press
            drawSculptedCrossCap(
                c = c,
                outerPath = crossPathLocal,
                innerPath = innerCrossPathLocal,
                armWidth = armWidth,
                armLen = armLen,
                style = style,
                upAnim = upAnim,
                downAnim = downAnim,
                leftAnim = leftAnim,
                rightAnim = rightAnim,
                tiltX = tiltX,
                tiltY = tiltY,
                press = press,
                strokeW = strokeW,
            )
        }
    }
}

@Composable
internal fun ModernAnalogStick(
    center: Offset,
    radius: Float,
    stickOffset: Offset,
    style: StormOverlayButtonStyle,
    pressedInputs: Set<Input>,
    isFloating: Boolean = false,
) {
    val active = pressedInputs.any {
        it == Input.UP || it == Input.DOWN || it == Input.LEFT || it == Input.RIGHT
    } || stickOffset.getDistance() > 2f
    val ringR = radius * if (isFloating) 0.86f else 0.96f
    val knobR = radius * if (isFloating) 0.46f else 0.54f
    val maxTravel = ringR - knobR * 0.48f
    val dist = stickOffset.getDistance()
    val clamped = if (dist > maxTravel && dist > 0.001f) {
        Offset(stickOffset.x / dist * maxTravel, stickOffset.y / dist * maxTravel)
    } else {
        stickOffset
    }
    val knobCenter = Offset(center.x + clamped.x, center.y + clamped.y)
    val density = LocalDensity.current
    val strokeW = with(density) { 1.5.dp.toPx() }

    Canvas(modifier = Modifier.fillMaxSize()) {
        drawCircle(
            color = Color(0x6606090F),
            radius = ringR,
            center = center,
        )
        drawCircle(
            color = lerp(style.dpadBorder.copy(alpha = 0.42f), style.glow.copy(alpha = 0.80f), if (active) 1f else 0f),
            radius = ringR,
            center = center,
            style = Stroke(width = strokeW),
        )
        val tickInner = ringR * 0.86f
        drawLine(style.dpadBorder.copy(alpha = 0.4f), Offset(center.x, center.y - ringR), Offset(center.x, center.y - tickInner), strokeW)
        drawLine(style.dpadBorder.copy(alpha = 0.4f), Offset(center.x, center.y + ringR), Offset(center.x, center.y + tickInner), strokeW)
        drawLine(style.dpadBorder.copy(alpha = 0.4f), Offset(center.x - ringR, center.y), Offset(center.x - tickInner, center.y), strokeW)
        drawLine(style.dpadBorder.copy(alpha = 0.4f), Offset(center.x + ringR, center.y), Offset(center.x + tickInner, center.y), strokeW)

        drawCircle(Color.Black.copy(alpha = 0.50f), knobR, Offset(knobCenter.x + 2f, knobCenter.y + 4f))
        if (active) {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(style.glow.copy(alpha = 0.44f), Color.Transparent),
                    center = knobCenter,
                    radius = knobR * 1.45f,
                ),
                radius = knobR * 1.45f,
                center = knobCenter,
            )
        }
        drawCircle(
            brush = Brush.verticalGradient(
                listOf(lerp(style.dpadBgTop, Color.White, 0.16f), style.dpadBgBottom),
                startY = knobCenter.y - knobR,
                endY = knobCenter.y + knobR,
            ),
            radius = knobR,
            center = knobCenter,
        )
        drawCircle(
            color = lerp(style.dpadBorder, style.glow, if (active) 1f else 0f),
            radius = knobR,
            center = knobCenter,
            style = Stroke(width = strokeW),
        )
        val dishR = knobR * 0.68f
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color.Black.copy(alpha = 0.42f), style.dpadBgBottom.copy(alpha = 0.85f)),
                center = Offset(knobCenter.x, knobCenter.y + 1.5f),
                radius = dishR,
            ),
            radius = dishR,
            center = knobCenter,
        )
    }
}

internal fun buildUnifiedCrossPath(
    cx: Float,
    cy: Float,
    armWidth: Float,
    armLen: Float,
    outerCornerRadius: Float,
    innerFilletRadius: Float,
): Path {
    val hw = armWidth * 0.5f
    val hl = armLen * 0.5f
    val maxCorner = (hl - hw) * 0.45f
    val rOut = outerCornerRadius.coerceIn(1f, minOf(hw * 0.85f, maxCorner))
    val rIn = innerFilletRadius.coerceIn(1f, (hl - hw - rOut).coerceAtLeast(1f))

    val x0 = cx - hl
    val x1 = cx - hw
    val x2 = cx + hw
    val x3 = cx + hl
    val y0 = cy - hl
    val y1 = cy - hw
    val y2 = cy + hw
    val y3 = cy + hl

    return Path().apply {
        moveTo(x1 + rOut, y0)
        lineTo(x2 - rOut, y0)
        quadraticTo(x2, y0, x2, y0 + rOut)
        lineTo(x2, y1 - rIn)
        quadraticTo(x2, y1, x2 + rIn, y1)
        lineTo(x3 - rOut, y1)
        quadraticTo(x3, y1, x3, y1 + rOut)
        lineTo(x3, y2 - rOut)
        quadraticTo(x3, y2, x3 - rOut, y2)
        lineTo(x2 + rIn, y2)
        quadraticTo(x2, y2, x2, y2 + rIn)
        lineTo(x2, y3 - rOut)
        quadraticTo(x2, y3, x2 - rOut, y3)
        lineTo(x1 + rOut, y3)
        quadraticTo(x1, y3, x1, y3 - rOut)
        lineTo(x1, y2 + rIn)
        quadraticTo(x1, y2, x1 - rIn, y2)
        lineTo(x0 + rOut, y2)
        quadraticTo(x0, y2, x0, y2 - rOut)
        lineTo(x0, y1 + rOut)
        quadraticTo(x0, y1, x0 + rOut, y1)
        lineTo(x1 - rIn, y1)
        quadraticTo(x1, y1, x1, y1 - rIn)
        lineTo(x1, y0 + rOut)
        quadraticTo(x1, y0, x1 + rOut, y0)
        close()
    }
}

private fun buildDirectionalWedgePath(
    armCenter: Offset,
    dirX: Float,
    dirY: Float,
    width: Float,
    depth: Float,
): Path {
    val px = -dirY
    val py = dirX
    val tip = Offset(armCenter.x + dirX * depth * 0.72f, armCenter.y + dirY * depth * 0.72f)
    val baseL = Offset(armCenter.x - dirX * depth * 0.48f + px * width * 0.5f, armCenter.y - dirY * depth * 0.48f + py * width * 0.5f)
    val baseR = Offset(armCenter.x - dirX * depth * 0.48f - px * width * 0.5f, armCenter.y - dirY * depth * 0.48f - py * width * 0.5f)
    return Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(baseL.x, baseL.y)
        lineTo(baseR.x, baseR.y)
        close()
    }
}

private fun DrawScope.drawCrossSocketHousing(
    center: Offset,
    armWidth: Float,
    armLen: Float,
    outerCornerR: Float,
    innerFilletR: Float,
    style: StormOverlayButtonStyle,
    press: Float,
) {
    val pad = (armWidth * 0.14f).coerceIn(4f, 11f)
    val sockPath = buildUnifiedCrossPath(
        cx = center.x,
        cy = center.y + 1.5f,
        armWidth = armWidth + pad * 2f,
        armLen = armLen + pad * 2f,
        outerCornerRadius = outerCornerR + pad * 0.35f,
        innerFilletRadius = (innerFilletR - pad * 0.15f).coerceAtLeast(1.5f),
    )
    drawPath(sockPath, Color(0xD805070B))
    drawPath(
        path = sockPath,
        color = Color.Black.copy(alpha = 0.72f),
        style = Stroke(width = 2.4f),
    )
    drawPath(
        path = sockPath,
        color = lerp(style.dpadBorder.copy(alpha = 0.38f), style.glow.copy(alpha = 0.70f), press * 0.50f),
        style = Stroke(width = 1.5f),
    )
}

private fun DrawScope.drawSculptedCrossCap(
    c: Offset,
    outerPath: Path,
    innerPath: Path,
    armWidth: Float,
    armLen: Float,
    style: StormOverlayButtonStyle,
    upAnim: Float,
    downAnim: Float,
    leftAnim: Float,
    rightAnim: Float,
    tiltX: Float,
    tiltY: Float,
    press: Float,
    strokeW: Float,
) {
    val halfArmL = armLen * 0.5f
    val armDist = armLen * 0.33f
    val lightTop = lerp(style.dpadBgTop, Color.White, 0.14f)
    val darkBot = lerp(style.dpadBgBottom, Color.Black, 0.20f)
    val lx = (-tiltX).coerceIn(-1f, 1f)
    val ly = (-1f - tiltY * 0.6f).coerceIn(-1.4f, 0.6f)

    clipPath(outerPath) {
        drawPath(
            path = outerPath,
            brush = Brush.linearGradient(
                colors = listOf(lightTop, style.dpadBgTop, darkBot),
                start = Offset(c.x + lx * halfArmL, c.y + ly * halfArmL),
                end = Offset(c.x - lx * halfArmL, c.y - ly * halfArmL),
            ),
        )
        if (press > 0.01f) {
            val glowCenter = Offset(c.x + tiltX * halfArmL * 0.62f, c.y + tiltY * halfArmL * 0.62f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(style.glow.copy(alpha = 0.50f * press), Color.Transparent),
                    center = glowCenter,
                    radius = armLen * 0.50f,
                ),
                radius = armLen * 0.50f,
                center = glowCenter,
            )
        }
    }

    val satinTop = lerp(style.dpadBgTop, style.dpadBgBottom, 0.25f)
    val satinBot = lerp(style.dpadBgBottom, Color.Black, 0.12f)
    clipPath(innerPath) {
        drawPath(
            path = innerPath,
            brush = Brush.linearGradient(
                colors = listOf(satinTop, satinBot),
                start = Offset(c.x - tiltX * halfArmL * 0.4f, c.y - halfArmL * 0.85f - tiltY * 14f),
                end = Offset(c.x + tiltX * halfArmL * 0.4f, c.y + halfArmL * 0.85f + tiltY * 14f),
            ),
        )
    }
    drawPath(innerPath, color = Color.White.copy(alpha = 0.10f), style = Stroke(width = 1.2f, join = StrokeJoin.Round))
    drawPath(outerPath, color = lerp(style.dpadBorder.copy(alpha = 0.68f), style.glow, press), style = Stroke(width = strokeW, join = StrokeJoin.Round))

    drawEmbossedWedge(c, armDist, armWidth, 0f, -1f, upAnim, style)
    drawEmbossedWedge(c, armDist, armWidth, 0f, 1f, downAnim, style)
    drawEmbossedWedge(c, armDist, armWidth, -1f, 0f, leftAnim, style)
    drawEmbossedWedge(c, armDist, armWidth, 1f, 0f, rightAnim, style)
    drawCenterThumbCradle(c, armWidth * 0.35f, tiltX, tiltY, press, style)
}

private fun DrawScope.drawEmbossedWedge(
    c: Offset,
    armDist: Float,
    armWidth: Float,
    dirX: Float,
    dirY: Float,
    anim: Float,
    style: StormOverlayButtonStyle,
) {
    val armCenter = Offset(c.x + dirX * armDist, c.y + dirY * armDist)
    val w = armWidth * 0.34f
    val d = armWidth * 0.21f
    drawPath(buildDirectionalWedgePath(Offset(armCenter.x, armCenter.y + 1.2f), dirX, dirY, w, d), Color.Black.copy(alpha = 0.52f))
    val wedge = buildDirectionalWedgePath(armCenter, dirX, dirY, w, d)
    val activeFill = lerp(lerp(style.dpadBgBottom, style.labelColor, 0.24f), style.glow, anim)
    drawPath(wedge, color = activeFill)
    if (anim > 0.01f) {
        drawPath(wedge, color = style.glow.copy(alpha = 0.85f * anim), style = Stroke(width = 1.6f, join = StrokeJoin.Round))
    }
}

private fun DrawScope.drawCenterThumbCradle(
    c: Offset,
    cradleR: Float,
    tiltX: Float,
    tiltY: Float,
    press: Float,
    style: StormOverlayButtonStyle,
) {
    val focus = Offset(c.x - tiltX * cradleR * 0.24f, c.y + 1.4f - tiltY * cradleR * 0.24f)
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color.Black.copy(alpha = 0.54f), style.dpadBgBottom.copy(alpha = 0.82f)),
            center = focus,
            radius = cradleR,
        ),
        radius = cradleR,
        center = c,
    )
    val crescentAngle = if (hypot(tiltX, tiltY) > 0.05f) {
        Math.toDegrees(atan2((-tiltY).toDouble(), (-tiltX).toDouble())).toFloat() - 55f
    } else {
        205f
    }
    drawArc(
        color = lerp(Color.White.copy(alpha = 0.18f), style.glow.copy(alpha = 0.45f), press * 0.5f),
        startAngle = crescentAngle,
        sweepAngle = 110f,
        useCenter = false,
        topLeft = Offset(c.x - cradleR, c.y - cradleR),
        size = Size(cradleR * 2f, cradleR * 2f),
        style = Stroke(width = 1.5f, cap = StrokeCap.Round),
    )
}
