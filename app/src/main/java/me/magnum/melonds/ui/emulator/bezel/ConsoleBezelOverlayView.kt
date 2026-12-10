package me.magnum.melonds.ui.emulator.bezel

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import me.magnum.melonds.domain.model.Rect

enum class ConsoleBezelFamily(val key: String, val displayTitle: String) {
    NINTENDO_DS("nintendo_ds", "Nintendo DS"),
    DS_LITE("ds_lite", "DS Lite"),
    DSI("dsi", "DSi"),
    DSI_XL("dsi_xl", "DSi XL"),
    POKEWALKER("pokewalker", "Pokewalker");

    companion object {
        fun fromKey(key: String?): ConsoleBezelFamily {
            return when (key?.lowercase()?.trim()) {
                "nintendo_ds", "ds" -> NINTENDO_DS
                "ds_lite", "dslite" -> DS_LITE
                "dsi" -> DSI
                "dsi_xl", "dsixl" -> DSI_XL
                "pokewalker", "ntr_032" -> POKEWALKER
                else -> DS_LITE
            }
        }
    }
}

private data class BezelPalette(
    val outerBase: Color,
    val outerShade: Color,
    val rimLight: Color,
    val rimDark: Color,
    val screenFrame: Color,
    val ledColor: Color,
    val badgeLabel: String,
    val isLight: Boolean = false,
)

private fun resolveBezelPalette(family: ConsoleBezelFamily): BezelPalette {
    return when (family) {
        ConsoleBezelFamily.NINTENDO_DS -> BezelPalette(
            outerBase = Color(0xFF9EA6B2),
            outerShade = Color(0xFF6B7280),
            rimLight = Color(0xCCFFFFFF),
            rimDark = Color(0x88111827),
            screenFrame = Color(0xFF1E222A),
            ledColor = Color(0xFF22C55E),
            badgeLabel = "NINTENDO DS",
            isLight = true,
        )
        ConsoleBezelFamily.DS_LITE -> BezelPalette(
            outerBase = Color(0xFF1F242D),
            outerShade = Color(0xFF11141B),
            rimLight = Color(0x44CBD5E1),
            rimDark = Color(0xCC000000),
            screenFrame = Color(0xFF0A0C10),
            ledColor = Color(0xFF10B981),
            badgeLabel = "NINTENDO DS LITE",
        )
        ConsoleBezelFamily.DSI -> BezelPalette(
            outerBase = Color(0xFF1E293B),
            outerShade = Color(0xFF0F172A),
            rimLight = Color(0x5538BDF8),
            rimDark = Color(0xCC020617),
            screenFrame = Color(0xFF070A12),
            ledColor = Color(0xFF38BDF8),
            badgeLabel = "NINTENDO DSi",
        )
        ConsoleBezelFamily.DSI_XL -> BezelPalette(
            outerBase = Color(0xFF4C1D24),
            outerShade = Color(0xFF290D12),
            rimLight = Color(0x55FCA5A5),
            rimDark = Color(0xCC090406),
            screenFrame = Color(0xFF12080A),
            ledColor = Color(0xFF38BDF8),
            badgeLabel = "NINTENDO DSi XL",
        )
        ConsoleBezelFamily.POKEWALKER -> BezelPalette(
            outerBase = Color(0xFFD92B2B),
            outerShade = Color(0xFF881313),
            rimLight = Color(0x99FFFFFF),
            rimDark = Color(0xBB18181B),
            screenFrame = Color(0xFF1C2028),
            ledColor = Color(0xFFFF3B5C),
            badgeLabel = "POKEWALKER NTR-032",
        )
    }
}

@Composable
fun ConsoleBezelOverlayView(
    family: ConsoleBezelFamily,
    topScreenRect: Rect?,
    bottomScreenRect: Rect?,
    surfaceWidth: Int = 0,
    surfaceHeight: Int = 0,
    opacity: Float = 0.94f,
    portraitAutoAdapt: Boolean = true,
    showVirtualControls: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val studioDsBezelBmp = remember(family) {
        val styleKey = when (family) {
            ConsoleBezelFamily.NINTENDO_DS -> "classic_cartridge"
            ConsoleBezelFamily.DSI -> "super_border"
            ConsoleBezelFamily.DSI_XL -> "retro_magazine"
            ConsoleBezelFamily.POKEWALKER -> "cyber_arcade"
            else -> "hardware_art"
        }
        runCatching {
            ctx.assets.open("bezels/${styleKey}.webp").use {
                android.graphics.BitmapFactory.decodeStream(it)?.let { b -> b.asImageBitmap() }
            }
        }.getOrNull()
    }
    val studioDsPortBmp = remember(family) {
        val styleKey = when (family) {
            ConsoleBezelFamily.NINTENDO_DS -> "classic_cartridge"
            ConsoleBezelFamily.DSI -> "super_border"
            ConsoleBezelFamily.DSI_XL -> "retro_magazine"
            ConsoleBezelFamily.POKEWALKER -> "cyber_arcade"
            else -> "hardware_art"
        }
        runCatching {
            ctx.assets.open("bezels/${styleKey}_portrait.webp").use {
                android.graphics.BitmapFactory.decodeStream(it)?.let { b -> b.asImageBitmap() }
            }
        }.getOrNull()
    }
    val rawPalette = remember(family) { resolveBezelPalette(family) }
    val outerBase by animateColorAsState(rawPalette.outerBase, tween(250), label = "bezelOuter")
    val outerShade by animateColorAsState(rawPalette.outerShade, tween(250), label = "bezelShade")
    val screenFrame by animateColorAsState(rawPalette.screenFrame, tween(250), label = "bezelFrame")
    val ledColor by animateColorAsState(rawPalette.ledColor, tween(250), label = "bezelLed")

    val transition = rememberInfiniteTransition(label = "bezelLedPulse")
    val ledPulse by transition.animateFloat(
        initialValue = 0.60f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1900),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "ledAlpha",
    )

    val density = LocalDensity.current.density
    val alpha = opacity.coerceIn(0.25f, 1.0f)

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        val sx = if (surfaceWidth > 0) w / surfaceWidth.toFloat() else 1f
        val sy = if (surfaceHeight > 0) h / surfaceHeight.toFloat() else 1f

        val activeRects = listOfNotNull(topScreenRect, bottomScreenRect)
            .filter { it.width > 0 && it.height > 0 }
            .map {
                ComposeRect(
                    left = it.x * sx,
                    top = it.y * sy,
                    right = (it.x + it.width) * sx,
                    bottom = (it.y + it.height) * sy,
                )
            }

        val cutoutRects = if (activeRects.isNotEmpty()) {
            activeRects
        } else {
            val plan = BezelLayoutMath.computePlan(
                containerW = w,
                containerH = h,
                imgW = 1920,
                imgH = 1080,
                cutout = NormalizedRect(0.14f, 0.06f, 0.86f, 0.94f),
                hasDedicatedPortrait = false,
                portraitAutoAdapt = portraitAutoAdapt,
                showVirtualControls = showVirtualControls,
                nativeW = 256,
                nativeH = 384,
                aspectMode = 0,
            )
            listOf(plan.viewportRect)
        }

        val cutoutPath = Path().apply {
            cutoutRects.forEach { r ->
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        rect = r,
                        cornerRadius = CornerRadius(4f * density, 4f * density),
                    )
                )
            }
        }

        clipPath(cutoutPath, clipOp = ClipOp.Difference) {
            val chosenStudio = if (h > w) (studioDsPortBmp ?: studioDsBezelBmp) else studioDsBezelBmp
            if (chosenStudio != null) {
                drawImage(
                    image = chosenStudio,
                    dstOffset = androidx.compose.ui.unit.IntOffset.Zero,
                    dstSize = androidx.compose.ui.unit.IntSize(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1)),
                    alpha = alpha * 0.92f,
                )
            } else {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            outerBase.copy(alpha = alpha),
                            outerShade.copy(alpha = alpha),
                        ),
                    ),
                    topLeft = Offset.Zero,
                    size = Size(w, h),
                )
            }

            // Outer rim highlights for tactile molded bezel depth
            val inset = 2f * density
            drawRoundRect(
                color = rawPalette.rimLight.copy(alpha = rawPalette.rimLight.alpha * alpha),
                topLeft = Offset(inset, inset),
                size = Size((w - inset * 2f).coerceAtLeast(1f), (h - inset * 2f).coerceAtLeast(1f)),
                cornerRadius = CornerRadius(12f * density, 12f * density),
                style = Stroke(width = 1.6f * density),
            )

            // Pokewalker lower white hemisphere band in bezel mode
            if (family == ConsoleBezelFamily.POKEWALKER) {
                val equatorY = h * 0.50f
                drawRect(
                    color = Color(0xFFF1F5F9).copy(alpha = alpha * 0.92f),
                    topLeft = Offset(0f, equatorY),
                    size = Size(w, h - equatorY),
                )
                drawRect(
                    color = Color(0xFF1C2028).copy(alpha = alpha),
                    topLeft = Offset(0f, equatorY - 3f * density),
                    size = Size(w, 6f * density),
                )
            }
        }

        // Screen cutout inner molded frames + speaker grilles + LED
        cutoutRects.forEachIndexed { idx, rect ->
            val pad = 5f * density
            val frameRect = ComposeRect(
                left = (rect.left - pad).coerceAtLeast(0f),
                top = (rect.top - pad).coerceAtLeast(0f),
                right = (rect.right + pad).coerceAtMost(w),
                bottom = (rect.bottom + pad).coerceAtMost(h),
            )
            drawRoundRect(
                color = screenFrame.copy(alpha = alpha),
                topLeft = Offset(frameRect.left, frameRect.top),
                size = Size(frameRect.width, frameRect.height),
                cornerRadius = CornerRadius(7f * density, 7f * density),
                style = Stroke(width = pad * 1.4f),
            )
            drawRoundRect(
                color = rawPalette.rimDark.copy(alpha = 0.7f * alpha),
                topLeft = Offset(rect.left - 1f, rect.top - 1f),
                size = Size(rect.width + 2f, rect.height + 2f),
                cornerRadius = CornerRadius(4f * density, 4f * density),
                style = Stroke(width = 1.5f * density),
            )

            if (idx == 0 && frameRect.left > 24f * density) {
                drawBezelSpeakerDots(
                    cx = frameRect.left * 0.5f,
                    cy = frameRect.top + frameRect.height * 0.25f,
                    density = density,
                    alpha = alpha,
                )
                drawBezelSpeakerDots(
                    cx = w - (w - frameRect.right) * 0.5f,
                    cy = frameRect.top + frameRect.height * 0.25f,
                    density = density,
                    alpha = alpha,
                )
            }
        }

        // Power / Wi-Fi LED + Subtle Model Wordmark
        val topAnchor = cutoutRects.firstOrNull()
        val ledX = (w - 18f * density).coerceAtLeast(12f * density)
        val ledY = ((topAnchor?.top ?: 24f * density) * 0.5f).coerceAtLeast(14f * density)
        drawCircle(
            color = ledColor.copy(alpha = 0.35f * ledPulse * alpha),
            radius = 6f * density,
            center = Offset(ledX, ledY),
        )
        drawCircle(
            color = ledColor.copy(alpha = ledPulse * alpha),
            radius = 2.6f * density,
            center = Offset(ledX, ledY),
        )

        val labelY = (topAnchor?.bottom ?: (h * 0.5f)) + 16f * density
        if (labelY < h - 12f * density) {
            drawIntoCanvas { canvas ->
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = (if (rawPalette.isLight) Color(0xFF1E293B) else Color(0xFFE2E8F0))
                        .copy(alpha = 0.65f * alpha)
                        .toArgb()
                    textAlign = android.graphics.Paint.Align.CENTER
                    textSize = 9.5f * density
                    letterSpacing = 0.14f
                    typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
                }
                canvas.nativeCanvas.drawText(rawPalette.badgeLabel, w * 0.5f, labelY, paint)
            }
        }
    }
}

private fun DrawScope.drawBezelSpeakerDots(cx: Float, cy: Float, density: Float, alpha: Float) {
    val r = 1.4f * density
    val step = 4.2f * density
    val dotColor = Color.Black.copy(alpha = 0.72f * alpha)
    for (row in -1..1) {
        for (col in -1..1) {
            drawCircle(
                color = dotColor,
                radius = r,
                center = Offset(cx + col * step, cy + row * step),
            )
        }
    }
}
