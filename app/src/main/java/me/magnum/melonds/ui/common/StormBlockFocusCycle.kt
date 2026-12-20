package me.magnum.melonds.ui.common

import android.graphics.Rect
import android.os.Build
import android.view.View
import android.view.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

/**
 * Block 22 reusable focus-block cycler for gamepad L1/R1 and keyboard Tab/Shift+Tab navigation
 * across settings, pause menu, and home UI sections.
 */
class StormBlockFocusCycle(val blocks: List<FocusRequester>) {
    var currentIndex: Int = 0
        private set

    fun focusBlock(index: Int): Boolean {
        if (blocks.isEmpty()) return false
        val size = blocks.size
        val normalized = ((index % size) + size) % size
        currentIndex = normalized
        return runCatching {
            blocks[normalized].requestFocus()
            true
        }.getOrDefault(false)
    }

    fun moveNext(): Boolean {
        if (blocks.isEmpty()) return false
        return focusBlock(currentIndex + 1)
    }

    fun movePrev(): Boolean {
        if (blocks.isEmpty()) return false
        return focusBlock(currentIndex - 1)
    }

    fun syncActiveBlock(index: Int) {
        if (blocks.isEmpty()) return
        val size = blocks.size
        currentIndex = ((index % size) + size) % size
    }

    fun handleKeyEvent(event: KeyEvent): Boolean {
        if (blocks.isEmpty() || event.type != KeyEventType.KeyDown) {
            return false
        }
        if (event.nativeKeyEvent.repeatCount > 0) {
            return false
        }
        return when (event.key) {
            Key.ButtonL1 -> movePrev()
            Key.ButtonR1 -> moveNext()
            Key.Tab -> if (event.isShiftPressed) movePrev() else moveNext()
            else -> false
        }
    }

    companion object {
        /**
         * Checks whether an on-screen software keyboard (IME) is currently visible.
         * Safe across Android API 21 through API 35 without deprecated WindowManager crashes.
         */
        fun isSoftwareKeyboardVisible(decorView: View?): Boolean {
            if (decorView == null || !decorView.isAttachedToWindow) {
                return false
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val insets = decorView.rootWindowInsets
                if (insets != null) {
                    return insets.isVisible(WindowInsets.Type.ime())
                }
            }

            val rootHeight = decorView.rootView?.height ?: decorView.height
            if (rootHeight <= 0) {
                return false
            }
            val visibleFrame = Rect()
            decorView.getWindowVisibleDisplayFrame(visibleFrame)
            val obscuredHeight = rootHeight - visibleFrame.bottom
            val minKeyboardPx = (100f * decorView.resources.displayMetrics.density).toInt()
            return obscuredHeight > minKeyboardPx && obscuredHeight > (rootHeight * 0.15f)
        }
    }
}

@Composable
fun rememberStormBlockFocusCycle(blockCount: Int): StormBlockFocusCycle {
    return remember(blockCount) {
        val count = if (blockCount < 0) 0 else blockCount
        StormBlockFocusCycle(List(count) { FocusRequester() })
    }
}

fun Modifier.stormBlockFocusCycle(cycle: StormBlockFocusCycle): Modifier {
    return onPreviewKeyEvent { event ->
        cycle.handleKeyEvent(event)
    }
}

/**
 * Top-level helper forwarding to StormBlockFocusCycle.isSoftwareKeyboardVisible for direct imports.
 */
fun isSoftwareKeyboardVisible(decorView: View?): Boolean {
    return StormBlockFocusCycle.isSoftwareKeyboardVisible(decorView)
}
