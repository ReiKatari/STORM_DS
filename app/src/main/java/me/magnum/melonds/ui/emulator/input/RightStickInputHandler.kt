package me.magnum.melonds.ui.emulator.input

import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import me.magnum.melonds.MelonEmulator
import me.magnum.melonds.common.vibration.TouchVibrator
import me.magnum.melonds.domain.model.Input
import me.magnum.melonds.domain.model.Point
import me.magnum.melonds.domain.model.layout.RightStickMode
import me.magnum.melonds.ui.emulator.input.view.RightStickView
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

class RightStickInputHandler(
    inputListener: IInputListener,
    private val mode: RightStickMode,
    enableHapticFeedback: Boolean,
    touchVibrator: TouchVibrator,
) : FeedbackInputHandler(inputListener, enableHapticFeedback, touchVibrator) {

    companion object {
        private const val DIGITAL_DEADZONE = 0.28f
        private const val TOUCH_DEADZONE = 0.12f
        private const val TOUCH_SPEED_PX_PER_TICK = 5.5f
        private const val TOUCH_TICK_MS = 16L
    }

    private var pointerId = MotionEvent.INVALID_POINTER_ID
    private var activeView: RightStickView? = null
    private val pressedInputs = mutableSetOf<Input>()
    private val newPressedInputs = mutableSetOf<Input>()

    private var normX = 0f
    private var normY = 0f
    private var touchActive = false
    private var cursorX = 128f
    private var cursorY = 96f
    private val touchPoint = Point(128, 96)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val cameraTickRunnable = object : Runnable {
        override fun run() {
            if (!touchActive) return
            stepTouchCamera()
            mainHandler.postDelayed(this, TOUCH_TICK_MS)
        }
    }

    override fun onTouch(v: View, event: MotionEvent): Boolean {
        val stick = v as? RightStickView ?: return false
        activeView = stick

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (pointerId == MotionEvent.INVALID_POINTER_ID) {
                    val actionIdx = event.actionIndex
                    pointerId = event.getPointerId(actionIdx)
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    if (mode == RightStickMode.TOUCH_CAMERA) {
                        startTouchCamera()
                    }
                    updateStickPosition(stick, event, actionIdx)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val index = if (pointerId != MotionEvent.INVALID_POINTER_ID) {
                    event.findPointerIndex(pointerId)
                } else {
                    -1
                }
                if (index >= 0) {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    updateStickPosition(stick, event, index)
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.getPointerId(event.actionIndex) == pointerId) {
                    release()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                release()
            }
        }
        return true
    }

    private fun updateStickPosition(stick: RightStickView, event: MotionEvent, index: Int) {
        val radius = stick.travelRadius.coerceAtLeast(1f)
        val rawX = (event.getX(index) - stick.width / 2f) / radius
        val rawY = (event.getY(index) - stick.height / 2f) / radius
        val length = hypot(rawX, rawY).coerceAtLeast(1f)
        normX = (rawX / length).coerceIn(-1f, 1f)
        normY = (rawY / length).coerceIn(-1f, 1f)
        stick.setAxes(normX, normY)

        if (mode != RightStickMode.TOUCH_CAMERA) {
            updateDigitalInputs(stick, normX, normY)
        }
    }

    private fun updateDigitalInputs(view: View, x: Float, y: Float) {
        newPressedInputs.clear()
        val mag = hypot(x, y)
        if (mag >= DIGITAL_DEADZONE) {
            var angle = Math.toDegrees(atan2(y.toDouble(), x.toDouble())).toFloat()
            if (angle < 0f) angle += 360f

            when (mode) {
                RightStickMode.DPAD -> map8Way(angle, Input.UP, Input.RIGHT, Input.DOWN, Input.LEFT)
                RightStickMode.ABXY -> map8Way(angle, Input.X, Input.A, Input.B, Input.Y)
                RightStickMode.L_R -> {
                    if (x < -DIGITAL_DEADZONE) newPressedInputs.add(Input.L)
                    else if (x > DIGITAL_DEADZONE) newPressedInputs.add(Input.R)
                }
                RightStickMode.TOUCH_CAMERA -> {}
            }
        }

        var releasedAny = false
        val toRelease = pressedInputs.filterNot { it in newPressedInputs }
        for (input in toRelease) {
            inputListener.onKeyReleased(input)
            releasedAny = true
        }
        if (releasedAny) {
            performHapticFeedback(view, HapticFeedbackType.KEY_RELEASE)
        }

        var pressedAny = false
        val toPress = newPressedInputs.filterNot { it in pressedInputs }
        for (input in toPress) {
            inputListener.onKeyPress(input)
            pressedAny = true
        }
        if (pressedAny) {
            performHapticFeedback(view, HapticFeedbackType.KEY_PRESS)
        }

        pressedInputs.clear()
        pressedInputs.addAll(newPressedInputs)
    }

    private fun map8Way(angle: Float, up: Input, right: Input, down: Input, left: Input) {
        when {
            angle >= 337.5f || angle < 22.5f -> newPressedInputs.add(right)
            angle in 22.5f..67.5f -> {
                newPressedInputs.add(right)
                newPressedInputs.add(down)
            }
            angle in 67.5f..112.5f -> newPressedInputs.add(down)
            angle in 112.5f..157.5f -> {
                newPressedInputs.add(down)
                newPressedInputs.add(left)
            }
            angle in 157.5f..202.5f -> newPressedInputs.add(left)
            angle in 202.5f..247.5f -> {
                newPressedInputs.add(left)
                newPressedInputs.add(up)
            }
            angle in 247.5f..292.5f -> newPressedInputs.add(up)
            angle in 292.5f..337.5f -> {
                newPressedInputs.add(up)
                newPressedInputs.add(right)
            }
        }
    }

    private fun startTouchCamera() {
        cursorX = 128f
        cursorY = 96f
        if (!touchActive) {
            touchActive = true
            inputListener.onKeyPress(Input.TOUCHSCREEN)
        }
        touchPoint.x = 128
        touchPoint.y = 96
        inputListener.onTouch(touchPoint)
        mainHandler.removeCallbacks(cameraTickRunnable)
        mainHandler.postDelayed(cameraTickRunnable, TOUCH_TICK_MS)
    }

    private fun stepTouchCamera() {
        if (!touchActive) return
        val mag = hypot(normX, normY)
        if (mag < TOUCH_DEADZONE) return

        cursorX += normX * TOUCH_SPEED_PX_PER_TICK
        cursorY += normY * TOUCH_SPEED_PX_PER_TICK

        if (cursorX < 8f || cursorX > 247f || cursorY < 8f || cursorY > 183f) {
            // Re-anchor to center so 360-degree FPS / camera rotation remains continuous
            inputListener.onKeyReleased(Input.TOUCHSCREEN)
            MelonEmulator.onScreenRelease()
            cursorX = 128f
            cursorY = 96f
            touchPoint.x = 128
            touchPoint.y = 96
            inputListener.onKeyPress(Input.TOUCHSCREEN)
            inputListener.onTouch(touchPoint)
            return
        }

        touchPoint.x = cursorX.roundToInt().coerceIn(0, 255)
        touchPoint.y = cursorY.roundToInt().coerceIn(0, 191)
        inputListener.onTouch(touchPoint)
    }

    fun release() {
        mainHandler.removeCallbacks(cameraTickRunnable)
        if (touchActive) {
            inputListener.onKeyReleased(Input.TOUCHSCREEN)
            MelonEmulator.onScreenRelease()
            touchActive = false
        }
        if (pressedInputs.isNotEmpty()) {
            pressedInputs.forEach { inputListener.onKeyReleased(it) }
            pressedInputs.clear()
        }
        newPressedInputs.clear()
        normX = 0f
        normY = 0f
        activeView?.setAxes(0f, 0f)
        activeView = null
        pointerId = MotionEvent.INVALID_POINTER_ID
    }
}
