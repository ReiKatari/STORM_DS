package me.magnum.melonds.ui.emulator.input

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import me.magnum.melonds.common.vibration.TouchVibrator
import me.magnum.melonds.domain.model.Input
import me.magnum.melonds.ui.common.views.IAnimatedInputView

/**
 * Unified 3-gesture controller for Fast Forward and Rewind hotkeys (Rule 27):
 * - Single short tap (< 260ms): toggle ON / OFF
 * - Press-and-hold (>= 260ms): momentary active while held, turns OFF on release (NO radial wheel)
 * - Fast double-tap (<= 280ms): restores pre-tap state cleanly and opens Circular Speed Radial Wheel
 */
class SpeedHotkeyGestureController(
    private val holdThresholdMs: Long = DEFAULT_HOLD_THRESHOLD_MS,
    private val doubleTapWindowMs: Long = DEFAULT_DOUBLE_TAP_WINDOW_MS,
    private val immediateHold: Boolean = false,
    private val nowMs: () -> Long = { SystemClock.uptimeMillis() },
    private val scheduleDelayed: (delayMs: Long, action: () -> Unit) -> CancellableHandle,
    private val isActive: () -> Boolean,
    private val onSetActive: (Boolean) -> Unit,
    private val onOpenRadialWheel: () -> Unit,
) {
    fun interface CancellableHandle {
        fun cancel()
    }

    companion object {
        const val DEFAULT_HOLD_THRESHOLD_MS = 260L
        const val DEFAULT_DOUBLE_TAP_WINDOW_MS = 450L
    }

    private var isPointerDown = false
    private var isHoldActivated = false
    private var ignoreUntilUp = false
    private var downTimestampMs = 0L
    private var preTapActiveState = false
    private var lastShortTapUpMs = -1L
    private var lastTapPreState = false
    private var holdHandle: CancellableHandle? = null

    fun onPointerDown() {
        val now = nowMs()
        holdHandle?.cancel()
        holdHandle = null

        if (lastShortTapUpMs >= 0L && (now - lastShortTapUpMs) <= doubleTapWindowMs) {
            lastShortTapUpMs = -1L
            isPointerDown = true
            isHoldActivated = false
            ignoreUntilUp = true
            if (isActive() != lastTapPreState) {
                onSetActive(lastTapPreState)
            }
            onOpenRadialWheel()
            return
        }

        ignoreUntilUp = false
        isPointerDown = true
        isHoldActivated = false
        downTimestampMs = now
        preTapActiveState = isActive()
        if (immediateHold && !preTapActiveState) {
            onSetActive(true)
        }
        holdHandle = scheduleDelayed(holdThresholdMs) {
            onHoldThresholdReached()
        }
    }

    fun onPointerUp() {
        val now = nowMs()
        holdHandle?.cancel()
        holdHandle = null

        if (!isPointerDown) return
        isPointerDown = false

        if (ignoreUntilUp) {
            ignoreUntilUp = false
            return
        }

        val elapsed = now - downTimestampMs
        if (isHoldActivated || elapsed >= holdThresholdMs) {
            isHoldActivated = false
            lastShortTapUpMs = -1L
            onSetActive(false)
        } else {
            val nextActive = !preTapActiveState
            lastTapPreState = preTapActiveState
            lastShortTapUpMs = now
            onSetActive(nextActive)
        }
    }

    fun onCancel() {
        holdHandle?.cancel()
        holdHandle = null
        val wasHold = isHoldActivated
        val shouldRevertImmediate = immediateHold && !preTapActiveState && !ignoreUntilUp
        isPointerDown = false
        isHoldActivated = false
        ignoreUntilUp = false
        lastShortTapUpMs = -1L
        if (wasHold || shouldRevertImmediate) {
            onSetActive(false)
        }
    }

    private fun onHoldThresholdReached() {
        if (!isPointerDown || ignoreUntilUp) return
        isHoldActivated = true
        lastShortTapUpMs = -1L
        onSetActive(true)
    }
}

/**
 * Coordinates mutual exclusion between Fast Forward and Rewind speed modes:
 * activating one immediately deactivates the other.
 */
class SpeedHotkeyMutualExclusionCoordinator(
    private val setFastForwardActive: (Boolean) -> Unit,
    private val setRewindActive: (Boolean) -> Unit,
) {
    var fastForwardActive: Boolean = false
        private set
    var rewindActive: Boolean = false
        private set

    fun setFastForward(active: Boolean) {
        if (active) {
            if (rewindActive) {
                rewindActive = false
                setRewindActive(false)
            }
            fastForwardActive = true
            setFastForwardActive(true)
        } else {
            fastForwardActive = false
            setFastForwardActive(false)
        }
    }

    fun setRewind(active: Boolean) {
        if (active) {
            if (fastForwardActive) {
                fastForwardActive = false
                setFastForwardActive(false)
            }
            rewindActive = true
            setRewindActive(true)
        } else {
            rewindActive = false
            setRewindActive(false)
        }
    }
}

/**
 * Android View.OnTouchListener bridging touch events to [SpeedHotkeyGestureController]
 * with haptic feedback and animated button glow updates.
 */
class SpeedHotkeyTouchListener(
    inputListener: IInputListener,
    private val input: Input,
    enableHapticFeedback: Boolean,
    touchVibrator: TouchVibrator,
    isActive: () -> Boolean,
    onSetActive: (Boolean) -> Unit,
    onOpenRadialWheel: () -> Unit,
    immediateHold: Boolean = false,
) : FeedbackInputHandler(inputListener, enableHapticFeedback, touchVibrator) {

    private val handler = Handler(Looper.getMainLooper())
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var activeView: View? = null

    private val controller = SpeedHotkeyGestureController(
        immediateHold = immediateHold,
        scheduleDelayed = { delayMs, action ->
            val runnable = Runnable { action() }
            handler.postDelayed(runnable, delayMs)
            SpeedHotkeyGestureController.CancellableHandle {
                handler.removeCallbacks(runnable)
            }
        },
        isActive = isActive,
        onSetActive = onSetActive,
        onOpenRadialWheel = onOpenRadialWheel,
    )

    override fun onTouch(v: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                v.parent?.requestDisallowInterceptTouchEvent(true)
                if (activePointerId != MotionEvent.INVALID_POINTER_ID) return true
                activeView = v
                activePointerId = event.getPointerId(event.actionIndex)
                v.isPressed = true
                (v as? IAnimatedInputView)?.updatePressedInputs(setOf(input))
                performHapticFeedback(v, HapticFeedbackType.KEY_PRESS)
                controller.onPointerDown()
            }
            MotionEvent.ACTION_MOVE -> {
                v.parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val pointerId = event.getPointerId(event.actionIndex)
                if (pointerId == activePointerId || event.pointerCount <= 1) {
                    finishTouch(v)
                }
            }
            MotionEvent.ACTION_UP -> {
                finishTouch(v)
            }
            MotionEvent.ACTION_CANCEL -> {
                release()
            }
        }
        return true
    }

    private fun finishTouch(v: View) {
        activePointerId = MotionEvent.INVALID_POINTER_ID
        v.isPressed = false
        (v as? IAnimatedInputView)?.updatePressedInputs(emptySet())
        controller.onPointerUp()
        performHapticFeedback(v, HapticFeedbackType.KEY_RELEASE)
        activeView = null
    }

    fun release() {
        activePointerId = MotionEvent.INVALID_POINTER_ID
        activeView?.let { v ->
            v.isPressed = false
            (v as? IAnimatedInputView)?.updatePressedInputs(emptySet())
        }
        activeView = null
        controller.onCancel()
    }
}
