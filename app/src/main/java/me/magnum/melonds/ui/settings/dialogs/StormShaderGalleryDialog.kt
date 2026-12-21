package me.magnum.melonds.ui.settings.dialogs

import androidx.compose.foundation.layout.FlowRow

import androidx.compose.foundation.layout.ExperimentalLayoutApi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.magnum.melonds.R
import me.magnum.melonds.ui.theme.LocalWatermelonColors
import me.magnum.melonds.ui.theme.SpaceGrotesk
import org.json.JSONArray
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class StormShaderGalleryItem(
    val id: String,
    val name: String,
    val category: String,
    val filteringValue: String,
    val presetPath: String?,
    val featured: Boolean = false,
    val isBuiltin: Boolean = false,
    val isCustom: Boolean = false,
    val subtitle: String? = null,
)

private enum class ShaderPreviewViewMode {
    SPLIT,
    AFTER,
    BEFORE,
}

private enum class ShaderSimKind {
    NONE,
    LINEAR,
    QUILEZ,
    LCD_GRID,
    LCD_OLIVE,
    GBA_WARM,
    CRT_SCANLINES,
    SMOOTH_EDGE,
    SHARPEN_FSR,
    NTSC_VHS,
    GRAYSCALE,
}

fun showStormShaderGalleryDialog(
    context: Context,
    initialFilteringValue: String,
    initialPresetPath: String?,
    allowedBuiltinFilterings: Set<String>? = null,
    livePreviewBitmap: Bitmap? = null,
    customFolderUriState: State<Uri?>? = null,
    onBrowseCustomFolder: (() -> Unit)? = null,
    onApply: (StormShaderGalleryItem) -> Unit,
    onDismiss: (() -> Unit)? = null,
) {
    showSettingsComposeDialog(
        context = context,
        onDismiss = onDismiss,
    ) { dismiss ->
        StormShaderGalleryDialogContent(
            initialFilteringValue = initialFilteringValue,
            initialPresetPath = initialPresetPath,
            allowedBuiltinFilterings = allowedBuiltinFilterings,
            livePreviewBitmap = livePreviewBitmap,
            customFolderUri = customFolderUriState?.value,
            onBrowseCustomFolder = onBrowseCustomFolder,
            onApply = { item ->
                onApply(item)
                dismiss()
            },
            onCancel = dismiss,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StormShaderGalleryDialogContent(
    initialFilteringValue: String,
    initialPresetPath: String?,
    allowedBuiltinFilterings: Set<String>?,
    livePreviewBitmap: Bitmap?,
    customFolderUri: Uri?,
    onBrowseCustomFolder: (() -> Unit)?,
    onApply: (StormShaderGalleryItem) -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalWatermelonColors.current

    val baseItems = remember(context, allowedBuiltinFilterings) {
        buildBaseGalleryItems(context, allowedBuiltinFilterings)
    }

    var customItems by remember { mutableStateOf<List<StormShaderGalleryItem>>(emptyList()) }
    LaunchedEffect(customFolderUri) {
        customItems = if (customFolderUri != null) {
            withContext(Dispatchers.IO) {
                scanCustomSafPresets(context, customFolderUri)
            }
        } else {
            emptyList()
        }
    }

    val allItems = remember(baseItems, customItems) { deduplicateGalleryItems(baseItems + customItems) }

    var selectedCategory by remember { mutableStateOf("all") }
    var searchQuery by remember { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }

    LaunchedEffect(customFolderUri) {
        if (customFolderUri != null && customItems.isNotEmpty()) {
            selectedCategory = "custom"
        }
    }

    var selectedItem by remember(allItems, initialFilteringValue, initialPresetPath) {
        mutableStateOf(
            findInitialSelectedItem(allItems, initialFilteringValue, initialPresetPath)
                ?: allItems.firstOrNull()
        )
    }

    var previewMode by remember { mutableStateOf(ShaderPreviewViewMode.SPLIT) }
    var splitFraction by remember { mutableFloatStateOf(0.5f) }

    val basePreviewBitmap = remember(livePreviewBitmap) {
        prepareBasePreviewBitmap(livePreviewBitmap)
    }
    val baseImageBitmap = remember(basePreviewBitmap) {
        basePreviewBitmap.asImageBitmap()
    }

    val processedImageBitmap by produceState<ImageBitmap>(
        initialValue = baseImageBitmap,
        key1 = selectedItem,
        key2 = basePreviewBitmap,
    ) {
        value = withContext(Dispatchers.Default) {
            renderSimulatedShaderPreview(basePreviewBitmap, selectedItem).asImageBitmap()
        }
    }

    val filteredItems = remember(allItems, selectedCategory, searchQuery) {
        val q = searchQuery.trim().lowercase()
        allItems.filter { item ->
            val matchesCat = when (selectedCategory) {
                "all" -> true
                "builtin" -> item.isBuiltin
                "featured" -> item.featured
                "custom" -> item.isCustom
                else -> item.category == selectedCategory
            }
            val matchesQuery = q.isEmpty() ||
                item.name.lowercase().contains(q) ||
                (item.presetPath?.lowercase()?.contains(q) == true) ||
                item.filteringValue.lowercase().contains(q)
            matchesCat && matchesQuery
        }
    }

    val categories = listOf(
        "all" to stringResource(R.string.shader_gallery_cat_all),
        "builtin" to stringResource(R.string.shader_gallery_cat_builtin),
        "featured" to stringResource(R.string.shader_gallery_cat_featured),
        "handheld" to stringResource(R.string.shader_gallery_cat_handheld),
        "crt" to stringResource(R.string.shader_gallery_cat_crt),
        "pixel" to stringResource(R.string.shader_gallery_cat_pixel),
        "upscale_aa" to stringResource(R.string.shader_gallery_cat_upscale),
        "analog_fx" to stringResource(R.string.shader_gallery_cat_analog),
        "custom" to stringResource(R.string.shader_gallery_cat_custom),
    )

    SettingsDialogScaffold(
        title = stringResource(R.string.shader_gallery_title),
        subtitle = selectedItem?.name ?: stringResource(R.string.shader_gallery_subtitle),
        icon = Icons.Filled.AutoAwesome,
        onDismiss = onCancel,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Interactive 180.dp Before / After Live Dynamic Preview Canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black)
                    .border(1.2.dp, colors.line, RoundedCornerShape(14.dp))
                    .pointerInput(previewMode) {
                        detectTapGestures { offset ->
                            if (previewMode == ShaderPreviewViewMode.SPLIT && size.width > 0) {
                                splitFraction = (offset.x / size.width.toFloat()).coerceIn(0.05f, 0.95f)
                            }
                        }
                    }
                    .pointerInput(previewMode) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            if (previewMode == ShaderPreviewViewMode.SPLIT && size.width > 0) {
                                splitFraction = (change.position.x / size.width.toFloat()).coerceIn(0.05f, 0.95f)
                            }
                        }
                    },
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width.toInt().coerceAtLeast(1)
                    val h = size.height.toInt().coerceAtLeast(1)
                    when (previewMode) {
                        ShaderPreviewViewMode.BEFORE -> {
                            drawImage(
                                image = baseImageBitmap,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(baseImageBitmap.width, baseImageBitmap.height),
                                dstOffset = IntOffset.Zero,
                                dstSize = IntSize(w, h),
                            )
                        }
                        ShaderPreviewViewMode.AFTER -> {
                            drawImage(
                                image = processedImageBitmap,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(processedImageBitmap.width, processedImageBitmap.height),
                                dstOffset = IntOffset.Zero,
                                dstSize = IntSize(w, h),
                            )
                        }
                        ShaderPreviewViewMode.SPLIT -> {
                            val splitPx = (w * splitFraction).roundToInt().coerceIn(1, max(1, w - 1))
                            val srcSplitX = (baseImageBitmap.width * splitFraction).roundToInt()
                                .coerceIn(1, max(1, baseImageBitmap.width - 1))
                            val procSplitX = (processedImageBitmap.width * splitFraction).roundToInt()
                                .coerceIn(1, max(1, processedImageBitmap.width - 1))

                            // Left: Original
                            drawImage(
                                image = baseImageBitmap,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(srcSplitX, baseImageBitmap.height),
                                dstOffset = IntOffset.Zero,
                                dstSize = IntSize(splitPx, h),
                            )
                            // Right: Preview
                            drawImage(
                                image = processedImageBitmap,
                                srcOffset = IntOffset(procSplitX, 0),
                                srcSize = IntSize(max(1, processedImageBitmap.width - procSplitX), processedImageBitmap.height),
                                dstOffset = IntOffset(splitPx, 0),
                                dstSize = IntSize(max(1, w - splitPx), h),
                            )

                            // Divider line + handle
                            val splitXf = splitPx.toFloat()
                            drawLine(
                                color = colors.green,
                                start = Offset(splitXf, 0f),
                                end = Offset(splitXf, size.height),
                                strokeWidth = 3f,
                            )
                            drawCircle(
                                color = colors.green,
                                radius = 12f,
                                center = Offset(splitXf, size.height * 0.5f),
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 5f,
                                center = Offset(splitXf, size.height * 0.5f),
                            )
                        }
                    }
                }

                // Original / Preview Labels
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (previewMode != ShaderPreviewViewMode.AFTER) {
                        PreviewBadge(text = stringResource(R.string.shader_gallery_preview_original))
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    if (previewMode != ShaderPreviewViewMode.BEFORE) {
                        PreviewBadge(
                            text = stringResource(R.string.shader_gallery_preview_effect),
                            accent = true,
                        )
                    }
                }

                // Split / After / Before Mode Tabs
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(10.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PreviewModeTab(
                        label = stringResource(R.string.shader_gallery_mode_split),
                        selected = previewMode == ShaderPreviewViewMode.SPLIT,
                        onClick = { previewMode = ShaderPreviewViewMode.SPLIT },
                    )
                    PreviewModeTab(
                        label = stringResource(R.string.shader_gallery_mode_after),
                        selected = previewMode == ShaderPreviewViewMode.AFTER,
                        onClick = { previewMode = ShaderPreviewViewMode.AFTER },
                    )
                    PreviewModeTab(
                        label = stringResource(R.string.shader_gallery_mode_before),
                        selected = previewMode == ShaderPreviewViewMode.BEFORE,
                        onClick = { previewMode = ShaderPreviewViewMode.BEFORE },
                    )
                }
            }

            // Search input (bg_watermelon_input_field styling) + Browse SAF Folder button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.bg)
                        .border(
                            width = if (searchFocused) 1.5.dp else 1.dp,
                            color = if (searchFocused) colors.green else colors.line,
                            shape = RoundedCornerShape(12.dp),
                        )
                        .padding(horizontal = 12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = if (searchFocused) colors.green else colors.text2,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = stringResource(R.string.shader_gallery_search_hint),
                                color = colors.text3,
                                fontFamily = SpaceGrotesk,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = colors.text,
                                fontFamily = SpaceGrotesk,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            cursorBrush = SolidColor(colors.green),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { searchFocused = it.isFocused },
                        )
                    }
                }

                if (onBrowseCustomFolder != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .height(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surface2)
                            .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                            .clickable { onBrowseCustomFolder() }
                            .padding(horizontal = 12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FolderOpen,
                            contentDescription = null,
                            tint = colors.green,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.shader_gallery_browse_folder),
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Category Chips
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                categories.forEach { (catId, catLabel) ->
                    val selected = selectedCategory == catId
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) colors.greenDim else colors.surface2)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) colors.green else colors.line,
                                shape = RoundedCornerShape(10.dp),
                            )
                            .clickable { selectedCategory = catId }
                            .padding(horizontal = 11.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = catLabel,
                            color = if (selected) colors.green else colors.text,
                            fontFamily = SpaceGrotesk,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Shader List
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(min = 140.dp, max = 230.dp),
            ) {
                if (filteredItems.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (selectedCategory == "custom" && customFolderUri == null) {
                                stringResource(R.string.shader_gallery_custom_empty)
                            } else {
                                stringResource(R.string.shader_gallery_empty)
                            },
                            color = colors.text2,
                            fontFamily = SpaceGrotesk,
                            fontSize = 13.sp,
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        items(filteredItems, key = { it.id }) { item ->
                            val isSelected = selectedItem?.id == item.id
                            val shape = RoundedCornerShape(12.dp)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(shape)
                                    .background(if (isSelected) colors.greenDim else colors.surface2)
                                    .border(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) colors.green.copy(alpha = 0.85f) else colors.line,
                                        shape = shape,
                                    )
                                    .clickable { selectedItem = item }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        color = colors.text,
                                        fontFamily = SpaceGrotesk,
                                        fontSize = 13.5.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val meta = item.subtitle ?: item.presetPath
                                    if (!meta.isNullOrBlank()) {
                                        Text(
                                            text = meta,
                                            color = colors.text2,
                                            fontFamily = SpaceGrotesk,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (isSelected) {
                                    Spacer(Modifier.width(8.dp))
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = colors.green,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Cancel / Apply Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                        .clickable { onCancel() }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.cancel),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                val canApply = selectedItem != null
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (canApply) colors.green else colors.surface2)
                        .clickable(enabled = canApply) {
                            selectedItem?.let(onApply)
                        }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.shader_gallery_apply),
                        color = if (canApply) colors.bg else colors.text3,
                        fontFamily = SpaceGrotesk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewBadge(text: String, accent: Boolean = false) {
    val colors = LocalWatermelonColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.68f))
            .border(
                width = 1.dp,
                color = if (accent) colors.green.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.25f),
                shape = RoundedCornerShape(6.dp),
            )
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            color = if (accent) colors.green else Color.White,
            fontFamily = SpaceGrotesk,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun PreviewModeTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalWatermelonColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (selected) colors.green else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = if (selected) colors.bg else Color.White.copy(alpha = 0.85f),
            fontFamily = SpaceGrotesk,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

private fun buildBaseGalleryItems(
    context: Context,
    allowedBuiltinFilterings: Set<String>?,
): List<StormShaderGalleryItem> {
    val items = mutableListOf<StormShaderGalleryItem>()
    val filteringValues = context.resources.getStringArray(R.array.video_filtering_values)
    val filteringOptions = context.resources.getStringArray(R.array.video_filtering_options)
    filteringValues.zip(filteringOptions).forEach { (value, label) ->
        if (value == "retroarch") return@forEach
        if (allowedBuiltinFilterings != null && value !in allowedBuiltinFilterings) return@forEach
        val cat = when (value) {
            "lcd", "scanlines" -> "handheld"
            "fsr1", "fsr3", "ai_upscale", "xbr2", "hq2x", "hq4x", "scale2x" -> "upscale_aa"
            else -> "pixel"
        }
        items += StormShaderGalleryItem(
            id = "builtin_$value",
            name = label,
            category = cat,
            filteringValue = value,
            presetPath = null,
            featured = value in setOf("quilez", "fsr1", "lcd", "xbr2"),
            isBuiltin = true,
            subtitle = label,
        )
    }

    runCatching {
        val raw = context.assets.open("shaders/shaders_catalog.json").bufferedReader().use { it.readText() }
        val allowRetroArch = allowedBuiltinFilterings == null || "retroarch" in allowedBuiltinFilterings
        val arr = JSONArray(raw)
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val id = obj.optString("id")
            val name = obj.optString("name")
            val group = obj.optString("group", obj.optString("category", "pixel"))
            val presetPath = obj.optString("presetPath")
            val fallback = obj.optString("slangpFallback")
            val effectivePreset = fallback.ifBlank { presetPath }.trim()
            val dsBuiltin = obj.optString("dsBuiltin", "RETROARCH").lowercase()
            val mappedBuiltin = when (dsBuiltin) {
                "none", "linear", "quilez", "xbr2", "hq2x", "hq4x",
                "lcd", "scanlines", "scale2x", "ai_upscale", "fsr1", "fsr3" -> dsBuiltin
                else -> "retroarch"
            }
            val filteringValue = if (allowRetroArch && effectivePreset.isNotBlank()) {
                "retroarch"
            } else {
                mappedBuiltin
            }
            if (filteringValue != "retroarch" && allowedBuiltinFilterings != null && filteringValue !in allowedBuiltinFilterings) {
                continue
            }
            if (filteringValue != "retroarch" && items.any { it.isBuiltin && it.filteringValue == filteringValue }) {
                continue
            }
            items += StormShaderGalleryItem(
                id = "cat_$id",
                name = name,
                category = group,
                filteringValue = filteringValue,
                presetPath = effectivePreset.ifBlank { null },
                featured = obj.optBoolean("featured", false),
                isBuiltin = filteringValue != "retroarch",
                subtitle = effectivePreset.ifBlank { filteringValue.uppercase() },
            )
        }
    }
    return deduplicateGalleryItems(items)
}

private fun scanCustomSafPresets(context: Context, rootUri: Uri): List<StormShaderGalleryItem> {
    val rootDoc = DocumentFile.fromTreeUri(context, rootUri) ?: return emptyList()
    if (!rootDoc.exists() || !rootDoc.isDirectory) return emptyList()

    val found = mutableListOf<StormShaderGalleryItem>()
    fun walk(dir: DocumentFile, prefix: String, depth: Int) {
        if (depth > 3 || found.size >= 250) return
        val children = dir.listFiles().sortedBy { it.name.orEmpty().lowercase() }
        for (child in children) {
            val name = child.name ?: continue
            val rel = if (prefix.isEmpty()) name else "$prefix/$name"
            if (child.isDirectory) {
                walk(child, rel, depth + 1)
            } else if (
                name.endsWith(".slangp", ignoreCase = true) ||
                name.endsWith(".glslp", ignoreCase = true)
            ) {
                found += StormShaderGalleryItem(
                    id = "custom_$rel",
                    name = name.substringBeforeLast('.'),
                    category = "custom",
                    filteringValue = "retroarch",
                    presetPath = rel,
                    isCustom = true,
                    subtitle = rel,
                )
            }
        }
    }
    walk(rootDoc, "", 0)
    return found
}

internal fun normalizeShaderPath(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    var clean = raw.trim().replace('\\', '/')
    while (clean.startsWith("./")) {
        clean = clean.substring(2)
    }
    return clean.trimStart('/').lowercase()
}

internal fun deduplicateGalleryItems(items: List<StormShaderGalleryItem>): List<StormShaderGalleryItem> {
    val seenIds = HashSet<String>(items.size)
    val seenPaths = HashSet<String>(items.size)
    val result = ArrayList<StormShaderGalleryItem>(items.size)
    for (item in items) {
        if (!seenIds.add(item.id)) continue
        val normPath = normalizeShaderPath(item.presetPath)
        if (normPath.isNotEmpty() && !seenPaths.add(normPath)) continue
        result.add(item)
    }
    return result
}

internal fun findInitialSelectedItem(
    items: List<StormShaderGalleryItem>,
    filteringValue: String,
    presetPath: String?,
): StormShaderGalleryItem? {
    val normalizedPreset = normalizeShaderPath(presetPath)
    if (normalizedPreset.isNotEmpty() && filteringValue.equals("retroarch", ignoreCase = true)) {
        items.firstOrNull { normalizeShaderPath(it.presetPath) == normalizedPreset }?.let { return it }
    }
    return items.firstOrNull { it.isBuiltin && it.filteringValue.equals(filteringValue, ignoreCase = true) }
        ?: if (normalizedPreset.isNotEmpty()) {
            items.firstOrNull { normalizeShaderPath(it.presetPath) == normalizedPreset }
        } else {
            null
        }
        ?: items.firstOrNull { it.filteringValue.equals(filteringValue, ignoreCase = true) }
}

private fun prepareBasePreviewBitmap(livePreviewBitmap: Bitmap?): Bitmap {
    if (livePreviewBitmap != null && !livePreviewBitmap.isRecycled && livePreviewBitmap.width >= 64 && livePreviewBitmap.height >= 64) {
        val targetH = if (livePreviewBitmap.height >= 384 && livePreviewBitmap.width == 256) 192 else livePreviewBitmap.height
        val cropped = Bitmap.createBitmap(livePreviewBitmap, 0, 0, livePreviewBitmap.width, targetH)
        val scaled = Bitmap.createScaledBitmap(cropped, 256, 192, false)
        val fresh = scaled.copy(Bitmap.Config.ARGB_8888, false)
        if (!isPreviewBitmapMostlyBlack(fresh)) {
            return fresh
        }
    }
    return createDsSampleSceneBitmap()
}

private fun isPreviewBitmapMostlyBlack(bmp: Bitmap): Boolean {
    var litSamples = 0
    var totalSamples = 0
    var y = 12
    while (y < bmp.height) {
        var x = 16
        while (x < bmp.width) {
            val px = bmp.getPixel(x, y)
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            if (r > 12 || g > 12 || b > 12) litSamples++
            totalSamples++
            x += 16
        }
        y += 12
    }
    return totalSamples == 0 || litSamples * 10 < totalSamples
}

private fun createDsSampleSceneBitmap(): Bitmap {
    val w = 256
    val h = 192
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)
    val paint = AndroidPaint(0)

    // Sky gradient bands (retro pixel palette)
    val skyColors = intArrayOf(
        AndroidColor.rgb(28, 62, 148),
        AndroidColor.rgb(46, 98, 188),
        AndroidColor.rgb(74, 142, 224),
        AndroidColor.rgb(120, 188, 244),
        AndroidColor.rgb(176, 224, 252),
    )
    val bandH = 128 / skyColors.size
    for (i in skyColors.indices) {
        paint.color = skyColors[i]
        canvas.drawRect(0f, (i * bandH).toFloat(), w.toFloat(), ((i + 1) * bandH + 8).toFloat(), paint)
    }

    // Sun & Clouds
    paint.color = AndroidColor.rgb(255, 228, 108)
    canvas.drawRect(204f, 18f, 228f, 42f, paint)
    paint.color = AndroidColor.rgb(255, 248, 196)
    canvas.drawRect(208f, 22f, 224f, 38f, paint)

    paint.color = AndroidColor.WHITE
    canvas.drawRect(28f, 24f, 76f, 38f, paint)
    canvas.drawRect(36f, 18f, 68f, 44f, paint)
    canvas.drawRect(118f, 32f, 162f, 44f, paint)
    canvas.drawRect(126f, 26f, 154f, 48f, paint)

    // Distant Pixel Mountains (diagonal edges to highlight AA / xBRZ / CRT)
    paint.color = AndroidColor.rgb(66, 92, 140)
    for (step in 0 until 44) {
        canvas.drawRect((16 + step).toFloat(), (128 - step).toFloat(), (104 - step).toFloat(), (129 - step).toFloat(), paint)
    }
    paint.color = AndroidColor.rgb(86, 118, 168)
    for (step in 0 until 54) {
        canvas.drawRect((96 + step).toFloat(), (128 - step).toFloat(), (204 - step).toFloat(), (129 - step).toFloat(), paint)
    }

    // Pixel Castle Tower
    paint.color = AndroidColor.rgb(156, 164, 182)
    canvas.drawRect(194f, 74f, 232f, 128f, paint)
    paint.color = AndroidColor.rgb(198, 54, 68)
    for (step in 0 until 20) {
        canvas.drawRect((192 + step).toFloat(), (74 - step).toFloat(), (234 - step).toFloat(), (75 - step).toFloat(), paint)
    }
    paint.color = AndroidColor.rgb(36, 42, 62)
    canvas.drawRect(208f, 92f, 218f, 108f, paint)

    // Grass & Brick Ground
    paint.color = AndroidColor.rgb(52, 168, 72)
    canvas.drawRect(0f, 128f, w.toFloat(), 142f, paint)
    paint.color = AndroidColor.rgb(86, 208, 92)
    canvas.drawRect(0f, 128f, w.toFloat(), 134f, paint)
    paint.color = AndroidColor.rgb(132, 78, 44)
    canvas.drawRect(0f, 142f, w.toFloat(), h.toFloat(), paint)
    paint.color = AndroidColor.rgb(98, 54, 30)
    for (y in 142 until h step 12) {
        canvas.drawRect(0f, y.toFloat(), w.toFloat(), (y + 2).toFloat(), paint)
        val offset = ((y / 12) % 2) * 12
        for (x in offset until w step 24) {
            canvas.drawRect(x.toFloat(), y.toFloat(), (x + 2).toFloat(), min(h, y + 12).toFloat(), paint)
        }
    }

    // Hero Sprite (pixel art character)
    paint.color = AndroidColor.rgb(220, 48, 56) // hat
    canvas.drawRect(64f, 94f, 84f, 102f, paint)
    paint.color = AndroidColor.rgb(252, 204, 158) // face
    canvas.drawRect(66f, 102f, 82f, 112f, paint)
    paint.color = AndroidColor.rgb(34, 40, 56) // eyes
    canvas.drawRect(76f, 104f, 80f, 108f, paint)
    paint.color = AndroidColor.rgb(42, 108, 224) // tunic
    canvas.drawRect(64f, 112f, 84f, 124f, paint)
    paint.color = AndroidColor.rgb(246, 198, 52) // belt + sword hilt
    canvas.drawRect(64f, 118f, 84f, 121f, paint)
    paint.color = AndroidColor.rgb(224, 236, 248) // blade
    canvas.drawRect(84f, 104f, 96f, 108f, paint)
    paint.color = AndroidColor.rgb(90, 52, 28) // boots
    canvas.drawRect(65f, 124f, 72f, 128f, paint)
    canvas.drawRect(76f, 124f, 83f, 128f, paint)

    // Collectible Gold Coin & Emerald Gem
    paint.color = AndroidColor.rgb(252, 208, 44)
    canvas.drawRect(136f, 98f, 148f, 114f, paint)
    paint.color = AndroidColor.rgb(255, 242, 140)
    canvas.drawRect(139f, 101f, 143f, 111f, paint)

    // DS HUD Frame
    paint.color = AndroidColor.argb(210, 18, 22, 34)
    canvas.drawRect(8f, 8f, 116f, 28f, paint)
    paint.color = AndroidColor.rgb(255, 68, 92)
    canvas.drawRect(14f, 13f, 24f, 23f, paint)
    canvas.drawRect(28f, 13f, 38f, 23f, paint)
    canvas.drawRect(42f, 13f, 52f, 23f, paint)
    paint.color = AndroidColor.rgb(72, 228, 152)
    canvas.drawRect(60f, 15f, 108f, 21f, paint)

    return bmp
}

private fun classifySimKind(item: StormShaderGalleryItem?): ShaderSimKind {
    if (item == null) return ShaderSimKind.NONE
    val key = "${item.id} ${item.name} ${item.presetPath.orEmpty()} ${item.filteringValue}".lowercase()
    return when {
        "olive" in key || "dmg" in key || "pocket" in key || "grayscale" in key -> {
            if ("olive" in key || "dmg" in key) ShaderSimKind.LCD_OLIVE else ShaderSimKind.GRAYSCALE
        }
        "gba-color" in key || "ags101" in key || "gbc-color" in key -> ShaderSimKind.GBA_WARM
        "crt" in key || "scanline" in key -> ShaderSimKind.CRT_SCANLINES
        "lcd" in key || "dot" in key -> ShaderSimKind.LCD_GRID
        "xbr" in key || "hq2x" in key || "hq4x" in key || "scale2x" in key || "scalefx" in key || "sabr" in key || "ai_upscale" in key -> ShaderSimKind.SMOOTH_EDGE
        "fsr" in key || "sharp" in key -> ShaderSimKind.SHARPEN_FSR
        "ntsc" in key || "vhs" in key || "composite" in key || "dither" in key -> ShaderSimKind.NTSC_VHS
        "quilez" in key -> ShaderSimKind.QUILEZ
        "linear" in key || "bilinear" in key || "bicubic" in key -> ShaderSimKind.LINEAR
        else -> ShaderSimKind.NONE
    }
}

private fun renderSimulatedShaderPreview(
    src: Bitmap,
    item: StormShaderGalleryItem?,
): Bitmap {
    val kind = classifySimKind(item)
    val sw = src.width
    val sh = src.height
    val srcPixels = IntArray(sw * sh)
    src.getPixels(srcPixels, 0, sw, 0, 0, sw, sh)

    // Render at 2x resolution (512x384) so subpixel LCD/CRT masks, scanlines & edge smoothing look crisp
    val dw = sw * 2
    val dh = sh * 2
    val dstPixels = IntArray(dw * dh)

    fun sampleClamped(x: Int, y: Int): Int {
        val cx = x.coerceIn(0, sw - 1)
        val cy = y.coerceIn(0, sh - 1)
        return srcPixels[cy * sw + cx]
    }

    fun bilinearSample(fx: Float, fy: Float): Int {
        val x0 = fx.toInt().coerceIn(0, sw - 1)
        val y0 = fy.toInt().coerceIn(0, sh - 1)
        val x1 = min(sw - 1, x0 + 1)
        val y1 = min(sh - 1, y0 + 1)
        val tx = (fx - x0).coerceIn(0f, 1f)
        val ty = (fy - y0).coerceIn(0f, 1f)
        val c00 = srcPixels[y0 * sw + x0]
        val c10 = srcPixels[y0 * sw + x1]
        val c01 = srcPixels[y1 * sw + x0]
        val c11 = srcPixels[y1 * sw + x1]
        fun lerpCh(shift: Int): Int {
            val a = ((c00 ushr shift) and 0xFF) * (1f - tx) + ((c10 ushr shift) and 0xFF) * tx
            val b = ((c01 ushr shift) and 0xFF) * (1f - tx) + ((c11 ushr shift) and 0xFF) * tx
            return (a * (1f - ty) + b * ty).roundToInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (lerpCh(16) shl 16) or (lerpCh(8) shl 8) or lerpCh(0)
    }

    for (dy in 0 until dh) {
        val sy = dy / 2
        val subY = dy and 1
        for (dx in 0 until dw) {
            val sx = dx / 2
            val subX = dx and 1
            val base = sampleClamped(sx, sy)
            var r = (base ushr 16) and 0xFF
            var g = (base ushr 8) and 0xFF
            var b = base and 0xFF

            when (kind) {
                ShaderSimKind.NONE -> Unit
                ShaderSimKind.LINEAR -> {
                    val c = bilinearSample(dx * 0.5f - 0.25f, dy * 0.5f - 0.25f)
                    r = (c ushr 16) and 0xFF
                    g = (c ushr 8) and 0xFF
                    b = c and 0xFF
                }
                ShaderSimKind.QUILEZ -> {
                    val fx = sx + if (subX == 0) 0.15f else 0.85f
                    val fy = sy + if (subY == 0) 0.15f else 0.85f
                    val c = bilinearSample(fx.coerceAtMost(sw - 1f), fy.coerceAtMost(sh - 1f))
                    r = (c ushr 16) and 0xFF
                    g = (c ushr 8) and 0xFF
                    b = c and 0xFF
                }
                ShaderSimKind.LCD_GRID -> {
                    val gridMul = if (subX == 1 && subY == 1) 0.62f else if (subX == 1 || subY == 1) 0.84f else 1.05f
                    val subTintR = if (dx % 3 == 0) 1.06f else 0.94f
                    val subTintG = if (dx % 3 == 1) 1.06f else 0.94f
                    val subTintB = if (dx % 3 == 2) 1.06f else 0.94f
                    r = (r * gridMul * subTintR).roundToInt().coerceIn(0, 255)
                    g = (g * gridMul * subTintG).roundToInt().coerceIn(0, 255)
                    b = (b * gridMul * subTintB).roundToInt().coerceIn(0, 255)
                }
                ShaderSimKind.LCD_OLIVE -> {
                    val luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                    val gridMul = if (subX == 1 || subY == 1) 0.82f else 1.0f
                    r = ((28f + luma * 142f) * gridMul).roundToInt().coerceIn(0, 255)
                    g = ((46f + luma * 158f) * gridMul).roundToInt().coerceIn(0, 255)
                    b = ((16f + luma * 54f) * gridMul).roundToInt().coerceIn(0, 255)
                }
                ShaderSimKind.GBA_WARM -> {
                    val gridMul = if (subX == 1 && subY == 1) 0.85f else 1.0f
                    r = (r * 1.06f * gridMul).roundToInt().coerceIn(0, 255)
                    g = (g * 1.01f * gridMul).roundToInt().coerceIn(0, 255)
                    b = (b * 0.90f * gridMul).roundToInt().coerceIn(0, 255)
                }
                ShaderSimKind.CRT_SCANLINES -> {
                    val scanMul = if (subY == 1) 0.52f else 1.12f
                    val maskR = if (dx % 3 == 0) 1.10f else 0.88f
                    val maskG = if (dx % 3 == 1) 1.10f else 0.88f
                    val maskB = if (dx % 3 == 2) 1.10f else 0.88f
                    val nx = (dx / dw.toFloat()) * 2f - 1f
                    val ny = (dy / dh.toFloat()) * 2f - 1f
                    val vignette = (1f - 0.18f * (nx * nx + ny * ny)).coerceIn(0.65f, 1f)
                    r = (r * scanMul * maskR * vignette).roundToInt().coerceIn(0, 255)
                    g = (g * scanMul * maskG * vignette).roundToInt().coerceIn(0, 255)
                    b = (b * scanMul * maskB * vignette).roundToInt().coerceIn(0, 255)
                }
                ShaderSimKind.SMOOTH_EDGE -> {
                    val n = sampleClamped(sx, sy - 1)
                    val s = sampleClamped(sx, sy + 1)
                    val w = sampleClamped(sx - 1, sy)
                    val e = sampleClamped(sx + 1, sy)
                    val hNeighbor = if (subX == 0) w else e
                    val vNeighbor = if (subY == 0) n else s
                    if (hNeighbor == vNeighbor && hNeighbor != base && n != s && w != e) {
                        val hr = (hNeighbor ushr 16) and 0xFF
                        val hg = (hNeighbor ushr 8) and 0xFF
                        val hb = hNeighbor and 0xFF
                        r = ((r + hr * 2) / 3)
                        g = ((g + hg * 2) / 3)
                        b = ((b + hb * 2) / 3)
                    }
                }
                ShaderSimKind.SHARPEN_FSR -> {
                    val n = sampleClamped(sx, sy - 1)
                    val s = sampleClamped(sx, sy + 1)
                    val w = sampleClamped(sx - 1, sy)
                    val e = sampleClamped(sx + 1, sy)
                    fun rcas(shift: Int, center: Int): Int {
                        val avg = (((n ushr shift) and 0xFF) + ((s ushr shift) and 0xFF) +
                            ((w ushr shift) and 0xFF) + ((e ushr shift) and 0xFF)) * 0.25f
                        val mn = min(center, min(min((n ushr shift) and 0xFF, (s ushr shift) and 0xFF), min((w ushr shift) and 0xFF, (e ushr shift) and 0xFF)))
                        val mx = max(center, max(max((n ushr shift) and 0xFF, (s ushr shift) and 0xFF), max((w ushr shift) and 0xFF, (e ushr shift) and 0xFF)))
                        return (center + (center - avg) * 0.55f).roundToInt().coerceIn(mn, mx)
                    }
                    r = rcas(16, r)
                    g = rcas(8, g)
                    b = rcas(0, b)
                }
                ShaderSimKind.NTSC_VHS -> {
                    val shiftLeft = sampleClamped(sx - 1, sy)
                    val shiftRight = sampleClamped(sx + 1, sy)
                    val phase = sin(dy * 0.9f) * 14f
                    val lr = (shiftLeft ushr 16) and 0xFF
                    val rb = shiftRight and 0xFF
                    val scan = if (subY == 1) 0.86f else 1.04f
                    r = ((r * 0.65f + lr * 0.35f + phase) * scan).roundToInt().coerceIn(0, 255)
                    g = (g * scan).roundToInt().coerceIn(0, 255)
                    b = ((b * 0.65f + rb * 0.35f - phase) * scan).roundToInt().coerceIn(0, 255)
                }
                ShaderSimKind.GRAYSCALE -> {
                    val luma = (0.299f * r + 0.587f * g + 0.114f * b).roundToInt().coerceIn(0, 255)
                    val grid = if (subX == 1 && subY == 1) 0.88f else 1.0f
                    r = (luma * grid).roundToInt().coerceIn(0, 255)
                    g = (luma * grid).roundToInt().coerceIn(0, 255)
                    b = (luma * grid).roundToInt().coerceIn(0, 255)
                }
            }

            dstPixels[dy * dw + dx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    return Bitmap.createBitmap(dstPixels, dw, dh, Bitmap.Config.ARGB_8888)
}
