package me.magnum.melonds.ui.emulator.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.magnum.melonds.R
import me.magnum.melonds.ui.common.UnifiedBackButton
import me.magnum.melonds.ui.common.bouncingClickable
import me.magnum.melonds.ui.theme.SpaceGrotesk
import me.magnum.melonds.ui.theme.WatermelonMono
import me.magnum.melonds.ui.theme.watermelon
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private data class RadialSpeedOption<T>(
    val value: T,
    val label: String,
)

@Composable
fun StormRewindRadialMenu(
    currentSpeed: Float,
    isActive: Boolean = true,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val options = remember {
        listOf(
            RadialSpeedOption(0.5f, "0.5x"),
            RadialSpeedOption(1.0f, "1x"),
            RadialSpeedOption(2.0f, "2x"),
            RadialSpeedOption(3.0f, "3x"),
            RadialSpeedOption(4.0f, "4x"),
        )
    }
    StormRadialSpeedWheel(
        title = stringResource(R.string.rewind),
        subtitle = stringResource(R.string.rewind_speed_title),
        centerIcon = { tint ->
            Icon(
                imageVector = Icons.Filled.FastRewind,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(28.dp),
            )
        },
        options = options,
        isSelected = { kotlin.math.abs(it - currentSpeed) < 0.05f },
        accentColor = Color(0xFF00E5FF),
        isActive = isActive,
        onSelect = { speed ->
            onSelectSpeed(speed)
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

@Composable
fun StormFastForwardRadialMenu(
    currentMultiplier: Float,
    isActive: Boolean = true,
    onSelectMultiplier: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val unlimitedLabel = stringResource(R.string.fast_forward_speed_unlimited)
    val options = remember(unlimitedLabel) {
        listOf(
            RadialSpeedOption(0.5f, "0.5X"),
            RadialSpeedOption(1.0f, "1X"),
            RadialSpeedOption(2.0f, "2X"),
            RadialSpeedOption(3.0f, "3X"),
            RadialSpeedOption(4.0f, "4X"),
            RadialSpeedOption(5.0f, "5X"),
            RadialSpeedOption(6.0f, "6X"),
            RadialSpeedOption(-1.0f, unlimitedLabel),
        )
    }
    StormRadialSpeedWheel(
        title = stringResource(R.string.input_fast_forward),
        subtitle = stringResource(R.string.fast_forward_speed),
        centerIcon = { tint ->
            Icon(
                imageVector = Icons.Filled.FastForward,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(28.dp),
            )
        },
        options = options,
        isSelected = { v ->
            if (v < 0f) currentMultiplier < 0f else kotlin.math.abs(v - currentMultiplier) < 0.05f
        },
        accentColor = Color(0xFF10B981),
        isActive = isActive,
        onSelect = { mult ->
            onSelectMultiplier(mult)
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun <T> StormRadialSpeedWheel(
    title: String,
    subtitle: String,
    centerIcon: @Composable (Color) -> Unit,
    options: List<RadialSpeedOption<T>>,
    isSelected: (T) -> Boolean,
    accentColor: Color,
    isActive: Boolean,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = watermelon
    BackHandler { onDismiss() }

    val transition = rememberInfiniteTransition(label = "radialGlow")
    val glowPulse by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glowAlpha",
    )

    val wheelSizeDp = 264.dp
    val orbitRadiusDp = 92.dp
    val nodeSizeDp = 62.dp
    val density = LocalDensity.current
    val orbitRadiusPx = with(density) { orbitRadiusDp.toPx() }
    val nodeHalfPx = with(density) { (nodeSizeDp / 2).toPx() }
    val wheelHalfPx = with(density) { (wheelSizeDp / 2).toPx() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onDismiss() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { },
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface.copy(alpha = 0.94f))
                    .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            ) {
                Text(
                    text = title,
                    color = colors.text,
                    fontFamily = SpaceGrotesk,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = subtitle,
                    color = colors.text3,
                    fontFamily = WatermelonMono,
                    fontSize = 11.sp,
                )
            }

            Box(
                modifier = Modifier.size(wheelSizeDp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val outerRadius = size.minDimension * 0.44f
                    val glowStrength = if (isActive) glowPulse else 0.45f

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.28f * glowStrength),
                                accentColor.copy(alpha = 0.08f * glowStrength),
                                Color.Transparent,
                            ),
                            center = center,
                            radius = outerRadius * 1.18f,
                        ),
                        center = center,
                        radius = outerRadius * 1.18f,
                    )
                    drawCircle(
                        color = colors.surface.copy(alpha = 0.88f),
                        radius = outerRadius,
                        center = center,
                    )
                    drawCircle(
                        color = accentColor.copy(alpha = 0.55f * glowStrength),
                        radius = outerRadius,
                        center = center,
                        style = Stroke(width = 2.5.dp.toPx()),
                    )
                    drawCircle(
                        color = accentColor.copy(alpha = 0.22f),
                        radius = outerRadius * 0.42f,
                        center = center,
                        style = Stroke(width = 1.2.dp.toPx()),
                    )
                }

                // Center Hub
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(colors.surface2)
                        .border(2.dp, accentColor.copy(alpha = 0.85f * glowPulse), CircleShape)
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center,
                ) {
                    centerIcon(accentColor)
                }

                // Radial Speed Nodes
                options.forEachIndexed { idx, opt ->
                    val angleRad = (-PI / 2.0) + (2.0 * PI * idx.toDouble() / options.size.toDouble())
                    val nx = (wheelHalfPx + cos(angleRad) * orbitRadiusPx - nodeHalfPx).roundToInt()
                    val ny = (wheelHalfPx + sin(angleRad) * orbitRadiusPx - nodeHalfPx).roundToInt()
                    val selected = isSelected(opt.value)
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .offset { IntOffset(nx, ny) }
                            .size(nodeSizeDp)
                            .clip(CircleShape)
                            .background(if (selected) accentColor else colors.surface2)
                            .border(
                                width = if (selected) 2.dp else 1.2.dp,
                                color = if (selected) Color.White else accentColor.copy(alpha = 0.5f),
                                shape = CircleShape,
                            )
                            .bouncingClickable { onSelect(opt.value) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = opt.label,
                            color = if (selected) Color.Black else colors.text,
                            fontFamily = WatermelonMono,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            UnifiedBackButton(onClick = onDismiss)
        }
    }
}
