package me.magnum.melonds.ui.emulator.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.ScreenLockRotation
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Upload
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.magnum.melonds.R
import me.magnum.melonds.domain.model.Input
import me.magnum.melonds.domain.model.Rect
import me.magnum.melonds.domain.model.layout.LayoutComponent
import me.magnum.melonds.domain.model.layout.PositionedLayoutComponent
import me.magnum.melonds.domain.model.layout.VirtualButtonMode
import me.magnum.melonds.ui.common.views.ButtonColorStyle
import me.magnum.melonds.ui.common.views.ButtonThemeManager
import me.magnum.melonds.ui.emulator.input.FrontendInputHandler
import me.magnum.melonds.ui.emulator.input.IInputListener
import me.magnum.melonds.ui.emulator.input.SpeedHotkeyGestureController
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal const val LANDSCAPE_HOTKEY_MIN_DP = 44f

data class StormComposeOverlaySnapshot(
    val components: List<PositionedLayoutComponent> = emptyList(),
    val visibleComponents: Set<LayoutComponent> = emptySet(),
    val toggleStates: Map<LayoutComponent, Boolean> = emptyMap(),
    val baseAlpha: Float = 0.85f,
    val hapticsEnabled: Boolean = true,
    val buttonSpread: Float = 1.0f,
    val buttonInnerScale: Float = 1.0f,
    val isPortrait: Boolean = true,
    val portraitDockBarRect: Rect? = null,
    val isCustomLayout: Boolean = false,
    val isOverlayHidden: Boolean = false,
    val fastForwardSpeedMultiplier: Float = -1.0f,
    val rewindSpeedMultiplier: Float = 1.0f,
)

private val STORM_DOCK_BG = Color(0xEB0B0F1A)
private val STORM_DOCK_BORDER = Color(0xFFEF4444)

/**
 * Pure Jetpack Compose gamepad & hotkey overlay for STORM DS.
 * Leaves DS screen regions (TOP_SCREEN, BOTTOM_SCREEN, HYBRID_SCREEN) completely untouched
 * so native stylus/digitizer passthrough, palm rejection, and lid-wake work verbatim.
 */
@Composable
fun StormComposeGamepadOverlay(
    snapshot: StormComposeOverlaySnapshot,
    dpadStyle: DpadStyle,
    buttonColorStyle: ButtonColorStyle,
    systemInputListener: IInputListener?,
    frontendInputListener: IInputListener?,
    onQuickSlotCarouselRequested: (() -> Unit)? = null,
    onRewindRadialMenuRequested: (() -> Unit)? = null,
    onFastForwardRadialMenuRequested: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (snapshot.isOverlayHidden || snapshot.components.isEmpty()) {
        return
    }

    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val style = remember(buttonColorStyle) { StormOverlayButtonStyle.fromTheme(buttonColorStyle) }
    val pressedInputs = remember { mutableStateMapOf<LayoutComponent, Set<Input>>() }
    var floatingOrigin by remember { mutableStateOf<Offset?>(null) }
    var stickOffset by remember { mutableStateOf(Offset.Zero) }

    DisposableEffect(systemInputListener, frontendInputListener) {
        onDispose {
            pressedInputs.values.flatten().toSet().forEach { input ->
                runCatching {
                    systemInputListener?.onKeyReleased(input)
                    frontendInputListener?.onKeyReleased(input)
                }
            }
            pressedInputs.clear()
        }
    }

    val visibleMap = remember(snapshot.components, snapshot.visibleComponents) {
        snapshot.components.filter {
            !it.component.isScreen() &&
                it.component != LayoutComponent.SLOT2_ANALOG &&
                it.component != LayoutComponent.RIGHT_STICK &&
                it.component in snapshot.visibleComponents &&
                it.rect.width > 0 &&
                it.rect.height > 0
        }
    }

    if (visibleMap.isEmpty()) {
        return
    }

    val dockRect = remember(snapshot.isPortrait, snapshot.isCustomLayout, snapshot.portraitDockBarRect, visibleMap) {
        if (!snapshot.isPortrait) {
            null
        } else {
            val minDockH = (46f * density.density).toInt().coerceAtLeast(1)
            snapshot.portraitDockBarRect?.takeIf { it.width > 0 && it.height > 0 }?.let { rawRect ->
                if (rawRect.height < minDockH) rawRect.copy(height = minDockH) else rawRect
            } ?: if (snapshot.isCustomLayout) {
                null
            } else run {
                val hotkeys = visibleMap.filter { it.component.isHotkeyButton() }
                if (hotkeys.isEmpty()) null else {
                    val minY = hotkeys.minOf { it.rect.y }
                    val maxY = hotkeys.maxOf { it.rect.bottom }
                    val pad = (4f * density.density).toInt()
                    val fullW = context.resources.displayMetrics.widthPixels
                    val computedH = (maxY - minY + pad * 2).coerceAtLeast(minDockH)
                    Rect(0, (minY - pad).coerceAtLeast(0), fullW, computedH)
                }
            }
        }
    }

    fun triggerHaptic() {
        if (snapshot.hapticsEnabled) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    fun dispatchDiff(comp: LayoutComponent, listener: IInputListener?, next: Set<Input>) {
        val prev = pressedInputs[comp].orEmpty()
        if (prev == next) return
        val released = prev - next
        val added = next - prev
        released.forEach { listener?.onKeyReleased(it) }
        added.forEach { listener?.onKeyPress(it) }
        pressedInputs[comp] = next
        if (added.isNotEmpty() || released.isNotEmpty()) {
            triggerHaptic()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Sharp edge-to-edge rectangular horizontal hotkeys dock bar directly below bottom DS screen (Portrait)
        if (dockRect != null) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(dockRect.x, dockRect.y) }
                    .size(
                        with(density) { dockRect.width.toDp() },
                        with(density) { dockRect.height.toDp() },
                    )
                    .alpha(snapshot.baseAlpha.coerceIn(0.65f, 1.0f))
                    .background(STORM_DOCK_BG)
                    .drawBehind {
                        val strokePx = 0.8.dp.toPx()
                        val lineColor = STORM_DOCK_BORDER.copy(alpha = 0.28f)
                        drawLine(lineColor, Offset(0f, strokePx * 0.5f), Offset(size.width, strokePx * 0.5f), strokePx)
                        drawLine(lineColor, Offset(0f, size.height - strokePx * 0.5f), Offset(size.width, size.height - strokePx * 0.5f), strokePx)
                    },
            )
        }

        visibleMap.forEach { item ->
            val comp = item.component
            val r = item.rect
            val cx = r.x + r.width * 0.5f
            val cy = r.y + r.height * 0.5f
            val center = Offset(cx, cy)
            val compAlpha = (item.alpha.takeIf { it > 0f } ?: 1f) * snapshot.baseAlpha.coerceIn(0.15f, 1.0f)
            val finalAlpha = if (comp == LayoutComponent.BUTTON_PAUSE || comp == LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS) {
                compAlpha.coerceAtLeast(0.75f)
            } else {
                compAlpha
            }

            when {
                comp == LayoutComponent.DPAD -> {
                    val radius = min(r.width, r.height) * 0.46f
                    val dpadPressed = pressedInputs[comp].orEmpty()
                    Box(modifier = Modifier.fillMaxSize().alpha(finalAlpha)) {
                        Modern3DDpad(
                            center = center,
                            radius = radius,
                            style = style,
                            pressedInputs = dpadPressed,
                            dpadStyle = dpadStyle,
                            floatingActive = floatingOrigin != null,
                            floatingOrigin = floatingOrigin,
                            stickOffset = stickOffset,
                        )
                    }
                    // Hitbox strictly scoped to DPAD component rect (never overlaps DS screen)
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(r.x, r.y) }
                            .size(with(density) { r.width.toDp() }, with(density) { r.height.toDp() })
                            .pointerInput(comp, dpadStyle, systemInputListener, r) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val localOrigin = if (dpadStyle == DpadStyle.FLOATING) {
                                        down.position
                                    } else {
                                        Offset(size.width * 0.5f, size.height * 0.5f)
                                    }
                                    if (dpadStyle == DpadStyle.FLOATING) {
                                        floatingOrigin = Offset(r.x + localOrigin.x, r.y + localOrigin.y)
                                    }
                                    val deadzone = min(size.width, size.height) * if (dpadStyle == DpadStyle.FLOATING) 0.06f else 0.10f
                                    fun update(pos: Offset) {
                                        val dx = pos.x - localOrigin.x
                                        val dy = pos.y - localOrigin.y
                                        stickOffset = Offset(dx, dy)
                                        val next = resolveRadialDpadInputs(dx, dy, deadzone)
                                        dispatchDiff(comp, systemInputListener, next)
                                    }
                                    update(down.position)
                                    down.consume()
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        val active = ev.changes.firstOrNull { it.id == down.id }
                                        if (active == null || !active.pressed) {
                                            break
                                        }
                                        update(active.position)
                                        active.consume()
                                    }
                                    stickOffset = Offset.Zero
                                    floatingOrigin = null
                                    dispatchDiff(comp, systemInputListener, emptySet())
                                }
                            },
                    )
                }

                comp == LayoutComponent.BUTTONS -> {
                    val sizePx = min(r.width, r.height).toFloat()
                    val spread = snapshot.buttonSpread.coerceIn(0.6f, 1.6f)
                    val innerScale = snapshot.buttonInnerScale.coerceIn(0.6f, 1.4f)
                    val maxExtent = 0.290f * spread + 0.188f * innerScale
                    val autoScale = if (maxExtent > 0.485f) 0.485f / maxExtent else 1.0f
                    val effSize = sizePx * autoScale
                    val btnR = effSize * 0.188f * innerScale * 0.92f
                    val offsetDist = effSize * 0.290f * spread
                    val clusterCenters = listOf(
                        Triple(Input.X, "X", Offset(cx, cy - offsetDist)),
                        Triple(Input.Y, "Y", Offset(cx - offsetDist, cy)),
                        Triple(Input.B, "B", Offset(cx, cy + offsetDist)),
                        Triple(Input.A, "A", Offset(cx + offsetDist, cy)),
                    )
                    val activeSet = pressedInputs[comp].orEmpty()

                    Box(modifier = Modifier.fillMaxSize().alpha(finalAlpha)) {
                        clusterCenters.forEach { (inp, lbl, cPos) ->
                            val (topC, botC) = style.faceColors(inp)
                            val txtCol = resolveFaceLabelColor(buttonColorStyle, inp, inp in activeSet)
                            ConcaveCircleButton(
                                label = lbl,
                                center = cPos,
                                radius = btnR,
                                topColor = topC,
                                bottomColor = botC,
                                borderGlow = style.glow,
                                textColor = txtCol,
                                pressed = inp in activeSet,
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .offset { IntOffset(r.x, r.y) }
                            .size(with(density) { r.width.toDp() }, with(density) { r.height.toDp() })
                            .pointerInput(comp, systemInputListener, r, spread, innerScale) {
                                val localCx = size.width * 0.5f
                                val localCy = size.height * 0.5f
                                val localButtons = listOf(
                                    Input.X to Offset(localCx, localCy - offsetDist),
                                    Input.Y to Offset(localCx - offsetDist, localCy),
                                    Input.B to Offset(localCx, localCy + offsetDist),
                                    Input.A to Offset(localCx + offsetDist, localCy),
                                )
                                val hitR = maxOf(btnR * 1.15f, sizePx * 0.22f)
                                awaitEachGesture {
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        val pressedChanges = ev.changes.filter { it.pressed }
                                        if (pressedChanges.isEmpty()) {
                                            dispatchDiff(comp, systemInputListener, emptySet())
                                            break
                                        }
                                        val next = mutableSetOf<Input>()
                                        pressedChanges.forEach { ch ->
                                            val p = ch.position
                                            val sorted = localButtons.map { (inp, pos) ->
                                                inp to hypot(p.x - pos.x, p.y - pos.y)
                                            }.sortedBy { it.second }
                                            val closest = sorted.first()
                                            if (closest.second <= hitR * 1.55f) {
                                                next.add(closest.first)
                                                sorted.drop(1).forEach { cand ->
                                                    if (cand.second <= hitR * 1.45f && (cand.second - closest.second) <= hitR * 0.70f) {
                                                        next.add(cand.first)
                                                    }
                                                }
                                            }
                                            ch.consume()
                                        }
                                        dispatchDiff(comp, systemInputListener, next)
                                    }
                                }
                            },
                    )
                }

                comp == LayoutComponent.BUTTON_L || comp == LayoutComponent.BUTTON_R -> {
                    val inp = comp.matchingInputs.single()
                    val isPressed = inp in pressedInputs[comp].orEmpty()
                    val label = if (comp == LayoutComponent.BUTTON_L) "L" else "R"
                    Box(modifier = Modifier.fillMaxSize().alpha(finalAlpha)) {
                        ShoulderButton(
                            label = label,
                            isLeft = comp == LayoutComponent.BUTTON_L,
                            center = center,
                            widthPx = r.width.toFloat(),
                            heightPx = r.height.toFloat(),
                            topColor = style.shoulderTop,
                            bottomColor = style.shoulderBottom,
                            borderGlow = style.glow,
                            textColor = style.labelColor,
                            pressed = isPressed,
                        )
                    }
                    SingleTouchHitbox(comp, r, inp, systemInputListener, item.buttonMode, ::dispatchDiff, ::triggerHaptic)
                }

                comp == LayoutComponent.BUTTON_SELECT || comp == LayoutComponent.BUTTON_START -> {
                    val inp = comp.matchingInputs.single()
                    val isPressed = inp in pressedInputs[comp].orEmpty()
                    val label = if (comp == LayoutComponent.BUTTON_SELECT) "SELECT" else "START"
                    Box(modifier = Modifier.fillMaxSize().alpha(finalAlpha)) {
                        PillButton(
                            label = label,
                            center = center,
                            widthPx = r.width.toFloat(),
                            heightPx = r.height.toFloat(),
                            bgColor = style.pillBg,
                            borderColor = style.dpadBorder,
                            glowColor = style.glow,
                            textColor = style.labelColor,
                            pressed = isPressed,
                        )
                    }
                    SingleTouchHitbox(comp, r, inp, systemInputListener, item.buttonMode, ::dispatchDiff, ::triggerHaptic)
                }

                comp == LayoutComponent.BUTTON_A ||
                    comp == LayoutComponent.BUTTON_B ||
                    comp == LayoutComponent.BUTTON_X ||
                    comp == LayoutComponent.BUTTON_Y -> {
                    val inp = comp.matchingInputs.single()
                    val isPressed = inp in pressedInputs[comp].orEmpty()
                    val (topC, botC) = style.faceColors(inp)
                    val radius = min(r.width, r.height) * 0.44f
                    Box(modifier = Modifier.fillMaxSize().alpha(finalAlpha)) {
                        ConcaveCircleButton(
                            label = inp.name,
                            center = center,
                            radius = radius,
                            topColor = topC,
                            bottomColor = botC,
                            borderGlow = style.glow,
                            textColor = resolveFaceLabelColor(buttonColorStyle, inp, isPressed),
                            pressed = isPressed,
                        )
                    }
                    SingleTouchHitbox(comp, r, inp, systemInputListener, item.buttonMode, ::dispatchDiff, ::triggerHaptic)
                }

                comp.isHotkeyButton() -> {
                    val inp = comp.matchingInputs.singleOrNull() ?: return@forEach
                    val listener = if (comp == LayoutComponent.BUTTON_HINGE) systemInputListener else frontendInputListener
                    val frontendHandler = listener as? FrontendInputHandler
                    val isPressed = inp in pressedInputs[comp].orEmpty()
                    val isSpeed = comp == LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE || comp == LayoutComponent.BUTTON_REWIND
                    val toggledOn = when (comp) {
                        LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE ->
                            frontendHandler?.isFastForwardActive() ?: (snapshot.toggleStates[comp] ?: false)
                        LayoutComponent.BUTTON_REWIND ->
                            frontendHandler?.isRewindActive() ?: (snapshot.toggleStates[comp] ?: false)
                        else -> snapshot.toggleStates[comp] ?: true
                    }
                    val isActive = if (isSpeed) (toggledOn || isPressed) else isPressed
                    val accent = hotkeyAccent(comp)
                    val borderGlow = if (comp == LayoutComponent.BUTTON_REWIND) Color(0xFFA855F7) else STORM_DOCK_BORDER
                    val icon = hotkeyIcon(comp)
                    val a11yText = hotkeyContentDescResFor(comp)?.let { stringResource(it) }
                    val speedBadgeText = when (comp) {
                        LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE ->
                            if (isActive || kotlin.math.abs(snapshot.fastForwardSpeedMultiplier - 1.0f) > 0.05f) {
                                formatDsSpeedBadge(snapshot.fastForwardSpeedMultiplier, stringResource(R.string.speed_max))
                            } else null
                        LayoutComponent.BUTTON_REWIND ->
                            if (isActive) {
                                formatDsSpeedBadge(snapshot.rewindSpeedMultiplier, stringResource(R.string.speed_max))
                            } else null
                        else -> null
                    }
                    val longPressCallback: (() -> Unit)? = when (comp) {
                        LayoutComponent.BUTTON_QUICK_SAVE, LayoutComponent.BUTTON_QUICK_LOAD -> onQuickSlotCarouselRequested
                        else -> null
                    }
                    val radius = (min(r.width, r.height) * 0.45f).coerceAtLeast(8f)

                    Box(modifier = Modifier.fillMaxSize()) {
                        FloatingQuickActionButton(
                            icon = icon,
                            center = center,
                            radiusPx = radius,
                            accent = accent,
                            borderGlow = borderGlow,
                            active = isActive,
                            pressed = isPressed,
                            alpha = finalAlpha,
                            pulseWhenActive = isSpeed,
                            speedBadgeText = speedBadgeText,
                            contentDescription = a11yText,
                        )
                    }

                    if (isSpeed) {
                        val isRewind = comp == LayoutComponent.BUTTON_REWIND
                        val radialCallback = if (isRewind) onRewindRadialMenuRequested else onFastForwardRadialMenuRequested
                        SpeedHotkeyTouchBox(
                            comp = comp,
                            rect = r,
                            immediateHold = isRewind,
                            isActive = {
                                if (isRewind) (frontendHandler?.isRewindActive() ?: false)
                                else (frontendHandler?.isFastForwardActive() ?: false)
                            },
                            onSetActive = { active ->
                                if (isRewind) {
                                    if (frontendHandler != null) frontendHandler.onRewindSetActive(active)
                                    else if (active) listener?.onKeyPress(inp) else listener?.onKeyReleased(inp)
                                } else {
                                    if (frontendHandler != null) frontendHandler.onFastForwardSetActive(active)
                                    else if (active) listener?.onKeyPress(inp) else listener?.onKeyReleased(inp)
                                }
                            },
                            onOpenRadialWheel = { radialCallback?.invoke() },
                            onPressedChange = { down ->
                                pressedInputs[comp] = if (down) setOf(inp) else emptySet()
                            },
                            onHaptic = ::triggerHaptic,
                        )
                    } else {
                        HotkeyTouchHitbox(
                            comp = comp,
                            rect = r,
                            input = inp,
                            listener = listener,
                            onLongPress = longPressCallback,
                            onPressedChange = { down ->
                                pressedInputs[comp] = if (down) setOf(inp) else emptySet()
                            },
                            onHaptic = ::triggerHaptic,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SingleTouchHitbox(
    comp: LayoutComponent,
    rect: Rect,
    input: Input,
    listener: IInputListener?,
    buttonMode: VirtualButtonMode,
    dispatchDiff: (LayoutComponent, IInputListener?, Set<Input>) -> Unit,
    onHaptic: () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var toggled by remember(comp) { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .offset { IntOffset(rect.x, rect.y) }
            .size(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() })
            .pointerInput(comp, input, listener, buttonMode) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    when (buttonMode) {
                        VirtualButtonMode.TOGGLE -> {
                            toggled = !toggled
                            dispatchDiff(comp, listener, if (toggled) setOf(input) else emptySet())
                        }
                        VirtualButtonMode.TURBO -> {
                            var running = true
                            val job = scope.launch {
                                var pulse = true
                                while (running) {
                                    dispatchDiff(comp, listener, if (pulse) setOf(input) else emptySet())
                                    pulse = !pulse
                                    delay(50L)
                                }
                            }
                            try {
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id }
                                    if (ch == null || !ch.pressed) break
                                    ch.consume()
                                }
                            } finally {
                                running = false
                                job.cancel()
                                dispatchDiff(comp, listener, emptySet())
                            }
                        }
                        else -> {
                            dispatchDiff(comp, listener, setOf(input))
                            onHaptic()
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id }
                                if (ch == null || !ch.pressed) break
                                ch.consume()
                            }
                            dispatchDiff(comp, listener, emptySet())
                        }
                    }
                }
            },
    )
}

@Composable
private fun HotkeyTouchHitbox(
    comp: LayoutComponent,
    rect: Rect,
    input: Input,
    listener: IInputListener?,
    onLongPress: (() -> Unit)?,
    onPressedChange: (Boolean) -> Unit,
    onHaptic: () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    Box(
        modifier = Modifier
            .offset { IntOffset(rect.x, rect.y) }
            .size(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() })
            .pointerInput(comp, input, listener, onLongPress) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    onPressedChange(true)
                    if (onLongPress == null) {
                        listener?.onKeyPress(input)
                        onHaptic()
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id }
                            if (ch == null || !ch.pressed) break
                            ch.consume()
                        }
                        listener?.onKeyReleased(input)
                        onPressedChange(false)
                    } else {
                        var longPressed = false
                        val job = scope.launch {
                            delay(320L)
                            longPressed = true
                            onHaptic()
                            onLongPress.invoke()
                        }
                        try {
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id }
                                if (ch == null || !ch.pressed) break
                                ch.consume()
                            }
                        } finally {
                            job.cancel()
                        }
                        onPressedChange(false)
                        if (!longPressed) {
                            listener?.onKeyPress(input)
                            onHaptic()
                            listener?.onKeyReleased(input)
                        }
                    }
                }
            },
    )
}

@Composable
private fun SpeedHotkeyTouchBox(
    comp: LayoutComponent,
    rect: Rect,
    immediateHold: Boolean,
    isActive: () -> Boolean,
    onSetActive: (Boolean) -> Unit,
    onOpenRadialWheel: () -> Unit,
    onPressedChange: (Boolean) -> Unit,
    onHaptic: () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val controller = remember(comp, immediateHold) {
        SpeedHotkeyGestureController(
            immediateHold = immediateHold,
            scheduleDelayed = { delayMs, action ->
                val job = scope.launch {
                    delay(delayMs)
                    action()
                }
                SpeedHotkeyGestureController.CancellableHandle { job.cancel() }
            },
            isActive = isActive,
            onSetActive = onSetActive,
            onOpenRadialWheel = onOpenRadialWheel,
        )
    }

    Box(
        modifier = Modifier
            .offset { IntOffset(rect.x, rect.y) }
            .size(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() })
            .pointerInput(controller) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    onPressedChange(true)
                    onHaptic()
                    controller.onPointerDown()
                    var cancelled = false
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id }
                        if (ch == null) {
                            cancelled = true
                            break
                        }
                        if (!ch.pressed) {
                            ch.consume()
                            break
                        }
                        ch.consume()
                    }
                    onPressedChange(false)
                    if (cancelled) {
                        controller.onCancel()
                    } else {
                        onHaptic()
                        controller.onPointerUp()
                    }
                }
            },
    )
}

private fun formatDsSpeedBadge(multiplier: Float, maxLabel: String): String = when {
    multiplier <= 0f || multiplier >= 15.5f -> maxLabel
    kotlin.math.abs(multiplier - 0.5f) < 0.05f -> "0.5X"
    else -> {
        val rounded = multiplier.roundToInt()
        if (kotlin.math.abs(multiplier - rounded.toFloat()) < 0.05f) "${rounded}X" else "${multiplier}X"
    }
}

private fun hotkeyContentDescResFor(component: LayoutComponent): Int? = when (component) {
    LayoutComponent.BUTTON_PAUSE -> R.string.a11y_hotkey_menu
    LayoutComponent.BUTTON_QUICK_SAVE -> R.string.a11y_hotkey_save
    LayoutComponent.BUTTON_QUICK_LOAD -> R.string.a11y_hotkey_load
    LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE -> R.string.a11y_hotkey_ff
    LayoutComponent.BUTTON_REWIND -> R.string.a11y_hotkey_rewind
    LayoutComponent.BUTTON_SCREENSHOT -> R.string.a11y_hotkey_screenshot
    LayoutComponent.BUTTON_SWAP_SCREENS -> R.string.a11y_hotkey_swap
    LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK -> R.string.a11y_hotkey_mode
    LayoutComponent.BUTTON_HINGE -> R.string.v870_comp_desc_hinge
    LayoutComponent.BUTTON_TRANSLATE -> R.string.v870_comp_desc_translate
    LayoutComponent.BUTTON_MICROPHONE_TOGGLE -> R.string.v870_comp_desc_mic
    LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS -> R.string.v870_comp_desc_extra
    LayoutComponent.BUTTON_LOCK_ROTATION -> R.string.v870_comp_desc_lock_rot
    LayoutComponent.BUTTON_RESET -> R.string.v870_comp_desc_reset
    LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT -> R.string.v870_comp_desc_soft_toggle
    LayoutComponent.BUTTON_POKEWALKER -> R.string.pokewalker_title
    else -> null
}

private fun resolveRadialDpadInputs(dx: Float, dy: Float, deadzone: Float): Set<Input> {
    if (sqrt(dx * dx + dy * dy) < deadzone) return emptySet()
    var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
    if (angle < 0f) angle += 360f
    return when {
        angle >= 337.5f || angle < 22.5f -> setOf(Input.RIGHT)
        angle in 22.5f..67.5f -> setOf(Input.RIGHT, Input.DOWN)
        angle in 67.5f..112.5f -> setOf(Input.DOWN)
        angle in 112.5f..157.5f -> setOf(Input.DOWN, Input.LEFT)
        angle in 157.5f..202.5f -> setOf(Input.LEFT)
        angle in 202.5f..247.5f -> setOf(Input.LEFT, Input.UP)
        angle in 247.5f..292.5f -> setOf(Input.UP)
        else -> setOf(Input.UP, Input.RIGHT)
    }
}

private fun resolveFaceLabelColor(style: ButtonColorStyle, input: Input, pressed: Boolean): Color = when (style) {
    ButtonColorStyle.CLASSIC_WHITE, ButtonColorStyle.WII_CRYSTAL -> if (pressed) Color(0xFF0284C7) else Color(0xFF0F172A)
    ButtonColorStyle.SWITCH_OLED -> Color(0xFF0F172A)
    ButtonColorStyle.FAMICOM_RETRO -> Color(0xFFFFD700)
    ButtonColorStyle.NINTENDO_3DS_AQUA -> Color(0xFF00FFFF)
    ButtonColorStyle.GAMEBOY_DMG -> if (pressed) Color.White else Color(0xFFF2C9D8)
    ButtonColorStyle.SNES_SUPER, ButtonColorStyle.STORM_ARCADE_RETRO -> if (input == Input.B) Color(0xFF0F172A) else Color.White
    ButtonColorStyle.POKEWALKER_CLASSIC -> if (input == Input.B) Color(0xFF0F172A) else Color.White
    ButtonColorStyle.STORM_CYBERPUNK_NEON -> if (input == Input.A) Color(0xFF0F172A) else Color.White
    ButtonColorStyle.STORM_AURORA_SPECTRUM,
    ButtonColorStyle.STORM_FROST_GLACIER,
    ButtonColorStyle.STORM_SAKURA_BLOSSOM,
    ButtonColorStyle.STORM_SOLAR_FUSION,
    -> Color(0xFF0F172A)
    else -> Color.White
}

private fun hotkeyAccent(component: LayoutComponent): Color = when (component) {
    LayoutComponent.BUTTON_PAUSE -> Color.White
    LayoutComponent.BUTTON_QUICK_SAVE -> Color(0xFF38BDF8)
    LayoutComponent.BUTTON_QUICK_LOAD -> Color(0xFFA855F7)
    LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE -> Color(0xFFEF4444)
    LayoutComponent.BUTTON_REWIND -> Color(0xFFA855F7)
    LayoutComponent.BUTTON_SCREENSHOT -> Color(0xFF00E5FF)
    LayoutComponent.BUTTON_HINGE -> Color(0xFFA855F7)
    LayoutComponent.BUTTON_TRANSLATE -> Color(0xFF00E5FF)
    LayoutComponent.BUTTON_MICROPHONE_TOGGLE,
    LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS,
    LayoutComponent.BUTTON_LOCK_ROTATION,
    -> Color(0xFF38BDF8)
    LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT -> Color.White
    else -> Color(0xFFEF4444)
}

private fun hotkeyIcon(component: LayoutComponent): ImageVector = when (component) {
    LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE -> Icons.Filled.FastForward
    LayoutComponent.BUTTON_REWIND -> Icons.Filled.History
    LayoutComponent.BUTTON_SCREENSHOT -> Icons.Filled.CameraAlt
    LayoutComponent.BUTTON_MICROPHONE_TOGGLE -> Icons.Filled.Mic
    LayoutComponent.BUTTON_PAUSE -> Icons.Filled.Menu
    LayoutComponent.BUTTON_RESET -> Icons.Filled.RestartAlt
    LayoutComponent.BUTTON_SWAP_SCREENS -> Icons.Filled.SwapVert
    LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT -> Icons.Filled.TouchApp
    LayoutComponent.BUTTON_QUICK_SAVE -> Icons.Filled.Save
    LayoutComponent.BUTTON_QUICK_LOAD -> Icons.Filled.Upload
    LayoutComponent.BUTTON_HINGE -> Icons.Filled.Laptop
    LayoutComponent.BUTTON_TRANSLATE -> Icons.Filled.Translate
    LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS -> Icons.Filled.MoreHoriz
    LayoutComponent.BUTTON_LOCK_ROTATION -> Icons.Filled.ScreenLockRotation
    LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK -> Icons.Filled.Gamepad
    LayoutComponent.BUTTON_POKEWALKER -> Icons.Filled.Sensors
    else -> Icons.Filled.Gamepad
}

/**
 * Helper to resolve current ButtonColorStyle from ButtonThemeManager without forcing legacy Views.
 */
fun currentStormButtonColorStyle(): ButtonColorStyle = ButtonThemeManager.currentStyle
