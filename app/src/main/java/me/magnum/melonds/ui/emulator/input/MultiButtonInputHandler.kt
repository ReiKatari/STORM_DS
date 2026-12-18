package me.magnum.melonds.ui.emulator.input

import android.view.MotionEvent
import android.view.View
import me.magnum.melonds.common.vibration.TouchVibrator
import me.magnum.melonds.domain.model.Input
import me.magnum.melonds.domain.model.Point
import kotlin.math.atan2
import kotlin.math.pow
import kotlin.math.sqrt

abstract class MultiButtonInputHandler(
    inputListener: IInputListener,
    enableHapticFeedback: Boolean,
    touchVibrator: TouchVibrator
) : FeedbackInputHandler(inputListener, enableHapticFeedback, touchVibrator) {

    private var areDimensionsInitialized = false
    private var viewWidth = 0
    private var viewHeight = 0
    private val buttonCircles = mutableListOf<ButtonCircle>()
    private val pressedInputs = mutableListOf<Input>()
    private val newPressedInputs = mutableListOf<Input>()
    private val tempInputList = mutableListOf<Input>()
    private var activeView: View? = null

    open val isRadialDpad: Boolean = false
    open fun isFloatingStickMode(view: View): Boolean = false
    private var floatingOriginX = 0f
    private var floatingOriginY = 0f
    private var isFloatingActive = false

    override fun onTouch(v: View, event: MotionEvent): Boolean {
        activeView = v
        if (!areDimensionsInitialized || viewWidth != v.width || viewHeight != v.height) {
            viewWidth = v.width
            viewHeight = v.height
            initDimensions(v.width, v.height)
            areDimensionsInitialized = true
        }

        newPressedInputs.clear()

        val floating = isRadialDpad && isFloatingStickMode(v)
        var floatingThumbX = 0f
        var floatingThumbY = 0f

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_POINTER_DOWN -> {
                v.parent?.requestDisallowInterceptTouchEvent(true)
                if (floating && (!isFloatingActive || event.actionMasked == MotionEvent.ACTION_DOWN)) {
                    floatingOriginX = event.x
                    floatingOriginY = event.y
                    isFloatingActive = true
                }
                val pointerCount = event.pointerCount
                for (i in 0 until pointerCount) {
                    val px = event.getX(i)
                    val py = event.getY(i)
                    if (i == 0) {
                        floatingThumbX = px
                        floatingThumbY = py
                    }

                    if (isRadialDpad) {
                        processRadialDpad(px, py, newPressedInputs, floating)
                    } else {
                        processAccurateButtons(px, py, newPressedInputs)
                    }
                }
                if (floating) {
                    (v as? me.magnum.melonds.ui.common.views.ModernDpadView)?.updateFloatingStickState(
                        true, floatingOriginX, floatingOriginY, floatingThumbX, floatingThumbY
                    )
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val actionIndex = event.actionIndex
                val pointerCount = event.pointerCount
                if (pointerCount > 1) {
                    for (i in 0 until pointerCount) {
                        if (i == actionIndex) continue
                        val px = event.getX(i)
                        val py = event.getY(i)

                        if (isRadialDpad) {
                            processRadialDpad(px, py, newPressedInputs, floating)
                        } else {
                            processAccurateButtons(px, py, newPressedInputs)
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                newPressedInputs.clear()
                isFloatingActive = false
                if (floating) {
                    (v as? me.magnum.melonds.ui.common.views.ModernDpadView)?.updateFloatingStickState(
                        false, 0f, 0f, 0f, 0f
                    )
                }
                activeView = null
            }
        }

        // Keys to release
        tempInputList.clear()
        pressedInputs.filterNotTo(tempInputList) {
            it in newPressedInputs
        }.forEach {
            inputListener.onKeyReleased(it)
        }

        if (tempInputList.isNotEmpty()) {
            performHapticFeedback(v, HapticFeedbackType.KEY_RELEASE)
        }

        // Keys to press
        tempInputList.clear()
        newPressedInputs.filterNotTo(tempInputList) {
            it in pressedInputs
        }.forEach {
            inputListener.onKeyPress(it)
        }

        if (tempInputList.isNotEmpty()) {
            performHapticFeedback(v, HapticFeedbackType.KEY_PRESS)
        }

        pressedInputs.clear()
        pressedInputs.addAll(newPressedInputs)

        (v as? me.magnum.melonds.ui.common.views.IAnimatedInputView)?.updatePressedInputs(newPressedInputs.toSet())

        return true
    }

    fun release() {
        if (pressedInputs.isNotEmpty()) {
            pressedInputs.forEach {
                inputListener.onKeyReleased(it)
            }
            pressedInputs.clear()
        }
        newPressedInputs.clear()
        (activeView as? me.magnum.melonds.ui.common.views.IAnimatedInputView)?.updatePressedInputs(emptySet())
        activeView = null
    }

    private fun processAccurateButtons(px: Float, py: Float, outInputs: MutableList<Input>) {
        if (buttonCircles.isEmpty()) {
            if (viewWidth > 0 && viewHeight > 0) {
                initDimensions(viewWidth, viewHeight)
            }
            if (buttonCircles.isEmpty()) return
        }

        // Compute distance from touch to each button
        val distances = buttonCircles.map { circle ->
            val dist = sqrt((px - circle.center.x).pow(2) + (py - circle.center.y).pow(2))
            circle to dist
        }.sortedBy { it.second }

        val closest = distances[0]
        val hitRadius = sqrt(closest.first.radiusSquared)
        val maxReach = hitRadius * 1.55f

        if (closest.second <= maxReach) {
            val d0 = closest.second
            if (closest.first.input !in outInputs) {
                outInputs.add(closest.first.input)
            }
            // Combo presses (e.g. between X and A, A and B, etc.)
            for (i in 1 until distances.size) {
                val candidate = distances[i]
                if (candidate.second <= hitRadius * 1.45f && (candidate.second - d0) <= hitRadius * 0.70f) {
                    if (candidate.first.input !in outInputs) {
                        outInputs.add(candidate.first.input)
                    }
                }
            }
        }
    }

    private fun processRadialDpad(px: Float, py: Float, outInputs: MutableList<Input>, useFloatingOrigin: Boolean = false) {
        val cx = if (useFloatingOrigin) floatingOriginX else viewWidth / 2f
        val cy = if (useFloatingOrigin) floatingOriginY else viewHeight / 2f
        val dx = px - cx
        val dy = py - cy
        val dist = sqrt(dx * dx + dy * dy)
        val deadzone = viewWidth * (if (useFloatingOrigin) 0.06f else 0.10f)

        if (dist < deadzone) return

        var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        if (angle < 0) angle += 360f

        when {
            angle >= 337.5f || angle < 22.5f -> {
                outInputs.add(getRightInput())
            }
            angle in 22.5f..67.5f -> {
                outInputs.add(getRightInput())
                outInputs.add(getBottomInput())
            }
            angle in 67.5f..112.5f -> {
                outInputs.add(getBottomInput())
            }
            angle in 112.5f..157.5f -> {
                outInputs.add(getBottomInput())
                outInputs.add(getLeftInput())
            }
            angle in 157.5f..202.5f -> {
                outInputs.add(getLeftInput())
            }
            angle in 202.5f..247.5f -> {
                outInputs.add(getLeftInput())
                outInputs.add(getTopInput())
            }
            angle in 247.5f..292.5f -> {
                outInputs.add(getTopInput())
            }
            angle in 292.5f..337.5f -> {
                outInputs.add(getTopInput())
                outInputs.add(getRightInput())
            }
        }
    }

    protected abstract fun getTopInput(): Input
    protected abstract fun getBottomInput(): Input
    protected abstract fun getLeftInput(): Input
    protected abstract fun getRightInput(): Input

    protected fun setButtonCircle(input: Input, center: Point, radiusSquared: Float) {
        buttonCircles.removeAll { it.input == input }
        buttonCircles.add(ButtonCircle(input, center, radiusSquared))
    }

    protected open fun initDimensions(width: Int, height: Int) {
        val cx = width / 2f
        val cy = height / 2f
        val size = kotlin.math.min(width, height).toFloat()
        val offset = size * 0.285f
        val hitRadius = size * 0.24f
        val radiusSquared = hitRadius * hitRadius

        buttonCircles.clear()
        buttonCircles.add(ButtonCircle(getRightInput(), Point((cx + offset).toInt(), cy.toInt()), radiusSquared))
        buttonCircles.add(ButtonCircle(getBottomInput(), Point(cx.toInt(), (cy + offset).toInt()), radiusSquared))
        buttonCircles.add(ButtonCircle(getTopInput(), Point(cx.toInt(), (cy - offset).toInt()), radiusSquared))
        buttonCircles.add(ButtonCircle(getLeftInput(), Point((cx - offset).toInt(), cy.toInt()), radiusSquared))
    }

    private data class ButtonCircle(
        val input: Input,
        val center: Point,
        val radiusSquared: Float
    )
}