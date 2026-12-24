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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.IdentityHashMap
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
    HARDWARE_ART("hardware_art", "Hardware Art Studio"),
    CLASSIC_CARTRIDGE("classic_cartridge", "Classic Cartridge Edition"),
    SUPER_BORDER("super_border", "Super Border Display"),
    CYBER_ARCADE("cyber_arcade", "Cyber Arcade Neon"),
    MUSEUM_DARK("museum_dark", "Obsidian Carbon Dark"),
    RETRO_MAGAZINE("retro_magazine", "Retro Heritage Edition");

    companion object {
        fun fromKey(key: String?): ConsoleBezelFamily {
            return when (key?.lowercase()?.trim()) {
                "hardware_art", "ds_lite", "dslite" -> HARDWARE_ART
                "classic_cartridge", "nintendo_ds", "ds" -> CLASSIC_CARTRIDGE
                "super_border", "dsi" -> SUPER_BORDER
                "cyber_arcade", "pokewalker", "ntr_032" -> CYBER_ARCADE
                "museum_dark" -> MUSEUM_DARK
                "retro_magazine", "dsi_xl", "dsixl" -> RETRO_MAGAZINE
                else -> HARDWARE_ART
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
        ConsoleBezelFamily.HARDWARE_ART -> BezelPalette(
            outerBase = Color(0xFF1F242D),
            outerShade = Color(0xFF11141B),
            rimLight = Color(0x44CBD5E1),
            rimDark = Color(0xCC000000),
            screenFrame = Color(0xFF0A0C10),
            ledColor = Color(0xFF38BDF8),
            badgeLabel = "NINTENDO DS",
        )
        ConsoleBezelFamily.CLASSIC_CARTRIDGE -> BezelPalette(
            outerBase = Color(0xFF9EA6B2),
            outerShade = Color(0xFF6B7280),
            rimLight = Color(0xCCFFFFFF),
            rimDark = Color(0x88111827),
            screenFrame = Color(0xFF1E222A),
            ledColor = Color(0xFF22D3EE),
            badgeLabel = "NINTENDO DS",
            isLight = true,
        )
        ConsoleBezelFamily.SUPER_BORDER -> BezelPalette(
            outerBase = Color(0xFF1E293B),
            outerShade = Color(0xFF0F172A),
            rimLight = Color(0x5538BDF8),
            rimDark = Color(0xCC020617),
            screenFrame = Color(0xFF070A12),
            ledColor = Color(0xFF38BDF8),
            badgeLabel = "NINTENDO DSi",
        )
        ConsoleBezelFamily.CYBER_ARCADE -> BezelPalette(
            outerBase = Color(0xFF1E1B4B),
            outerShade = Color(0xFF09081A),
            rimLight = Color(0x77A855F7),
            rimDark = Color(0xCC05040D),
            screenFrame = Color(0xFF0C0A1D),
            ledColor = Color(0xFFA855F7),
            badgeLabel = "NINTENDO DS",
        )
        ConsoleBezelFamily.MUSEUM_DARK -> BezelPalette(
            outerBase = Color(0xFF18181B),
            outerShade = Color(0xFF09090B),
            rimLight = Color(0x4494A3B8),
            rimDark = Color(0xCC000000),
            screenFrame = Color(0xFF050507),
            ledColor = Color(0xFF64748B),
            badgeLabel = "NINTENDO DS",
        )
        ConsoleBezelFamily.RETRO_MAGAZINE -> BezelPalette(
            outerBase = Color(0xFF4C1D24),
            outerShade = Color(0xFF290D12),
            rimLight = Color(0x55F59E0B),
            rimDark = Color(0xCC090406),
            screenFrame = Color(0xFF12080A),
            ledColor = Color(0xFFF59E0B),
            badgeLabel = "NINTENDO DSi",
        )
    }
}

private data class CachedBezelEntry(
    val bitmap: Bitmap,
    val imageBitmap: ImageBitmap,
)

private object BezelBitmapCache {
    private const val MAX_CACHE_KB = 16 * 1024
    private val activeRefCounts = IdentityHashMap<Bitmap, Int>()
    private val evictedPendingRecycle = IdentityHashMap<Bitmap, Boolean>()

    private val cache = object : LruCache<String, CachedBezelEntry>(MAX_CACHE_KB) {
        override fun sizeOf(key: String, value: CachedBezelEntry): Int =
            (value.bitmap.allocationByteCount / 1024).coerceAtLeast(1)

        override fun entryRemoved(
            evicted: Boolean,
            key: String,
            oldValue: CachedBezelEntry,
            newValue: CachedBezelEntry?,
        ) {
            if (evicted && oldValue.bitmap != newValue?.bitmap) {
                synchronized(this@BezelBitmapCache) {
                    val refs = activeRefCounts[oldValue.bitmap] ?: 0
                    if (refs <= 0 && !oldValue.bitmap.isRecycled) {
                        oldValue.bitmap.recycle()
                    } else if (refs > 0) {
                        evictedPendingRecycle[oldValue.bitmap] = true
                    }
                }
            }
        }
    }

    fun get(key: String): CachedBezelEntry? {
        val entry = cache.get(key) ?: return null
        return if (!entry.bitmap.isRecycled) entry else {
            cache.remove(key)
            null
        }
    }

    fun put(key: String, entry: CachedBezelEntry) {
        if (!entry.bitmap.isRecycled) {
            cache.put(key, entry)
        }
    }

    fun acquire(entry: CachedBezelEntry?) {
        val bmp = entry?.bitmap ?: return
        synchronized(this) {
            if (!bmp.isRecycled) {
                activeRefCounts[bmp] = (activeRefCounts[bmp] ?: 0) + 1
                evictedPendingRecycle.remove(bmp)
            }
        }
    }

    fun release(entry: CachedBezelEntry?) {
        val bmp = entry?.bitmap ?: return
        synchronized(this) {
            val next = (activeRefCounts[bmp] ?: 1) - 1
            if (next <= 0) {
                activeRefCounts.remove(bmp)
                if (evictedPendingRecycle.remove(bmp) == true && !bmp.isRecycled) {
                    bmp.recycle()
                }
            } else {
                activeRefCounts[bmp] = next
            }
        }
    }
}

private fun calculateInSampleSize(options: BitmapFactory.Options, reqWidth: Int, reqHeight: Int): Int {
    val height = options.outHeight
    val width = options.outWidth
    var inSampleSize = 1
    if (height > reqHeight || width > reqWidth) {
        val halfHeight = height / 2
        val halfWidth = width / 2
        while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
            inSampleSize *= 2
        }
    }
    return inSampleSize.coerceAtLeast(1)
}

private suspend fun loadPlatformBezelEntry(
    context: Context,
    platformDir: String,
    fileName: String,
    reqWidth: Int,
    reqHeight: Int,
): CachedBezelEntry? = withContext(Dispatchers.IO) {
    val cleanPlat = platformDir.trim().lowercase().ifBlank { "ds" }
    val safeW = reqWidth.coerceAtLeast(320)
    val safeH = reqHeight.coerceAtLeast(320)
    val candidates = listOf("bezels/$cleanPlat/$fileName", "bezels/$fileName")
    for (assetPath in candidates) {
        val cacheKey = "$assetPath|${safeW}x$safeH"
        BezelBitmapCache.get(cacheKey)?.let { return@withContext it }

        val decoded = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.assets.open(assetPath).use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds, safeW, safeH)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = context.assets.open(assetPath).use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return@runCatching null
            CachedBezelEntry(bmp, bmp.asImageBitmap())
        }.getOrNull()

        if (decoded != null) {
            BezelBitmapCache.put(cacheKey, decoded)
            return@withContext decoded
        }
    }
    null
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
    platformDir: String = "ds",
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val dm = ctx.resources.displayMetrics
    val targetW = (if (viewportSize.width > 0) viewportSize.width else dm.widthPixels).coerceAtLeast(320)
    val targetH = (if (viewportSize.height > 0) viewportSize.height else dm.heightPixels).coerceAtLeast(320)

    val studioEntries by produceState<Pair<CachedBezelEntry?, CachedBezelEntry?>>(
        initialValue = null to null,
        family,
        platformDir,
        targetW,
        targetH,
    ) {
        val land = loadPlatformBezelEntry(ctx, platformDir, "${family.key}.webp", targetW, targetH)
        val port = loadPlatformBezelEntry(ctx, platformDir, "${family.key}_portrait.webp", targetW, targetH)
        value = land to port
    }
    val landEntry = studioEntries.first
    val portEntry = studioEntries.second
    DisposableEffect(landEntry, portEntry) {
        BezelBitmapCache.acquire(landEntry)
        BezelBitmapCache.acquire(portEntry)
        onDispose {
            BezelBitmapCache.release(landEntry)
            BezelBitmapCache.release(portEntry)
        }
    }
    val studioDsBezelBmp = landEntry?.takeIf { !it.bitmap.isRecycled }?.imageBitmap
    val studioDsPortBmp = portEntry?.takeIf { !it.bitmap.isRecycled }?.imageBitmap
    val rawPalette = remember(family) { resolveBezelPalette(family) }
    val outerBase by animateColorAsState(rawPalette.outerBase, tween(250), label = "bezelOuter")
    val outerShade by animateColorAsState(rawPalette.outerShade, tween(250), label = "bezelShade")
    val screenFrame by animateColorAsState(rawPalette.screenFrame, tween(250), label = "bezelFrame")
    val ledColor by animateColorAsState(rawPalette.ledColor, tween(250), label = "bezelLed")

    // Static LED avoids continuous 60fps Compose recomposition churn over active game surface
    val ledPulse = 0.90f

    val density = LocalDensity.current.density
    val alpha = opacity.coerceIn(0.25f, 1.0f)

    Canvas(modifier = modifier.fillMaxSize().onSizeChanged { viewportSize = it }) {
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
            val isPortrait = h > w
            val plan = BezelLayoutMath.computePlan(
                containerW = w,
                containerH = h,
                imgW = if (isPortrait) 720 else 1600,
                imgH = if (isPortrait) 1600 else 900,
                cutout = if (isPortrait) {
                    NormalizedRect(0.0597f, 0.1700f, 0.9403f, 0.4675f)
                } else {
                    NormalizedRect(0.1719f, 0.0622f, 0.8281f, 0.9378f)
                },
                hasDedicatedPortrait = true,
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
                drawRect(color = outerShade.copy(alpha = alpha), topLeft = Offset.Zero, size = size)
                val imgW = chosenStudio.width.toFloat().coerceAtLeast(1f)
                val imgH = chosenStudio.height.toFloat().coerceAtLeast(1f)
                val coverScale = maxOf(w / imgW, h / imgH)
                val dstW = (imgW * coverScale).toInt().coerceAtLeast(1)
                val dstH = (imgH * coverScale).toInt().coerceAtLeast(1)
                val dstX = ((w - dstW) * 0.5f).toInt()
                val dstY = ((h - dstH) * 0.5f).toInt()
                drawImage(
                    image = chosenStudio,
                    dstOffset = androidx.compose.ui.unit.IntOffset(dstX, dstY),
                    dstSize = androidx.compose.ui.unit.IntSize(dstW, dstH),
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
