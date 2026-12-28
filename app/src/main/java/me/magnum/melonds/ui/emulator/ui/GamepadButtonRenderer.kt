package me.magnum.melonds.ui.emulator.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.magnum.melonds.domain.model.Input
import me.magnum.melonds.ui.common.views.ButtonColorStyle
import me.magnum.melonds.ui.theme.SpaceGroteskExtraBold
import kotlin.math.roundToInt

internal data class StormOverlayButtonStyle(
    val dpadBgTop: Color,
    val dpadBgBottom: Color,
    val dpadBorder: Color,
    val glow: Color,
    val labelColor: Color,
    val btnATop: Color,
    val btnABottom: Color,
    val btnBTop: Color,
    val btnBBottom: Color,
    val btnXTop: Color,
    val btnXBottom: Color,
    val btnYTop: Color,
    val btnYBottom: Color,
    val shoulderTop: Color,
    val shoulderBottom: Color,
    val pillBg: Color,
) {
    fun faceColors(input: Input): Pair<Color, Color> = when (input) {
        Input.A -> btnATop to btnABottom
        Input.B -> btnBTop to btnBBottom
        Input.X -> btnXTop to btnXBottom
        Input.Y -> btnYTop to btnYBottom
        else -> btnATop to btnABottom
    }

    companion object {
        fun fromTheme(style: ButtonColorStyle): StormOverlayButtonStyle = when (style) {
            ButtonColorStyle.CLASSIC_WHITE -> StormOverlayButtonStyle(
                Color(0xF2FFFFFF), Color(0xFFE2E8F0), Color(0xFF94A3B8), Color(0xFF0284C7), Color(0xFF0F172A),
                Color(0xFFFFFFFF), Color(0xFFCBD5E1), Color(0xFFFFFFFF), Color(0xFFCBD5E1),
                Color(0xFFFFFFFF), Color(0xFFCBD5E1), Color(0xFFFFFFFF), Color(0xFFCBD5E1),
                Color(0xFFFFFFFF), Color(0xFFCBD5E1), Color(0xFFE2E8F0),
            )
            ButtonColorStyle.CLASSIC_GREY -> StormOverlayButtonStyle(
                Color(0xE65A6577), Color(0xCC475569), Color(0xFFD1D5DB), Color(0xFF94A3B8), Color.White,
                Color(0xFF64748B), Color(0xFF334155), Color(0xFF64748B), Color(0xFF334155),
                Color(0xFF64748B), Color(0xFF334155), Color(0xFF64748B), Color(0xFF334155),
                Color(0xFF64748B), Color(0xFF334155), Color(0xFF475569),
            )
            ButtonColorStyle.CRIMSON_RUBY -> StormOverlayButtonStyle(
                Color(0xE68F0E17), Color(0xCC5C060D), Color(0xFFFF2A37), Color(0xFFFF1744), Color.White,
                Color(0xFFDC2626), Color(0xFF5B090E), Color(0xFFDC2626), Color(0xFF5B090E),
                Color(0xFFDC2626), Color(0xFF5B090E), Color(0xFFDC2626), Color(0xFF5B090E),
                Color(0xFFB91C1C), Color(0xFF5B090E), Color(0xFF7F1D1D),
            )
            ButtonColorStyle.MIDNIGHT_PURPLE -> StormOverlayButtonStyle(
                Color(0xE6491979), Color(0xCC2D0B4E), Color(0xFFC084FC), Color(0xFFC084FC), Color.White,
                Color(0xFF9333EA), Color(0xFF3B0764), Color(0xFF9333EA), Color(0xFF3B0764),
                Color(0xFF9333EA), Color(0xFF3B0764), Color(0xFF9333EA), Color(0xFF3B0764),
                Color(0xFF7E22CE), Color(0xFF3B0764), Color(0xFF4C1D95),
            )
            ButtonColorStyle.GOLD_LUXURY -> StormOverlayButtonStyle(
                Color(0xE6B45309), Color(0xCC78350F), Color(0xFFFBBF24), Color(0xFFFFD700), Color.White,
                Color(0xFFD97706), Color(0xFF5C2B05), Color(0xFFD97706), Color(0xFF5C2B05),
                Color(0xFFD97706), Color(0xFF5C2B05), Color(0xFFD97706), Color(0xFF5C2B05),
                Color(0xFFB45309), Color(0xFF5C2B05), Color(0xFF78350F),
            )
            ButtonColorStyle.EMERALD_MATRIX -> StormOverlayButtonStyle(
                Color(0xE6047857), Color(0xCC064E3B), Color(0xFF34D399), Color(0xFF00E676), Color.White,
                Color(0xFF059669), Color(0xFF022C22), Color(0xFF059669), Color(0xFF022C22),
                Color(0xFF059669), Color(0xFF022C22), Color(0xFF059669), Color(0xFF022C22),
                Color(0xFF047857), Color(0xFF022C22), Color(0xFF064E3B),
            )
            ButtonColorStyle.WII_CRYSTAL -> StormOverlayButtonStyle(
                Color(0xF2FFFFFF), Color(0xFFE2E8F0), Color(0xFF00D2FF), Color(0xFF00D2FF), Color(0xFF0F172A),
                Color(0xFFFFFFFF), Color(0xFFDDE3EA), Color(0xFFFFFFFF), Color(0xFFDDE3EA),
                Color(0xFFFFFFFF), Color(0xFFDDE3EA), Color(0xFFFFFFFF), Color(0xFFDDE3EA),
                Color(0xFFF8FAFC), Color(0xFFDDE3EA), Color(0xFFE2E8F0),
            )
            ButtonColorStyle.WII_U_DARK -> StormOverlayButtonStyle(
                Color(0xE61E222B), Color(0xCC111318), Color(0xFF475569), Color(0xFF38BDF8), Color.White,
                Color(0xFF2C3240), Color(0xFF151922), Color(0xFF2C3240), Color(0xFF151922),
                Color(0xFF2C3240), Color(0xFF151922), Color(0xFF2C3240), Color(0xFF151922),
                Color(0xFF2C3240), Color(0xFF151922), Color(0xFF1E222B),
            )
            ButtonColorStyle.SWITCH_NEON -> StormOverlayButtonStyle(
                Color(0xE61E293B), Color(0xCC0F172A), Color(0xFF0AB9E6), Color(0xFFFF3E3E), Color.White,
                Color(0xFFFF3E3E), Color(0xFFB91C1C), Color(0xFFFF3E3E), Color(0xFFB91C1C),
                Color(0xFF0AB9E6), Color(0xFF0284C7), Color(0xFF0AB9E6), Color(0xFF0284C7),
                Color(0xFF1E293B), Color(0xFF0F172A), Color(0xFF0F172A),
            )
            ButtonColorStyle.SWITCH_OLED -> StormOverlayButtonStyle(
                Color(0xE61E293B), Color(0xCC0F172A), Color(0xFFFFFFFF), Color(0xFFFFFFFF), Color(0xFF0F172A),
                Color(0xFFF8FAFC), Color(0xFFCBD5E1), Color(0xFFF8FAFC), Color(0xFFCBD5E1),
                Color(0xFFF8FAFC), Color(0xFFCBD5E1), Color(0xFFF8FAFC), Color(0xFFCBD5E1),
                Color(0xFF334155), Color(0xFF0F172A), Color(0xFFF1F5F9),
            )
            ButtonColorStyle.GAMECUBE_INDIGO -> StormOverlayButtonStyle(
                Color(0xE63C3B6E), Color(0xCC2A2952), Color(0xFF6C5CE7), Color(0xFF6C5CE7), Color.White,
                Color(0xFF00B894), Color(0xFF006266), Color(0xFFD63031), Color(0xFF740E10),
                Color(0xFF747D8C), Color(0xFF2F3542), Color(0xFF747D8C), Color(0xFF2F3542),
                Color(0xFF4B497F), Color(0xFF2A2952), Color(0xFF3C3B6E),
            )
            ButtonColorStyle.GAMEBOY_DMG -> StormOverlayButtonStyle(
                Color(0xE65A5A66), Color(0xCC3A3A44), Color(0xFF8E8E93), Color(0xFFFF4081), Color(0xFFF2C9D8),
                Color(0xFF801336), Color(0xFF4A0E17), Color(0xFF801336), Color(0xFF4A0E17),
                Color(0xFF801336), Color(0xFF4A0E17), Color(0xFF801336), Color(0xFF4A0E17),
                Color(0xFF5A5A66), Color(0xFF3A3A44), Color(0xFF4A4A55),
            )
            ButtonColorStyle.GBA_GLACIER -> StormOverlayButtonStyle(
                Color(0xE64A69BD), Color(0xCC2C2C54), Color(0xFF706FD3), Color(0xFF706FD3), Color.White,
                Color(0xFF575FCF), Color(0xFF2C2C54), Color(0xFF575FCF), Color(0xFF2C2C54),
                Color(0xFF575FCF), Color(0xFF2C2C54), Color(0xFF575FCF), Color(0xFF2C2C54),
                Color(0xFF4A69BD), Color(0xFF2C2C54), Color(0xFF3C3B6E),
            )
            ButtonColorStyle.FAMICOM_RETRO -> StormOverlayButtonStyle(
                Color(0xE68B0000), Color(0xCC4A0000), Color(0xFFFFD700), Color(0xFFFFD700), Color(0xFFFFD700),
                Color(0xFF8B0000), Color(0xFF4A0000), Color(0xFF8B0000), Color(0xFF4A0000),
                Color(0xFF8B0000), Color(0xFF4A0000), Color(0xFF8B0000), Color(0xFF4A0000),
                Color(0xFF8B0000), Color(0xFF4A0000), Color(0xFF5A0000),
            )
            ButtonColorStyle.NINTENDO_3DS_AQUA -> StormOverlayButtonStyle(
                Color(0xE6004D40), Color(0xCC002B24), Color(0xFF00D2D3), Color(0xFF00D2D3), Color(0xFF00FFFF),
                Color(0xFF00838F), Color(0xFF004D40), Color(0xFF00838F), Color(0xFF004D40),
                Color(0xFF00838F), Color(0xFF004D40), Color(0xFF00838F), Color(0xFF004D40),
                Color(0xFF006266), Color(0xFF002B24), Color(0xFF004D40),
            )
            ButtonColorStyle.SNES_SUPER -> StormOverlayButtonStyle(
                Color(0xE6232730), Color(0xCC1A1C22), Color(0xFF94A3B8), Color(0xFF60A5FA), Color.White,
                Color(0xFFDC2626), Color(0xFF7F1D1D), Color(0xFFF59E0B), Color(0xFF78350F),
                Color(0xFF2563EB), Color(0xFF1E3A8A), Color(0xFF059669), Color(0xFF064E3B),
                Color(0xFF334155), Color(0xFF0F172A), Color(0xFF1E293B),
            )
            ButtonColorStyle.STORM_ARCADE_RETRO -> StormOverlayButtonStyle(
                Color(0xE6232730), Color(0xCC1A1C22), Color(0xFF94A3B8), Color(0xFF3B82F6), Color.White,
                Color(0xFF2563EB), Color(0xFF1E3A8A), Color(0xFFD97706), Color(0xFF78350F),
                Color(0xFFDC2626), Color(0xFF7F1D1D), Color(0xFF059669), Color(0xFF064E3B),
                Color(0xFF334155), Color(0xFF0F172A), Color(0xFF1E293B),
            )
            ButtonColorStyle.STORM_AURORA_SPECTRUM -> StormOverlayButtonStyle(
                Color(0xE6232730), Color(0xCC1A1C22), Color(0xFFFB7185), Color(0xFFFB7185), Color(0xFF0F172A),
                Color(0xFFFDA4AF), Color(0xFFE11D48), Color(0xFF6EE7B7), Color(0xFF059669),
                Color(0xFF7DD3FC), Color(0xFF0284C7), Color(0xFFFDE047), Color(0xFFD97706),
                Color(0xFF334155), Color(0xFF0F172A), Color(0xFF1E293B),
            )
            ButtonColorStyle.STORM_CYBERPUNK_NEON -> StormOverlayButtonStyle(
                Color(0xE61F1B2E), Color(0xCC100D1B), Color(0xFF00F0FF), Color(0xFFFCEE0A), Color.White,
                Color(0xFFFCEE0A), Color(0xFF857E02), Color(0xFFFF003C), Color(0xFF8A001F),
                Color(0xFF00F0FF), Color(0xFF007D85), Color(0xFFB026FF), Color(0xFF5A008A),
                Color(0xFF2D1B4E), Color(0xFF140D24), Color(0xFF1A162B),
            )
            ButtonColorStyle.STORM_FROST_GLACIER -> StormOverlayButtonStyle(
                Color(0xE61E293B), Color(0xCC0F172A), Color(0xFF38BDF8), Color(0xFF38BDF8), Color(0xFF0F172A),
                Color(0xFFBAE6FD), Color(0xFF0284C7), Color(0xFF99F6E4), Color(0xFF0D9488),
                Color(0xFFA5F3FC), Color(0xFF0891B2), Color(0xFFE0F2FE), Color(0xFF0369A1),
                Color(0xFF1E3A5F), Color(0xFF0F172A), Color(0xFF0F2942),
            )
            ButtonColorStyle.STORM_SAKURA_BLOSSOM -> StormOverlayButtonStyle(
                Color(0xE62B1D2C), Color(0xCC18101A), Color(0xFFF472B6), Color(0xFFFB7185), Color(0xFF0F172A),
                Color(0xFFFB7185), Color(0xFFBE123C), Color(0xFFF472B6), Color(0xFFDB2777),
                Color(0xFFE879F9), Color(0xFFA21CAF), Color(0xFFFBCFE8), Color(0xFFE11D48),
                Color(0xFF4C1D3D), Color(0xFF1E1020), Color(0xFF3B1A33),
            )
            ButtonColorStyle.STORM_SOLAR_FUSION -> StormOverlayButtonStyle(
                Color(0xE62C1E10), Color(0xCC180E06), Color(0xFFF59E0B), Color(0xFFF59E0B), Color(0xFF0F172A),
                Color(0xFFFDE68A), Color(0xFFD97706), Color(0xFFFCD34D), Color(0xFFB45309),
                Color(0xFFFCA5A5), Color(0xFFDC2626), Color(0xFFFED7AA), Color(0xFFEA580C),
                Color(0xFF5C2B05), Color(0xFF281203), Color(0xFF3E1D04),
            )
            ButtonColorStyle.POKEWALKER_CLASSIC -> StormOverlayButtonStyle(
                Color(0xE6D92B2B), Color(0xCC991B1B), Color(0xFFFFFFFF), Color(0xFFFF3B5C), Color.White,
                Color(0xFFEF4444), Color(0xFF991B1B), Color(0xFFF8FAFC), Color(0xFFCBD5E1),
                Color(0xFF334155), Color(0xFF0F172A), Color(0xFF9DB08E), Color(0xFF47553F),
                Color(0xFFB91C1C), Color(0xFF7F1D1D), Color(0xFF991B1B),
            )
            ButtonColorStyle.POKEWALKER_JOHTO -> StormOverlayButtonStyle(
                Color(0xE6B45309), Color(0xCC78350F), Color(0xFFFDE68A), Color(0xFFF59E0B), Color.White,
                Color(0xFFF59E0B), Color(0xFFB45309), Color(0xFFCBD5E1), Color(0xFF64748B),
                Color(0xFF38BDF8), Color(0xFF0284C7), Color(0xFFE53935), Color(0xFF8E0000),
                Color(0xFFB45309), Color(0xFF78350F), Color(0xFF78350F),
            )
            ButtonColorStyle.CYBER_CYAN -> StormOverlayButtonStyle(
                Color(0xE6232730), Color(0xCC1A1C22), Color(0xFF94A3B8), Color(0xFF00E5FF), Color.White,
                Color(0xFF334155), Color(0xFF0F172A), Color(0xFF334155), Color(0xFF0F172A),
                Color(0xFF334155), Color(0xFF0F172A), Color(0xFF334155), Color(0xFF0F172A),
                Color(0xFF334155), Color(0xFF0F172A), Color(0xFF1E293B),
            )
        }
    }
}

@Composable
internal fun ConcaveCircleButton(
    label: String,
    center: Offset,
    radius: Float,
    topColor: Color,
    bottomColor: Color,
    borderGlow: Color,
    textColor: Color,
    pressed: Boolean,
    overrideIcon: ImageVector? = null,
) {
    val density = LocalDensity.current
    val padPx = with(density) { 6.dp.toPx() }
    val boxR = radius + padPx
    val boxDp = with(density) { (boxR * 2f).toDp() }
    val skirtDepthPx = with(density) { 4.4.dp.toPx() }.coerceAtMost(radius * 0.20f)
    val pressAnim by animateFloatAsState(
        if (pressed) 1f else 0f,
        spring(stiffness = 780f, dampingRatio = 0.72f),
        label = "dsCirclePress_$label",
    )
    val normalStrokePx = with(density) { 1.4.dp.toPx() }
    val pressedStrokePx = with(density) { 2.5.dp.toPx() }
    val skirtDark = remember(bottomColor) { lerp(bottomColor, Color.Black, 0.58f) }
    val skirtMid = remember(bottomColor) { lerp(bottomColor, Color.Black, 0.34f) }

    Box(
        modifier = Modifier
            .offset { IntOffset((center.x - boxR).roundToInt(), (center.y - boxR).roundToInt()) }
            .size(boxDp)
            .drawBehind {
                val c = Offset(boxR, boxR)
                val capY = c.y + skirtDepthPx * 0.80f * pressAnim
                val capR = radius * (1f - 0.032f * pressAnim)

                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xCC030509), Color(0x88070B12), Color.Transparent),
                        Offset(c.x, c.y + skirtDepthPx * 0.45f),
                        radius + padPx * 0.85f,
                    ),
                    radius = radius + padPx * 0.85f,
                    center = Offset(c.x, c.y + skirtDepthPx * 0.45f),
                )
                drawCircle(
                    lerp(Color.White.copy(alpha = 0.14f), borderGlow.copy(alpha = 0.55f), pressAnim),
                    radius + 1.8f,
                    Offset(c.x, c.y + skirtDepthPx * 0.35f),
                    style = Stroke(width = 1.6f),
                )

                if (pressAnim > 0.01f) {
                    val glowR = radius * (1.16f + 0.14f * pressAnim)
                    drawCircle(
                        Brush.radialGradient(
                            listOf(borderGlow.copy(alpha = 0.44f * pressAnim), Color.Transparent),
                            Offset(c.x, capY),
                            glowR,
                        ),
                        glowR,
                        Offset(c.x, capY),
                    )
                }

                val baseSkirtY = c.y + skirtDepthPx * (1f - 0.12f * pressAnim)
                drawCircle(Color.Black.copy(alpha = 0.56f), capR * 1.01f, Offset(c.x, baseSkirtY + 2f))
                for (step in 3 downTo 1) {
                    val t = step / 3f
                    drawCircle(lerp(skirtMid, skirtDark, t), capR, Offset(c.x, capY + (baseSkirtY - capY) * t))
                }

                val capCenter = Offset(c.x, capY)
                drawCircle(
                    Brush.verticalGradient(listOf(lerp(topColor, Color.White, 0.18f), bottomColor), capY - capR, capY + capR),
                    capR,
                    capCenter,
                )
                val dishR = capR * 0.78f
                drawCircle(
                    Brush.verticalGradient(listOf(lerp(bottomColor, Color.Black, 0.24f), lerp(bottomColor, topColor, 0.65f)), capY - dishR, capY + dishR),
                    dishR,
                    capCenter,
                )
                drawArc(
                    color = lerp(Color.White.copy(alpha = 0.30f), borderGlow.copy(alpha = 0.75f), pressAnim),
                    startAngle = 205f,
                    sweepAngle = 130f,
                    useCenter = false,
                    topLeft = Offset(c.x - capR + 2.5f, capY - capR + 2.5f),
                    size = Size((capR - 2.5f) * 2f, (capR - 2.5f) * 2f),
                    style = Stroke(width = 2.0f, cap = StrokeCap.Round),
                )
                drawCircle(
                    lerp(borderGlow.copy(alpha = 0.70f), borderGlow, pressAnim),
                    capR - 0.8f,
                    capCenter,
                    style = Stroke(width = normalStrokePx + (pressedStrokePx - normalStrokePx) * pressAnim),
                )
                if (pressAnim > 0.01f) {
                    drawCircle(borderGlow.copy(alpha = 0.42f * pressAnim), dishR, capCenter, style = Stroke(width = 1.6f))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val labelFontSp = remember(radius, label) {
            val baseSp = (radius / density.density * 0.62f).coerceIn(13f, 22f)
            if (label.length >= 2) (baseSp * 0.78f).sp else baseSp.sp
        }
        Box(
            modifier = Modifier.graphicsLayer {
                val s = 1f - 0.032f * pressAnim
                scaleX = s
                scaleY = s
                translationY = skirtDepthPx * 0.80f * pressAnim
            },
            contentAlignment = Alignment.Center,
        ) {
            if (overrideIcon != null) {
                Icon(
                    overrideIcon,
                    contentDescription = label,
                    tint = textColor,
                    modifier = Modifier.size(with(density) { (radius * 0.90f).toDp() }),
                )
            } else {
                Text(
                    label,
                    color = textColor,
                    fontFamily = SpaceGroteskExtraBold,
                    fontSize = labelFontSp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
internal fun PillButton(
    label: String,
    center: Offset,
    widthPx: Float,
    heightPx: Float,
    bgColor: Color,
    borderColor: Color,
    glowColor: Color,
    textColor: Color,
    pressed: Boolean,
) {
    val density = LocalDensity.current
    val wDp = with(density) { widthPx.toDp() }
    val hDp = with(density) { heightPx.toDp() }
    val skirtPx = with(density) { 2.6.dp.toPx() }.coerceAtMost(heightPx * 0.22f)
    val pressAnim by animateFloatAsState(
        if (pressed) 1f else 0f,
        spring(stiffness = 780f, dampingRatio = 0.72f),
        label = "dsPillPress_$label",
    )
    val corner = remember(heightPx) { CornerRadius(heightPx / 2f, heightPx / 2f) }
    val normalStroke = with(density) { 1.2.dp.toPx() }
    val pressedStroke = with(density) { 2.1.dp.toPx() }
    val skirtCol = remember(bgColor) { lerp(bgColor, Color.Black, 0.56f) }

    Box(
        modifier = Modifier
            .offset { IntOffset((center.x - widthPx / 2f).roundToInt(), (center.y - heightPx / 2f).roundToInt()) }
            .size(wDp, hDp)
            .drawBehind {
                val skirtOffset = skirtPx * (1f - 0.72f * pressAnim)
                drawRoundRect(Color.Black.copy(alpha = 0.50f), Offset(0f, skirtOffset + 1.5f), Size(widthPx, heightPx), corner)
                drawRoundRect(skirtCol, Offset(0f, skirtOffset), Size(widthPx, heightPx), corner)
                if (pressAnim > 0.01f) {
                    val glowR = widthPx * 0.62f
                    drawCircle(
                        Brush.radialGradient(
                            listOf(glowColor.copy(alpha = 0.38f * pressAnim), Color.Transparent),
                            Offset(widthPx * 0.5f, heightPx * 0.5f),
                            glowR,
                        ),
                        glowR,
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = 1f - 0.05f * pressAnim
                    scaleX = s
                    scaleY = s
                    translationY = skirtPx * 0.75f * pressAnim
                }
                .drawBehind {
                    drawRoundRect(
                        Brush.verticalGradient(
                            listOf(
                                lerp(bgColor, Color.White, 0.12f * (1f - pressAnim)),
                                lerp(bgColor, glowColor.copy(alpha = 0.48f), pressAnim),
                            )
                        ),
                        cornerRadius = corner,
                    )
                    drawRoundRect(
                        lerp(borderColor.copy(alpha = 0.85f), glowColor, pressAnim),
                        cornerRadius = corner,
                        style = Stroke(width = normalStroke + (pressedStroke - normalStroke) * pressAnim),
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                color = textColor,
                fontFamily = SpaceGroteskExtraBold,
                fontSize = remember(heightPx) { (heightPx / density.density * 0.34f).coerceIn(8.5f, 11.5f).sp },
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.3.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
internal fun ShoulderButton(
    label: String,
    isLeft: Boolean,
    center: Offset,
    widthPx: Float,
    heightPx: Float,
    topColor: Color,
    bottomColor: Color,
    borderGlow: Color,
    textColor: Color,
    pressed: Boolean,
) {
    val density = LocalDensity.current
    val wDp = with(density) { widthPx.toDp() }
    val hDp = with(density) { heightPx.toDp() }
    val skirtPx = with(density) { 3.5.dp.toPx() }.coerceAtMost(heightPx * 0.25f)
    val pressAnim by animateFloatAsState(
        if (pressed) 1f else 0f,
        spring(stiffness = 780f, dampingRatio = 0.72f),
        label = "dsShoulderPress_$label",
    )
    val normalStrokePx = with(density) { 1.4.dp.toPx() }
    val pressedStrokePx = with(density) { 2.4.dp.toPx() }

    val bumperPath = remember(isLeft, widthPx, heightPx) {
        val outerTopR = heightPx * 0.72f
        val innerTopR = heightPx * 0.28f
        val bottomR = heightPx * 0.26f
        val tl = if (isLeft) outerTopR else innerTopR
        val tr = if (isLeft) innerTopR else outerTopR
        Path().apply {
            addRoundRect(
                RoundRect(
                    Rect(0f, 0f, widthPx, heightPx),
                    CornerRadius(tl, tl),
                    CornerRadius(tr, tr),
                    CornerRadius(bottomR, bottomR),
                    CornerRadius(bottomR, bottomR),
                )
            )
        }
    }

    Box(
        modifier = Modifier
            .offset { IntOffset((center.x - widthPx / 2f).roundToInt(), (center.y - heightPx / 2f).roundToInt()) }
            .size(wDp, hDp)
            .graphicsLayer {
                val s = 1f - 0.06f * pressAnim
                scaleX = s
                scaleY = s
                translationY = skirtPx * 0.85f * pressAnim
            }
            .drawBehind {
                if (pressAnim > 0.01f) {
                    val glowR = widthPx * 0.60f
                    drawCircle(
                        Brush.radialGradient(
                            listOf(borderGlow.copy(alpha = 0.36f * pressAnim), Color.Transparent),
                            Offset(widthPx * 0.5f, heightPx * 0.5f),
                            glowR,
                        ),
                        glowR,
                    )
                }
                drawPath(
                    bumperPath,
                    Brush.verticalGradient(
                        listOf(
                            lerp(topColor, bottomColor, pressAnim * 0.65f),
                            lerp(bottomColor, borderGlow.copy(alpha = 0.45f), pressAnim * 0.40f),
                        ),
                        0f,
                        heightPx,
                    ),
                )
                drawPath(
                    bumperPath,
                    lerp(borderGlow.copy(alpha = 0.72f), borderGlow, pressAnim),
                    style = Stroke(width = normalStrokePx + (pressedStrokePx - normalStrokePx) * pressAnim, join = StrokeJoin.Round),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = textColor,
            fontFamily = SpaceGroteskExtraBold,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun FloatingQuickActionButton(
    icon: ImageVector,
    center: Offset,
    radiusPx: Float,
    accent: Color,
    borderGlow: Color = Color(0xFFEF4444),
    active: Boolean,
    pressed: Boolean = false,
    alpha: Float = 0.90f,
    pulseWhenActive: Boolean = false,
    speedBadgeText: String? = null,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val diameterDp = with(density) { (radiusPx * 2f).toDp() }
    val iconDp = with(density) { (radiusPx * 1.05f).toDp() }
    val pressAnim by animateFloatAsState(
        if (pressed) 1f else 0f,
        spring(stiffness = 780f, dampingRatio = 0.72f),
        label = "dsQuickBtnPress",
    )
    val activeAnim by animateFloatAsState(if (active) 1f else 0f, tween(220), label = "dsQuickBtnActive")
    val pulsePhase = if (active && pulseWhenActive) {
        val t = rememberInfiniteTransition(label = "dsQuickPulse")
        val p by t.animateFloat(
            initialValue = 0.50f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "dsQuickPulsePhase",
        )
        p
    } else {
        1.0f
    }
    val bgTop by animateColorAsState(if (active) accent.copy(alpha = 0.45f) else Color(0xD81A2236), tween(220), label = "dsQuickBgTop")
    val borderCol by animateColorAsState(if (active || pressed) accent else borderGlow.copy(alpha = 0.58f), tween(220), label = "dsQuickBorder")
    val iconTint by animateColorAsState(if (active || pressed) lerp(accent, Color.White, 0.2f) else Color.White, tween(220), label = "dsQuickTint")
    val pressDepthPx = with(density) { 2.2.dp.toPx() }

    Box(
        modifier = modifier
            .offset { IntOffset((center.x - radiusPx).roundToInt(), (center.y - radiusPx).roundToInt()) }
            .size(diameterDp)
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = (1f + 0.05f * activeAnim) * (1f - 0.08f * pressAnim)
                    scaleX = s
                    scaleY = s
                    translationY = pressDepthPx * pressAnim
                }
                .drawBehind {
                    if (pressAnim > 0.01f || activeAnim > 0.01f) {
                        val intensity = maxOf(0.55f * activeAnim * pulsePhase, pressAnim)
                        val ringR = radiusPx * (1.06f + 0.24f * maxOf(pressAnim, activeAnim * pulsePhase * 0.6f))
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(accent.copy(alpha = 0.38f * intensity), Color.Transparent),
                                Offset(radiusPx, radiusPx),
                                ringR,
                            ),
                            radius = ringR,
                        )
                    }
                }
                .alpha((alpha.coerceIn(0.45f, 0.96f)) + (1f - alpha.coerceIn(0.45f, 0.96f)) * activeAnim)
                .shadow(if (active) 10.dp else 5.dp, CircleShape, spotColor = if (active) accent else borderGlow)
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(bgTop, Color(0xDD090C14))))
                .border(if (active || pressed) 1.8.dp else 1.1.dp, borderCol, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = contentDescription, tint = iconTint, modifier = Modifier.size(iconDp))
        }
        if (!speedBadgeText.isNullOrBlank()) {
            Text(
                text = speedBadgeText,
                color = Color.White,
                fontSize = 7.5.sp,
                lineHeight = 8.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 2.dp, y = 2.dp)
                    .background(accent.copy(alpha = 0.92f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 3.dp, vertical = 0.5.dp),
            )
        }
    }
}
