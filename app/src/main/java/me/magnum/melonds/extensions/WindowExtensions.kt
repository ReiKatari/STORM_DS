package me.magnum.melonds.extensions

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

inline val Window.insetsControllerCompat: WindowInsetsControllerCompat?
    get() = WindowCompat.getInsetsController(this, decorView)

fun Window.applyImmersiveFullscreen() {
    WindowCompat.setDecorFitsSystemWindows(this, false)
    @Suppress("DEPRECATION")
    run {
        statusBarColor = Color.TRANSPARENT
        navigationBarColor = Color.TRANSPARENT
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        isNavigationBarContrastEnforced = false
        isStatusBarContrastEnforced = false
    }
    val controller = WindowCompat.getInsetsController(this, decorView)
    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    controller.hide(WindowInsetsCompat.Type.systemBars())

    @Suppress("DEPRECATION")
    decorView.systemUiVisibility = (
        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_FULLSCREEN
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        attributes = attributes.apply {
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }
}

fun Window.installImmersiveGuard() {
    decorView.post { runCatching { applyImmersiveFullscreen() } }
    @Suppress("DEPRECATION")
    decorView.setOnSystemUiVisibilityChangeListener {
        runCatching { applyImmersiveFullscreen() }
    }
}

fun applyImmersiveToActivityWindow(activity: Activity) {
    activity.window?.installImmersiveGuard()
}

fun <T : Dialog> T.showImmersive(): T {
    val w = window
    w?.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
    w?.applyImmersiveFullscreen()
    setOnShowListener {
        window?.applyImmersiveFullscreen()
    }
    show()
    window?.apply {
        applyImmersiveFullscreen()
        clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        decorView.post { applyImmersiveFullscreen() }
    }
    return this
}

@Composable
fun ApplyImmersiveDialogWindow() {
    val view = LocalView.current
    val dialogWindow = (view.parent as? DialogWindowProvider)?.window
    SideEffect {
        dialogWindow?.applyImmersiveFullscreen()
    }
    DisposableEffect(dialogWindow) {
        dialogWindow?.installImmersiveGuard()
        onDispose { }
    }
}

@Composable
fun StormPopupImmersiveEffect() {
    val view = LocalView.current
    SideEffect {
        (view.parent as? DialogWindowProvider)?.window?.applyImmersiveFullscreen()
        val root = view.rootView
        @Suppress("DEPRECATION")
        root.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
            )
        var ctx = view.context
        while (ctx is android.content.ContextWrapper) {
            if (ctx is Activity) {
                ctx.window?.applyImmersiveFullscreen()
                break
            }
            ctx = ctx.baseContext
        }
    }
}
