package me.magnum.melonds.ui.layouteditor

import me.magnum.melonds.extensions.showImmersive

import android.content.Context
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.SeekBar
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isGone
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.get
import com.squareup.picasso.Callback
import com.squareup.picasso.Picasso
import me.magnum.melonds.R
import me.magnum.melonds.databinding.ViewLayoutEditorManagerBinding
import me.magnum.melonds.domain.model.Input
import me.magnum.melonds.domain.model.RuntimeBackground
import me.magnum.melonds.domain.model.layout.LayoutComponent
import me.magnum.melonds.domain.model.layout.RightStickMode
import me.magnum.melonds.domain.model.layout.ScreenAspectRatio
import me.magnum.melonds.domain.model.layout.VirtualButtonMode
import me.magnum.melonds.extensions.setBackgroundMode
import me.magnum.melonds.impl.dpToPixels
import me.magnum.melonds.ui.common.component.dialog.TextInputDialog
import me.magnum.melonds.ui.common.component.dialog.TextInputDialogState
import me.magnum.melonds.ui.layouteditor.LayoutEditorActivity.MenuOption
import me.magnum.melonds.ui.layouteditor.LayoutEditorManagerView.AspectRatioEnforcementPriority.HEIGHT
import me.magnum.melonds.ui.layouteditor.LayoutEditorManagerView.AspectRatioEnforcementPriority.WIDTH
import me.magnum.melonds.ui.layouteditor.model.LayoutComponentEditableProperty
import me.magnum.melonds.ui.layouteditor.model.LayoutComponentPositionEditorState
import me.magnum.melonds.ui.layouteditor.model.LayoutTarget
import me.magnum.melonds.ui.layouteditor.model.ScreenEditorState
import me.magnum.melonds.ui.layouteditor.ui.LayoutBackgroundDialog
import me.magnum.melonds.ui.layouteditor.ui.LayoutComponentPositionDialog
import me.magnum.melonds.ui.layouteditor.ui.LayoutComponentPropertyValueDialog
import me.magnum.melonds.ui.layouteditor.ui.LayoutPropertiesDialog
import me.magnum.melonds.ui.theme.MelonTheme
import me.magnum.melonds.utils.getLayoutComponentName
import java.util.UUID
import kotlin.math.min
import kotlin.math.roundToInt

private const val CONTROLS_SLIDE_ANIMATION_DURATION_MS = 100L

class LayoutEditorManagerView(
    private val layoutTarget: LayoutTarget,
    private val picasso: Picasso,
    initialEditorState: ScreenEditorState? = null,
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    interface LayoutEditorManagerListener {
        fun openBackgroundPicker(layoutTarget: LayoutTarget, selectedBackgroundId: UUID?)
        fun onStoreLayoutChanges()
        fun onSaveLayoutAndExit()
        fun onSaveLayoutAsNewAndExit()
        fun onExit()
        fun hasUnsavedChanges(): Boolean
    }

    private enum class AspectRatioEnforcementPriority {
        WIDTH, HEIGHT,
    }

    private val binding: ViewLayoutEditorManagerBinding
    private val viewModel: LayoutEditorViewModel by lazy {
        val owner = findViewTreeViewModelStoreOwner() ?: error("No view-model store owner found")
        ViewModelProvider(owner).get<LayoutEditorViewModel>()
    }

    var listener: LayoutEditorManagerListener? = null
    private var areBottomControlsShown = true
    private var areScalingControlsShown = true
    private var selectedViewMinSize = 0
    private var currentWidthScale = 0f
    private var currentHeightScale = 0f
    private var selectedViewIsScreen = false
    private var selectedViewSupportsAspectRatio = false
    private var selectedAspectRatio = ScreenAspectRatio.RATIO_4_3
    private var updatingAspectSpinner = false
    private var updatingScalingControls = false

    private var showLayoutPropertiesDialog by mutableStateOf(initialEditorState?.isPropertiesDialogShown ?: false)
    private var showBackgroundPropertiesDialog by mutableStateOf(initialEditorState?.isBackgroundPropertiesDialogShown ?: false)
    private var showMenuDialog by mutableStateOf(false)
    private var showComponentsVisibilityDialog by mutableStateOf(false)
    private var instantiatedComponentsState by mutableStateOf(setOf<LayoutComponent>())
    private var shownEditablePropertyDialog by mutableStateOf<LayoutComponentEditableProperty?>(null)
    private var shownPositionDialog by mutableStateOf<LayoutComponentPositionEditorState?>(null)
    private var pendingEditTargetComponent: LayoutComponent? = null
    private var editableDialogTargetComponent: LayoutComponent? = null
    private var positionDialogTargetComponent: LayoutComponent? = null
    private val nameInputDialogState = TextInputDialogState()

    private var previewSkinEnabled by mutableStateOf(false)
    private var previewSkinTheme by mutableStateOf(me.magnum.melonds.ui.emulator.skin.ConsoleSkinTheme.AURORA_AUTO_THEME)
    private var previewHingeGapPx by mutableStateOf(0)
    private var previewHasCustomBackground by mutableStateOf(false)
    private var previewTopRect by mutableStateOf<me.magnum.melonds.domain.model.Rect?>(null)
    private var previewBottomRect by mutableStateOf<me.magnum.melonds.domain.model.Rect?>(null)
    private var previewHybridTopRect by mutableStateOf<me.magnum.melonds.domain.model.Rect?>(null)
    private var previewHybridBottomRect by mutableStateOf<me.magnum.melonds.domain.model.Rect?>(null)
    private var previewSurfaceSize by mutableStateOf(0 to 0)

    val layoutEditorView get() = binding.viewLayoutEditor
    val imageBackground get() = binding.imageBackground

    init {
        val layoutInflater = LayoutInflater.from(context)
        isFocusable = false
        isFocusableInTouchMode = false
        binding = ViewLayoutEditorManagerBinding.inflate(layoutInflater)
        val composeView = ComposeView(context).apply {
            setContent {
                MelonTheme {
                    if (showLayoutPropertiesDialog) {
                        val layoutConfiguration by viewModel.currentLayoutConfiguration.collectAsStateWithLifecycle()
                        val currentConfiguration = layoutConfiguration

                        if (currentConfiguration != null) {
                            LayoutPropertiesDialog(
                                layoutConfiguration = currentConfiguration,
                                onDismiss = { showLayoutPropertiesDialog = false },
                                onSave = { name, orientation, useCustomOpacity, opacity ->
                                    viewModel.savePropertiesToCurrentConfiguration(name, orientation, useCustomOpacity, opacity)
                                    showLayoutPropertiesDialog = false
                                }
                            )
                        }
                    }

                    if (showBackgroundPropertiesDialog) {
                        val backgroundProperties by when (layoutTarget) {
                            LayoutTarget.MAIN_SCREEN -> viewModel.mainScreenBackgroundProperties.collectAsStateWithLifecycle()
                            LayoutTarget.SECONDARY_SCREEN -> viewModel.secondaryScreenBackgroundProperties.collectAsStateWithLifecycle()
                        }
                        val currentBackgroundProperties = backgroundProperties

                        if (currentBackgroundProperties != null) {
                            LayoutBackgroundDialog(
                                backgroundId = currentBackgroundProperties.backgroundId,
                                backgroundMode = currentBackgroundProperties.backgroundMode,
                                loadBackgroundName = { backgroundId -> viewModel.getBackgroundName(backgroundId) },
                                onOpenBackgroundPicker = { listener?.openBackgroundPicker(layoutTarget, currentBackgroundProperties.backgroundId) },
                                onBackgroundModeUpdate = { viewModel.setBackgroundPropertiesBackgroundMode(layoutTarget, it) },
                                onDismiss = {
                                    viewModel.resetBackgroundProperties(layoutTarget)
                                    showBackgroundPropertiesDialog = false
                                },
                                onSave = {
                                    viewModel.saveBackgroundToCurrentConfiguration(layoutTarget)
                                    showBackgroundPropertiesDialog = false
                                }
                            )
                        }
                    }

                    val currentlyShownEditablePropertyDialog = shownEditablePropertyDialog
                    LayoutComponentPropertyValueDialog(
                        editableProperty = currentlyShownEditablePropertyDialog,
                        initialValue = when (currentlyShownEditablePropertyDialog) {
                            LayoutComponentEditableProperty.SIZE -> binding.seekBarSize.progress + selectedViewMinSize
                            LayoutComponentEditableProperty.WIDTH -> binding.seekBarWidth.progress + selectedViewMinSize
                            LayoutComponentEditableProperty.HEIGHT -> binding.seekBarHeight.progress + selectedViewMinSize
                            null -> 0
                        },
                        minValue = selectedViewMinSize,
                        maxValue = when (currentlyShownEditablePropertyDialog) {
                            LayoutComponentEditableProperty.SIZE -> binding.seekBarSize.max + selectedViewMinSize
                            LayoutComponentEditableProperty.WIDTH -> binding.seekBarWidth.max + selectedViewMinSize
                            LayoutComponentEditableProperty.HEIGHT -> binding.seekBarHeight.max + selectedViewMinSize
                            null -> selectedViewMinSize
                        },
                        onValueChanged = {
                            applyEditablePropertyDialogValue(currentlyShownEditablePropertyDialog, it)
                            shownEditablePropertyDialog = null
                            editableDialogTargetComponent = null
                        },
                        onCancel = {
                            shownEditablePropertyDialog = null
                            editableDialogTargetComponent = null
                        },
                    )

                    LayoutComponentPositionDialog(
                        positionEditorState = shownPositionDialog,
                        onDismiss = {
                            shownPositionDialog = null
                            positionDialogTargetComponent = null
                        },
                        onSave = { x, y ->
                            val targetComponent = positionDialogTargetComponent ?: shownPositionDialog?.component
                            binding.viewLayoutEditor.pushUndoSnapshot()
                            if (targetComponent != null && binding.viewLayoutEditor.setComponentPosition(targetComponent, x, y)) {
                                listener?.onStoreLayoutChanges()
                                finishAppliedComponentEdit(targetComponent)
                            }
                            shownPositionDialog = null
                            positionDialogTargetComponent = null
                        }
                    )

                    TextInputDialog(
                        title = stringResource(R.string.layout_name),
                        dialogState = nameInputDialogState,
                    )

                    if (showMenuDialog) {
                        me.magnum.melonds.ui.layouteditor.ui.LayoutEditorMenuDialog(
                            snapToGrid = binding.viewLayoutEditor.snapToGridEnabled,
                            canUndo = binding.viewLayoutEditor.canUndo(),
                            canSaveAsNew = viewModel.canSaveLayoutAsNew(),
                            onToggleSnapToGrid = { enabled ->
                                binding.viewLayoutEditor.snapToGridEnabled = enabled
                                androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
                                    .edit()
                                    .putBoolean("layout_editor_snap_to_grid", enabled)
                                    .apply()
                            },
                            onDismiss = { showMenuDialog = false },
                            onOptionSelected = { option ->
                                showMenuDialog = false
                                onMenuOptionSelected(option)
                            }
                        )
                    }

                    if (showComponentsVisibilityDialog) {
                        me.magnum.melonds.ui.layouteditor.ui.LayoutComponentsVisibilityDialog(
                            instantiatedComponents = instantiatedComponentsState,
                            onToggleComponent = { component, enable ->
                                if (enable) {
                                    binding.viewLayoutEditor.addLayoutComponent(component)
                                } else {
                                    binding.viewLayoutEditor.removeLayoutComponent(component)
                                }
                                instantiatedComponentsState = binding.viewLayoutEditor.getInstantiatedComponents().toSet()
                                listener?.onStoreLayoutChanges()
                            },
                            onDismiss = {
                                showComponentsVisibilityDialog = false
                                listener?.onStoreLayoutChanges()
                            }
                        )
                    }
                }
            }
        }
        addView(binding.root, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(composeView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        if (layoutTarget == LayoutTarget.MAIN_SCREEN) {
            reloadVisualPreviewSettings()
            binding.layoutConsoleSkinPreview.setContent {
                if (previewSkinEnabled && !previewHasCustomBackground) {
                    val (surfW, surfH) = previewSurfaceSize
                    me.magnum.melonds.ui.emulator.skin.ConsoleSkinFullFrame(
                        skinTheme = previewSkinTheme,
                        topScreenRect = previewTopRect,
                        bottomScreenRect = previewBottomRect,
                        hybridTopScreenRect = previewHybridTopRect,
                        hybridBottomScreenRect = previewHybridBottomRect,
                        surfaceWidth = surfW,
                        surfaceHeight = surfH,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            binding.viewLayoutEditor.setOnLayoutChangedListener { components, w, h ->
                updatePreviewScreenRects(components, w, h)
            }
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, windowInsets ->
            val ignoreCutout = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean("system_ignore_display_cutout_in_layouts", false)
            val cutoutInsets = if (ignoreCutout) androidx.core.graphics.Insets.NONE else windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout())
            val topPadding = cutoutInsets.top
            val bottomPadding = cutoutInsets.bottom
            val leftPadding = cutoutInsets.left
            val rightPadding = cutoutInsets.right

            binding.layoutScalingContainer.setPadding(
                leftPadding,
                0,
                rightPadding,
                bottomPadding,
            )
            (binding.layoutControls.layoutParams as? MarginLayoutParams)?.let { lp ->
                lp.topMargin = topPadding + context.dpToPixels(4f).toInt()
                binding.layoutControls.layoutParams = lp
            }

            binding.viewLayoutEditor.safeAreaInsets = android.graphics.Rect(leftPadding, topPadding, rightPadding, bottomPadding)

            WindowInsetsCompat.CONSUMED
        }

        binding.buttonUndo.setOnClickListener {
            if (binding.viewLayoutEditor.canUndo()) {
                binding.viewLayoutEditor.undo()
                instantiatedComponentsState = binding.viewLayoutEditor.getInstantiatedComponents().toSet()
                listener?.onStoreLayoutChanges()
            }
        }
        binding.viewLayoutEditor.setOnUndoAvailabilityChangedListener { canUndo ->
            binding.buttonUndo.isEnabled = canUndo
            binding.buttonUndo.alpha = if (canUndo) 1.0f else 0.45f
        }
        binding.viewLayoutEditor.setOnLayoutInstantiatedListener {
            instantiatedComponentsState = binding.viewLayoutEditor.getInstantiatedComponents().toSet()
        }
        binding.viewLayoutEditor.setOnButtonClusterAppearanceRestoredListener { spread, innerScale ->
            viewModel.setPendingButtonSpread(spread)
            viewModel.setPendingButtonInnerScale(innerScale)
        }
        val snapPref = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean("layout_editor_snap_to_grid", true)
        binding.viewLayoutEditor.snapToGridEnabled = snapPref

        binding.buttonAddButton.setOnClickListener {
            openButtonsMenu()
        }
        binding.buttonMenu.setOnClickListener {
            openMenu()
        }
        val prefsForLock = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        fun refreshScreenViewLockUi() {
            val locked = prefsForLock.getBoolean("screen_view_locked", false)
            binding.viewLayoutEditor.isScreenViewLocked = locked
            binding.buttonScreenViewLock.setColorFilter(
                if (locked) android.graphics.Color.parseColor("#00E5FF") else android.graphics.Color.parseColor("#94A3B8")
            )
            binding.buttonScreenViewLock.alpha = if (locked) 1.0f else 0.72f
        }
        refreshScreenViewLockUi()
        binding.buttonScreenViewLock.setOnClickListener {
            val next = !prefsForLock.getBoolean("screen_view_locked", false)
            prefsForLock.edit().putBoolean("screen_view_locked", next).apply()
            refreshScreenViewLockUi()
            Toast.makeText(
                context,
                if (next) R.string.screen_view_locked_toast else R.string.screen_view_unlocked_toast,
                Toast.LENGTH_SHORT
            ).show()
        }
        binding.buttonDeleteButton.setOnClickListener {
            binding.viewLayoutEditor.deleteSelectedView()
        }
        binding.buttonToggleVisibility.setOnClickListener {
            openButtonsMenu()
        }
        binding.buttonEditPosition.captureEditTargetOnTouchDown()
        binding.buttonEditPosition.setOnClickListener {
            openSelectedViewPositionDialog()
        }
        binding.buttonInputMode.captureEditTargetOnTouchDown()
        binding.buttonInputMode.setOnClickListener {
            val comp = pendingEditTargetComponent ?: binding.viewLayoutEditor.getSelectedComponent()
            if (comp?.supportsRightStickMode() == true) {
                openRightStickModeDialog()
            } else {
                openButtonModeDialog()
            }
        }
        binding.buttonCenterHorizontal.setOnClickListener {
            binding.viewLayoutEditor.centerSelectedViewHorizontally()
        }
        binding.buttonCenterVertical.setOnClickListener {
            binding.viewLayoutEditor.centerSelectedViewVertically()
        }
        binding.seekBarSpread.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                val percent = progress + 60
                binding.textSpread.text = "$percent%"
                if (fromUser) {
                    val comp = binding.viewLayoutEditor.getSelectedComponent()
                    if (comp == LayoutComponent.BUTTONS) {
                        val spread = percent / 100f
                        binding.viewLayoutEditor.applyButtonClusterAppearance(
                            spread = spread,
                            innerScale = binding.viewLayoutEditor.currentButtonInnerScale,
                        )
                        viewModel.setPendingButtonSpread(spread)
                        listener?.onStoreLayoutChanges()
                    }
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {
                binding.viewLayoutEditor.pushUndoSnapshot()
            }
            override fun onStopTrackingTouch(seekBar: SeekBar) {}
        })
        binding.seekBarButtonScale.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                val percent = progress + 60
                binding.textButtonScale.text = "$percent%"
                if (fromUser) {
                    val comp = binding.viewLayoutEditor.getSelectedComponent()
                    if (comp == LayoutComponent.BUTTONS) {
                        val scale = percent / 100f
                        binding.viewLayoutEditor.applyButtonClusterAppearance(
                            spread = binding.viewLayoutEditor.currentButtonSpread,
                            innerScale = scale,
                        )
                        viewModel.setPendingButtonInnerScale(scale)
                        listener?.onStoreLayoutChanges()
                    }
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {
                binding.viewLayoutEditor.pushUndoSnapshot()
            }
            override fun onStopTrackingTouch(seekBar: SeekBar) {}
        })

        binding.viewLayoutEditor.setLayoutComponentViewBuilderFactory(EditorLayoutComponentViewBuilderFactory())
        binding.viewLayoutEditor.setOnClickListener {
            if (areBottomControlsShown)
                hideBottomControls()
            else
                showBottomControls()
        }
        binding.viewLayoutEditor.setOnViewSelectedListener { view, widthScale, heightScale, maxWidth, maxHeight, minSize ->
            hideBottomControls()
            // Force the scaling controls to restart so the new view always
            // receives fresh listeners even if they were already visible.
            hideScalingControls(false)
            selectedViewIsScreen = view.component.isScreen()
            selectedViewSupportsAspectRatio = view.component.supportsAspectRatioSelection()
            binding.buttonInputMode.isVisible = view.component.supportsButtonMode() || view.component.supportsRightStickMode()
            binding.buttonInputMode.text = if (view.component.supportsRightStickMode()) {
                resources.getString(R.string.right_stick_mode_value, rightStickModeLabel(view.rightStickMode))
            } else {
                resources.getString(R.string.button_mode_value, buttonModeLabel(view.buttonMode))
            }
            selectedAspectRatio = if (selectedViewSupportsAspectRatio) {
                view.screenAspectRatio ?: ScreenAspectRatio.fromRect(view.getRect())
            } else {
                ScreenAspectRatio.UNRESTRICTED
            }
            showScalingControls(
                widthScale,
                heightScale,
                maxWidth,
                maxHeight,
                minSize,
                selectedViewIsScreen,
                view.baseAlpha,
                view.onTop,
            )
        }
        binding.viewLayoutEditor.setOnViewDeselectedListener {
            hideScalingControls()
        }
        binding.viewLayoutEditor.setOnViewPositionEditRequestedListener {
            positionDialogTargetComponent = it.component
            shownPositionDialog = it
        }
        binding.layoutSizeLabels.setOnClickListener {
            openSelectedViewSizeDialog()
        }
        binding.layoutSizeLabels.captureEditTargetOnTouchDown()
        binding.seekBarSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                val maxDelta = seekBar.max.coerceAtLeast(1)
                val scale = progress / maxDelta.toFloat()
                val value = (maxDelta * scale + selectedViewMinSize).toInt()
                binding.textSize.text = value.toString()
                if (updatingScalingControls) {
                    return
                }
                binding.viewLayoutEditor.scaleSelectedView(scale)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {
                binding.viewLayoutEditor.pushUndoSnapshot()
            }

            override fun onStopTrackingTouch(seekBar: SeekBar) {
            }
        })

        binding.layoutWidthLabels.setOnClickListener {
            openSelectedViewPropertyDialog(LayoutComponentEditableProperty.WIDTH)
        }
        binding.layoutWidthLabels.captureEditTargetOnTouchDown()
        binding.seekBarWidth.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (selectedViewIsScreen && fromUser && selectedAspectRatio.ratio != null) {
                    enforceAspectRatio(selectedAspectRatio, WIDTH)
                } else {
                    val widthScale = progress / binding.seekBarWidth.max.toFloat()
                    currentWidthScale = widthScale
                    binding.textWidth.text = (binding.seekBarWidth.max * currentWidthScale + selectedViewMinSize).toInt().toString()
                }
                if (updatingScalingControls) {
                    return
                }
                binding.viewLayoutEditor.scaleSelectedView(currentWidthScale, currentHeightScale)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {
                binding.viewLayoutEditor.pushUndoSnapshot()
            }

            override fun onStopTrackingTouch(seekBar: SeekBar) {
            }
        })

        binding.layoutHeightLabels.setOnClickListener {
            openSelectedViewPropertyDialog(LayoutComponentEditableProperty.HEIGHT)
        }
        binding.layoutHeightLabels.captureEditTargetOnTouchDown()
        binding.seekBarHeight.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (selectedViewIsScreen && fromUser && selectedAspectRatio.ratio != null) {
                    enforceAspectRatio(selectedAspectRatio, HEIGHT)
                } else {
                    val heightScale = progress / binding.seekBarHeight.max.toFloat()
                    currentHeightScale = heightScale
                    binding.textHeight.text = (binding.seekBarHeight.max * currentHeightScale + selectedViewMinSize).toInt().toString()
                }
                if (updatingScalingControls) {
                    return
                }
                binding.viewLayoutEditor.scaleSelectedView(currentWidthScale, currentHeightScale)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {
                binding.viewLayoutEditor.pushUndoSnapshot()
            }

            override fun onStopTrackingTouch(seekBar: SeekBar) {
            }
        })

        binding.seekBarAlpha.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                val alpha = progress / 100f
                if (updatingScalingControls) {
                    return
                }
                binding.viewLayoutEditor.setSelectedViewAlpha(alpha)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {
                binding.viewLayoutEditor.pushUndoSnapshot()
            }
            override fun onStopTrackingTouch(seekBar: SeekBar) {}
        })

        val aspectOptions = listOf(
            resources.getString(R.string.aspect_ratio_4_3),
            resources.getString(R.string.aspect_ratio_16_9),
            resources.getString(R.string.aspect_ratio_unrestricted),
        )
        val aspectAdapter = ArrayAdapter(context, android.R.layout.simple_spinner_item, aspectOptions)
        aspectAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spinnerAspectRatio.adapter = aspectAdapter
        binding.spinnerAspectRatio.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>, view: View?, position: Int, id: Long) {
                if (!selectedViewSupportsAspectRatio || updatingAspectSpinner) return
                val mode = ScreenAspectRatio.entries[position]
                if (mode == selectedAspectRatio) return
                val editor = binding.viewLayoutEditor
                val component = editor.getSelectedComponent() ?: return
                val selected = editor.getLayoutComponentView(component) ?: return
                editor.pushUndoSnapshot()
                selected.screenAspectRatio = mode
                selectedAspectRatio = mode
                updatingScalingControls = true
                try {
                    enforceAspectRatio(selectedAspectRatio, WIDTH)
                } finally {
                    updatingScalingControls = false
                }
                editor.scaleSelectedView(currentWidthScale, currentHeightScale)
                binding.spinnerAspectRatio.post {
                    editor.selectComponent(component)
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        binding.checkboxAboveScreen.setOnCheckedChangeListener { _, isChecked ->
            if (updatingScalingControls) {
                return@setOnCheckedChangeListener
            }
            binding.viewLayoutEditor.setSelectedScreenOnTop(isChecked)
        }

        binding.checkboxLockComponent.setOnCheckedChangeListener { _, isChecked ->
            if (updatingScalingControls) {
                return@setOnCheckedChangeListener
            }
            binding.viewLayoutEditor.setSelectedViewLocked(isChecked)
        }

        binding.buttonHideControls.setOnClickListener {
            hideScalingControls()
        }

        hideScalingControls(false)
    }

    fun toggleMultiSelectMode(): Boolean {
        if (binding.viewLayoutEditor.isLiveTestMode) {
            stopLiveTestMode()
        }
        hideScalingControls()
        val enabled = !binding.viewLayoutEditor.isMultiSelectMode
        binding.viewLayoutEditor.setMultiSelectMode(enabled)
        val msg = if (enabled) {
            context.getString(R.string.action_layout_multiselect) + ": " + context.getString(R.string.action_layout_multiselect_summary)
        } else {
            context.getString(R.string.action_layout_multiselect) + ": " + context.getString(R.string.close)
        }
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return enabled
    }

    fun isMultiSelectMode(): Boolean = binding.viewLayoutEditor.isMultiSelectMode

    fun isLiveTestMode(): Boolean = binding.viewLayoutEditor.isLiveTestMode

    fun startLiveTestMode() {
        if (binding.viewLayoutEditor.isLiveTestMode) return
        hideScalingControls(false)
        hideBottomControls()
        binding.layoutControls.isVisible = false
        binding.layoutLiveTestBanner.isVisible = true
        binding.textLiveTestStatus.text = context.getString(R.string.live_test_status_idle)
        binding.buttonExitLiveTest.setOnClickListener {
            stopLiveTestMode()
        }
        binding.viewLayoutEditor.startLiveTest { pressedInputs ->
            if (pressedInputs.isEmpty()) {
                binding.textLiveTestStatus.text = context.getString(R.string.live_test_status_idle)
            } else {
                val inputNames = pressedInputs.joinToString(" + ") { getInputDisplayName(it) }
                binding.textLiveTestStatus.text = context.getString(R.string.live_test_status_pressed_format, inputNames)
            }
        }
    }

    fun stopLiveTestMode() {
        if (!binding.viewLayoutEditor.isLiveTestMode) return
        binding.viewLayoutEditor.stopLiveTest()
        binding.layoutLiveTestBanner.isVisible = false
        binding.layoutControls.isVisible = true
    }

    private fun getInputDisplayName(input: Input): String {
        return when (input) {
            Input.A -> "A"
            Input.B -> "B"
            Input.X -> "X"
            Input.Y -> "Y"
            Input.UP -> context.getString(R.string.input_up)
            Input.DOWN -> context.getString(R.string.input_down)
            Input.LEFT -> context.getString(R.string.input_left)
            Input.RIGHT -> context.getString(R.string.input_right)
            Input.L -> "L"
            Input.R -> "R"
            Input.START -> "START"
            Input.SELECT -> "SELECT"
            Input.FAST_FORWARD -> context.getString(R.string.input_fast_forward)
            Input.REWIND -> context.getString(R.string.rewind)
            Input.PAUSE -> context.getString(R.string.input_pause)
            Input.SLOW_MOTION -> context.getString(R.string.input_slow_motion)
            Input.FRAME_ADVANCE -> context.getString(R.string.input_frame_advance)
            Input.TAKE_SCREENSHOT -> context.getString(R.string.input_take_screenshot)
            Input.TOGGLE_HARDWARE_TURBO -> context.getString(R.string.input_toggle_hardware_turbo)
            Input.CYCLE_LAYOUT -> context.getString(R.string.input_cycle_layout)
            Input.EXIT_GAME -> context.getString(R.string.input_exit_game)
            Input.TOGGLE_POKEWALKER -> context.getString(R.string.pokewalker_input_toggle)
            Input.LOCK_SCREEN_VIEW -> context.getString(R.string.input_lock_screen_view)
            else -> input.name
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        return if (handleControllerKeyDown(event)) {
            true
        } else {
            super.onKeyDown(keyCode, event)
        }
    }

    fun handleControllerKeyDown(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) {
            return false
        }
        if (isEditDialogShown()) {
            return false
        }

        val editor = binding.viewLayoutEditor
        when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_R1 -> return editor.cycleSelectedComponent(true)
            KeyEvent.KEYCODE_BUTTON_L1 -> return editor.cycleSelectedComponent(false)
            KeyEvent.KEYCODE_BUTTON_R2 -> {
                adjustSelectedComponentSize(increase = true)
                return true
            }
            KeyEvent.KEYCODE_BUTTON_L2 -> {
                adjustSelectedComponentSize(increase = false)
                return true
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (editor.hasSelectedComponent()) {
                    editor.handleKeyDown(event)
                } else {
                    editor.cycleSelectedComponent(true)
                }
                return true
            }
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (editor.hasSelectedComponent()) {
                    showComponentActionsMenu()
                } else {
                    openButtonsMenu()
                }
                return true
            }
            KeyEvent.KEYCODE_BUTTON_B -> {
                if (editor.hasSelectedComponent()) {
                    editor.deselectComponent()
                } else {
                    handleBackNavigation()
                }
                return true
            }
            KeyEvent.KEYCODE_ESCAPE -> {
                handleBackNavigation()
                return true
            }
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU -> {
                openMenu()
                return true
            }
        }
        return false
    }

    private fun adjustSelectedComponentSize(increase: Boolean) {
        val editor = binding.viewLayoutEditor
        if (!editor.hasSelectedComponent() || !areScalingControlsShown) {
            return
        }
        editor.pushUndoSnapshot()

        val dir = if (increase) 1 else -1
        val widthStep = (binding.seekBarWidth.max / 40).coerceAtLeast(1)
        updatingScalingControls = true
        try {
            binding.seekBarWidth.progress = (binding.seekBarWidth.progress + dir * widthStep).coerceIn(0, binding.seekBarWidth.max)
            currentWidthScale = binding.seekBarWidth.progress / binding.seekBarWidth.max.toFloat()
            binding.textWidth.text = (binding.seekBarWidth.max * currentWidthScale + selectedViewMinSize).toInt().toString()

            if (selectedViewIsScreen && selectedAspectRatio.ratio != null) {
                enforceAspectRatio(selectedAspectRatio, WIDTH)
            } else {
                val heightStep = (binding.seekBarHeight.max / 40).coerceAtLeast(1)
                binding.seekBarHeight.progress = (binding.seekBarHeight.progress + dir * heightStep).coerceIn(0, binding.seekBarHeight.max)
                currentHeightScale = binding.seekBarHeight.progress / binding.seekBarHeight.max.toFloat()
                binding.textHeight.text = (binding.seekBarHeight.max * currentHeightScale + selectedViewMinSize).toInt().toString()
            }
        } finally {
            updatingScalingControls = false
        }

        binding.viewLayoutEditor.scaleSelectedView(currentWidthScale, currentHeightScale)
    }

    private fun showComponentActionsMenu() {
        val editor = binding.viewLayoutEditor
        if (!editor.hasSelectedComponent()) {
            return
        }

        val actionLabels = mutableListOf(
            R.string.label_position,
            R.string.label_size,
            R.string.center_horizontal,
            R.string.center_vertical,
            R.string.delete,
        )
        if (editor.getSelectedComponent()?.supportsButtonMode() == true || editor.getSelectedComponent()?.supportsRightStickMode() == true) {
            actionLabels.add(R.string.button_mode)
        }
        val themedContext = android.view.ContextThemeWrapper(context, R.style.AppTheme)
        AlertDialog.Builder(themedContext, R.style.WatermelonAlertDialog)
            .setTitle(R.string.edit)
            .setItems(actionLabels.map { resources.getString(it) }.toTypedArray()) { _, which ->
                when (actionLabels[which]) {
                    R.string.label_position -> openSelectedViewPositionDialog()
                    R.string.label_size -> openSelectedViewSizeDialog()
                    R.string.center_horizontal -> editor.centerSelectedViewHorizontally()
                    R.string.center_vertical -> editor.centerSelectedViewVertically()
                    R.string.delete -> editor.deleteSelectedView()
                    R.string.button_mode -> {
                        if (editor.getSelectedComponent()?.supportsRightStickMode() == true) {
                            openRightStickModeDialog()
                        } else {
                            openButtonModeDialog()
                        }
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .showInCurrentWindow()
    }

    private fun buttonModeLabel(mode: VirtualButtonMode): String {
        return resources.getString(
            when (mode) {
                VirtualButtonMode.NORMAL -> R.string.button_mode_normal
                VirtualButtonMode.TOGGLE -> R.string.button_mode_toggle
                VirtualButtonMode.TURBO -> R.string.button_mode_turbo
            }
        )
    }

    private fun rightStickModeLabel(mode: RightStickMode): String {
        return resources.getString(
            when (mode) {
                RightStickMode.DPAD -> R.string.right_stick_mode_dpad
                RightStickMode.ABXY -> R.string.right_stick_mode_abxy
                RightStickMode.TOUCH_CAMERA -> R.string.right_stick_mode_touch_camera
                RightStickMode.L_R -> R.string.right_stick_mode_lr
            }
        )
    }

    private fun openRightStickModeDialog() {
        val editor = binding.viewLayoutEditor
        val component = consumeEditTargetComponent() ?: return
        if (!component.supportsRightStickMode()) return
        val componentView = editor.getLayoutComponentView(component) ?: return
        val modes = RightStickMode.entries
        val themedContext = android.view.ContextThemeWrapper(context, R.style.AppTheme)
        AlertDialog.Builder(themedContext, R.style.WatermelonAlertDialog)
            .setTitle(R.string.right_stick_mode_title)
            .setSingleChoiceItems(modes.map { rightStickModeLabel(it) }.toTypedArray(), modes.indexOf(componentView.rightStickMode)) { dialog, which ->
                editor.setComponentRightStickMode(component, modes[which])
                binding.buttonInputMode.text = resources.getString(R.string.right_stick_mode_value, rightStickModeLabel(modes[which]))
                listener?.onStoreLayoutChanges()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .showInCurrentWindow()
    }

    private fun openButtonModeDialog() {
        val editor = binding.viewLayoutEditor
        val component = consumeEditTargetComponent() ?: return
        if (!component.supportsButtonMode()) return
        val componentView = editor.getLayoutComponentView(component) ?: return
        val modes = VirtualButtonMode.entries
        val themedContext = android.view.ContextThemeWrapper(context, R.style.AppTheme)
        AlertDialog.Builder(themedContext, R.style.WatermelonAlertDialog)
            .setTitle(R.string.button_mode)
            .setSingleChoiceItems(modes.map { buttonModeLabel(it) }.toTypedArray(), modes.indexOf(componentView.buttonMode)) { dialog, which ->
                editor.setComponentButtonMode(component, modes[which])
                binding.buttonInputMode.text = resources.getString(R.string.button_mode_value, buttonModeLabel(modes[which]))
                listener?.onStoreLayoutChanges()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .showInCurrentWindow()
    }

    fun handleBackNavigation() {
        if (isLiveTestMode()) {
            stopLiveTestMode()
            return
        }
        if (isMultiSelectMode()) {
            toggleMultiSelectMode()
            return
        }
        if (areScalingControlsShown) {
            hideScalingControls(true)
            binding.viewLayoutEditor.deselectComponent()
            return
        }
        if (showMenuDialog) {
            showMenuDialog = false
            return
        }
        if (showComponentsVisibilityDialog) {
            showComponentsVisibilityDialog = false
            return
        }
        if (showLayoutPropertiesDialog) {
            showLayoutPropertiesDialog = false
            return
        }
        if (showBackgroundPropertiesDialog) {
            showBackgroundPropertiesDialog = false
            return
        }
        if (shownPositionDialog != null) {
            shownPositionDialog = null
            return
        }
        if (shownEditablePropertyDialog != null) {
            shownEditablePropertyDialog = null
            return
        }

        val hasUnsavedChanges = listener?.hasUnsavedChanges()
            ?: (binding.viewLayoutEditor.isModifiedByUser() || binding.viewLayoutEditor.canUndo() || viewModel.hasUnsavedChanges.value)
        if (hasUnsavedChanges) {
            showUnsavedChangesExitDialog()
        } else {
            listener?.onExit()
        }
    }

    private fun showUnsavedChangesExitDialog() {
        AlertDialog.Builder(context, R.style.WatermelonAlertDialog)
            .setTitle(R.string.layout_unsaved_changes_title)
            .setMessage(R.string.layout_unsaved_changes_message)
            .setPositiveButton(R.string.save) { _, _ ->
                if (viewModel.currentLayoutHasName()) {
                    listener?.onSaveLayoutAndExit()
                } else {
                    showLayoutNameInputDialog(
                        initialName = resources.getString(R.string.custom_layout_default_name),
                        onConfirm = {
                            viewModel.setCurrentLayoutName(it)
                            listener?.onSaveLayoutAndExit()
                        },
                    )
                }
            }
            .setNegativeButton(R.string.exit_without_saving) { _, _ ->
                binding.viewLayoutEditor.resetModifiedState()
                listener?.onExit()
            }
            .setNeutralButton(R.string.cancel, null)
            .showInCurrentWindow()
    }

    fun saveEditorState(): ScreenEditorState {
        return ScreenEditorState(
            isMenuShown = false,
            isPropertiesDialogShown = showLayoutPropertiesDialog,
            isBackgroundPropertiesDialogShown = showBackgroundPropertiesDialog,
        )
    }

    fun reloadVisualPreviewSettings() {
        if (layoutTarget != LayoutTarget.MAIN_SCREEN) return
        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        previewSkinEnabled = prefs.getBoolean("video_console_skin_enabled", false)
        previewSkinTheme = me.magnum.melonds.ui.emulator.skin.ConsoleSkinTheme.fromKey(
            prefs.getString("video_console_skin_type", "aurora_auto_theme")
        )
        previewHingeGapPx = prefs.getString("video_ds_hinge_gap", "0")?.toIntOrNull()?.coerceIn(0, 200) ?: 0
        updateConsoleSkinPreviewVisibility()
        val (surfW, surfH) = previewSurfaceSize
        if (surfW > 0 && surfH > 0) {
            updatePreviewScreenRects(binding.viewLayoutEditor.buildCurrentLayout(), surfW, surfH)
        }
    }

    private fun updatePreviewScreenRects(
        components: List<me.magnum.melonds.domain.model.layout.PositionedLayoutComponent>,
        w: Int,
        h: Int,
    ) {
        previewSurfaceSize = w to h
        var topRect = components.firstOrNull { it.component == LayoutComponent.TOP_SCREEN }
            ?.rect
            ?.takeIf { it.width > 0 && it.height > 0 }
        var bottomRect = components.firstOrNull { it.component == LayoutComponent.BOTTOM_SCREEN }
            ?.rect
            ?.takeIf { it.width > 0 && it.height > 0 }

        if (previewHingeGapPx > 0 && topRect != null && bottomRect != null && kotlin.math.abs(topRect.x - bottomRect.x) < 40) {
            val upperIsTop = topRect.y <= bottomRect.y
            val upper = if (upperIsTop) topRect else bottomRect
            val lower = if (upperIsTop) bottomRect else topRect
            if (lower.y >= upper.bottom - 8) {
                val halfGap = previewHingeGapPx / 2
                val minTopY = if (previewSkinEnabled && !previewHasCustomBackground) {
                    (28f * resources.displayMetrics.density).roundToInt()
                } else {
                    0
                }
                val shiftUp = minOf(halfGap, (upper.y - minTopY).coerceAtLeast(0))
                val maxY = (h - lower.height).coerceAtLeast(0)
                val shiftDown = minOf(previewHingeGapPx - shiftUp, (maxY - lower.y).coerceAtLeast(0))
                val newUpper = me.magnum.melonds.domain.model.Rect(upper.x, upper.y - shiftUp, upper.width, upper.height)
                val newLower = me.magnum.melonds.domain.model.Rect(lower.x, lower.y + shiftDown, lower.width, lower.height)
                if (upperIsTop) {
                    topRect = newUpper
                    bottomRect = newLower
                } else {
                    bottomRect = newUpper
                    topRect = newLower
                }
            }
        }

        previewTopRect = topRect
        previewBottomRect = bottomRect
        val hybridRect = components.firstOrNull { it.component == LayoutComponent.HYBRID_SCREEN }
            ?.rect
            ?.takeIf { it.width > 0 && it.height > 0 }
        if (hybridRect != null) {
            val topH = (hybridRect.height / 2).coerceAtLeast(1)
            val bottomH = (hybridRect.height - topH).coerceAtLeast(1)
            previewHybridTopRect = hybridRect.copy(height = topH)
            previewHybridBottomRect = hybridRect.copy(y = hybridRect.y + topH, height = bottomH)
        } else {
            previewHybridTopRect = null
            previewHybridBottomRect = null
        }
    }

    private fun updateConsoleSkinPreviewVisibility() {
        binding.layoutConsoleSkinPreview.isVisible =
            layoutTarget == LayoutTarget.MAIN_SCREEN && previewSkinEnabled && !previewHasCustomBackground
    }

    fun updateBackground(background: RuntimeBackground) {
        previewHasCustomBackground = background.background?.uri != null
        updateConsoleSkinPreviewVisibility()
        picasso.load(background.background?.uri).into(binding.imageBackground, object : Callback {
            override fun onSuccess() {
                binding.imageBackground.setBackgroundMode(background.mode)
            }

            override fun onError(e: Exception?) {
                e?.printStackTrace()
                Toast.makeText(context, R.string.layout_background_load_failed, Toast.LENGTH_LONG).show()
            }
        })
    }

    private fun openSelectedViewPositionDialog() {
        val targetComponent = consumeEditTargetComponent() ?: return
        val positionEditorState = binding.viewLayoutEditor.buildComponentPositionEditorState(targetComponent) ?: return
        positionDialogTargetComponent = targetComponent
        shownPositionDialog = positionEditorState
    }

    private fun openSelectedViewSizeDialog() {
        openSelectedViewPropertyDialog(LayoutComponentEditableProperty.SIZE)
    }

    private fun openSelectedViewPropertyDialog(editableProperty: LayoutComponentEditableProperty) {
        val targetComponent = consumeEditTargetComponent() ?: return
        editableDialogTargetComponent = targetComponent
        shownEditablePropertyDialog = editableProperty
    }

    private fun consumeEditTargetComponent(): LayoutComponent? {
        return (pendingEditTargetComponent ?: binding.viewLayoutEditor.getSelectedComponent()).also {
            pendingEditTargetComponent = null
        }
    }

    private fun applyEditablePropertyDialogValue(
        editableProperty: LayoutComponentEditableProperty?,
        value: Int,
    ) {
        val targetComponent = editableDialogTargetComponent ?: binding.viewLayoutEditor.getSelectedComponent() ?: return

        updatingScalingControls = true
        try {
            when (editableProperty) {
                LayoutComponentEditableProperty.SIZE -> {
                    binding.seekBarSize.progress = (value - selectedViewMinSize).coerceIn(0, binding.seekBarSize.max)
                }
                LayoutComponentEditableProperty.WIDTH -> {
                    binding.seekBarWidth.progress = (value - selectedViewMinSize).coerceIn(0, binding.seekBarWidth.max)
                    enforceAspectRatio(selectedAspectRatio, WIDTH)
                }
                LayoutComponentEditableProperty.HEIGHT -> {
                    binding.seekBarHeight.progress = (value - selectedViewMinSize).coerceIn(0, binding.seekBarHeight.max)
                    enforceAspectRatio(selectedAspectRatio, HEIGHT)
                }
                null -> return
            }
        } finally {
            updatingScalingControls = false
        }

        binding.viewLayoutEditor.pushUndoSnapshot()
        val applied = when (editableProperty) {
            LayoutComponentEditableProperty.SIZE -> {
                val maxDelta = binding.seekBarSize.max.coerceAtLeast(1)
                val scale = binding.seekBarSize.progress / maxDelta.toFloat()
                binding.viewLayoutEditor.scaleComponent(targetComponent, scale)
            }
            LayoutComponentEditableProperty.WIDTH,
            LayoutComponentEditableProperty.HEIGHT -> {
                binding.viewLayoutEditor.scaleComponent(targetComponent, currentWidthScale, currentHeightScale)
            }
        }

        if (applied) {
            listener?.onStoreLayoutChanges()
            finishAppliedComponentEdit(targetComponent)
        }
    }

    private fun finishAppliedComponentEdit(component: LayoutComponent) {
        binding.viewLayoutEditor.releaseComponentEdit(component)
        hideScalingControls()
    }

    private fun View.captureEditTargetOnTouchDown() {
        setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pendingEditTargetComponent = binding.viewLayoutEditor.getSelectedComponent()
                }
                MotionEvent.ACTION_CANCEL -> {
                    pendingEditTargetComponent = null
                }
                MotionEvent.ACTION_UP -> view.post {
                    if (!isEditDialogShown()) {
                        pendingEditTargetComponent = null
                    }
                }
            }
            false
        }
    }

    private fun isEditDialogShown(): Boolean {
        return shownEditablePropertyDialog != null || shownPositionDialog != null || showMenuDialog || showComponentsVisibilityDialog
    }

    private fun openButtonsMenu() {
        hideBottomControls()
        instantiatedComponentsState = binding.viewLayoutEditor.getInstantiatedComponents().toSet()
        showComponentsVisibilityDialog = true
    }

    private fun openMenu() {
        listener?.onStoreLayoutChanges()
        showMenuDialog = true
    }

    private fun onMenuOptionSelected(option: MenuOption) {
        when (option) {
            MenuOption.UNDO -> {
                if (binding.viewLayoutEditor.canUndo()) {
                    binding.viewLayoutEditor.undo()
                    instantiatedComponentsState = binding.viewLayoutEditor.getInstantiatedComponents().toSet()
                    listener?.onStoreLayoutChanges()
                }
            }
            MenuOption.MULTI_SELECT -> {
                toggleMultiSelectMode()
            }
            MenuOption.LIVE_TEST -> {
                startLiveTestMode()
            }
            MenuOption.PROPERTIES -> openPropertiesDialog()
            MenuOption.BACKGROUNDS -> openBackgroundsConfigDialog()
            MenuOption.REVERT -> {
                binding.viewLayoutEditor.resetModifiedState()
                viewModel.revertLayoutChanges()
                binding.viewLayoutEditor.applyButtonClusterAppearance(
                    viewModel.pendingButtonSpread.value,
                    viewModel.pendingButtonInnerScale.value,
                )
            }
            MenuOption.RESET -> {
                binding.viewLayoutEditor.resetModifiedState()
                viewModel.resetLayout()
                binding.viewLayoutEditor.applyButtonClusterAppearance(
                    viewModel.pendingButtonSpread.value,
                    viewModel.pendingButtonInnerScale.value,
                )
            }
            MenuOption.SAVE_AS_NEW -> showLayoutNameInputDialog(
                initialName = viewModel.getCurrentLayoutName()?.ifBlank { resources.getString(R.string.custom_layout_default_name) }
                    ?: resources.getString(R.string.custom_layout_default_name),
                onConfirm = {
                    viewModel.setCurrentLayoutName(it)
                    listener?.onSaveLayoutAsNewAndExit()
                },
            )
            MenuOption.SAVE_AND_EXIT -> {
                if (viewModel.currentLayoutHasName()) {
                    listener?.onSaveLayoutAndExit()
                } else {
                    showLayoutNameInputDialog(
                        initialName = resources.getString(R.string.custom_layout_default_name),
                        onConfirm = {
                            viewModel.setCurrentLayoutName(it)
                            listener?.onSaveLayoutAndExit()
                        },
                    )
                }
            }
            MenuOption.EXIT_WITHOUT_SAVING -> listener?.onExit()
        }
    }

    private fun openPropertiesDialog() {
        listener?.onStoreLayoutChanges()
        showLayoutPropertiesDialog = true
    }

    private fun openBackgroundsConfigDialog() {
        listener?.onStoreLayoutChanges()
        showBackgroundPropertiesDialog = true
    }

    private fun getMenuOptions(): List<MenuOption> {
        return buildList {
            add(MenuOption.PROPERTIES)
            add(MenuOption.BACKGROUNDS)
            add(MenuOption.REVERT)
            if (viewModel.canSaveLayoutAsNew()) {
                add(MenuOption.SAVE_AS_NEW)
            }
            add(MenuOption.SAVE_AND_EXIT)
            add(MenuOption.EXIT_WITHOUT_SAVING)
        }
    }

    private fun showLayoutNameInputDialog(initialName: String, onConfirm: (String) -> Unit) {
        nameInputDialogState.show(
            initialText = initialName,
            onConfirm = onConfirm,
        )
    }

    private fun showBottomControls(animate: Boolean = true) {
        if (areBottomControlsShown) return
        binding.layoutControls.animate().cancel()
        if (animate) {
            binding.layoutControls.isVisible = true
            binding.layoutControls.animate()
                .translationY(0f)
                .alpha(0.92f)
                .setDuration(CONTROLS_SLIDE_ANIMATION_DURATION_MS)
                .start()
        } else {
            binding.layoutControls.translationY = 0f
            binding.layoutControls.alpha = 0.92f
            binding.layoutControls.isVisible = true
        }
        areBottomControlsShown = true
    }

    private fun hideBottomControls(animate: Boolean = true) {
        if (!areBottomControlsShown) return
        binding.layoutControls.animate().cancel()
        val hideDist = -(binding.layoutControls.height.toFloat().takeIf { it > 0 } ?: 120f)
        if (animate) {
            binding.layoutControls.animate()
                .translationY(hideDist)
                .alpha(0f)
                .setDuration(CONTROLS_SLIDE_ANIMATION_DURATION_MS)
                .withEndAction {
                    binding.layoutControls.isInvisible = true
                }
                .start()
        } else {
            binding.layoutControls.translationY = hideDist
            binding.layoutControls.isInvisible = true
        }
        areBottomControlsShown = false
    }

    private fun showScalingControls(
        widthScale: Float,
        heightScale: Float,
        maxWidth: Int,
        maxHeight: Int,
        minSize: Int,
        isScreen: Boolean,
        alpha: Float,
        onTop: Boolean,
        animate: Boolean = true,
    ) {
        binding.layoutScalingContainer.animate().cancel()
        selectedViewMinSize = minSize
        currentWidthScale = widthScale
        currentHeightScale = heightScale

        updatingScalingControls = true

        try {
            if (isScreen) {
                binding.seekBarWidth.apply {
                    max = (maxWidth - minSize).coerceAtLeast(1)
                    progress = (widthScale * max).roundToInt().coerceIn(0, max)
                }
                binding.textWidth.text = (binding.seekBarWidth.max * widthScale + minSize).roundToInt().toString()

                binding.seekBarHeight.apply {
                    max = (maxHeight - minSize).coerceAtLeast(1)
                    progress = (heightScale * max).roundToInt().coerceIn(0, max)
                }
                binding.textHeight.text = (binding.seekBarHeight.max * heightScale + minSize).roundToInt().toString()
            } else {
                val maxDelta = (min(maxWidth, maxHeight) - minSize).coerceAtLeast(1)
                val currentWidth = ((maxWidth - minSize).coerceAtLeast(1) * widthScale + minSize).roundToInt()
                val currentHeight = ((maxHeight - minSize).coerceAtLeast(1) * heightScale + minSize).roundToInt()
                val currentSize = min(currentWidth, currentHeight).coerceIn(minSize, minSize + maxDelta)
                binding.seekBarSize.apply {
                    max = maxDelta
                    progress = currentSize - minSize
                }
                binding.textSize.text = currentSize.toString()

                binding.seekBarWidth.apply {
                    max = (maxWidth - minSize).coerceAtLeast(1)
                    progress = (widthScale * max).roundToInt().coerceIn(0, max)
                }
                binding.textWidth.text = currentWidth.toString()

                binding.seekBarHeight.apply {
                    max = (maxHeight - minSize).coerceAtLeast(1)
                    progress = (heightScale * max).roundToInt().coerceIn(0, max)
                }
                binding.textHeight.text = currentHeight.toString()
            }

            val isButtonsCluster = (binding.viewLayoutEditor.getSelectedComponent() == LayoutComponent.BUTTONS)
            binding.layoutSpreadLabels.isVisible = isButtonsCluster
            binding.seekBarSpread.isVisible = isButtonsCluster
            binding.layoutButtonScaleLabels.isVisible = isButtonsCluster
            binding.seekBarButtonScale.isVisible = isButtonsCluster
            if (isButtonsCluster) {
                val view = binding.viewLayoutEditor.getLayoutComponentView(LayoutComponent.BUTTONS)?.view
                val currentSpread = (view as? me.magnum.melonds.ui.common.views.ModernButtonsView)?.buttonSpread ?: 1.0f
                val spreadInt = (currentSpread * 100).roundToInt().coerceIn(60, 160)
                binding.seekBarSpread.progress = spreadInt - 60
                binding.textSpread.text = "$spreadInt%"

                val currentScale = (view as? me.magnum.melonds.ui.common.views.ModernButtonsView)?.buttonInnerScale ?: 1.0f
                val scaleInt = (currentScale * 100).roundToInt().coerceIn(60, 140)
                binding.seekBarButtonScale.progress = scaleInt - 60
                binding.textButtonScale.text = "$scaleInt%"
            }

            binding.seekBarAlpha.progress = (alpha * 100).roundToInt().coerceIn(0, binding.seekBarAlpha.max)
            binding.checkboxAboveScreen.isChecked = onTop
            binding.checkboxLockComponent.isChecked = binding.viewLayoutEditor.getSelectedComponentView()?.locked == true
            updatingAspectSpinner = true
            try {
                binding.spinnerAspectRatio.setSelection(selectedAspectRatio.ordinal, false)
            } finally {
                updatingAspectSpinner = false
            }
        } finally {
            updatingScalingControls = false
        }

        binding.layoutSizeLabels.isVisible = !isScreen
        binding.seekBarSize.isVisible = !isScreen
        binding.layoutWidthLabels.isVisible = true
        binding.seekBarWidth.isVisible = true
        binding.layoutHeightLabels.isVisible = true
        binding.seekBarHeight.isVisible = true
        binding.layoutAlphaLabels.isVisible = true
        binding.seekBarAlpha.isVisible = true
        binding.layoutAspectRatio.isVisible = selectedViewSupportsAspectRatio
        binding.checkboxAboveScreen.isVisible = isScreen
        binding.buttonCenterHorizontal.isVisible = true
        binding.buttonCenterVertical.isVisible = true

        if (!areScalingControlsShown) {
            if (animate) {
                binding.layoutScalingContainer.isVisible = true
                binding.layoutScalingContainer.post {
                    binding.layoutScalingContainer
                        .animate()
                        .y(binding.root.bottom.toFloat() - binding.layoutScalingContainer.height.toFloat())
                        .setDuration(CONTROLS_SLIDE_ANIMATION_DURATION_MS)
                        .withEndAction(null)
                        .start()
                }
            } else {
                binding.layoutScalingContainer.isVisible = true
                binding.layoutScalingContainer.y = binding.root.bottom.toFloat() - binding.layoutScalingContainer.height.toFloat()
            }

            areScalingControlsShown = true
        }

        binding.layoutScalingContainer.requestFocus()
    }

    private fun hideScalingControls(animate: Boolean = true) {
        if (!areScalingControlsShown) {
            return
        }

        binding.layoutScalingContainer.animate().cancel()

        if (animate) {
            binding.layoutScalingContainer.post {
                binding.layoutScalingContainer
                    .animate()
                    .y(binding.root.bottom.toFloat())
                    .setDuration(CONTROLS_SLIDE_ANIMATION_DURATION_MS)
                    .withEndAction {
                        binding.layoutScalingContainer.isInvisible = true
                    }
                    .start()
            }
        } else {
            binding.layoutScalingContainer.y = binding.layoutScalingContainer.bottom.toFloat()
            binding.layoutScalingContainer.isInvisible = true
        }

        areScalingControlsShown = false
        showBottomControls(animate)
    }

    private fun enforceAspectRatio(aspectRatio: ScreenAspectRatio, priority: AspectRatioEnforcementPriority) {
        val ratio = aspectRatio.ratio ?: return

        val displayRatio = binding.seekBarWidth.max.toFloat() / binding.seekBarHeight.max.toFloat()
        var width: Float
        var height: Float

        when (priority) {
            WIDTH -> {
                width = binding.seekBarWidth.progress.toFloat() + selectedViewMinSize
                height = width / ratio
            }
            HEIGHT -> {
                height = binding.seekBarHeight.progress.toFloat() + selectedViewMinSize
                width = height * ratio
            }
        }

        val minWidth = selectedViewMinSize * aspectRatio.ratio
        val minHeight = selectedViewMinSize.toFloat()
        val maxWidth = min(binding.seekBarWidth.max.toFloat() + selectedViewMinSize, (binding.seekBarHeight.max + selectedViewMinSize) * ratio)
        val maxHeight = min(binding.seekBarHeight.max.toFloat() + selectedViewMinSize, (binding.seekBarWidth.max + selectedViewMinSize) / ratio)

        // Enforce min size
        if (width < minWidth) {
            width = minWidth
            height = width / ratio
        }
        if (height < minHeight) {
            height = minHeight
            width = height * ratio
        }

        // Enforce max size
        if (displayRatio > ratio) {
            if (width > maxWidth) {
                width = maxWidth
                height = width / ratio
            }
        } else {
            if (height > maxHeight) {
                height = maxHeight
                width = height * ratio
            }
        }

        currentWidthScale = ((width - selectedViewMinSize) / binding.seekBarWidth.max.toFloat()).coerceIn(0f, 1f)
        binding.seekBarWidth.progress = (currentWidthScale * binding.seekBarWidth.max).toInt()
        binding.textWidth.text = (binding.seekBarWidth.max * currentWidthScale + selectedViewMinSize).toInt().toString()

        currentHeightScale = ((height - selectedViewMinSize) / binding.seekBarHeight.max.toFloat()).coerceIn(0f, 1f)
        binding.seekBarHeight.progress = (currentHeightScale * binding.seekBarHeight.max).toInt()
        binding.textHeight.text = (binding.seekBarHeight.max * currentHeightScale + selectedViewMinSize).toInt().toString()
    }

    private fun LayoutComponent.supportsAspectRatioSelection(): Boolean {
        return this == LayoutComponent.TOP_SCREEN || this == LayoutComponent.BOTTOM_SCREEN
    }

    /**
     * Allows an [AlertDialog] to be shown on a window that is not the main application window. This is required when the layout editor is being shown on a secondary display.
     */
    private fun AlertDialog.Builder.showInCurrentWindow(): AlertDialog {
        val dialog = create()
        dialog.window?.apply {
            setType(WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG)
            attributes.token = this@LayoutEditorManagerView.windowToken
        }
        dialog.showImmersive()
        return dialog
    }
}
