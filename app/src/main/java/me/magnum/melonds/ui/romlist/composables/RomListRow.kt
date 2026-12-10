package me.magnum.melonds.ui.romlist.composables

import android.text.format.DateUtils
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.magnum.melonds.R
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.domain.model.rom.RomModTagExtractor
import me.magnum.melonds.ui.common.StormColorPill
import me.magnum.melonds.ui.common.StormCoverModPill
import me.magnum.melonds.ui.common.StormCoverPlatformPill
import me.magnum.melonds.ui.common.rememberStormPillPalette
import me.magnum.melonds.ui.common.resolveRomVersionLabel
import me.magnum.melonds.ui.theme.WatermelonColors
import me.magnum.melonds.ui.theme.WatermelonMono
import me.magnum.melonds.ui.theme.watermelon
import kotlin.time.Duration

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RomListRow(
    rom: Rom,
    coverUrl: String?,
    boxArtUrl: String? = null,
    sgwCoverUrl: String? = null,
    boxArtLoading: Boolean = false,
    allowConfiguration: Boolean,
    showAchievementBadge: Boolean,
    sgwUpdateReason: me.magnum.melonds.sgw.SgwUpdateReason? = null,
    onSgwUpdateClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onConfigClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val context = LocalContext.current
    val cardStyle = me.magnum.melonds.ui.theme.AppThemeManager.cardStyleState.value
    val cornerRadius = when (cardStyle) {
        "3d_boxart" -> 4.dp
        "flat_minimal" -> 0.dp
        else -> 8.dp
    }
    val shape = RoundedCornerShape(cornerRadius)
    val borderWidth = when (cardStyle) {
        "3d_boxart" -> 1.2.dp
        "flat_minimal" -> 0.5.dp
        else -> 0.75.dp
    }
    val borderColor = when (cardStyle) {
        "3d_boxart" -> Color.White.copy(alpha = 0.22f)
        "flat_minimal" -> colors.line
        else -> colors.line
    }
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "press",
    )

    val showUpdateBadge = sgwUpdateReason != null &&
        sgwUpdateReason != me.magnum.melonds.sgw.SgwUpdateReason.RUSSIAN_TRANSLATION_AVAILABLE

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .padding(horizontal = 10.dp, vertical = 2.5.dp)
            .clip(shape)
            .background(colors.surface)
            .border(borderWidth, borderColor, shape)
            .then(if (isFocused) Modifier.border(2.5.dp, colors.red, shape) else Modifier)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongPress,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 10.dp,
                    end = 10.dp,
                    top = if (showUpdateBadge) 15.dp else 7.dp,
                    bottom = 7.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        // 1. Column 1: Box Art with fixed-position badges (STORM SWITCH cover badge layout)
        val pills = rememberStormPillPalette()
        val isDsiOnly = rom.isDsiWareTitle || rom.isInstalledDsiWareShortcut || rom.fileName.endsWith(".dsi", ignoreCase = true)
        val isDsiEnhancedOnly = rom.isDsiEnhanced && !isDsiOnly
        val modLabel = remember(rom.fileName, rom.name, rom.config.customName) {
            RomModTagExtractor.primaryModTag(rom)
        }
        Box(
            modifier = Modifier
                .width(64.dp)
                .aspectRatio(DsBoxArtAspectRatio)
                .clip(RoundedCornerShape(7.dp)),
        ) {
            WatermelonRomArt(
                rom = rom,
                boxArtUrl = boxArtUrl,
                raCoverUrl = coverUrl,
                sgwCoverUrl = sgwCoverUrl,
                initialsFontSize = 18.sp,
                boxArtLoading = boxArtLoading,
                modifier = Modifier.fillMaxSize(),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(3.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                StormCoverPlatformPill(
                    text = romPlatformLabel(rom),
                    isDsi = isDsiOnly,
                    isDsiEnhanced = isDsiEnhancedOnly,
                )
            }
            if (rom.isFavorite) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = WatermelonColors.favoriteStar,
                        modifier = Modifier.size(10.dp),
                    )
                }
            }
            if (modLabel != null) {
                StormCoverModPill(
                    text = modLabel,
                    compact = true,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 2.dp, end = 2.dp, bottom = 2.dp),
                )
            }
        }

        Spacer(Modifier.width(10.dp))

        // 2. Column 2: Title (up to 3 lines) & Developer/Subtitle
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = romDisplayName(rom),
                color = colors.text,
                fontFamily = me.magnum.melonds.ui.theme.SpaceGrotesk,
                fontSize = 13.5.sp,
                lineHeight = 17.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            val subtitle = buildSubtitle(rom, context)
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    color = colors.text3,
                    fontFamily = me.magnum.melonds.ui.theme.Manrope,
                    fontSize = 11.5.sp,
                    lineHeight = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.5.dp),
                )
            }
        }

        Spacer(Modifier.width(8.dp))

        // 3. Column 3: STORM SWITCH Color-Coded Pills (Version + RA, Region, Playtime)
        val regionBadge = resolveRomRegionBadge(rom)
        val versionLabel = remember(rom.fileName, rom.name) { resolveRomVersionLabel(rom) }
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (showAchievementBadge) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF0F172A).copy(alpha = 0.85f))
                            .border(0.7.dp, WatermelonColors.gold.copy(alpha = 0.70f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 3.5.dp, vertical = 1.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.EmojiEvents,
                                contentDescription = "Achievements",
                                tint = WatermelonColors.gold,
                                modifier = Modifier.size(9.dp),
                            )
                            Spacer(Modifier.width(1.5.dp))
                            Text(
                                text = "RA",
                                style = androidx.compose.ui.text.TextStyle(
                                    fontSize = 7.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = WatermelonColors.gold,
                                ),
                            )
                        }
                    }
                }
                StormColorPill(
                    text = versionLabel,
                    bg = pills.cyanBg,
                    textColor = pills.cyanText,
                    fontSize = 9.sp,
                    mono = true,
                    horizontalPadding = 5.dp,
                    verticalPadding = 1.5.dp,
                )
            }
            if (regionBadge != null) {
                StormColorPill(
                    text = "${regionBadge.first} ${regionBadge.second}",
                    bg = pills.blueBg,
                    textColor = pills.blueText,
                    fontSize = 8.5.sp,
                    horizontalPadding = 5.dp,
                    verticalPadding = 1.5.dp,
                )
            }
            val hours = formatHoursLabel(androidx.compose.ui.platform.LocalContext.current, rom.totalPlayTime)
            if (hours.isNotEmpty()) {
                Text(
                    text = hours,
                    color = colors.text3,
                    fontFamily = WatermelonMono,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }

        // 4. Column 4: Config Action
        if (allowConfiguration) {
            IconButton(
                onClick = onConfigClick,
                modifier = Modifier.size(34.dp).padding(start = 2.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.rom_config),
                    tint = colors.text3,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
        }

        if (showUpdateBadge) {
            val badgeShape = RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .clip(badgeShape)
                    .background(colors.surface2.copy(alpha = 0.94f))
                    .background(colors.green.copy(alpha = 0.16f))
                    .border(0.85.dp, colors.green.copy(alpha = 0.70f), badgeShape)
                    .clickable(enabled = onSgwUpdateClick != null) { onSgwUpdateClick?.invoke() }
                    .padding(horizontal = 8.dp, vertical = 1.5.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.SystemUpdateAlt,
                        contentDescription = null,
                        tint = colors.green,
                        modifier = Modifier.size(9.dp),
                    )
                    Text(
                        text = stringResource(R.string.sgw_badge_update),
                        color = colors.green,
                        fontFamily = me.magnum.melonds.ui.theme.Manrope,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 8.5.sp,
                        lineHeight = 10.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun FolderListRow(
    name: String,
    relativePath: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val shape = RoundedCornerShape(8.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 1.dp)
            .clip(shape)
            .then(if (isFocused) Modifier.border(3.dp, colors.red, shape) else Modifier)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(colors.greenDim),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Folder,
                contentDescription = null,
                tint = colors.green,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(13.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                text = name,
                color = colors.text,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (relativePath.isNotEmpty() && relativePath != name) {
                Text(
                    text = relativePath,
                    color = colors.text3,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun buildSubtitle(rom: Rom, context: android.content.Context): String {
    if (rom.developerName.isNotBlank()) {
        val code = rom.gameCode.trim()
        return if (code.isNotBlank()) "${rom.developerName} · $code" else rom.developerName
    }
    val parts = mutableListOf<String>()
    rom.lastPlayed?.let { lastPlayed ->
        val rel = DateUtils.getRelativeTimeSpanString(
            lastPlayed.time,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS,
        ).toString()
        parts += context.getString(R.string.rom_last_played_format, rel)
    }
    if (rom.totalPlayTime != Duration.ZERO) {
        parts += context.getString(R.string.rom_total_play_time_format, formatPlayTime(context, rom.totalPlayTime))
    }
    if (parts.isEmpty()) {
        parts += rom.fileName
    }
    return parts.joinToString(" • ")
}
