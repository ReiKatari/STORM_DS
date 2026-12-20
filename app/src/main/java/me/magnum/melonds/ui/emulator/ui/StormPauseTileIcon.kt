package me.magnum.melonds.ui.emulator.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun StormPauseTileIcon(
    tileKey: String,
    fallback: ImageVector,
    destructive: Boolean = false,
    locked: Boolean = false,
    badgeSize: Dp = 32.dp,
    iconSize: Dp = 18.dp,
) {
    val (bgTop, bgBot, border) = when {
        locked -> Triple(Color(0xFF475569), Color(0xFF334155), Color(0xFF94A3B8))
        destructive || tileKey == "exit" || tileKey == "quit" ->
            Triple(Color(0xFFEF4444), Color(0xFFB91C1C), Color(0xFFFCA5A5))
        tileKey == "reset" || tileKey == "restart" ->
            Triple(Color(0xFFF97316), Color(0xFFC2410C), Color(0xFFFDBA74))
        tileKey in setOf("save_state", "save", "quick_save", "saves") ->
            Triple(Color(0xFF10B981), Color(0xFF047857), Color(0xFF6EE7B7))
        tileKey in setOf("load_state", "load", "quick_load") ->
            Triple(Color(0xFF0EA5E9), Color(0xFF0369A1), Color(0xFF7DD3FC))
        tileKey in setOf("fast_forward", "ff", "turbo") ->
            Triple(Color(0xFFF59E0B), Color(0xFFB45309), Color(0xFFFCD34D))
        tileKey in setOf("rewind", "rw") ->
            Triple(Color(0xFF8B5CF6), Color(0xFF6D28D9), Color(0xFFC4B5FD))
        tileKey in setOf("multiplayer", "netplay", "link") ->
            Triple(Color(0xFF06B6D4), Color(0xFF0E7490), Color(0xFF67E8F9))
        tileKey in setOf("screenshot", "capture") ->
            Triple(Color(0xFFEC4899), Color(0xFFBE185D), Color(0xFFF9A8D4))
        tileKey in setOf("skins", "skin", "console_skin") ->
            Triple(Color(0xFF6366F1), Color(0xFF4338CA), Color(0xFFA5B4FC))
        tileKey in setOf("bezels", "bezel", "frames") ->
            Triple(Color(0xFF14B8A6), Color(0xFF0F766E), Color(0xFF5EEAD4))
        tileKey in setOf("overlay", "controls", "touch") ->
            Triple(Color(0xFF3B82F6), Color(0xFF1D4ED8), Color(0xFF93C5FD))
        tileKey in setOf("screen", "layout", "display") ->
            Triple(Color(0xFFF97316), Color(0xFFEA580C), Color(0xFFFED7AA))
        tileKey in setOf("video", "graphics", "shaders") ->
            Triple(Color(0xFFA855F7), Color(0xFF7E22CE), Color(0xFFD8B4FE))
        tileKey in setOf("audio", "sound", "mixer") ->
            Triple(Color(0xFFE11D48), Color(0xFF9F1239), Color(0xFFFDA4AF))
        tileKey in setOf("cheats", "cheat") ->
            Triple(Color(0xFF84CC16), Color(0xFF4D7C0F), Color(0xFFBEF264))
        tileKey in setOf("ram_finder", "ram", "memory") ->
            Triple(Color(0xFFEAB308), Color(0xFFA16207), Color(0xFFFDE047))
        tileKey in setOf("sensors", "sensor", "gyro") ->
            Triple(Color(0xFF22C55E), Color(0xFF15803D), Color(0xFF86EFAC))
        tileKey in setOf("achievements", "ra", "trophies") ->
            Triple(Color(0xFFF59E0B), Color(0xFFD97706), Color(0xFFFDE68A))
        tileKey in setOf("settings", "config") ->
            Triple(Color(0xFF64748B), Color(0xFF334155), Color(0xFFCBD5E1))
        tileKey in setOf("hardware", "peripherals", "ports") ->
            Triple(Color(0xFF0284C7), Color(0xFF075985), Color(0xFF7DD3FC))
        else ->
            Triple(Color(0xFF0891B2), Color(0xFF155E75), Color(0xFF67E8F9))
    }
    val shape = RoundedCornerShape(10.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(badgeSize)
            .alpha(if (locked) 0.55f else 1f)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(bgTop, bgBot)))
            .border(1.dp, border.copy(alpha = 0.7f), shape),
    ) {
        Icon(
            imageVector = fallback,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(iconSize),
        )
    }
}
