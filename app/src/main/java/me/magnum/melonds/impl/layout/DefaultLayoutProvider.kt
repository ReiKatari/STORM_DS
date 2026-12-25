package me.magnum.melonds.impl.layout

import android.content.Context
import android.os.Build
import android.view.WindowInsets
import android.view.WindowManager
import androidx.core.content.getSystemService
import androidx.preference.PreferenceManager
import me.magnum.melonds.domain.model.Rect
import me.magnum.melonds.domain.model.SCREEN_HEIGHT
import me.magnum.melonds.domain.model.SCREEN_WIDTH
import me.magnum.melonds.domain.model.consoleAspectRatio
import me.magnum.melonds.domain.model.layout.Insets
import me.magnum.melonds.domain.model.layout.LayoutComponent
import me.magnum.melonds.domain.model.layout.LayoutConfiguration
import me.magnum.melonds.domain.model.layout.LayoutDisplay
import me.magnum.melonds.domain.model.layout.PositionedLayoutComponent
import me.magnum.melonds.domain.model.layout.ScreenFold
import me.magnum.melonds.domain.model.layout.ScreenLayout
import me.magnum.melonds.domain.model.layout.UILayout
import me.magnum.melonds.domain.model.layout.UILayoutVariant
import me.magnum.melonds.domain.model.ui.Orientation
import me.magnum.melonds.impl.ScreenUnitsConverter
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class DefaultLayoutProvider(
    private val context: Context,
    private val screenUnitsConverter: ScreenUnitsConverter,
) {

    private fun dp(value: Float): Int = screenUnitsConverter.dpToPixels(value).toInt()

    private fun isTouchControlsEnabled(): Boolean {
        return runCatching {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            !prefs.getBoolean("input_disable_touch_controls", false) &&
                prefs.getString("soft_input_behaviour", null) != "always_invisible"
        }.getOrDefault(true)
    }

    private fun buildTopHotkeyStrips(
        centerX: Int,
        topY: Int,
        betweenWidth: Int,
        rowHeightForCentering: Int,
    ): List<PositionedLayoutComponent> = buildTopHotkeyStrips(centerX, topY, betweenWidth, rowHeightForCentering, ::dp)

    private fun buildLandscapeControls(
        width: Int,
        height: Int,
        insets: Insets,
        bottomSystemCenterX: Int? = null,
    ): List<PositionedLayoutComponent> {
        val safe = effectiveInsets(insets, ::dp)
        val safeLeft = safe.left
        val safeTop = safe.top
        val safeRight = safe.right
        val safeBottom = safe.bottom
        val safeWidth = (width - safeLeft - safeRight).coerceAtLeast(dp(240f))
        val safeHeight = (height - safeTop - safeBottom).coerceAtLeast(dp(180f))
        val bottomAnchor = height - safeBottom
        val centerX = safeLeft + safeWidth / 2

        val compactHeight = safeHeight < dp(365f)
        val bezelInvariantRail = dp(if (compactHeight) 118f else 128f)
        val dpadSize = bezelInvariantRail
        val faceButtonsSize = dpadSize
        val lrWidth = dp(60f)
        val lrHeight = dp(if (compactHeight) 32f else 36f)
        val selectStartWidth = dp(56f)
        val selectStartHeight = dp(if (compactHeight) 28f else 32f)
        val hkGap = dp(6f)
        val hkShoulderClearance = dp(12f)
        val spacing4dp = dp(4f)

        val controls = mutableListOf<PositionedLayoutComponent>()
        val shouldReserveSideRails = safeWidth >= dp(480f)
        if (shouldReserveSideRails) {
            val leftClusterComps = listOf(
                LayoutComponent.BUTTON_PAUSE,
                LayoutComponent.BUTTON_QUICK_SAVE,
                LayoutComponent.BUTTON_QUICK_LOAD,
                LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS,
            )
            val rightClusterComps = listOf(
                LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE,
                LayoutComponent.BUTTON_REWIND,
                LayoutComponent.BUTTON_SWAP_SCREENS,
                LayoutComponent.BUTTON_SCREENSHOT,
            )
            val extraLeftComps = listOf(
                LayoutComponent.BUTTON_TRANSLATE,
                LayoutComponent.BUTTON_MICROPHONE_TOGGLE,
            )
            val extraRightComps = listOf(
                LayoutComponent.BUTTON_HINGE,
                LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT,
            )

            // Fit top-left 2x2 and top-right 2x2 clusters cleanly >= 12dp ABOVE L/R shoulders and SELECT/START + DPAD/ABXY
            val verticalBudgetForCluster = bottomAnchor - dpadSize - selectStartHeight - lrHeight - dp(12f) - hkShoulderClearance - safeTop
            val preferredHk = dp(if (compactHeight) 40f else 44f)
            val hkSize = min(preferredHk, ((verticalBudgetForCluster - hkGap) / 2).coerceAtLeast(dp(34f)))
            val clusterW = hkSize * 2 + hkGap
            val clusterH = hkSize * 2 + hkGap
            val railW = max(dpadSize, clusterW)
            val leftClusterX = safeLeft + ((railW - clusterW) / 2).coerceAtLeast(0)
            val rightRailLeft = width - safeRight - railW
            val rightClusterX = rightRailLeft + ((railW - clusterW) / 2).coerceAtLeast(0)

            leftClusterComps.forEachIndexed { idx, comp ->
                val r = idx / 2
                val c = idx % 2
                controls += PositionedLayoutComponent(
                    Rect(leftClusterX + c * (hkSize + hkGap), safeTop + r * (hkSize + hkGap), hkSize, hkSize),
                    comp,
                )
            }
            rightClusterComps.forEachIndexed { idx, comp ->
                val r = idx / 2
                val c = idx % 2
                controls += PositionedLayoutComponent(
                    Rect(rightClusterX + c * (hkSize + hkGap), safeTop + r * (hkSize + hkGap), hkSize, hkSize),
                    comp,
                )
            }

            val shoulderTopY = safeTop + clusterH + hkShoulderClearance
            controls += PositionedLayoutComponent(Rect(safeLeft, shoulderTopY, lrWidth, lrHeight), LayoutComponent.BUTTON_L)
            controls += PositionedLayoutComponent(Rect(width - safeRight - lrWidth, shoulderTopY, lrWidth, lrHeight), LayoutComponent.BUTTON_R)

            val dpadTopY = bottomAnchor - dpadSize
            val selectY = (shoulderTopY + lrHeight + ((dpadTopY - (shoulderTopY + lrHeight) - selectStartHeight) / 2)).coerceIn(
                shoulderTopY + lrHeight + dp(4f),
                (dpadTopY - selectStartHeight - dp(4f)).coerceAtLeast(shoulderTopY + lrHeight + dp(4f)),
            )
            controls += PositionedLayoutComponent(Rect(safeLeft, selectY, selectStartWidth, selectStartHeight), LayoutComponent.BUTTON_SELECT)
            controls += PositionedLayoutComponent(Rect(width - safeRight - selectStartWidth, selectY, selectStartWidth, selectStartHeight), LayoutComponent.BUTTON_START)

            // Extra toggleable hotkeys placed strictly inside wide side margins beside the vertically stacked screens
            val (topScr, _) = computeLandscapeDualScreenRects(
                width = width,
                height = height,
                insets = insets,
                reserveRails = true,
                reserveTopHotkeys = true,
                dpFn = ::dp,
            )
            val leftMarginStart = safeLeft + railW + dp(8f)
            val leftMarginW = (topScr.x - dp(6f) - leftMarginStart).coerceAtLeast(0)
            val rightMarginStart = topScr.right + dp(6f)
            val rightMarginW = (rightRailLeft - dp(8f) - rightMarginStart).coerceAtLeast(0)
            val extraBtnSize = min(hkSize, dp(42f))
            if (leftMarginW >= extraBtnSize * 2 + hkGap) {
                val exLeftX = topScr.x - dp(6f) - (extraBtnSize * 2 + hkGap)
                extraLeftComps.forEachIndexed { idx, comp ->
                    controls += PositionedLayoutComponent(Rect(exLeftX + idx * (extraBtnSize + hkGap), safeTop, extraBtnSize, extraBtnSize), comp)
                }
            } else if (leftMarginW >= extraBtnSize && safeHeight >= extraBtnSize * 2 + hkGap + dp(8f)) {
                val exLeftX = leftMarginStart + (leftMarginW - extraBtnSize) / 2
                extraLeftComps.forEachIndexed { idx, comp ->
                    controls += PositionedLayoutComponent(Rect(exLeftX, safeTop + idx * (extraBtnSize + hkGap), extraBtnSize, extraBtnSize), comp)
                }
            }
            if (rightMarginW >= extraBtnSize * 2 + hkGap) {
                extraRightComps.forEachIndexed { idx, comp ->
                    controls += PositionedLayoutComponent(Rect(rightMarginStart + idx * (extraBtnSize + hkGap), safeTop, extraBtnSize, extraBtnSize), comp)
                }
            } else if (rightMarginW >= extraBtnSize && safeHeight >= extraBtnSize * 2 + hkGap + dp(8f)) {
                val exRightX = rightMarginStart + (rightMarginW - extraBtnSize) / 2
                extraRightComps.forEachIndexed { idx, comp ->
                    controls += PositionedLayoutComponent(Rect(exRightX, safeTop + idx * (extraBtnSize + hkGap), extraBtnSize, extraBtnSize), comp)
                }
            }
        } else {
            val betweenLR = (safeWidth - 2 * (lrWidth + dp(8f))).coerceAtLeast(dp(120f))
            val strips = buildTopHotkeyStrips(centerX, safeTop, betweenLR, lrHeight)
            val stripsBottom = strips.maxOfOrNull { it.rect.bottom } ?: safeTop
            val shoulderTopY = stripsBottom + hkShoulderClearance
            controls += strips
            controls += PositionedLayoutComponent(Rect(safeLeft, shoulderTopY, lrWidth, lrHeight), LayoutComponent.BUTTON_L)
            controls += PositionedLayoutComponent(Rect(width - safeRight - lrWidth, shoulderTopY, lrWidth, lrHeight), LayoutComponent.BUTTON_R)
            val bottomGroupWidth = selectStartWidth * 2 + spacing4dp
            val minCenter = safeLeft + dpadSize + dp(8f) + bottomGroupWidth / 2
            val maxCenter = (width - safeRight - faceButtonsSize - dp(8f) - bottomGroupWidth / 2).coerceAtLeast(minCenter)
            val targetBottomCenterX = (bottomSystemCenterX ?: centerX).coerceIn(minCenter, maxCenter)
            controls += PositionedLayoutComponent(
                Rect(targetBottomCenterX - selectStartWidth - spacing4dp / 2, bottomAnchor - selectStartHeight, selectStartWidth, selectStartHeight),
                LayoutComponent.BUTTON_SELECT,
            )
            controls += PositionedLayoutComponent(
                Rect(targetBottomCenterX + spacing4dp / 2, bottomAnchor - selectStartHeight, selectStartWidth, selectStartHeight),
                LayoutComponent.BUTTON_START,
            )
        }

        val dpadView = Rect(safeLeft, bottomAnchor - dpadSize, dpadSize, dpadSize)
        val buttonsView = Rect(width - safeRight - faceButtonsSize, bottomAnchor - faceButtonsSize, faceButtonsSize, faceButtonsSize)
        controls += PositionedLayoutComponent(dpadView, LayoutComponent.DPAD)
        controls += PositionedLayoutComponent(buttonsView, LayoutComponent.BUTTONS)
        return controls
    }

    fun buildDefaultLayout(variant: UILayoutVariant, layoutId: java.util.UUID? = null): UILayout {
        val width = variant.uiSize.x
        val height = variant.uiSize.y
        val orientation = variant.orientation
        val folds = variant.folds
        val mainDisplay = variant.displays.mainScreenDisplay
        val secondaryDisplay = variant.displays.secondaryScreenDisplay
        val mainDisplayInsets = variant.uiInsets

        if (secondaryDisplay == null) {
            if (orientation == Orientation.LANDSCAPE) {
                if (layoutId == LayoutConfiguration.UNEVEN_LANDSCAPE_ID) {
                    return UILayout(buildUnevenLandscapeLayout(width, height, mainDisplayInsets), ScreenLayout())
                } else if (layoutId == LayoutConfiguration.PROPORTIONAL_LANDSCAPE_ID) {
                    return UILayout(buildProportionalLandscapeLayout(width, height, mainDisplayInsets), ScreenLayout())
                } else if (layoutId == LayoutConfiguration.FULLSCREEN_LANDSCAPE_ID) {
                    return UILayout(buildFullscreenLandscapeLayout(width, height, mainDisplayInsets), ScreenLayout())
                }
            } else if (orientation == Orientation.PORTRAIT) {
                if (layoutId == LayoutConfiguration.EVEN_PORTRAIT_ID) {
                    return UILayout(buildDefaultPortraitLayout(width, height, mainDisplayInsets), ScreenLayout())
                }
            }
        }

        val (mainScreenLayout, secondaryScreenLayout) = if (secondaryDisplay != null) {
            val secondaryDisplayInsets = getDisplaySafeInsets(secondaryDisplay)

            // Prioritise scenarios where a secondary display is present. In this scenario, one screen is shown in each display, and they should take the maximum available
            // space, independently of orientation or folds.

            // Check if it's a dual-screen device (both displays are built-in) or it's using an external display
            if (mainDisplay.type == LayoutDisplay.Type.BUILT_IN && secondaryDisplay.type == LayoutDisplay.Type.BUILT_IN) {
                // Assume that the default display is always the top one
                if (mainDisplay.isDefaultDisplay) {
                    val secondaryDisplayOrientation = if (secondaryDisplay.width > secondaryDisplay.height) Orientation.LANDSCAPE else Orientation.PORTRAIT
                    val secondaryLayout = when (secondaryDisplayOrientation) {
                        Orientation.PORTRAIT -> buildDefaultPortraitLayout(secondaryDisplay.width, secondaryDisplay.height, secondaryDisplayInsets, LayoutComponent.BOTTOM_SCREEN)
                        Orientation.LANDSCAPE -> buildDefaultLandscapeLayout(secondaryDisplay.width, secondaryDisplay.height, secondaryDisplayInsets, LayoutComponent.BOTTOM_SCREEN)
                    }
                    buildSingleScreenLayout(width, height, LayoutComponent.TOP_SCREEN) to secondaryLayout
                } else {
                    val mainLayout = when (orientation) {
                        Orientation.PORTRAIT -> buildDefaultPortraitLayout(width, height, mainDisplayInsets, LayoutComponent.BOTTOM_SCREEN)
                        Orientation.LANDSCAPE -> buildDefaultLandscapeLayout(width, height, mainDisplayInsets, LayoutComponent.BOTTOM_SCREEN)
                    }
                    mainLayout to buildSingleScreenLayout(secondaryDisplay.width, secondaryDisplay.height, LayoutComponent.TOP_SCREEN)
                }
            } else {
                // An external display is being used. Display the bottom screen on the main display, together with all soft input components
                val mainLayout = when (orientation) {
                    Orientation.PORTRAIT -> buildDefaultPortraitLayout(width, height, mainDisplayInsets, LayoutComponent.BOTTOM_SCREEN)
                    Orientation.LANDSCAPE -> buildDefaultLandscapeLayout(width, height, mainDisplayInsets, LayoutComponent.BOTTOM_SCREEN)
                }
                mainLayout to buildSingleScreenLayout(secondaryDisplay.width, secondaryDisplay.height, LayoutComponent.TOP_SCREEN)
            }
        } else {
            val mainScreenLayout = when (orientation) {
                Orientation.PORTRAIT -> {
                    if (folds.any { it.orientation == Orientation.LANDSCAPE }) {
                        // Flip-phone layout
                        buildDefaultFoldingPortraitLayout(width, height, folds, mainDisplayInsets)
                    } else {
                        // Simple portrait layout. Ignore vertical fold since there's no good way to support it
                        buildDefaultPortraitLayout(width, height, mainDisplayInsets)
                    }
                }
                Orientation.LANDSCAPE -> {
                    if (folds.any { it.orientation == Orientation.PORTRAIT }) {
                        // Book layout
                        buildDefaultFoldingLandscapeLayout(width, height, folds, mainDisplayInsets)
                    } else if (folds.any { it.orientation == Orientation.LANDSCAPE }) {
                        // Flip-phone layout
                        buildDefaultFoldingPortraitLayout(width, height, folds, mainDisplayInsets)
                    } else {
                        // No fold
                        buildDefaultLandscapeLayout(width, height, mainDisplayInsets)
                    }
                }
            }
            mainScreenLayout to ScreenLayout()
        }

        return UILayout(mainScreenLayout, secondaryScreenLayout)
    }

    private fun buildDefaultPortraitLayout(width: Int, height: Int, insets: Insets, singleScreenComponent: LayoutComponent? = null): ScreenLayout {
        require(singleScreenComponent?.isScreen() != false) { "When specifying a single screen component, it must be a screen component" }

        val skinEnabled = singleScreenComponent == null &&
            PreferenceManager.getDefaultSharedPreferences(context).getBoolean("video_console_skin_enabled", false)
        val reserveControls = isTouchControlsEnabled()

        if (singleScreenComponent == null) {
            val metrics = computePortraitDualScreenAndControls(
                width = width,
                height = height,
                insets = insets,
                skinEnabled = skinEnabled,
                reserveControls = reserveControls,
                dpFn = ::dp,
            )
            return ScreenLayout(
                listOf(
                    PositionedLayoutComponent(metrics.topScreen, LayoutComponent.TOP_SCREEN),
                    PositionedLayoutComponent(metrics.bottomScreen, LayoutComponent.BOTTOM_SCREEN),
                ) + metrics.controls
            )
        }

        val safeLeft = insets.left
        val safeTop = insets.top
        val safeRight = insets.right
        val safeBottom = insets.bottom
        val safeWidth = (width - safeLeft - safeRight).coerceAtLeast(dp(120f))
        val metrics = computePortraitDualScreenAndControls(
            width = width,
            height = height,
            insets = insets,
            skinEnabled = false,
            reserveControls = reserveControls,
            dpFn = ::dp,
        )
        var screenWidth = safeWidth
        var screenHeight = (screenWidth / consoleAspectRatio).toInt()
        val maxSingleH = (height - safeTop - safeBottom - (metrics.controlsReserve.takeIf { reserveControls } ?: 0)).coerceAtLeast(dp(100f))
        if (screenHeight > maxSingleH) {
            screenHeight = maxSingleH
            screenWidth = (screenHeight * consoleAspectRatio).toInt().coerceAtMost(safeWidth)
        }
        val screenArea = Rect(safeLeft + (safeWidth - screenWidth) / 2, safeTop, screenWidth, screenHeight)
        return ScreenLayout(listOf(PositionedLayoutComponent(screenArea, singleScreenComponent)) + metrics.controls)
    }

    private fun buildDefaultLandscapeLayout(width: Int, height: Int, insets: Insets, singleScreenComponent: LayoutComponent? = null): ScreenLayout {
        require(singleScreenComponent?.isScreen() != false) { "When specifying a single screen component, it must be a screen component" }

        val reserveRails = isTouchControlsEnabled()
        val m = computeLandscapeRailMetrics(
            width = width,
            height = height,
            insets = insets,
            reserveRails = reserveRails,
            reserveTopHotkeys = reserveRails,
            dpFn = ::dp,
        )

        val screenComponents = if (singleScreenComponent == null) {
            val (topScreenView, bottomScreenView) = computeLandscapeDualScreenRects(
                width = width,
                height = height,
                insets = insets,
                reserveRails = reserveRails,
                reserveTopHotkeys = reserveRails,
                dpFn = ::dp,
            )
            arrayOf(
                PositionedLayoutComponent(topScreenView, LayoutComponent.TOP_SCREEN),
                PositionedLayoutComponent(bottomScreenView, LayoutComponent.BOTTOM_SCREEN),
            )
        } else {
            val screenArea = centerScreenIn(m.centerAreaWidth, m.centerAreaHeight)
            val offsetScreen = Rect(
                m.safeLeft + m.leftRail + screenArea.x,
                m.centerAreaTop + screenArea.y,
                screenArea.width,
                screenArea.height,
            )
            arrayOf(PositionedLayoutComponent(offsetScreen, singleScreenComponent))
        }

        val controls = buildLandscapeControls(width, height, insets)
        return ScreenLayout(listOf(*screenComponents) + controls)
    }

    /**
     * Creates a portrait layout that supports a horizontal fold. Screens are attached to either sides of the fold and as large as they can be to fit the screen.
     */
    private fun buildDefaultFoldingPortraitLayout(width: Int, height: Int, folds: List<ScreenFold>, insets: Insets): ScreenLayout {
        // Only one fold is supported for now
        val mainFold = folds.first()

        val safeLeft = insets.left
        val safeTop = insets.top
        val safeRight = insets.right
        val safeBottom = insets.bottom
        val safeWidth = width - safeLeft - safeRight

        val largeButtonsSize = screenUnitsConverter.dpToPixels(140f).toInt()
        val lrButtonsSize = screenUnitsConverter.dpToPixels(50f).toInt()
        val smallButtonsSize = screenUnitsConverter.dpToPixels(40f).toInt()
        val spacing4dp = screenUnitsConverter.dpToPixels(4f).toInt()

        var screenWidth = safeWidth
        var screenHeight = (safeWidth / consoleAspectRatio).toInt()
        val topHalfHeight = mainFold.foldBounds.y - safeTop
        val bottomHalfHeight = height - safeBottom - mainFold.foldBounds.bottom
        var screenMargin = 0
        if (screenHeight > topHalfHeight || screenHeight > bottomHalfHeight) {
            val limitingHeight = min(topHalfHeight, bottomHalfHeight)
            screenWidth = (limitingHeight * consoleAspectRatio).toInt()
            screenHeight = limitingHeight
            screenMargin = (safeWidth - screenWidth) / 2
        }

        val topScreenView = Rect(safeLeft + screenMargin, mainFold.foldBounds.y - screenHeight, screenWidth, screenHeight)
        val bottomScreenView = Rect(safeLeft + screenMargin, mainFold.foldBounds.bottom, screenWidth, screenHeight)
        val gripSpacing = screenUnitsConverter.dpToPixels(8f).toInt()
        val dpadView = Rect(safeLeft + gripSpacing, height - safeBottom - largeButtonsSize - gripSpacing, largeButtonsSize, largeButtonsSize)
        val buttonsView = Rect(width - safeRight - largeButtonsSize - gripSpacing, height - safeBottom - largeButtonsSize - gripSpacing, largeButtonsSize, largeButtonsSize)

        val selectStartWidth = screenUnitsConverter.dpToPixels(54f).toInt()
        val selectStartHeight = screenUnitsConverter.dpToPixels(32f).toInt()
        val lrWidth = screenUnitsConverter.dpToPixels(56f).toInt()
        val lrHeight = screenUnitsConverter.dpToPixels(44f).toInt()

        return ScreenLayout(
            listOf(
                PositionedLayoutComponent(topScreenView, LayoutComponent.TOP_SCREEN),
                PositionedLayoutComponent(bottomScreenView, LayoutComponent.BOTTOM_SCREEN),
                PositionedLayoutComponent(dpadView, LayoutComponent.DPAD),
                PositionedLayoutComponent(buttonsView, LayoutComponent.BUTTONS),
                PositionedLayoutComponent(Rect(safeLeft + gripSpacing, mainFold.foldBounds.bottom + gripSpacing, lrWidth, lrHeight), LayoutComponent.BUTTON_L),
                PositionedLayoutComponent(Rect(width - safeRight - lrWidth - gripSpacing, mainFold.foldBounds.bottom + gripSpacing, lrWidth, lrHeight), LayoutComponent.BUTTON_R),
                PositionedLayoutComponent(Rect(width / 2 - selectStartWidth - spacing4dp / 2, height - safeBottom - selectStartHeight - gripSpacing, selectStartWidth, selectStartHeight), LayoutComponent.BUTTON_SELECT),
                PositionedLayoutComponent(Rect(width / 2 + spacing4dp / 2, height - safeBottom - selectStartHeight - gripSpacing, selectStartWidth, selectStartHeight), LayoutComponent.BUTTON_START),
                PositionedLayoutComponent(Rect(width / 2 - (smallButtonsSize * 2.5 + spacing4dp * 2.0).toInt(), mainFold.foldBounds.bottom + gripSpacing, smallButtonsSize, smallButtonsSize), LayoutComponent.BUTTON_HINGE),
                PositionedLayoutComponent(Rect(width / 2 - (smallButtonsSize * 1.5 + spacing4dp).toInt(), mainFold.foldBounds.bottom + gripSpacing, smallButtonsSize, smallButtonsSize), LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT),
                PositionedLayoutComponent(Rect(width / 2 - smallButtonsSize / 2, mainFold.foldBounds.bottom + gripSpacing, smallButtonsSize, smallButtonsSize), LayoutComponent.BUTTON_MICROPHONE_TOGGLE),
                PositionedLayoutComponent(Rect(width / 2 + smallButtonsSize / 2 + spacing4dp, mainFold.foldBounds.bottom + gripSpacing, smallButtonsSize, smallButtonsSize), LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE),
                PositionedLayoutComponent(Rect(width / 2 + (smallButtonsSize * 1.5 + spacing4dp * 2.0).toInt(), mainFold.foldBounds.bottom + gripSpacing, smallButtonsSize, smallButtonsSize), LayoutComponent.BUTTON_SWAP_SCREENS),
            )
        )
    }

    /**
     * Creates a landscape layout that supports a vertical fold. Screens are attached to either sides of the fold and as large as they can be to fit the screen.
     */
    private fun buildDefaultFoldingLandscapeLayout(width: Int, height: Int, folds: List<ScreenFold>, insets: Insets): ScreenLayout {
        // Only one fold is supported for now
        val mainFold = folds.first()

        val safeLeft = insets.left
        val safeTop = insets.top
        val safeRight = insets.right
        val safeBottom = insets.bottom
        val safeHeight = height - safeTop - safeBottom

        val largeButtonsSize = screenUnitsConverter.dpToPixels(140f).toInt()
        val lrButtonsSize = screenUnitsConverter.dpToPixels(50f).toInt()
        val smallButtonsSize = screenUnitsConverter.dpToPixels(40f).toInt()
        val spacing8dp = screenUnitsConverter.dpToPixels(8f).toInt()

        // Position to the left of the fold, attached to the fold. As big as the screen allows
        var topScreenWidth = mainFold.foldBounds.x - safeLeft
        var topScreenHeight = (topScreenWidth / consoleAspectRatio).toInt()
        if (topScreenHeight > safeHeight) {
            topScreenHeight = safeHeight
            topScreenWidth = (safeHeight * consoleAspectRatio).toInt()
        }

        // Position to the right of the fold, attached to the fold. As big as the screen allows
        var bottomScreenWidth = width - safeRight - mainFold.foldBounds.right
        var bottomScreenHeight = (bottomScreenWidth / consoleAspectRatio).toInt()
        if (bottomScreenHeight > safeHeight) {
            bottomScreenHeight = safeHeight
            bottomScreenWidth = (safeHeight * consoleAspectRatio).toInt()
        }

        // Check if the screens are small enough to be positioned under the L/R buttons
        val screenYPos = if (topScreenHeight < (safeHeight - lrButtonsSize - spacing8dp) && bottomScreenHeight < (safeHeight - lrButtonsSize - spacing8dp)) {
            safeTop + lrButtonsSize + spacing8dp
        } else {
            safeTop
        }

        val topScreenView = Rect(mainFold.foldBounds.x - topScreenWidth, screenYPos, topScreenWidth, topScreenHeight)
        val bottomScreenView = Rect(mainFold.foldBounds.right, screenYPos, bottomScreenWidth, bottomScreenHeight)
        val gripSpacing = screenUnitsConverter.dpToPixels(8f).toInt()
        val dpadView = Rect(safeLeft + gripSpacing, height - safeBottom - largeButtonsSize - gripSpacing, largeButtonsSize, largeButtonsSize)
        val buttonsView = Rect(width - safeRight - largeButtonsSize - gripSpacing, height - safeBottom - largeButtonsSize - gripSpacing, largeButtonsSize, largeButtonsSize)

        val selectStartWidth = screenUnitsConverter.dpToPixels(54f).toInt()
        val selectStartHeight = screenUnitsConverter.dpToPixels(32f).toInt()
        val lrWidth = screenUnitsConverter.dpToPixels(56f).toInt()
        val lrHeight = screenUnitsConverter.dpToPixels(44f).toInt()

        return ScreenLayout(
            listOf(
                PositionedLayoutComponent(topScreenView, LayoutComponent.TOP_SCREEN),
                PositionedLayoutComponent(bottomScreenView, LayoutComponent.BOTTOM_SCREEN),
                PositionedLayoutComponent(dpadView, LayoutComponent.DPAD),
                PositionedLayoutComponent(buttonsView, LayoutComponent.BUTTONS),
                PositionedLayoutComponent(Rect(safeLeft + gripSpacing, safeTop + gripSpacing, lrWidth, lrHeight), LayoutComponent.BUTTON_L),
                PositionedLayoutComponent(Rect(width - safeRight - lrWidth - gripSpacing, safeTop + gripSpacing, lrWidth, lrHeight), LayoutComponent.BUTTON_R),
                PositionedLayoutComponent(Rect(mainFold.foldBounds.x - selectStartWidth - spacing8dp, height - safeBottom - selectStartHeight - gripSpacing, selectStartWidth, selectStartHeight), LayoutComponent.BUTTON_SELECT),
                PositionedLayoutComponent(Rect(mainFold.foldBounds.right + spacing8dp, height - safeBottom - selectStartHeight - gripSpacing, selectStartWidth, selectStartHeight), LayoutComponent.BUTTON_START),
                PositionedLayoutComponent(Rect(mainFold.foldBounds.x - smallButtonsSize * 2 - spacing8dp * 2, safeTop + gripSpacing, smallButtonsSize, smallButtonsSize), LayoutComponent.BUTTON_HINGE),
                PositionedLayoutComponent(Rect(mainFold.foldBounds.x - smallButtonsSize - spacing8dp, safeTop + gripSpacing, smallButtonsSize, smallButtonsSize), LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT),
                PositionedLayoutComponent(Rect(mainFold.foldBounds.right + smallButtonsSize + spacing8dp, safeTop + gripSpacing, smallButtonsSize, smallButtonsSize), LayoutComponent.BUTTON_MICROPHONE_TOGGLE),
                PositionedLayoutComponent(Rect(mainFold.foldBounds.right + spacing8dp * 2, safeTop + gripSpacing, smallButtonsSize, smallButtonsSize), LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE),
                PositionedLayoutComponent(Rect(mainFold.foldBounds.right + smallButtonsSize * 2 + spacing8dp * 3, safeTop + gripSpacing, smallButtonsSize, smallButtonsSize), LayoutComponent.BUTTON_SWAP_SCREENS),
            )
        )
    }

    private fun buildSingleScreenLayout(width: Int, height: Int, screenComponent: LayoutComponent): ScreenLayout {
        val screenView = centerScreenIn(width, height)
        val positionedScreenComponent = PositionedLayoutComponent(screenView, screenComponent)

        return ScreenLayout(listOf(positionedScreenComponent))
    }

    private fun centerScreenIn(width: Int, height: Int): Rect {
        val areaAspectRatio = width.toFloat() / height
        return if (areaAspectRatio > consoleAspectRatio) {
            // Center horizontally
            val scale = height.toFloat() / SCREEN_HEIGHT
            val scaledWidth = (SCREEN_WIDTH * scale).toInt()
            Rect((width - scaledWidth) / 2, 0, scaledWidth, height)
        } else {
            // Center vertically
            val scale = width.toFloat() / SCREEN_WIDTH
            val scaledHeight = (SCREEN_HEIGHT * scale).toInt()
            Rect(0, (height - scaledHeight) / 2, width, scaledHeight)
        }
    }

    private fun getDisplaySafeInsets(display: LayoutDisplay): Insets {
        if (!display.isDefaultDisplay) {
            return Insets.Zero
        }

        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        if (prefs.getBoolean("system_ignore_display_cutout_in_layouts", false)) {
            return Insets.Zero
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return Insets.Zero
        }

        val windowManager = context.getSystemService<WindowManager>() ?: return Insets.Zero

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val cutoutInsets = windowManager.currentWindowMetrics.windowInsets.getInsets(
                WindowInsets.Type.displayCutout() or WindowInsets.Type.systemBars()
            )
            Insets(cutoutInsets.left, cutoutInsets.top, cutoutInsets.right, cutoutInsets.bottom)
        } else {
            @Suppress("DEPRECATION")
            val displayCutout = windowManager.defaultDisplay.cutout ?: return Insets.Zero
            Insets(displayCutout.safeInsetLeft, displayCutout.safeInsetTop, displayCutout.safeInsetRight, displayCutout.safeInsetBottom)
        }
    }

    fun buildUnevenLandscapeLayout(width: Int, height: Int, insets: Insets): ScreenLayout {
        val reserveRails = isTouchControlsEnabled()
        val (mainRect, subRect) = computeUnevenLandscapeScreenRects(
            width = width,
            height = height,
            insets = insets,
            reserveRails = reserveRails,
            reserveTopHotkeys = reserveRails,
            dpFn = ::dp,
        )
        val controls = buildLandscapeControls(width, height, insets)

        return ScreenLayout(
            listOf(
                PositionedLayoutComponent(mainRect, LayoutComponent.TOP_SCREEN),
                PositionedLayoutComponent(subRect, LayoutComponent.BOTTOM_SCREEN),
            ) + controls
        )
    }

    fun buildProportionalLandscapeLayout(width: Int, height: Int, insets: Insets): ScreenLayout {
        val reserveRails = isTouchControlsEnabled()
        val screenRect = computeProportionalLandscapeScreenRect(
            width = width,
            height = height,
            insets = insets,
            reserveRails = reserveRails,
            reserveTopHotkeys = reserveRails,
            dpFn = ::dp,
        )
        val controls = buildLandscapeControls(width, height, insets)

        return ScreenLayout(
            listOf(
                PositionedLayoutComponent(screenRect, LayoutComponent.TOP_SCREEN),
                PositionedLayoutComponent(Rect(0, 0, 0, 0), LayoutComponent.BOTTOM_SCREEN),
            ) + controls
        )
    }

    fun buildFullscreenLandscapeLayout(width: Int, height: Int, insets: Insets): ScreenLayout {
        val screenRect = Rect(0, 0, width, height)
        val controls = buildLandscapeControls(width, height, insets)

        return ScreenLayout(
            listOf(
                PositionedLayoutComponent(screenRect, LayoutComponent.TOP_SCREEN),
                PositionedLayoutComponent(Rect(0, 0, 0, 0), LayoutComponent.BOTTOM_SCREEN),
            ) + controls
        )
    }

    data class LandscapeRailMetrics(
        val safeLeft: Int,
        val safeTop: Int,
        val safeRight: Int,
        val safeBottom: Int,
        val leftRail: Int,
        val rightRail: Int,
        val topReserve: Int,
        val bottomReserve: Int,
        val centerAreaWidth: Int,
        val centerAreaHeight: Int,
        val centerAreaTop: Int,
    )

    data class PortraitLayoutMetrics(
        val safeLeft: Int,
        val safeTop: Int,
        val safeRight: Int,
        val safeBottom: Int,
        val topScreen: Rect,
        val bottomScreen: Rect,
        val controlsReserve: Int,
        val controls: List<PositionedLayoutComponent>,
        val dockBarRect: Rect = Rect(0, 0, 0, 0),
    )

    companion object {
        const val HOTKEY_BASE_DP = 44f
        const val HOTKEY_MIN_DP = 36f
        const val HOTKEY_SYM_MIN_DP = 34f
        const val LANDSCAPE_HOTKEY_MIN_DP = HOTKEY_BASE_DP
        const val LANDSCAPE_HOTKEY_TOP_RESERVE_DP = 102f

        fun buildCenteredStrip(
            centerX: Int,
            y: Int,
            itemSize: Int,
            gap: Int,
            components: List<LayoutComponent>,
        ): List<PositionedLayoutComponent> {
            if (components.isEmpty()) return emptyList()
            val totalWidth = components.size * itemSize + (components.size - 1) * gap
            val startX = centerX - totalWidth / 2
            return components.mapIndexed { index, component ->
                PositionedLayoutComponent(
                    Rect(startX + index * (itemSize + gap), y, itemSize, itemSize),
                    component,
                )
            }
        }

        fun buildTopHotkeyStrips(
            centerX: Int,
            topY: Int,
            betweenWidth: Int,
            rowHeightForCentering: Int,
            dpFn: (Float) -> Int,
        ): List<PositionedLayoutComponent> {
            val baseSize = dpFn(HOTKEY_BASE_DP)
            val minSize = dpFn(HOTKEY_MIN_DP)
            val symMinSize = dpFn(HOTKEY_SYM_MIN_DP)
            val gap = dpFn(5f)
            val all = UNIFIED_BASE_HOTKEYS
            val singleRowW = all.size * baseSize + (all.size - 1) * gap
            if (singleRowW <= betweenWidth) {
                val y = topY + ((rowHeightForCentering - baseSize) / 2).coerceAtLeast(0)
                return buildCenteredStrip(centerX, y, baseSize, gap, all)
            }
            val half = (all.size + 1) / 2
            val row1 = all.take(half)
            val row2 = all.drop(half)
            val maxRowCount = max(row1.size, row2.size)
            val fitSize = ((betweenWidth - (maxRowCount - 1) * gap) / maxRowCount).coerceAtLeast(1)
            val itemSize = when {
                fitSize >= minSize -> fitSize.coerceAtMost(baseSize)
                fitSize >= symMinSize -> fitSize
                else -> fitSize.coerceAtLeast(dpFn(22f))
            }
            val rowGap = dpFn(4f)
            return buildCenteredStrip(centerX, topY, itemSize, gap, row1) +
                buildCenteredStrip(centerX, topY + itemSize + rowGap, itemSize, gap, row2)
        }

        fun computePortraitDualScreenAndControls(
            width: Int,
            height: Int,
            insets: Insets,
            skinEnabled: Boolean = false,
            reserveControls: Boolean = true,
            dpFn: (Float) -> Int,
        ): PortraitLayoutMetrics {
            val safeLeft = insets.left
            val safeTop = insets.top
            val safeRight = insets.right
            val safeBottom = insets.bottom
            val safeWidth = (width - safeLeft - safeRight).coerceAtLeast(dpFn(160f))
            val safeHeight = (height - safeTop - safeBottom).coerceAtLeast(dpFn(240f))

            val spacing4dp = dpFn(4f)
            val lrWidth = dpFn(56f)
            val lrHeight = dpFn(36f)
            val selectStartWidth = dpFn(48f)
            val selectStartHeight = dpFn(32f)
            val maxDpadByWidth = ((safeWidth - selectStartWidth * 2 - spacing4dp - dpFn(12f)) / 2).coerceAtLeast(dpFn(96f))
            val dpadSize = dpFn(124f).coerceAtMost(maxDpadByWidth)

            // Full-width edge-to-edge sharp rectangular horizontal hotkeys dock BELOW bottom screen,
            // strictly ABOVE L/R shoulders and virtual gamepad controls.
            val portraitCenterX = safeLeft + safeWidth / 2
            val dockPadX = dpFn(8f)
            val dockPadY = dpFn(4f)
            val dockAvailW = (safeWidth - dockPadX * 2).coerceAtLeast(dpFn(160f))
            val baseUtilSize = dpFn(HOTKEY_BASE_DP)
            val minUtilSize = dpFn(HOTKEY_MIN_DP)
            val symMinUtilSize = dpFn(HOTKEY_SYM_MIN_DP)
            val utilGap = dpFn(5f)
            val preferredUtilSize = if (safeHeight >= dpFn(680f)) baseUtilSize else minUtilSize
            val singleRowW = UNIFIED_BASE_HOTKEYS.size * preferredUtilSize + (UNIFIED_BASE_HOTKEYS.size - 1) * utilGap
            val isSingleRowDock = singleRowW <= dockAvailW
            val halfCount = (UNIFIED_BASE_HOTKEYS.size + 1) / 2
            val dockItemSize = if (isSingleRowDock) {
                preferredUtilSize
            } else {
                val fit = ((dockAvailW - (halfCount - 1) * utilGap) / halfCount).coerceAtLeast(1)
                fit.coerceIn(min(symMinUtilSize, fit), preferredUtilSize)
            }
            val rowGap = dpFn(4f)
            val dockBarHeight = if (isSingleRowDock) {
                dockItemSize + dockPadY * 2
            } else {
                dockItemSize * 2 + rowGap + dockPadY * 2
            }

            val controlsReserve = if (reserveControls) {
                dockBarHeight + spacing4dp + lrHeight + spacing4dp + dpadSize + spacing4dp
            } else {
                0
            }

            val skinTopInset = if (skinEnabled) dpFn(28f) else 0
            val skinSideInset = if (skinEnabled) dpFn(6f) else 0
            val skinHingeGap = if (skinEnabled) dpFn(24f) else 0

            val screenSafeLeft = max(safeLeft, skinSideInset)
            val screenSafeTop = max(safeTop, skinTopInset)
            val screenSafeRight = max(safeRight, skinSideInset)
            val screenSafeWidth = (width - screenSafeLeft - screenSafeRight).coerceAtLeast(100)
            val availDualHeight = (height - screenSafeTop - safeBottom - skinHingeGap - controlsReserve).coerceAtLeast(dpFn(160f))

            var screenWidth = screenSafeWidth
            var screenHeight = (screenWidth / consoleAspectRatio).toInt()
            var screenMargin = 0
            if (screenHeight * 2 > availDualHeight) {
                screenHeight = availDualHeight / 2
                screenWidth = (screenHeight * consoleAspectRatio).toInt().coerceAtMost(screenSafeWidth)
                screenMargin = (screenSafeWidth - screenWidth) / 2
            }

            val topScreen = Rect(screenSafeLeft + screenMargin, screenSafeTop, screenWidth, screenHeight)
            val bottomScreen = Rect(screenSafeLeft + screenMargin, screenSafeTop + screenHeight + skinHingeGap, screenWidth, screenHeight)

            val screensBottom = bottomScreen.bottom
            val maxDockTop = (height - safeBottom - dpadSize - spacing4dp - lrHeight - spacing4dp - dockBarHeight).coerceAtLeast(screenSafeTop)
            val dockTop = (screensBottom + spacing4dp).coerceAtMost(maxDockTop)
            val dockBarRect = Rect(safeLeft, dockTop, safeWidth, dockBarHeight)
            val lrTop = dockBarRect.bottom + spacing4dp

            val portraitHotkeys = if (isSingleRowDock) {
                buildCenteredStrip(
                    centerX = portraitCenterX,
                    y = dockBarRect.y + dockPadY,
                    itemSize = dockItemSize,
                    gap = utilGap,
                    components = UNIFIED_BASE_HOTKEYS,
                )
            } else {
                val row1 = UNIFIED_BASE_HOTKEYS.take(halfCount)
                val row2 = UNIFIED_BASE_HOTKEYS.drop(halfCount)
                buildCenteredStrip(portraitCenterX, dockBarRect.y + dockPadY, dockItemSize, utilGap, row1) +
                    buildCenteredStrip(portraitCenterX, dockBarRect.y + dockPadY + dockItemSize + rowGap, dockItemSize, utilGap, row2)
            }

            val dpadView = Rect(safeLeft, height - safeBottom - dpadSize, dpadSize, dpadSize)
            val buttonsView = Rect(width - safeRight - dpadSize, height - safeBottom - dpadSize, dpadSize, dpadSize)

            val controls = listOf(
                PositionedLayoutComponent(dpadView, LayoutComponent.DPAD),
                PositionedLayoutComponent(buttonsView, LayoutComponent.BUTTONS),
                PositionedLayoutComponent(Rect(safeLeft, lrTop, lrWidth, lrHeight), LayoutComponent.BUTTON_L),
                PositionedLayoutComponent(Rect(width - safeRight - lrWidth, lrTop, lrWidth, lrHeight), LayoutComponent.BUTTON_R),
                PositionedLayoutComponent(Rect(portraitCenterX - selectStartWidth - spacing4dp / 2, height - safeBottom - selectStartHeight, selectStartWidth, selectStartHeight), LayoutComponent.BUTTON_SELECT),
                PositionedLayoutComponent(Rect(portraitCenterX + spacing4dp / 2, height - safeBottom - selectStartHeight, selectStartWidth, selectStartHeight), LayoutComponent.BUTTON_START),
            ) + portraitHotkeys

            return PortraitLayoutMetrics(
                safeLeft = safeLeft,
                safeTop = safeTop,
                safeRight = safeRight,
                safeBottom = safeBottom,
                topScreen = topScreen,
                bottomScreen = bottomScreen,
                controlsReserve = controlsReserve,
                controls = controls,
                dockBarRect = dockBarRect,
            )
        }

        val UNIFIED_BASE_HOTKEYS: List<LayoutComponent> = listOf(
            LayoutComponent.BUTTON_PAUSE,
            LayoutComponent.BUTTON_QUICK_SAVE,
            LayoutComponent.BUTTON_QUICK_LOAD,
            LayoutComponent.BUTTON_REWIND,
            LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE,
            LayoutComponent.BUTTON_SCREENSHOT,
            LayoutComponent.BUTTON_TRANSLATE,
            LayoutComponent.BUTTON_SWAP_SCREENS,
            LayoutComponent.BUTTON_MICROPHONE_TOGGLE,
            LayoutComponent.BUTTON_HINGE,
            LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT,
            LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS,
        )

        fun effectiveInsets(insets: Insets, dpFn: (Float) -> Int): Insets {
            val minBottom = dpFn(4f)
            val minTop = dpFn(8f)
            val minSide = dpFn(6f)
            return Insets(
                left = max(insets.left, minSide),
                top = max(insets.top, minTop),
                right = max(insets.right, minSide),
                bottom = max(insets.bottom, minBottom),
            )
        }

        fun computeLandscapeRailMetrics(
            width: Int,
            height: Int,
            insets: Insets,
            reserveRails: Boolean,
            reserveTopHotkeys: Boolean = reserveRails,
            dpFn: (Float) -> Int,
        ): LandscapeRailMetrics {
            val safe = effectiveInsets(insets, dpFn)
            val safeLeft = safe.left
            val safeTop = safe.top
            val safeRight = safe.right
            val safeBottom = safe.bottom
            val safeWidth = (width - safeLeft - safeRight).coerceAtLeast(dpFn(240f))
            val safeHeight = (height - safeTop - safeBottom).coerceAtLeast(dpFn(180f))

            val shouldReserveSideRails = reserveRails && safeWidth >= dpFn(480f)
            val dpadSize = dpFn(126f)
            val leftRail = if (shouldReserveSideRails) dpadSize + dpFn(8f) else 0
            val rightRail = if (shouldReserveSideRails) dpadSize + dpFn(8f) else 0

            val lrWidth = dpFn(56f)
            val lrHeight = dpFn(38f)
            val utilSize = dpFn(34f)
            val utilGap = dpFn(5f)
            val betweenLR = (safeWidth - 2 * (lrWidth + dpFn(8f))).coerceAtLeast(dpFn(120f))
            val singleRowW = UNIFIED_BASE_HOTKEYS.size * utilSize + (UNIFIED_BASE_HOTKEYS.size - 1) * utilGap
            val hotkeyRows = if (singleRowW <= betweenLR) 1 else 2

            // Hotkeys and Select/Start sit in the side pillars when side rails are active,
            // so topReserve/bottomReserve stay 0 and centered screens fill 0..height vertically.
            val landscapeHotkeyReservePx = dpFn(LANDSCAPE_HOTKEY_TOP_RESERVE_DP).coerceAtMost((safeHeight * 0.28f).toInt())
            val topReserve = if (!shouldReserveSideRails && reserveTopHotkeys) {
                val needed = if (hotkeyRows == 1) max(lrHeight, utilSize) + dpFn(6f) else utilSize * 2 + dpFn(10f)
                needed.coerceAtMost(landscapeHotkeyReservePx.coerceAtLeast(needed))
            } else {
                0
            }
            val bottomReserve = 0

            val centerAreaWidth = (safeWidth - leftRail - rightRail).coerceAtLeast(dpFn(200f))
            val fullScreenTop = safeTop
            val fullScreenHeight = (height - safeTop - safeBottom).coerceAtLeast(1)
            val centerAreaHeight = if (topReserve == 0 && bottomReserve == 0) {
                fullScreenHeight
            } else {
                (safeHeight - topReserve - bottomReserve).coerceAtLeast((safeHeight * 0.60f).toInt())
            }
            val centerAreaTop = if (topReserve == 0 && bottomReserve == 0) fullScreenTop else safeTop + topReserve

            return LandscapeRailMetrics(
                safeLeft = safeLeft,
                safeTop = safeTop,
                safeRight = safeRight,
                safeBottom = safeBottom,
                leftRail = leftRail,
                rightRail = rightRail,
                topReserve = topReserve,
                bottomReserve = bottomReserve,
                centerAreaWidth = centerAreaWidth,
                centerAreaHeight = centerAreaHeight,
                centerAreaTop = centerAreaTop,
            )
        }

        const val LANDSCAPE_VERTICAL_DEFAULT_MIGRATION_KEY = "pref_ds_landscape_vertical_default_v1"

        fun computeLandscapeDualScreenRects(
            width: Int,
            height: Int,
            insets: Insets,
            reserveRails: Boolean,
            reserveTopHotkeys: Boolean = reserveRails,
            dpFn: (Float) -> Int,
        ): Pair<Rect, Rect> {
            val m = computeLandscapeRailMetrics(width, height, insets, reserveRails, reserveTopHotkeys, dpFn)
            val gapPx = dpFn(2f)
            var screenHeight = ((m.centerAreaHeight - gapPx) / 2).coerceAtLeast(60)
            var screenWidth = (screenHeight * consoleAspectRatio).toInt()
            if (screenWidth > m.centerAreaWidth) {
                screenWidth = m.centerAreaWidth
                screenHeight = (screenWidth / consoleAspectRatio).toInt().coerceAtLeast(48)
            }
            val totalHeight = screenHeight * 2 + gapPx
            val alignedLeft = m.safeLeft + m.leftRail + ((m.centerAreaWidth - screenWidth) / 2).coerceAtLeast(0)
            val alignedTop = m.centerAreaTop + ((m.centerAreaHeight - totalHeight) / 2).coerceAtLeast(0)
            return Rect(alignedLeft, alignedTop, screenWidth, screenHeight) to
                Rect(alignedLeft, alignedTop + screenHeight + gapPx, screenWidth, screenHeight)
        }

        fun computeUnevenLandscapeScreenRects(
            width: Int,
            height: Int,
            insets: Insets,
            reserveRails: Boolean,
            reserveTopHotkeys: Boolean = reserveRails,
            dpFn: (Float) -> Int,
        ): Pair<Rect, Rect> {
            val m = computeLandscapeRailMetrics(width, height, insets, reserveRails, reserveTopHotkeys, dpFn)
            val gap = dpFn(8f)
            var mainW = (m.centerAreaHeight * consoleAspectRatio).toInt()
            var mainH = m.centerAreaHeight
            val maxMainW = (m.centerAreaWidth * 0.64f).toInt()
            if (mainW > maxMainW) {
                mainW = maxMainW
                mainH = (mainW / consoleAspectRatio).toInt()
            }
            val subMaxW = (m.centerAreaWidth - mainW - gap).coerceAtLeast(dpFn(84f))
            val desiredSubW = (mainH * 0.62f * consoleAspectRatio).toInt().coerceAtLeast(dpFn(84f))
            val subW = subMaxW.coerceAtMost(desiredSubW)
            val subH = (subW / consoleAspectRatio).toInt().coerceAtMost((m.centerAreaHeight - dpFn(24f)).coerceAtLeast(60))
            val combinedW = mainW + gap + subW
            val startX = m.safeLeft + m.leftRail + ((m.centerAreaWidth - combinedW) / 2).coerceAtLeast(0)
            val mainY = m.centerAreaTop + ((m.centerAreaHeight - mainH) / 2).coerceAtLeast(0)
            return Rect(startX, mainY, mainW, mainH) to Rect(startX + mainW + gap, mainY, subW, subH)
        }

        fun computeProportionalLandscapeScreenRect(
            width: Int,
            height: Int,
            insets: Insets,
            reserveRails: Boolean,
            reserveTopHotkeys: Boolean = reserveRails,
            dpFn: (Float) -> Int,
        ): Rect {
            val m = computeLandscapeRailMetrics(width, height, insets, reserveRails, reserveTopHotkeys, dpFn)
            var sWidth = (m.centerAreaHeight * consoleAspectRatio).toInt()
            var sHeight = m.centerAreaHeight
            if (sWidth > m.centerAreaWidth) {
                sWidth = m.centerAreaWidth
                sHeight = (sWidth / consoleAspectRatio).toInt()
            }
            val x = m.safeLeft + m.leftRail + ((m.centerAreaWidth - sWidth) / 2).coerceAtLeast(0)
            val y = m.centerAreaTop + ((m.centerAreaHeight - sHeight) / 2).coerceAtLeast(0)
            return Rect(x, y, sWidth, sHeight)
        }
    }
}