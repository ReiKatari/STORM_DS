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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import me.magnum.melonds.domain.model.Rect
import org.json.JSONObject
import kotlin.math.roundToInt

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
    val landscapeCutout: NormalizedRect = NormalizedRect(0.1719f, 0.0622f, 0.8281f, 0.9378f),
    val portraitCutout: NormalizedRect = NormalizedRect(0.0597f, 0.1700f, 0.9403f, 0.4675f),
)

private data class BezelManifestCutouts(
    val platform: String,
    val id: String,
    val style: String,
    val assetFile: String,
    val portraitAssetFile: String,
    val landscapeCutout: NormalizedRect,
    val portraitCutout: NormalizedRect,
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

    private var manifestCache: List<BezelManifestCutouts>? = null

    fun getManifest(context: Context): List<BezelManifestCutouts> {
        manifestCache?.let { return it }
        synchronized(this) {
            manifestCache?.let { return it }
            val parsed = runCatching {
                val jsonText = context.assets.open("bezels/bezel_manifest.json").bufferedReader().use { it.readText() }
                val arr = JSONObject(jsonText).optJSONArray("bezels") ?: return@runCatching emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id")
                        val platform = obj.optString("platform", "")
                        val style = obj.optString("style", id)
                        val assetFile = obj.optString("assetFile")
                        val portraitAssetFile = obj.optString("portraitAssetFile")
                        val cutoutsArr = obj.optJSONArray("cutouts")
                        val firstCut = cutoutsArr?.optJSONObject(0)
                        val landCut = NormalizedRect(
                            left = (firstCut?.optDouble("left", Double.NaN)?.takeIf { !it.isNaN() }
                                ?: obj.optDouble("cutoutLeft", 0.1719)).toFloat(),
                            top = (firstCut?.optDouble("top", Double.NaN)?.takeIf { !it.isNaN() }
                                ?: obj.optDouble("cutoutTop", 0.0622)).toFloat(),
                            right = (firstCut?.optDouble("right", Double.NaN)?.takeIf { !it.isNaN() }
                                ?: obj.optDouble("cutoutRight", 0.8281)).toFloat(),
                            bottom = (firstCut?.optDouble("bottom", Double.NaN)?.takeIf { !it.isNaN() }
                                ?: obj.optDouble("cutoutBottom", 0.9378)).toFloat(),
                        )
                        val portCut = NormalizedRect(
                            left = obj.optDouble("portraitCutoutLeft", 0.0597).toFloat(),
                            top = obj.optDouble("portraitCutoutTop", 0.1700).toFloat(),
                            right = obj.optDouble("portraitCutoutRight", 0.9403).toFloat(),
                            bottom = obj.optDouble("portraitCutoutBottom", 0.4675).toFloat(),
                        )
                        if (assetFile.isNotBlank() || style.isNotBlank()) {
                            add(BezelManifestCutouts(platform, id, style, assetFile, portraitAssetFile, landCut, portCut))
                        }
                    }
                }
            }.getOrElse { emptyList() }
            manifestCache = parsed
            return parsed
        }
    }

    fun resolveCutouts(context: Context, platformDir: String, styleKey: String): BezelManifestCutouts? {
        val manifest = getManifest(context)
        return manifest.firstOrNull {
            it.platform.equals(platformDir, ignoreCase = true) && it.style.equals(styleKey, ignoreCase = true)
        } ?: manifest.firstOrNull {
            it.id.equals(styleKey, ignoreCase = true) || it.style.equals(styleKey, ignoreCase = true)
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
    val spec = BezelBitmapCache.resolveCutouts(context, cleanPlat, fileName.removeSuffix("_portrait.webp").removeSuffix(".webp"))
    val landCut = spec?.landscapeCutout ?: NormalizedRect(0.1719f, 0.0622f, 0.8281f, 0.9378f)
    val portCut = spec?.portraitCutout ?: NormalizedRect(0.0597f, 0.1700f, 0.9403f, 0.4675f)
    val manifestRel = if (fileName.endsWith("_portrait.webp", ignoreCase = true)) {
        spec?.portraitAssetFile?.takeIf { it.isNotBlank() }
    } else {
        spec?.assetFile?.takeIf { it.isNotBlank() }
    }
    val candidates = listOfNotNull(
        manifestRel?.let { "bezels/$it" },
        "bezels/$cleanPlat/$fileName",
        "bezels/$fileName",
    ).distinct()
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
            CachedBezelEntry(bmp, bmp.asImageBitmap(), landCut, portCut)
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
    val manifestCutouts = remember(ctx, platformDir, family.key) {
        BezelBitmapCache.resolveCutouts(ctx, platformDir, family.key)
    }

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

        val isPortrait = h > w
        val activeEntry = if (isPortrait) (portEntry ?: landEntry) else landEntry
        val activeCutout = if (isPortrait) {
            activeEntry?.portraitCutout ?: manifestCutouts?.portraitCutout ?: NormalizedRect(0.0597f, 0.1700f, 0.9403f, 0.4675f)
        } else {
            activeEntry?.landscapeCutout ?: manifestCutouts?.landscapeCutout ?: NormalizedRect(0.1719f, 0.0622f, 0.8281f, 0.9378f)
        }

        val cutoutRects = if (activeRects.isNotEmpty()) {
            activeRects
        } else {
            val plan = BezelLayoutMath.computePlan(
                containerW = w,
                containerH = h,
                imgW = if (isPortrait) 720 else 1600,
                imgH = if (isPortrait) 1600 else 900,
                cutout = activeCutout,
                hasDedicatedPortrait = true,
                portraitAutoAdapt = portraitAutoAdapt,
                showVirtualControls = showVirtualControls,
                nativeW = if (platformDir.equals("pokewalker", ignoreCase = true)) 96 else 256,
                nativeH = if (platformDir.equals("pokewalker", ignoreCase = true)) 64 else 384,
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
                if (activeRects.isNotEmpty() && chosenStudio.width > 4 && chosenStudio.height > 4) {
                    drawNineSliceFittedBezel(
                        image = chosenStudio,
                        cutout = activeCutout,
                        mappedScreens = activeRects,
                        canvasW = w,
                        canvasH = h,
                        alpha = alpha * 0.92f,
                    )
                } else {
                    val imgW = chosenStudio.width.toFloat().coerceAtLeast(1f)
                    val imgH = chosenStudio.height.toFloat().coerceAtLeast(1f)
                    val coverScale = maxOf(w / imgW, h / imgH)
                    val dstW = (imgW * coverScale).toInt().coerceAtLeast(1)
                    val dstH = (imgH * coverScale).toInt().coerceAtLeast(1)
                    val dstX = ((w - dstW) * 0.5f).toInt()
                    val dstY = ((h - dstH) * 0.5f).toInt()
                    drawImage(
                        image = chosenStudio,
                        dstOffset = IntOffset(dstX, dstY),
                        dstSize = IntSize(dstW, dstH),
                        alpha = alpha * 0.92f,
                    )
                }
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

private fun DrawScope.drawNineSliceFittedBezel(
    image: ImageBitmap,
    cutout: NormalizedRect,
    mappedScreens: List<ComposeRect>,
    canvasW: Float,
    canvasH: Float,
    alpha: Float,
) {
    val imgW = image.width
    val imgH = image.height
    if (imgW <= 4 || imgH <= 4 || mappedScreens.isEmpty()) return

    if (mappedScreens.size >= 2) {
        val primary = mappedScreens[0]
        val secondary = mappedScreens[1]
        val dx = kotlin.math.abs(primary.center.x - secondary.center.x)
        val dy = kotlin.math.abs(primary.center.y - secondary.center.y)
        if (dy >= dx) {
            val (topScr, botScr) = if (primary.top <= secondary.top) primary to secondary else secondary to primary
            val midY = ((topScr.bottom + botScr.top) * 0.5f).coerceIn(0f, canvasH)
            clipRect(0f, 0f, canvasW, midY) {
                drawSingleBezelNineSlice(image, cutout, topScr, canvasW, canvasH, alpha)
            }
            clipRect(0f, midY, canvasW, canvasH) {
                drawSingleBezelNineSlice(image, cutout, botScr, canvasW, canvasH, alpha)
            }
        } else {
            val (leftScr, rightScr) = if (primary.left <= secondary.left) primary to secondary else secondary to primary
            val midX = ((leftScr.right + rightScr.left) * 0.5f).coerceIn(0f, canvasW)
            clipRect(0f, 0f, midX, canvasH) {
                drawSingleBezelNineSlice(image, cutout, leftScr, canvasW, canvasH, alpha)
            }
            clipRect(midX, 0f, canvasW, canvasH) {
                drawSingleBezelNineSlice(image, cutout, rightScr, canvasW, canvasH, alpha)
            }
        }
        return
    }
    drawSingleBezelNineSlice(image, cutout, mappedScreens[0], canvasW, canvasH, alpha)
}

private fun DrawScope.drawSingleBezelNineSlice(
    image: ImageBitmap,
    cutout: NormalizedRect,
    screenRect: ComposeRect,
    canvasW: Float,
    canvasH: Float,
    alpha: Float,
) {
    val imgW = image.width
    val imgH = image.height
    val cw = canvasW.roundToInt().coerceAtLeast(1)
    val ch = canvasH.roundToInt().coerceAtLeast(1)
    val uLeft = screenRect.left.roundToInt().coerceIn(0, cw)
    val uTop = screenRect.top.roundToInt().coerceIn(0, ch)
    val uRight = screenRect.right.roundToInt().coerceIn(uLeft, cw)
    val uBottom = screenRect.bottom.roundToInt().coerceIn(uTop, ch)

    val sx1 = (imgW * cutout.left).roundToInt().coerceIn(1, imgW - 2)
    val sx2 = (imgW * cutout.right).roundToInt().coerceIn(sx1 + 1, imgW - 1)
    val sy1 = (imgH * cutout.top).roundToInt().coerceIn(1, imgH - 2)
    val sy2 = (imgH * cutout.bottom).roundToInt().coerceIn(sy1 + 1, imgH - 1)

    val srcX = intArrayOf(0, sx1, sx2, imgW)
    val srcY = intArrayOf(0, sy1, sy2, imgH)
    val dstX = intArrayOf(0, uLeft, uRight, cw)
    val dstY = intArrayOf(0, uTop, uBottom, ch)

    for (row in 0 until 3) {
        val sh = srcY[row + 1] - srcY[row]
        val dh = dstY[row + 1] - dstY[row]
        if (sh <= 0 || dh <= 0) continue
        for (col in 0 until 3) {
            if (row == 1 && col == 1) continue
            val sw = srcX[col + 1] - srcX[col]
            val dw = dstX[col + 1] - dstX[col]
            if (sw <= 0 || dw <= 0) continue
            drawImage(
                image = image,
                srcOffset = IntOffset(srcX[col], srcY[row]),
                srcSize = IntSize(sw, sh),
                dstOffset = IntOffset(dstX[col], dstY[row]),
                dstSize = IntSize(dw, dh),
                alpha = alpha,
            )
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
