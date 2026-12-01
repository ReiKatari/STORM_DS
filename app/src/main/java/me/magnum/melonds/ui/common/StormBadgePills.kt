package me.magnum.melonds.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.domain.model.rom.RomModTagExtractor
import me.magnum.melonds.sgw.SgwApiClient
import me.magnum.melonds.sgw.SgwVersionMatcher
import me.magnum.melonds.ui.theme.Manrope
import me.magnum.melonds.ui.theme.WatermelonMono
import me.magnum.melonds.ui.theme.watermelon

@Immutable
data class StormPillPalette(
    val cyanBg: Color,
    val cyanText: Color,
    val purpleBg: Color,
    val purpleText: Color,
    val amberBg: Color,
    val amberText: Color,
    val blueBg: Color,
    val blueText: Color,
    val emeraldBg: Color,
    val emeraldText: Color,
    val stormTeamText: Color,
    val crimsonBg: Color,
    val crimsonText: Color,
)

@Composable
fun rememberStormPillPalette(): StormPillPalette {
    val isLight = watermelon.bg.luminance() > 0.5f
    return remember(isLight) {
        if (isLight) {
            StormPillPalette(
                cyanBg = Color(0x1C0284C7),
                cyanText = Color(0xFF0369A1),
                purpleBg = Color(0x1A7C3AED),
                purpleText = Color(0xFF6D28D9),
                amberBg = Color(0x1FD97706),
                amberText = Color(0xFFB45309),
                blueBg = Color(0x1C0284C7),
                blueText = Color(0xFF0369A1),
                emeraldBg = Color(0x1A059669),
                emeraldText = Color(0xFF047857),
                stormTeamText = Color(0xFF047857),
                crimsonBg = Color(0x1CE11D48),
                crimsonText = Color(0xFFBE123C),
            )
        } else {
            StormPillPalette(
                cyanBg = Color(0x2600D2FF),
                cyanText = Color(0xFF00E5FF),
                purpleBg = Color(0x26A855F7),
                purpleText = Color(0xFFC084FC),
                amberBg = Color(0x26F59E0B),
                amberText = Color(0xFFFBBF24),
                blueBg = Color(0x2638BDF8),
                blueText = Color(0xFF38BDF8),
                emeraldBg = Color(0x2610B981),
                emeraldText = Color(0xFF34D399),
                stormTeamText = Color(0xFF00E676),
                crimsonBg = Color(0x26FF4D5E),
                crimsonText = Color(0xFFFF5C6C),
            )
        }
    }
}

@Composable
fun StormColorPill(
    text: String,
    bg: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 10.sp,
    mono: Boolean = false,
    borderColor: Color? = null,
    horizontalPadding: Dp = 6.dp,
    verticalPadding: Dp = 2.dp,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .then(
                if (borderColor != null) {
                    Modifier.border(0.8.dp, borderColor, shape)
                } else {
                    Modifier
                },
            )
            .then(
                if (onClick != null) {
                    Modifier.clickable(onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = horizontalPadding, vertical = verticalPadding),
    ) {
        Text(
            text = text,
            color = textColor,
            fontFamily = if (mono) WatermelonMono else Manrope,
            fontSize = fontSize,
            lineHeight = (fontSize.value + 2f).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun StormCoverPlatformPill(
    text: String,
    isDsi: Boolean,
    modifier: Modifier = Modifier,
) {
    val bgColor = if (isDsi) Color(0xD97C3AED) else Color(0xD90284C7)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(bgColor)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Text(
            text = text,
            color = Color.White,
            fontFamily = Manrope,
            fontSize = 8.5.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
fun StormCoverWearablesPill(
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val shape = RoundedCornerShape(if (compact) 4.dp else 5.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(0xE60F766E))
            .border(if (compact) 0.6.dp else 0.7.dp, Color(0xCC2DD4BF), shape)
            .padding(
                horizontal = if (compact) 3.dp else 4.5.dp,
                vertical = if (compact) 1.dp else 1.5.dp,
            ),
    ) {
        Text(
            text = "WEARABLES",
            color = Color.White,
            fontFamily = Manrope,
            fontSize = if (compact) 6.sp else 7.5.sp,
            lineHeight = if (compact) 7.5.sp else 9.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

@Composable
fun StormCoverModPill(
    text: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val isRus = RomModTagExtractor.isRussianModTag(text)
    val bgColor = if (isRus) Color(0xE6047857) else Color(0xE6B45309)
    val borderColor = if (isRus) Color(0xB334D399) else Color(0xB3FBBF24)
    val shape = RoundedCornerShape(if (compact) 4.dp else 5.dp)

    val fontSize = if (compact) {
        when {
            text.length <= 10 -> 7.sp
            text.length <= 13 -> 6.5.sp
            text.length <= 17 -> 5.8.sp
            else -> 5.3.sp
        }
    } else {
        7.5.sp
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(if (compact) 0.6.dp else 0.7.dp, borderColor, shape)
            .padding(
                horizontal = if (compact) 3.dp else 4.5.dp,
                vertical = if (compact) 1.dp else 1.5.dp,
            ),
    ) {
        Text(
            text = text,
            color = Color.White,
            fontFamily = Manrope,
            fontSize = fontSize,
            lineHeight = (fontSize.value + 1.5f).sp,
            letterSpacing = if (compact) (-0.15).sp else 0.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

fun resolveRomVersionLabel(rom: Rom): String {
    val raw = SgwVersionMatcher.extractVersion(rom.fileName)
        ?: SgwVersionMatcher.extractVersion(rom.name)
        ?: "1.0"
    return SgwApiClient.stripVersionPrefix(raw).ifBlank { "1.0" }
}
