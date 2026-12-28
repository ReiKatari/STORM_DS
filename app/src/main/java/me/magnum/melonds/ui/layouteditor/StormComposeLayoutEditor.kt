package me.magnum.melonds.ui.layouteditor

import android.content.Context
import android.content.SharedPreferences
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Undo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import me.magnum.melonds.R
import me.magnum.melonds.domain.model.Input
import me.magnum.melonds.domain.model.Rect
import me.magnum.melonds.domain.model.layout.LayoutComponent
import me.magnum.melonds.domain.model.layout.PositionedLayoutComponent
import me.magnum.melonds.domain.model.layout.ScreenAspectRatio
import me.magnum.melonds.ui.common.StormHintTrigger
import me.magnum.melonds.ui.common.UnifiedBackButton
import me.magnum.melonds.ui.common.views.ButtonThemeManager
import me.magnum.melonds.ui.emulator.ui.ConcaveCircleButton
import me.magnum.melonds.ui.emulator.ui.DpadStyle
import me.magnum.melonds.ui.emulator.ui.Modern3DDpad
import me.magnum.melonds.ui.emulator.ui.PillButton
import me.magnum.melonds.ui.emulator.ui.ShoulderButton
import me.magnum.melonds.ui.emulator.ui.StormOverlayButtonStyle
import me.magnum.melonds.ui.layouteditor.LayoutEditorActivity.MenuOption
import me.magnum.melonds.ui.layouteditor.model.LayoutComponentPositionEditorState
import me.magnum.melonds.ui.layouteditor.model.LayoutTarget
import me.magnum.melonds.ui.layouteditor.ui.LayoutBackgroundDialog
import me.magnum.melonds.ui.layouteditor.ui.LayoutComponentPositionDialog
import me.magnum.melonds.ui.layouteditor.ui.LayoutComponentsVisibilityDialog
import me.magnum.melonds.ui.layouteditor.ui.LayoutEditorMenuDialog
import me.magnum.melonds.ui.layouteditor.ui.LayoutPropertiesDialog
import me.magnum.melonds.ui.theme.Manrope
import me.magnum.melonds.ui.theme.SpaceGrotesk
import me.magnum.melonds.ui.theme.WatermelonMono
import me.magnum.melonds.ui.theme.watermelon
import me.magnum.melonds.utils.getLayoutComponentName
import java.util.UUID
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Bridge held by LayoutEditorActivity so lifecycle hooks, rotation saves,
 * and hardware gamepad events control the Compose editor cleanly.
 */
class StormComposeLayoutEditorController {
    internal var buildCurrentComponents: (() -> List<PositionedLayoutComponent>?)? = null
    internal var isModifiedProvider: (() -> Boolean)? = null
    internal var resetModifiedAction: (() -> Unit)? = null
    internal var handleBackAction: (() -> Unit)? = null
    internal var handleKeyDownAction: ((KeyEvent) -> Boolean)? = null

    fun buildCurrentLayout(): List<PositionedLayoutComponent>? = buildCurrentComponents?.invoke()
    fun isModifiedByUser(): Boolean = isModifiedProvider?.invoke() ?: false
    fun resetModifiedState() {
        resetModifiedAction?.invoke()
    }

    fun handleBackNavigation() {
        handleBackAction?.invoke()
    }

    fun handleControllerKeyDown(event: KeyEvent): Boolean = handleKeyDownAction?.invoke(event) ?: false
}

/**
 * Jetpack Compose Layout Editor backed directly by LayoutEditorViewModel & LayoutsRepository.
 * Uses the unified Compose 3D D-pad and button renderers with SpaceGrotesk typography.
 */
@Composable
fun StormComposeLayoutEditor(
    viewModel: LayoutEditorViewModel,
    controller: StormComposeLayoutEditorController,
    onOpenBackgroundPicker: (LayoutTarget, UUID?) -> Unit,
    onSaveAndExit: () -> Unit,
    onSaveAsNewAndExit: () -> Unit,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val colors = watermelon
    val prefs = remember(context) { PreferenceManager.getDefaultSharedPreferences(context) }

    val layoutState by viewModel.currentLayout.collectAsState()
    val layoutConfig by viewModel.currentLayoutConfiguration.collectAsState()
    val mainBgProps by viewModel.mainScreenBackgroundProperties.collectAsState()
    val pendingSpread by viewModel.pendingButtonSpread.collectAsState()
    val pendingInnerScale by viewModel.pendingButtonInnerScale.collectAsState()
    val hasVmUnsaved by viewModel.hasUnsavedChanges.collectAsState()

    val components = remember { mutableStateListOf<PositionedLayoutComponent>() }
    val undoStack = remember { mutableStateListOf<List<PositionedLayoutComponent>>() }
    var selectedComponent by remember { mutableStateOf<LayoutComponent?>(null) }
    var multiSelectMode by remember { mutableStateOf(false) }
    var liveTestMode by remember { mutableStateOf(false) }
    var liveTestPressed by remember { mutableStateOf<Set<LayoutComponent>>(emptySet()) }
    var isDirty by remember { mutableStateOf(false) }
    var snapToGrid by remember { mutableStateOf(prefs.getBoolean("layout_editor_snap_to_grid", true)) }
    var screenViewLocked by remember { mutableStateOf(prefs.getBoolean("screen_view_locked", false)) }
    var lastLoadedToken by remember { mutableStateOf<String?>(null) }

    var showMenuDialog by remember { mutableStateOf(false) }
    var showPropertiesDialog by remember { mutableStateOf(false) }
    var showBackgroundDialog by remember { mutableStateOf(false) }
    var showVisibilityDialog by remember { mutableStateOf(false) }
    var positionDialogState by remember { mutableStateOf<LayoutComponentPositionEditorState?>(null) }
    var showExitConfirm by remember { mutableStateOf(false) }

    val dpadStyle = remember { DpadStyle.read(prefs) }
    val buttonStyle = remember {
        ButtonThemeManager.init(context)
        StormOverlayButtonStyle.fromTheme(ButtonThemeManager.currentStyle)
    }

    BackHandler { controller.handleBackNavigation() }

    LaunchedEffect(layoutState) {
        val st = layoutState ?: return@LaunchedEffect
        val token = "${st.layoutResetToken}|${st.orientation}|${st.systemOrientation}"
        if (lastLoadedToken != token || components.isEmpty()) {
            val loaded = st.layout.mainScreenLayout.components.orEmpty()
            components.clear()
            components.addAll(loaded)
            undoStack.clear()
            selectedComponent = null
            isDirty = false
            lastLoadedToken = token
        }
    }

    fun pushUndo() {
        undoStack.add(components.toList())
        if (undoStack.size > 25) {
            undoStack.removeAt(0)
        }
    }

    fun performUndo() {
        if (undoStack.isNotEmpty()) {
            val prev = undoStack.removeAt(undoStack.lastIndex)
            components.clear()
            components.addAll(prev)
            isDirty = true
            viewModel.saveLayoutToCurrentConfiguration(components.toList(), null)
        }
    }

    fun commitToViewModel() {
        viewModel.saveLayoutToCurrentConfiguration(components.toList(), null)
    }

    controller.buildCurrentComponents = { if (components.isNotEmpty()) components.toList() else null }
    controller.isModifiedProvider = { isDirty || undoStack.isNotEmpty() || hasVmUnsaved }
    controller.resetModifiedAction = { isDirty = false }
    controller.handleBackAction = {
        when {
            liveTestMode -> liveTestMode = false
            showMenuDialog -> showMenuDialog = false
            showPropertiesDialog -> showPropertiesDialog = false
            showBackgroundDialog -> showBackgroundDialog = false
            showVisibilityDialog -> showVisibilityDialog = false
            positionDialogState != null -> positionDialogState = null
            selectedComponent != null -> selectedComponent = null
            isDirty || hasVmUnsaved -> showExitConfirm = true
            else -> onExit()
        }
    }
    controller.handleKeyDownAction = { event ->
        val selectedIdx = components.indexOfFirst { it.component == selectedComponent }
        val step = if (snapToGrid) 8 else 2
        when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_R1 -> {
                if (components.isNotEmpty()) {
                    val nextIdx = (selectedIdx + 1) % components.size
                    selectedComponent = components[nextIdx].component
                    true
                } else false
            }
            KeyEvent.KEYCODE_BUTTON_L1 -> {
                if (components.isNotEmpty()) {
                    val prevIdx = if (selectedIdx <= 0) components.lastIndex else selectedIdx - 1
                    selectedComponent = components[prevIdx].component
                    true
                } else false
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (selectedIdx >= 0 && !components[selectedIdx].locked) {
                    val cur = components[selectedIdx]
                    val dx = when (event.keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> -step
                        KeyEvent.KEYCODE_DPAD_RIGHT -> step
                        else -> 0
                    }
                    val dy = when (event.keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP -> -step
                        KeyEvent.KEYCODE_DPAD_DOWN -> step
                        else -> 0
                    }
                    pushUndo()
                    components[selectedIdx] = cur.copy(
                        rect = Rect((cur.rect.x + dx).coerceAtLeast(0), (cur.rect.y + dy).coerceAtLeast(0), cur.rect.width, cur.rect.height)
                    )
                    isDirty = true
                    commitToViewModel()
                    true
                } else false
            }
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU -> {
                showMenuDialog = true
                true
            }
            else -> false
        }
    }

    val handleMenuOption: (MenuOption) -> Unit = { option ->
        when (option) {
            MenuOption.UNDO -> performUndo()
            MenuOption.MULTI_SELECT -> {
                multiSelectMode = !multiSelectMode
                Toast.makeText(context, R.string.action_layout_multiselect, Toast.LENGTH_SHORT).show()
            }
            MenuOption.LIVE_TEST -> {
                selectedComponent = null
                liveTestMode = true
            }
            MenuOption.PROPERTIES -> showPropertiesDialog = true
            MenuOption.BACKGROUNDS -> showBackgroundDialog = true
            MenuOption.REVERT -> {
                viewModel.revertLayoutChanges()
                lastLoadedToken = null
                isDirty = false
            }
            MenuOption.RESET -> {
                viewModel.resetLayout()
                lastLoadedToken = null
                isDirty = true
            }
            MenuOption.SAVE_AS_NEW -> {
                commitToViewModel()
                onSaveAsNewAndExit()
            }
            MenuOption.SAVE_AND_EXIT -> {
                commitToViewModel()
                onSaveAndExit()
            }
            MenuOption.EXIT_WITHOUT_SAVING -> onExit()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0E17)),
    ) {
        val canvasW = constraints.maxWidth.coerceAtLeast(1)
        val canvasH = constraints.maxHeight.coerceAtLeast(1)
        val gridPx = with(density) { 8.dp.toPx() }.coerceAtLeast(4f)

        // Background snap grid & center crosshairs
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { selectedComponent = null }
                },
        ) {
            if (snapToGrid) {
                val step = (gridPx * 2f).coerceAtLeast(16f)
                var x = step
                while (x < size.width) {
                    drawLine(Color.White.copy(alpha = 0.045f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    x += step
                }
                var y = step
                while (y < size.height) {
                    drawLine(Color.White.copy(alpha = 0.045f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    y += step
                }
            }
            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
            drawLine(colors.green.copy(alpha = 0.16f), Offset(size.width * 0.5f, 0f), Offset(size.width * 0.5f, size.height), strokeWidth = 1.2f, pathEffect = dash)
            drawLine(colors.green.copy(alpha = 0.16f), Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), strokeWidth = 1.2f, pathEffect = dash)
        }

        // Draggable components rendered with Compose 3D overlay visuals
        components.forEachIndexed { idx, item ->
            val r = item.rect
            val isSelected = selectedComponent == item.component
            val isScreen = item.component.isScreen()
            val canDrag = !liveTestMode && !item.locked && !(isScreen && screenViewLocked)
            val label = stringResource(getLayoutComponentName(item.component))

            Box(
                modifier = Modifier
                    .offset { IntOffset(r.x, r.y) }
                    .size(with(density) { r.width.toDp() }, with(density) { r.height.toDp() })
                    .alpha(item.alpha.coerceIn(0.25f, 1.0f))
                    .clip(RoundedCornerShape(if (isScreen) 4.dp else 10.dp))
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = when {
                            isSelected -> colors.green
                            item.locked -> Color(0xFFF59E0B).copy(alpha = 0.65f)
                            isScreen -> Color(0xFF38BDF8).copy(alpha = 0.55f)
                            else -> Color.White.copy(alpha = 0.25f)
                        },
                        shape = RoundedCornerShape(if (isScreen) 4.dp else 10.dp),
                    )
                    .background(if (isScreen) Color(0x44102038) else Color.Transparent)
                    .pointerInput(item.component, canDrag, liveTestMode, snapToGrid, canvasW, canvasH) {
                        if (liveTestMode) {
                            detectTapGestures(
                                onPress = {
                                    liveTestPressed = liveTestPressed + item.component
                                    tryAwaitRelease()
                                    liveTestPressed = liveTestPressed - item.component
                                }
                            )
                        } else {
                            detectTapGestures { selectedComponent = item.component }
                        }
                    }
                    .pointerInput(item.component, canDrag, snapToGrid, canvasW, canvasH) {
                        if (!canDrag) return@pointerInput
                        detectDragGestures(
                            onDragStart = {
                                selectedComponent = item.component
                                pushUndo()
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val currentIdx = components.indexOfFirst { it.component == item.component }
                                if (currentIdx < 0) return@detectDragGestures
                                val cur = components[currentIdx]
                                val rawX = (cur.rect.x + dragAmount.x).roundToInt()
                                val rawY = (cur.rect.y + dragAmount.y).roundToInt()
                                val nx = rawX.coerceIn(0, (canvasW - cur.rect.width).coerceAtLeast(0))
                                val ny = rawY.coerceIn(0, (canvasH - cur.rect.height).coerceAtLeast(0))
                                components[currentIdx] = cur.copy(rect = Rect(nx, ny, cur.rect.width, cur.rect.height))
                                isDirty = true
                            },
                            onDragEnd = {
                                if (snapToGrid) {
                                    val currentIdx = components.indexOfFirst { it.component == item.component }
                                    if (currentIdx >= 0) {
                                        val cur = components[currentIdx]
                                        val step = gridPx.roundToInt().coerceAtLeast(4)
                                        val sx = ((cur.rect.x + step / 2) / step) * step
                                        val sy = ((cur.rect.y + step / 2) / step) * step
                                        components[currentIdx] = cur.copy(
                                            rect = Rect(
                                                sx.coerceIn(0, (canvasW - cur.rect.width).coerceAtLeast(0)),
                                                sy.coerceIn(0, (canvasH - cur.rect.height).coerceAtLeast(0)),
                                                cur.rect.width,
                                                cur.rect.height,
                                            )
                                        )
                                    }
                                }
                                commitToViewModel()
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                when (item.component) {
                    LayoutComponent.DPAD -> {
                        Modern3DDpad(
                            center = Offset(r.width * 0.5f, r.height * 0.5f),
                            radius = min(r.width, r.height) * 0.44f,
                            style = buttonStyle,
                            pressedInputs = if (item.component in liveTestPressed) setOf(Input.UP) else emptySet(),
                            dpadStyle = dpadStyle,
                        )
                    }
                    LayoutComponent.BUTTONS -> {
                        val sz = min(r.width, r.height).toFloat()
                        val bRad = sz * 0.17f * pendingInnerScale.coerceIn(0.6f, 1.4f)
                        val off = sz * 0.28f * pendingSpread.coerceIn(0.6f, 1.6f)
                        val cx = r.width * 0.5f
                        val cy = r.height * 0.5f
                        listOf(
                            Triple(Input.X, "X", Offset(cx, cy - off)),
                            Triple(Input.Y, "Y", Offset(cx - off, cy)),
                            Triple(Input.B, "B", Offset(cx, cy + off)),
                            Triple(Input.A, "A", Offset(cx + off, cy)),
                        ).forEach { (inp, lbl, pos) ->
                            val (tc, bc) = buttonStyle.faceColors(inp)
                            ConcaveCircleButton(
                                label = lbl,
                                center = pos,
                                radius = bRad,
                                topColor = tc,
                                bottomColor = bc,
                                borderGlow = buttonStyle.glow,
                                textColor = buttonStyle.labelColor,
                                pressed = item.component in liveTestPressed,
                            )
                        }
                    }
                    LayoutComponent.BUTTON_L, LayoutComponent.BUTTON_R -> {
                        ShoulderButton(
                            label = if (item.component == LayoutComponent.BUTTON_L) "L" else "R",
                            isLeft = item.component == LayoutComponent.BUTTON_L,
                            center = Offset(r.width * 0.5f, r.height * 0.5f),
                            widthPx = r.width.toFloat(),
                            heightPx = r.height.toFloat(),
                            topColor = buttonStyle.shoulderTop,
                            bottomColor = buttonStyle.shoulderBottom,
                            borderGlow = buttonStyle.glow,
                            textColor = buttonStyle.labelColor,
                            pressed = item.component in liveTestPressed,
                        )
                    }
                    LayoutComponent.BUTTON_SELECT, LayoutComponent.BUTTON_START -> {
                        PillButton(
                            label = if (item.component == LayoutComponent.BUTTON_SELECT) "SELECT" else "START",
                            center = Offset(r.width * 0.5f, r.height * 0.5f),
                            widthPx = r.width.toFloat(),
                            heightPx = r.height.toFloat(),
                            bgColor = buttonStyle.pillBg,
                            borderColor = buttonStyle.dpadBorder,
                            glowColor = buttonStyle.glow,
                            textColor = buttonStyle.labelColor,
                            pressed = item.component in liveTestPressed,
                        )
                    }
                    else -> {
                        Text(
                            text = if (isScreen) label else label.take(6),
                            color = Color.White,
                            fontFamily = SpaceGrotesk,
                            fontSize = if (isScreen) 12.sp else 9.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(4.dp),
                        )
                    }
                }
            }
        }

        // Top toolbar (compact floating pill bar)
        if (!liveTestMode) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface.copy(alpha = 0.90f))
                    .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EditorIconChip(
                    icon = Icons.Filled.Undo,
                    contentDescription = stringResource(R.string.action_layout_undo),
                    enabled = undoStack.isNotEmpty(),
                    onClick = { performUndo() },
                )
                EditorIconChip(
                    icon = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.components_visibility_title),
                    onClick = { showVisibilityDialog = true },
                )
                EditorIconChip(
                    icon = if (screenViewLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                    contentDescription = stringResource(R.string.input_lock_screen_view),
                    active = screenViewLocked,
                    onClick = {
                        screenViewLocked = !screenViewLocked
                        prefs.edit().putBoolean("screen_view_locked", screenViewLocked).apply()
                    },
                )
                StormHintTrigger(
                    title = stringResource(R.string.hint_layout_editor_title),
                    message = stringResource(R.string.hint_layout_editor_message),
                    tint = colors.text2,
                )
                EditorIconChip(
                    icon = Icons.Filled.Menu,
                    contentDescription = stringResource(R.string.menu),
                    onClick = { showMenuDialog = true },
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface.copy(alpha = 0.92f))
                    .border(1.dp, colors.green, RoundedCornerShape(12.dp))
                    .clickable { liveTestMode = false }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (liveTestPressed.isEmpty()) {
                        stringResource(R.string.live_test_status_idle)
                    } else {
                        liveTestPressed.joinToString(" + ") { it.name }
                    },
                    color = colors.green,
                    fontFamily = SpaceGrotesk,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
                Icon(Icons.Filled.Close, contentDescription = null, tint = colors.text, modifier = Modifier.size(16.dp))
            }
        }

        // Bottom inspector panel when a component is selected
        val activeComp = selectedComponent?.let { sel -> components.firstOrNull { it.component == sel } }
        if (activeComp == null && !liveTestMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                UnifiedBackButton(onClick = { controller.handleBackNavigation() })
            }
        }
        if (activeComp != null && !liveTestMode) {
            val compName = stringResource(getLayoutComponentName(activeComp.component))
            var sliderSize by remember(activeComp.component, activeComp.rect.width) {
                mutableFloatStateOf(activeComp.rect.width.toFloat())
            }
            var sliderAlpha by remember(activeComp.component, activeComp.alpha) {
                mutableFloatStateOf(activeComp.alpha * 100f)
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(10.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface.copy(alpha = 0.94f))
                    .border(1.dp, colors.line, RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = compName,
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${activeComp.rect.x}, ${activeComp.rect.y} (${activeComp.rect.width}x${activeComp.rect.height})",
                        color = colors.text2,
                        fontFamily = WatermelonMono,
                        fontSize = 11.sp,
                        modifier = Modifier.clickable {
                            positionDialogState = LayoutComponentPositionEditorState(
                                component = activeComp.component,
                                x = activeComp.rect.x,
                                y = activeComp.rect.y,
                                maxX = (canvasW - activeComp.rect.width).coerceAtLeast(0),
                                maxY = (canvasH - activeComp.rect.height).coerceAtLeast(0),
                            )
                        },
                    )
                    EditorIconChip(
                        icon = if (activeComp.locked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                        contentDescription = null,
                        active = activeComp.locked,
                        onClick = {
                            val i = components.indexOfFirst { it.component == activeComp.component }
                            if (i >= 0) {
                                pushUndo()
                                components[i] = activeComp.copy(locked = !activeComp.locked)
                                isDirty = true
                                commitToViewModel()
                            }
                        },
                    )
                    if (!activeComp.component.isScreen()) {
                        EditorIconChip(
                            icon = Icons.Filled.Delete,
                            contentDescription = null,
                            onClick = {
                                pushUndo()
                                components.removeAll { it.component == activeComp.component }
                                selectedComponent = null
                                isDirty = true
                                commitToViewModel()
                            },
                        )
                    }
                    EditorIconChip(
                        icon = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.close),
                        onClick = { selectedComponent = null },
                    )
                }

                // Size slider (preserves aspect ratio for DS screens)
                val minSz = if (activeComp.component.isScreen()) 120f else 48f
                val maxSz = canvasW.toFloat().coerceAtLeast(minSz + 10f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.properties), color = colors.text2, fontFamily = Manrope, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(min = 52.dp, max = 160.dp))
                    Slider(
                        value = sliderSize.coerceIn(minSz, maxSz),
                        onValueChange = { nextW ->
                            sliderSize = nextW
                            val i = components.indexOfFirst { it.component == activeComp.component }
                            if (i >= 0) {
                                val cur = components[i]
                                val nw = nextW.roundToInt().coerceIn(minSz.roundToInt(), canvasW)
                                val ratio = if (cur.rect.width > 0) cur.rect.height.toFloat() / cur.rect.width.toFloat() else 1f
                                val nh = if (cur.component.isScreen()) {
                                    (nw * (cur.screenAspectRatio?.ratio?.let { 1f / it } ?: ratio)).roundToInt().coerceIn(80, canvasH)
                                } else {
                                    (nw * ratio).roundToInt().coerceIn(36, canvasH)
                                }
                                components[i] = cur.copy(
                                    rect = Rect(
                                        cur.rect.x.coerceIn(0, (canvasW - nw).coerceAtLeast(0)),
                                        cur.rect.y.coerceIn(0, (canvasH - nh).coerceAtLeast(0)),
                                        nw,
                                        nh,
                                    )
                                )
                                isDirty = true
                            }
                        },
                        onValueChangeFinished = { commitToViewModel() },
                        valueRange = minSz..maxSz,
                        colors = SliderDefaults.colors(thumbColor = colors.green, activeTrackColor = colors.green),
                        modifier = Modifier.weight(1f),
                    )
                }

                // Opacity slider
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${sliderAlpha.roundToInt()}%", color = colors.text2, fontFamily = WatermelonMono, fontSize = 11.sp, maxLines = 1, modifier = Modifier.widthIn(min = 52.dp, max = 160.dp))
                    Slider(
                        value = sliderAlpha.coerceIn(25f, 100f),
                        onValueChange = { nextA ->
                            sliderAlpha = nextA
                            val i = components.indexOfFirst { it.component == activeComp.component }
                            if (i >= 0) {
                                components[i] = components[i].copy(alpha = nextA / 100f)
                                isDirty = true
                            }
                        },
                        onValueChangeFinished = { commitToViewModel() },
                        valueRange = 25f..100f,
                        colors = SliderDefaults.colors(thumbColor = colors.green, activeTrackColor = colors.green),
                        modifier = Modifier.weight(1f),
                    )
                }

                // Spread / Inner scale for ABXY diamond cluster
                if (activeComp.component == LayoutComponent.BUTTONS) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Spread ${(pendingSpread * 100).roundToInt()}%", color = colors.text2, fontFamily = WatermelonMono, fontSize = 10.sp)
                            Slider(
                                value = pendingSpread,
                                onValueChange = { viewModel.setPendingButtonSpread(it) },
                                valueRange = 0.6f..1.6f,
                                colors = SliderDefaults.colors(thumbColor = colors.green, activeTrackColor = colors.green),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Scale ${(pendingInnerScale * 100).roundToInt()}%", color = colors.text2, fontFamily = WatermelonMono, fontSize = 10.sp)
                            Slider(
                                value = pendingInnerScale,
                                onValueChange = { viewModel.setPendingButtonInnerScale(it) },
                                valueRange = 0.6f..1.4f,
                                colors = SliderDefaults.colors(thumbColor = colors.green, activeTrackColor = colors.green),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showMenuDialog) {
        LayoutEditorMenuDialog(
            snapToGrid = snapToGrid,
            canUndo = undoStack.isNotEmpty(),
            canSaveAsNew = viewModel.canSaveLayoutAsNew(),
            onToggleSnapToGrid = { enabled ->
                snapToGrid = enabled
                prefs.edit().putBoolean("layout_editor_snap_to_grid", enabled).apply()
            },
            onDismiss = { showMenuDialog = false },
            onOptionSelected = { opt ->
                showMenuDialog = false
                handleMenuOption(opt)
            },
        )
    }

    if (showPropertiesDialog && layoutConfig != null) {
        LayoutPropertiesDialog(
            layoutConfiguration = layoutConfig!!,
            onDismiss = { showPropertiesDialog = false },
            onSave = { name, orientation, useCustomOpacity, opacity ->
                viewModel.savePropertiesToCurrentConfiguration(name, orientation, useCustomOpacity, opacity)
                showPropertiesDialog = false
            },
        )
    }

    if (showBackgroundDialog && mainBgProps != null) {
        val props = mainBgProps!!
        LayoutBackgroundDialog(
            backgroundId = props.backgroundId,
            backgroundMode = props.backgroundMode,
            loadBackgroundName = { viewModel.getBackgroundName(it) },
            onOpenBackgroundPicker = { onOpenBackgroundPicker(LayoutTarget.MAIN_SCREEN, props.backgroundId) },
            onBackgroundModeUpdate = { viewModel.setBackgroundPropertiesBackgroundMode(LayoutTarget.MAIN_SCREEN, it) },
            onDismiss = {
                viewModel.resetBackgroundProperties(LayoutTarget.MAIN_SCREEN)
                showBackgroundDialog = false
            },
            onSave = {
                viewModel.saveBackgroundToCurrentConfiguration(LayoutTarget.MAIN_SCREEN)
                showBackgroundDialog = false
            },
        )
    }

    if (showVisibilityDialog) {
        LayoutComponentsVisibilityDialog(
            instantiatedComponents = components.map { it.component }.toSet(),
            onToggleComponent = { comp, enable ->
                pushUndo()
                if (enable) {
                    if (components.none { it.component == comp }) {
                        val sz = (120f * density.density).roundToInt()
                        val w = if (comp.isScreen()) (sz * 4 / 3) else if (comp == LayoutComponent.BUTTON_SELECT || comp == LayoutComponent.BUTTON_START) (56f * density.density).roundToInt() else (44f * density.density).roundToInt()
                        val h = if (comp.isScreen()) sz else if (comp == LayoutComponent.BUTTON_SELECT || comp == LayoutComponent.BUTTON_START) (32f * density.density).roundToInt() else (44f * density.density).roundToInt()
                        components.add(PositionedLayoutComponent(Rect(40, 120, w, h), comp))
                    }
                } else {
                    components.removeAll { it.component == comp }
                }
                isDirty = true
                commitToViewModel()
            },
            onDismiss = { showVisibilityDialog = false },
        )
    }

    positionDialogState?.let { posState ->
        LayoutComponentPositionDialog(
            positionEditorState = posState,
            onDismiss = { positionDialogState = null },
            onSave = { x, y ->
                val i = components.indexOfFirst { it.component == posState.component }
                if (i >= 0) {
                    pushUndo()
                    val cur = components[i]
                    components[i] = cur.copy(rect = Rect(x, y, cur.rect.width, cur.rect.height))
                    isDirty = true
                    commitToViewModel()
                }
                positionDialogState = null
            },
        )
    }

    if (showExitConfirm) {
        me.magnum.melonds.ui.common.StormModalDialog(
            onDismissRequest = { showExitConfirm = false },
            title = {
                Text(
                    text = stringResource(R.string.exit_without_saving),
                    fontFamily = SpaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    color = colors.text,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.save_and_exit),
                    fontFamily = Manrope,
                    color = colors.text2,
                )
            },
            confirmButton = {
                Text(
                    text = stringResource(R.string.save_and_exit),
                    color = colors.green,
                    fontFamily = SpaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable {
                            showExitConfirm = false
                            commitToViewModel()
                            onSaveAndExit()
                        }
                        .padding(12.dp),
                )
            },
            dismissButton = {
                Text(
                    text = stringResource(R.string.exit_without_saving),
                    color = colors.red,
                    fontFamily = SpaceGrotesk,
                    modifier = Modifier
                        .clickable {
                            showExitConfirm = false
                            onExit()
                        }
                        .padding(12.dp),
                )
            },
        )
    }
}

@Composable
private fun EditorIconChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String?,
    enabled: Boolean = true,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = watermelon
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(if (active) colors.greenDim else colors.surface2)
            .border(1.dp, if (active) colors.green else colors.line, CircleShape)
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) colors.green else colors.text,
            modifier = Modifier.size(18.dp),
        )
    }
}
