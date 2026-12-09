package me.magnum.melonds.ui.emulator.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.Icon
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import me.magnum.melonds.R
import me.magnum.melonds.domain.model.PokewalkerIrLinkState
import me.magnum.melonds.domain.model.PokewalkerScreenMode
import me.magnum.melonds.domain.model.PokewalkerSkinVariant
import me.magnum.melonds.domain.model.PokewalkerSnapshot
import kotlin.math.roundToInt

data class PokewalkerOverlayBounds(
    val cardWidthDp: Int,
    val cardMaxHeightDp: Int,
    val pokeballSizeDp: Int,
    val isHorizontalCompact: Boolean,
)

object PokewalkerOverlayGeometry {
    fun computeBounds(viewportWidthPx: Int, viewportHeightPx: Int, density: Float): PokewalkerOverlayBounds {
        val safeDensity = density.coerceAtLeast(1f)
        val vwDp = (viewportWidthPx / safeDensity).toInt()
        val vhDp = (viewportHeightPx / safeDensity).toInt()
        val isHorizontalCompact = vhDp < 480 && vwDp > vhDp
        return if (isHorizontalCompact) {
            PokewalkerOverlayBounds(
                cardWidthDp = (vwDp - 32).coerceIn(340, 520),
                cardMaxHeightDp = (vhDp - 20).coerceAtLeast(220),
                pokeballSizeDp = (vhDp - 84).coerceIn(136, 178),
                isHorizontalCompact = true,
            )
        } else {
            PokewalkerOverlayBounds(
                cardWidthDp = (vwDp - 28).coerceIn(280, 326),
                cardMaxHeightDp = (vhDp - 28).coerceAtLeast(320),
                pokeballSizeDp = 214.coerceAtMost((vhDp - 220).coerceAtLeast(140)),
                isHorizontalCompact = false,
            )
        }
    }
}

private data class PokewalkerShellColors(
    val topPrimary: Color,
    val topSecondary: Color,
    val bottomPrimary: Color,
    val bottomSecondary: Color,
    val equator: Color,
    val irGlow: Color,
)

private fun resolveShellColors(variant: PokewalkerSkinVariant): PokewalkerShellColors {
    return when (variant) {
        PokewalkerSkinVariant.CLASSIC -> PokewalkerShellColors(
            topPrimary = Color(0xFFE03131),
            topSecondary = Color(0xFFB71C1C),
            bottomPrimary = Color(0xFFF4F6FA),
            bottomSecondary = Color(0xFFD8E0EC),
            equator = Color(0xFF1A1E26),
            irGlow = Color(0xFFFF3B5C),
        )
        PokewalkerSkinVariant.HEARTGOLD -> PokewalkerShellColors(
            topPrimary = Color(0xFFD4A017),
            topSecondary = Color(0xFF9C7006),
            bottomPrimary = Color(0xFFF8F1E1),
            bottomSecondary = Color(0xFFE2D6B8),
            equator = Color(0xFF1A1713),
            irGlow = Color(0xFFF59E0B),
        )
        PokewalkerSkinVariant.SOULSILVER -> PokewalkerShellColors(
            topPrimary = Color(0xFF9BA8B8),
            topSecondary = Color(0xFF6B7C91),
            bottomPrimary = Color(0xFFEEF4FA),
            bottomSecondary = Color(0xFFD3DFEE),
            equator = Color(0xFF172235),
            irGlow = Color(0xFF38BDF8),
        )
    }
}

@Composable
fun PokewalkerWearableOverlay(
    initialSnapshot: PokewalkerSnapshot,
    skinVariant: PokewalkerSkinVariant,
    stepSensorActive: Boolean,
    onPollSnapshot: () -> PokewalkerSnapshot,
    onPressButton: (Int) -> Unit,
    onToggleIrLink: () -> Unit,
    onAddSteps: (Int) -> Unit,
    onToggleStepSensor: () -> Unit,
    onCycleSkinVariant: () -> Unit,
    onApplyOfficialProfile: () -> Unit,
    onDismiss: () -> Unit,
) {
    var snapshot by remember { mutableStateOf(initialSnapshot) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    val haptic = LocalHapticFeedback.current
    val shell = resolveShellColors(skinVariant)

    LaunchedEffect(Unit) {
        while (true) {
            snapshot = onPollSnapshot()
            delay(250L)
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "pokewalker_ir_pulse")
    val irPulse by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 720),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "ir_pulse",
    )

    val irStatusText = when (snapshot.irLinkState) {
        PokewalkerIrLinkState.OFF -> stringResource(R.string.pokewalker_ir_state_off)
        PokewalkerIrLinkState.IDLE -> stringResource(R.string.pokewalker_ir_state_idle)
        PokewalkerIrLinkState.ADVERTISING -> stringResource(R.string.pokewalker_ir_state_advertising)
        PokewalkerIrLinkState.CONNECTED -> stringResource(R.string.pokewalker_ir_state_connected)
        PokewalkerIrLinkState.SYNCED -> stringResource(R.string.pokewalker_ir_state_synced)
    }

    val modeLabel = when (snapshot.screenMode) {
        PokewalkerScreenMode.HOME -> stringResource(R.string.pokewalker_mode_home)
        PokewalkerScreenMode.POKERADAR -> stringResource(R.string.pokewalker_mode_radar)
        PokewalkerScreenMode.DOWSING -> stringResource(R.string.pokewalker_mode_dowsing)
        PokewalkerScreenMode.CONNECT -> stringResource(R.string.pokewalker_mode_connect)
        PokewalkerScreenMode.TRAINER -> stringResource(R.string.pokewalker_mode_trainer)
    }

    val editionLabel = when (skinVariant) {
        PokewalkerSkinVariant.CLASSIC -> stringResource(R.string.pokewalker_edition_classic)
        PokewalkerSkinVariant.HEARTGOLD -> stringResource(R.string.pokewalker_edition_heartgold)
        PokewalkerSkinVariant.SOULSILVER -> stringResource(R.string.pokewalker_edition_soulsilver)
    }

    val density = LocalDensity.current.density
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown &&
                    (ev.key == Key.Escape || ev.key == Key.Back || ev.key == Key.ButtonB)
                ) {
                    onDismiss()
                    true
                } else {
                    false
                }
            }
            .padding(10.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val bounds = remember(constraints.maxWidth, constraints.maxHeight, density) {
            PokewalkerOverlayGeometry.computeBounds(constraints.maxWidth, constraints.maxHeight, density)
        }
        Surface(
            modifier = Modifier
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        offsetX += dragAmount.x
                        offsetY += dragAmount.y
                    }
                }
                .widthIn(max = bounds.cardWidthDp.dp)
                .width(bounds.cardWidthDp.dp)
                .heightIn(max = bounds.cardMaxHeightDp.dp),
            shape = RoundedCornerShape(24.dp),
            color = Color(0xEB0B1018),
            elevation = 12.dp,
        ) {
            Column(
                modifier = Modifier
                    .border(1.dp, shell.irGlow.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(if (bounds.isHorizontalCompact) 10.dp else 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (bounds.isHorizontalCompact) 5.dp else 8.dp),
            ) {
                // Header with official title, WEARABLES tag & close button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(shell.irGlow.copy(alpha = 0.18f))
                                .border(1.dp, shell.irGlow.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.pokewalker_wearables_badge),
                                color = shell.irGlow,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            text = "${stringResource(R.string.pokewalker_title)} (${stringResource(R.string.pokewalker_model_code)})",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1A2230))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = null,
                            tint = Color(0xFF94A3B8),
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }

                // Round Pokeball Wearable Body (Top Dome + Dark Ruby IR Window + 96x64 Sage LCD + 3 Physical Buttons)
                Box(
                    modifier = Modifier
                        .size(bounds.pokeballSizeDp.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF141820)),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r = size.minDimension / 2f
                        val c = Offset(size.width / 2f, size.height / 2f)

                        // Upper colored dome (top half)
                        drawArc(
                            brush = Brush.verticalGradient(listOf(shell.topPrimary, shell.topSecondary)),
                            startAngle = 180f,
                            sweepAngle = 180f,
                            useCenter = true,
                            topLeft = Offset(0f, 0f),
                            size = size,
                        )
                        // Lower pearl/ivory hemisphere
                        drawArc(
                            brush = Brush.verticalGradient(listOf(shell.bottomPrimary, shell.bottomSecondary)),
                            startAngle = 0f,
                            sweepAngle = 180f,
                            useCenter = true,
                            topLeft = Offset(0f, 0f),
                            size = size,
                        )
                        // Matte equator ring around screen
                        drawRect(
                            color = shell.equator,
                            topLeft = Offset(0f, c.y - 9.dp.toPx()),
                            size = Size(size.width, 18.dp.toPx()),
                        )
                        // Subtle Pokeball outer bezel ring
                        drawCircle(
                            color = Color(0xFF0F131A),
                            radius = r - 1.5.dp.toPx(),
                            center = c,
                            style = Stroke(width = 3.dp.toPx()),
                        )

                        // Top dark ruby IR Transceiver window
                        val irW = 46.dp.toPx()
                        val irH = 11.dp.toPx()
                        drawRoundRect(
                            color = Color(0xFF280610),
                            topLeft = Offset(c.x - irW / 2f, 8.dp.toPx()),
                            size = Size(irW, irH),
                            cornerRadius = CornerRadius(5.5.dp.toPx(), 5.5.dp.toPx()),
                        )
                        val irActive = snapshot.irLinkState != PokewalkerIrLinkState.OFF &&
                            snapshot.irLinkState != PokewalkerIrLinkState.IDLE
                        drawCircle(
                            color = if (irActive) shell.irGlow.copy(alpha = irPulse) else Color(0xFF5A1624),
                            radius = 3.5.dp.toPx(),
                            center = Offset(c.x, 13.5.dp.toPx()),
                        )

                        // Screen well frame in equator center
                        val lcdW = 136.dp.toPx()
                        val lcdH = 92.dp.toPx()
                        val lcdLeft = c.x - lcdW / 2f
                        val lcdTop = c.y - lcdH / 2f - 8.dp.toPx()
                        drawRoundRect(
                            color = Color(0xFF151921),
                            topLeft = Offset(lcdLeft - 5.dp.toPx(), lcdTop - 5.dp.toPx()),
                            size = Size(lcdW + 10.dp.toPx(), lcdH + 10.dp.toPx()),
                            cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                        )
                        // Sage 4-shade monochrome LCD glass
                        drawRoundRect(
                            color = Color(0xFFA7B892),
                            topLeft = Offset(lcdLeft, lcdTop),
                            size = Size(lcdW, lcdH),
                            cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx()),
                        )
                        // Subtle pixel grid + companion silhouette block
                        val stepPx = 10.dp.toPx()
                        var gx = lcdLeft + stepPx
                        while (gx < lcdLeft + lcdW) {
                            drawLine(
                                color = Color(0x161E2B1A),
                                start = Offset(gx, lcdTop + 2.dp.toPx()),
                                end = Offset(gx, lcdTop + lcdH - 2.dp.toPx()),
                                strokeWidth = 0.5.dp.toPx(),
                            )
                            gx += stepPx
                        }
                        // Companion pixel creature sprite inside LCD
                        val spriteX = c.x - 12.dp.toPx()
                        val spriteY = lcdTop + 34.dp.toPx()
                        val px = 3.dp.toPx()
                        val spriteColor = Color(0xFF1E2B1A)
                        // Ears + head + body pixel silhouette
                        drawRect(spriteColor, Offset(spriteX + px, spriteY), Size(px, px * 2))
                        drawRect(spriteColor, Offset(spriteX + px * 6, spriteY), Size(px, px * 2))
                        drawRect(spriteColor, Offset(spriteX + px, spriteY + px * 2), Size(px * 6, px * 4))
                        drawRect(spriteColor, Offset(spriteX + px * 2, spriteY + px * 6), Size(px * 4, px * 3))
                        // Highlight eyes inside head (background shade)
                        drawRect(Color(0xFFA7B892), Offset(spriteX + px * 2, spriteY + px * 3), Size(px, px))
                        drawRect(Color(0xFFA7B892), Offset(spriteX + px * 5, spriteY + px * 3), Size(px, px))
                    }

                    // LCD Readout Text Overlay
                    Column(
                        modifier = Modifier
                            .offset(y = (-8).dp)
                            .width(128.dp)
                            .height(84.dp)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = modeLabel.uppercase(),
                                color = Color(0xFF1E2B1A),
                                fontSize = 8.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = irStatusText,
                                color = Color(0xFF33442C),
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }

                        // Bottom LCD Stats (Steps / Watts / Activity)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.pokewalker_steps_label, snapshot.steps),
                                    color = Color(0xFF1E2B1A),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                Text(
                                    text = stringResource(R.string.pokewalker_watts_label, snapshot.watts),
                                    color = Color(0xFF2F3F29),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "PK:${snapshot.caughtCount}",
                                    color = Color(0xFF1E2B1A),
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "IT:${snapshot.itemsFound}",
                                    color = Color(0xFF2F3F29),
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    // 3 Tactile Physical Pokewalker Buttons (< , O , >) recessed on lower pearl shell
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PokewalkerPhysicalButton(
                            label = "<",
                            sizeDp = 30,
                            equator = shell.equator,
                            accent = shell.irGlow,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onPressButton(0)
                                snapshot = onPollSnapshot()
                            },
                        )
                        PokewalkerPhysicalButton(
                            label = "O",
                            sizeDp = 38,
                            equator = shell.equator,
                            accent = shell.irGlow,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onPressButton(1)
                                snapshot = onPollSnapshot()
                            },
                        )
                        PokewalkerPhysicalButton(
                            label = ">",
                            sizeDp = 30,
                            equator = shell.equator,
                            accent = shell.irGlow,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onPressButton(2)
                                snapshot = onPollSnapshot()
                            },
                        )
                    }
                }

                // Quick telemetry line
                Text(
                    text = "${stringResource(R.string.pokewalker_caught_label, snapshot.caughtCount)} · " +
                        "${stringResource(R.string.pokewalker_items_label, snapshot.itemsFound)} · " +
                        stringResource(R.string.pokewalker_packets_label, snapshot.packetCount),
                    color = Color(0xFF94A3B8),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                // Row 1: IR Connect, Step boosts, Hardware Step Sensor
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val isIrLive = snapshot.irLinkState == PokewalkerIrLinkState.ADVERTISING ||
                        snapshot.irLinkState == PokewalkerIrLinkState.CONNECTED ||
                        snapshot.irLinkState == PokewalkerIrLinkState.SYNCED
                    DockChip(
                        text = stringResource(if (isIrLive) R.string.pokewalker_ir_stop else R.string.pokewalker_ir_connect),
                        selected = isIrLive,
                        accent = shell.irGlow,
                        modifier = Modifier.weight(1.1f),
                        onClick = {
                            onToggleIrLink()
                            snapshot = onPollSnapshot()
                        },
                    )
                    DockChip(
                        text = "+100",
                        selected = false,
                        accent = shell.irGlow,
                        modifier = Modifier.weight(0.7f),
                        onClick = {
                            onAddSteps(100)
                            snapshot = onPollSnapshot()
                        },
                    )
                    DockChip(
                        text = "+500",
                        selected = false,
                        accent = shell.irGlow,
                        modifier = Modifier.weight(0.7f),
                        onClick = {
                            onAddSteps(500)
                            snapshot = onPollSnapshot()
                        },
                    )
                    DockChip(
                        text = "+1000",
                        selected = false,
                        accent = shell.irGlow,
                        modifier = Modifier.weight(0.8f),
                        onClick = {
                            onAddSteps(1000)
                            snapshot = onPollSnapshot()
                        },
                    )
                }

                // Row 2: Skin Edition Cycle, Phone Step Sensor, Official 1-Click Profile
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DockChip(
                        text = editionLabel,
                        selected = false,
                        accent = shell.irGlow,
                        icon = Icons.Filled.Style,
                        modifier = Modifier.weight(1f),
                        onClick = onCycleSkinVariant,
                    )
                    DockChip(
                        text = stringResource(if (stepSensorActive) R.string.pokewalker_sensor_stop else R.string.pokewalker_sensor_start),
                        selected = stepSensorActive,
                        accent = Color(0xFF10B981),
                        icon = Icons.Filled.DirectionsWalk,
                        modifier = Modifier.weight(1.1f),
                        onClick = {
                            onToggleStepSensor()
                        },
                    )
                }

                // 1-Click Official Pokewalker Profile Action
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onApplyOfficialProfile),
                    color = shell.irGlow.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .border(1.dp, shell.irGlow.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Sensors,
                            contentDescription = null,
                            tint = shell.irGlow,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.pokewalker_apply_official_profile),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PokewalkerPhysicalButton(
    label: String,
    sizeDp: Int,
    equator: Color,
    accent: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(Color(0xFF232833))
            .border(1.5.dp, equator, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = accent.copy(alpha = 0.92f),
            fontSize = if (sizeDp >= 36) 13.sp else 12.sp,
            fontWeight = FontWeight.ExtraBold,
        )
    }
}

@Composable
private fun DockChip(
    text: String,
    selected: Boolean,
    accent: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg = if (selected) accent.copy(alpha = 0.22f) else Color(0xFF141B26)
    val border = if (selected) accent else Color(0xFF263244)
    Row(
        modifier = modifier
            .height(30.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) accent else Color(0xFFCBD5E1),
                modifier = Modifier.size(13.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Text(
            text = text,
            color = if (selected) Color.White else Color(0xFFE2E8F0),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
