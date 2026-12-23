package me.magnum.melonds.ui.common.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import me.magnum.melonds.domain.model.Input
import me.magnum.melonds.domain.model.layout.LayoutComponent
import kotlin.math.min

class ModernSingleButtonView @JvmOverloads constructor(
    context: Context,
    private val component: LayoutComponent? = null,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr), IAnimatedInputView {

    init {
        ButtonThemeManager.init(context)
    }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E6232730")
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.parseColor("#66FFFFFF")
    }

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#59000000")
    }

    private val activeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#6600E5FF")
    }

    private val activeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4.5f
        color = Color.parseColor("#FF00E5FF")
    }

    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL_AND_STROKE
        strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#F0F4F8")
    }

    private val iconShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL_AND_STROKE
        strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#99000000")
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F0F4F8")
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private val textShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#99000000")
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private var buttonScale = 1.0f
    private var buttonGlow = 0.0f
    private var pressDepth = 0.0f
    private var targetDown = false
    private val isSpeedHotkeyComponent =
        component == LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE || component == LayoutComponent.BUTTON_REWIND
    private var isToggledOn: Boolean = !isSpeedHotkeyComponent
    private val isHotkeyButton = component?.isHotkeyButton() == true
    private var animator: ValueAnimator? = null
    private var toggleGlowAnimator: ValueAnimator? = null
    private var hotkeyPulseAnimator: ValueAnimator? = null
    private var hotkeyPulsePhase = 1.0f

    fun setToggleState(enabled: Boolean) {
        if (isToggledOn != enabled) {
            isToggledOn = enabled
            if (isSpeedHotkeyComponent) {
                animateToggleGlow(enabled)
                updateHotkeyPulseAnimation(enabled)
            } else {
                invalidate()
            }
        }
    }

    private fun updateHotkeyPulseAnimation(active: Boolean) {
        if (active && isHotkeyButton && isSpeedHotkeyComponent) {
            if (hotkeyPulseAnimator?.isRunning == true) return
            hotkeyPulseAnimator?.cancel()
            hotkeyPulseAnimator = ValueAnimator.ofFloat(0.48f, 1.0f).apply {
                duration = 1100L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                interpolator = android.view.animation.AccelerateDecelerateInterpolator()
                addUpdateListener { va ->
                    hotkeyPulsePhase = va.animatedValue as Float
                    invalidate()
                }
            }
            hotkeyPulseAnimator?.start()
        } else {
            hotkeyPulseAnimator?.cancel()
            hotkeyPulseAnimator = null
            hotkeyPulsePhase = 1.0f
            invalidate()
        }
    }

    private fun lerpColor(startColor: Int, endColor: Int, fraction: Float): Int {
        val t = fraction.coerceIn(0f, 1f)
        val a = (Color.alpha(startColor) + (Color.alpha(endColor) - Color.alpha(startColor)) * t).toInt().coerceIn(0, 255)
        val r = (Color.red(startColor) + (Color.red(endColor) - Color.red(startColor)) * t).toInt().coerceIn(0, 255)
        val g = (Color.green(startColor) + (Color.green(endColor) - Color.green(startColor)) * t).toInt().coerceIn(0, 255)
        val b = (Color.blue(startColor) + (Color.blue(endColor) - Color.blue(startColor)) * t).toInt().coerceIn(0, 255)
        return Color.argb(a, r, g, b)
    }

    private fun animateToggleGlow(enabled: Boolean) {
        toggleGlowAnimator?.cancel()
        val startGlow = buttonGlow
        val endGlow = if (enabled || targetDown || isStickyLocked) 1.0f else 0.0f
        toggleGlowAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 160L
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { va ->
                val t = va.animatedValue as Float
                buttonGlow = (startGlow + (endGlow - startGlow) * t).coerceIn(0f, 1f)
                invalidate()
            }
        }
        toggleGlowAnimator?.start()
    }

    private var isStickyLocked: Boolean = false
    private var holdTimerRunnable: Runnable? = null
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private fun animatePress(down: Boolean) {
        animator?.cancel()
        val startScale = buttonScale
        val startGlow = buttonGlow
        val startDepth = pressDepth
        val endScale = if (down) 0.86f else 1.0f
        val endGlow = if (down || isStickyLocked || (isSpeedHotkeyComponent && isToggledOn)) 1.0f else 0.0f
        val endDepth = if (down) 1.0f else 0.0f
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (down) 75L else 165L
            interpolator = if (down) {
                android.view.animation.DecelerateInterpolator()
            } else {
                android.view.animation.OvershootInterpolator(2.2f)
            }
            addUpdateListener { va ->
                val t = va.animatedValue as Float
                buttonScale = startScale + (endScale - startScale) * t
                buttonGlow = (startGlow + (endGlow - startGlow) * t).coerceIn(0f, 1f)
                pressDepth = (startDepth + (endDepth - startDepth) * t).coerceIn(0f, 1f)
                invalidate()
            }
        }
        animator?.start()
    }

    override fun updatePressedInputs(pressedInputs: Set<Input>) {
        val isPressed = pressedInputs.isNotEmpty()
        if (isPressed && !targetDown) {
            targetDown = true
            animatePress(true)
            val holdRunnable = Runnable {
                isStickyLocked = true
                invalidate()
            }
            holdTimerRunnable = holdRunnable
            mainHandler.postDelayed(holdRunnable, 3000L)
        } else if (!isPressed && targetDown) {
            targetDown = false
            holdTimerRunnable?.let { mainHandler.removeCallbacks(it) }
            holdTimerRunnable = null
            if (isStickyLocked) {
                isStickyLocked = false
            }
            animatePress(false)
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        toggleGlowAnimator?.cancel()
        toggleGlowAnimator = null
        hotkeyPulseAnimator?.cancel()
        hotkeyPulseAnimator = null
        holdTimerRunnable?.let { mainHandler.removeCallbacks(it) }
        holdTimerRunnable = null
        super.onDetachedFromWindow()
    }

    private fun getLabel(): String {
        return when (component) {
            LayoutComponent.BUTTON_A -> "A"
            LayoutComponent.BUTTON_B -> "B"
            LayoutComponent.BUTTON_X -> "X"
            LayoutComponent.BUTTON_Y -> "Y"
            LayoutComponent.BUTTON_L -> "L"
            LayoutComponent.BUTTON_R -> "R"
            LayoutComponent.BUTTON_START -> "START"
            LayoutComponent.BUTTON_SELECT -> "SELECT"
            else -> ""
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        val cx = w / 2f
        val cy = h / 2f

        canvas.save()
        canvas.translate(0f, pressDepth * 3.0f)
        canvas.scale(buttonScale, buttonScale, cx, cy)
        shadowPaint.alpha = (89 * (1f - 0.40f * pressDepth)).toInt().coerceIn(22, 110)

        val padding = 4f
        val rect = RectF(padding, padding, w - padding, h - padding)

        val style = ButtonThemeManager.currentStyle
        val defaultBg = when (style) {
            ButtonColorStyle.CLASSIC_WHITE -> Color.parseColor("#F2FFFFFF")
            ButtonColorStyle.CLASSIC_GREY -> Color.parseColor("#E65A6577")
            ButtonColorStyle.CRIMSON_RUBY -> Color.parseColor("#E68F0E17")
            ButtonColorStyle.MIDNIGHT_PURPLE -> Color.parseColor("#E6491979")
            ButtonColorStyle.GOLD_LUXURY -> Color.parseColor("#E6B45309")
            ButtonColorStyle.EMERALD_MATRIX -> Color.parseColor("#E6047857")
            ButtonColorStyle.WII_CRYSTAL -> Color.parseColor("#F2FFFFFF")
            ButtonColorStyle.WII_U_DARK -> Color.parseColor("#E61E222B")
            ButtonColorStyle.SWITCH_NEON, ButtonColorStyle.SWITCH_OLED -> Color.parseColor("#E61E293B")
            ButtonColorStyle.VIRTUAL_BOY -> Color.parseColor("#E61A0005")
            ButtonColorStyle.GAMECUBE_INDIGO -> Color.parseColor("#E63C3B6E")
            ButtonColorStyle.GAMEBOY_DMG -> Color.parseColor("#E6801336")
            ButtonColorStyle.GBA_GLACIER -> Color.parseColor("#E6575FCF")
            ButtonColorStyle.FAMICOM_RETRO -> Color.parseColor("#E68B0000")
            ButtonColorStyle.NINTENDO_3DS_AQUA -> Color.parseColor("#E6006266")
            ButtonColorStyle.POKEWALKER_CLASSIC -> Color.parseColor("#E6D92B2B")
            ButtonColorStyle.POKEWALKER_JOHTO -> Color.parseColor("#E6B45309")
            else -> Color.parseColor("#E6232730")
        }
        val pressedBg = when (style) {
            ButtonColorStyle.CLASSIC_WHITE -> Color.parseColor("#E6E2E8F0")
            ButtonColorStyle.CLASSIC_GREY -> Color.parseColor("#E6374151")
            ButtonColorStyle.CRIMSON_RUBY -> Color.parseColor("#E65C060D")
            ButtonColorStyle.MIDNIGHT_PURPLE -> Color.parseColor("#E62D0B4E")
            ButtonColorStyle.GOLD_LUXURY -> Color.parseColor("#E678350F")
            ButtonColorStyle.EMERALD_MATRIX -> Color.parseColor("#E6064E3B")
            ButtonColorStyle.WII_CRYSTAL -> Color.parseColor("#E6DDE3EA")
            ButtonColorStyle.WII_U_DARK -> Color.parseColor("#E6111318")
            ButtonColorStyle.SWITCH_NEON, ButtonColorStyle.SWITCH_OLED -> Color.parseColor("#E60F172A")
            ButtonColorStyle.VIRTUAL_BOY -> Color.parseColor("#E60A0002")
            ButtonColorStyle.GAMECUBE_INDIGO -> Color.parseColor("#E62A2952")
            ButtonColorStyle.GAMEBOY_DMG -> Color.parseColor("#E64A0E17")
            ButtonColorStyle.GBA_GLACIER -> Color.parseColor("#E62C2C54")
            ButtonColorStyle.FAMICOM_RETRO -> Color.parseColor("#E64A0000")
            ButtonColorStyle.NINTENDO_3DS_AQUA -> Color.parseColor("#E6002B36")
            ButtonColorStyle.POKEWALKER_CLASSIC -> Color.parseColor("#E6991B1B")
            ButtonColorStyle.POKEWALKER_JOHTO -> Color.parseColor("#E678350F")
            else -> Color.parseColor("#E61A3A4D")
        }
        val normalStroke = when (style) {
            ButtonColorStyle.CLASSIC_WHITE -> Color.parseColor("#80CBD5E1")
            ButtonColorStyle.CLASSIC_GREY -> Color.parseColor("#80D1D5DB")
            ButtonColorStyle.CRIMSON_RUBY -> Color.parseColor("#80E50914")
            ButtonColorStyle.MIDNIGHT_PURPLE -> Color.parseColor("#80C084FC")
            ButtonColorStyle.GOLD_LUXURY -> Color.parseColor("#80F59E0B")
            ButtonColorStyle.EMERALD_MATRIX -> Color.parseColor("#8010B981")
            ButtonColorStyle.WII_CRYSTAL -> Color.parseColor("#80CBD5E1")
            ButtonColorStyle.WII_U_DARK -> Color.parseColor("#80475569")
            ButtonColorStyle.SWITCH_NEON -> Color.parseColor("#80FF3B30")
            ButtonColorStyle.SWITCH_OLED -> Color.parseColor("#80FFFFFF")
            ButtonColorStyle.VIRTUAL_BOY -> Color.parseColor("#80FF0033")
            ButtonColorStyle.GAMECUBE_INDIGO -> Color.parseColor("#806C5CE7")
            ButtonColorStyle.GAMEBOY_DMG -> Color.parseColor("#805856D6")
            ButtonColorStyle.GBA_GLACIER -> Color.parseColor("#80706FD3")
            ButtonColorStyle.FAMICOM_RETRO -> Color.parseColor("#80FFD700")
            ButtonColorStyle.NINTENDO_3DS_AQUA -> Color.parseColor("#8000D2D3")
            ButtonColorStyle.POKEWALKER_CLASSIC -> Color.parseColor("#80FF3B5C")
            ButtonColorStyle.POKEWALKER_JOHTO -> Color.parseColor("#80F59E0B")
            else -> Color.parseColor("#66FFFFFF")
        }
        val glowColor = when (style) {
            ButtonColorStyle.CLASSIC_WHITE -> Color.parseColor("#6638BDF8")
            ButtonColorStyle.CLASSIC_GREY -> Color.parseColor("#6694A3B8")
            ButtonColorStyle.CRIMSON_RUBY -> Color.parseColor("#66FF1744")
            ButtonColorStyle.MIDNIGHT_PURPLE -> Color.parseColor("#66C084FC")
            ButtonColorStyle.GOLD_LUXURY -> Color.parseColor("#66FFD700")
            ButtonColorStyle.EMERALD_MATRIX -> Color.parseColor("#6600E676")
            ButtonColorStyle.WII_CRYSTAL -> Color.parseColor("#6600D2FF")
            ButtonColorStyle.WII_U_DARK -> Color.parseColor("#6638BDF8")
            ButtonColorStyle.SWITCH_NEON -> Color.parseColor("#66FF3E3E")
            ButtonColorStyle.SWITCH_OLED -> Color.parseColor("#6694A3B8")
            ButtonColorStyle.VIRTUAL_BOY -> Color.parseColor("#80FF0033")
            ButtonColorStyle.GAMECUBE_INDIGO -> Color.parseColor("#666C5CE7")
            ButtonColorStyle.GAMEBOY_DMG -> Color.parseColor("#66C70039")
            ButtonColorStyle.GBA_GLACIER -> Color.parseColor("#66706FD3")
            ButtonColorStyle.FAMICOM_RETRO -> Color.parseColor("#66FFD700")
            ButtonColorStyle.NINTENDO_3DS_AQUA -> Color.parseColor("#6600D2D3")
            ButtonColorStyle.POKEWALKER_CLASSIC -> Color.parseColor("#80FF3B5C")
            ButtonColorStyle.POKEWALKER_JOHTO -> Color.parseColor("#80F59E0B")
            else -> Color.parseColor("#6600E5FF")
        }
        val activeStroke = when (style) {
            ButtonColorStyle.CLASSIC_WHITE -> Color.parseColor("#0284C7")
            ButtonColorStyle.CLASSIC_GREY -> Color.parseColor("#CBD5E1")
            ButtonColorStyle.CRIMSON_RUBY -> Color.parseColor("#FF1744")
            ButtonColorStyle.MIDNIGHT_PURPLE -> Color.parseColor("#C084FC")
            ButtonColorStyle.GOLD_LUXURY -> Color.parseColor("#FFD700")
            ButtonColorStyle.EMERALD_MATRIX -> Color.parseColor("#00E676")
            ButtonColorStyle.WII_CRYSTAL -> Color.parseColor("#00D2FF")
            ButtonColorStyle.WII_U_DARK -> Color.parseColor("#38BDF8")
            ButtonColorStyle.SWITCH_NEON -> Color.parseColor("#FF3E3E")
            ButtonColorStyle.SWITCH_OLED -> Color.parseColor("#FFFFFF")
            ButtonColorStyle.VIRTUAL_BOY -> Color.parseColor("#FF0033")
            ButtonColorStyle.GAMECUBE_INDIGO -> Color.parseColor("#6C5CE7")
            ButtonColorStyle.GAMEBOY_DMG -> Color.parseColor("#FF4081")
            ButtonColorStyle.GBA_GLACIER -> Color.parseColor("#706FD3")
            ButtonColorStyle.FAMICOM_RETRO -> Color.parseColor("#FFD700")
            ButtonColorStyle.NINTENDO_3DS_AQUA -> Color.parseColor("#00D2D3")
            ButtonColorStyle.POKEWALKER_CLASSIC -> Color.parseColor("#FF3B5C")
            ButtonColorStyle.POKEWALKER_JOHTO -> Color.parseColor("#F59E0B")
            else -> Color.parseColor("#FF00E5FF")
        }

        strokePaint.color = normalStroke
        activeGlowPaint.color = glowColor
        activeStrokePaint.color = activeStroke

        val isFaceButton = component == LayoutComponent.BUTTON_A ||
            component == LayoutComponent.BUTTON_B ||
            component == LayoutComponent.BUTTON_X ||
            component == LayoutComponent.BUTTON_Y
        val isShoulder = component == LayoutComponent.BUTTON_L || component == LayoutComponent.BUTTON_R
        val isStartSelect = component == LayoutComponent.BUTTON_START || component == LayoutComponent.BUTTON_SELECT

        if (isFaceButton) {
            canvas.restore()
            canvas.save()
            drawFaceButtonCap(canvas, cx, cy, w, h, component!!, style)
        } else if (isShoulder) {
            canvas.restore()
            canvas.save()

            val density = resources.displayMetrics.density
            val pressAnim = ((1f - buttonScale) / (1f - 0.86f)).coerceIn(0f, 1f).let { maxOf(it, pressDepth) }
            val effPressGlow = maxOf(pressAnim, buttonGlow)
            val padX = (3.5f * density).coerceAtMost(w * 0.10f)
            val skirtDepth = (3.5f * density).coerceAtMost(h * 0.22f)
            val capRect = RectF(padX, 2f * density, w - padX, (h - skirtDepth - 2.5f * density).coerceAtLeast(8f))
            val cornerRadius = min(capRect.width(), capRect.height()) * 0.45f

            fun buildShoulderPath(r: RectF, cr: Float): Path {
                val rArr = if (component == LayoutComponent.BUTTON_L) {
                    floatArrayOf(cr, cr, cr * 0.25f, cr * 0.25f, cr * 0.25f, cr * 0.25f, cr * 0.75f, cr * 0.75f)
                } else {
                    floatArrayOf(cr * 0.25f, cr * 0.25f, cr, cr, cr * 0.75f, cr * 0.75f, cr * 0.25f, cr * 0.25f)
                }
                return Path().apply { addRoundRect(r, rArr, Path.Direction.CW) }
            }

            val capShiftY = skirtDepth * 0.85f * pressAnim
            val baseSkirtY = skirtDepth * (1f - 0.14f * pressAnim)

            // Recessed shadow socket
            val socketRect = RectF(capRect.left - 1.5f, capRect.top + skirtDepth * 0.25f - 1f, capRect.right + 1.5f, capRect.bottom + skirtDepth + 1.5f)
            shadowPaint.color = 0xCC05070C.toInt()
            canvas.drawPath(buildShoulderPath(socketRect, cornerRadius + 1.5f), shadowPaint)
            shadowPaint.color = Color.parseColor("#59000000")

            // 3-step extruded 3D dark skirt
            val skirtDark = lerpColor(pressedBg, Color.BLACK, 0.62f)
            val skirtMid = lerpColor(pressedBg, Color.BLACK, 0.36f)
            for (step in 3 downTo 1) {
                val t = step / 3f
                val sy = capShiftY + (baseSkirtY - capShiftY) * t
                val sRect = RectF(capRect.left, capRect.top + sy, capRect.right, capRect.bottom + sy)
                bgPaint.color = lerpColor(skirtMid, skirtDark, t)
                canvas.drawPath(buildShoulderPath(sRect, cornerRadius), bgPaint)
            }

            // Physically depressed bumper cap
            val capScale = 1f - 0.045f * pressAnim
            canvas.save()
            canvas.translate(0f, capShiftY)
            canvas.scale(capScale, capScale, capRect.centerX(), capRect.centerY())

            val shoulderPath = buildShoulderPath(capRect, cornerRadius)
            if (effPressGlow > 0.01f) {
                val glowR = capRect.width() * 0.58f
                activeGlowPaint.shader = RadialGradient(
                    capRect.centerX(), capRect.centerY(), glowR,
                    Color.argb((effPressGlow * 100f).toInt().coerceIn(0, 255), Color.red(activeStroke), Color.green(activeStroke), Color.blue(activeStroke)),
                    Color.TRANSPARENT, Shader.TileMode.CLAMP,
                )
                canvas.drawCircle(capRect.centerX(), capRect.centerY(), glowR, activeGlowPaint)
                activeGlowPaint.shader = null
            }

            bgPaint.shader = LinearGradient(
                capRect.centerX(), capRect.top, capRect.centerX(), capRect.bottom,
                lerpColor(lerpColor(defaultBg, Color.WHITE, 0.14f), pressedBg, effPressGlow * 0.65f),
                lerpColor(pressedBg, Color.BLACK, 0.12f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawPath(shoulderPath, bgPaint)
            bgPaint.shader = null

            // Inner bevel dish
            val inset = (2.4f * density).coerceAtMost(capRect.height() * 0.18f)
            val innerRect = RectF(capRect.left + inset, capRect.top + inset, capRect.right - inset, capRect.bottom - inset)
            bgPaint.shader = LinearGradient(
                innerRect.centerX(), innerRect.top, innerRect.centerX(), innerRect.bottom,
                lerpColor(pressedBg, Color.BLACK, 0.18f),
                lerpColor(pressedBg, defaultBg, 0.55f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawPath(buildShoulderPath(innerRect, (cornerRadius - inset * 0.5f).coerceAtLeast(2f)), bgPaint)
            bgPaint.shader = null

            // Upper specular highlight arc
            val specPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = (1.6f * density).coerceAtLeast(1.5f)
                strokeCap = Paint.Cap.ROUND
                color = lerpColor(Color.argb(85, 255, 255, 255), activeStroke, effPressGlow * 0.65f)
            }
            canvas.drawLine(capRect.left + cornerRadius * 0.45f, capRect.top + 1.8f, capRect.right - cornerRadius * 0.45f, capRect.top + 1.8f, specPaint)

            // Crisp border
            val borderPaint = Paint(strokePaint).apply {
                strokeWidth = (1.4f + 1.0f * effPressGlow) * density.coerceAtLeast(1f)
                color = lerpColor(normalStroke, activeStroke, effPressGlow)
                strokeJoin = Paint.Join.ROUND
            }
            canvas.drawPath(shoulderPath, borderPaint)

            drawTextLabel(canvas, capRect.centerX(), capRect.centerY(), getLabel(), min(capRect.width(), capRect.height()) * 0.52f, capRect.width() - padX, style)
            canvas.restore()
        } else if (isStartSelect) {
            canvas.restore()
            canvas.save()

            val density = resources.displayMetrics.density
            val pressAnim = ((1f - buttonScale) / (1f - 0.86f)).coerceIn(0f, 1f).let { maxOf(it, pressDepth) }
            val effPressGlow = maxOf(pressAnim, buttonGlow)
            val padX = (3.0f * density).coerceAtMost(w * 0.08f)
            val skirtDepth = (2.8f * density).coerceAtMost(h * 0.22f)
            val capRect = RectF(padX, 2f * density, w - padX, (h - skirtDepth - 2.0f * density).coerceAtLeast(8f))
            val rx = min(capRect.width(), capRect.height()) * 0.5f
            val capShiftY = skirtDepth * 0.78f * pressAnim
            val baseSkirtY = skirtDepth * (1f - 0.15f * pressAnim)

            // Recessed shadow socket
            val socketRect = RectF(capRect.left - 1.5f, capRect.top + skirtDepth * 0.25f - 1f, capRect.right + 1.5f, capRect.bottom + skirtDepth + 1.5f)
            shadowPaint.color = 0xCC05070C.toInt()
            canvas.drawRoundRect(socketRect, rx + 1.5f, rx + 1.5f, shadowPaint)
            shadowPaint.color = Color.parseColor("#59000000")

            // 3-step extruded 3D dark skirt
            val skirtDark = lerpColor(pressedBg, Color.BLACK, 0.60f)
            val skirtMid = lerpColor(pressedBg, Color.BLACK, 0.36f)
            for (step in 3 downTo 1) {
                val t = step / 3f
                val sy = capShiftY + (baseSkirtY - capShiftY) * t
                val sRect = RectF(capRect.left, capRect.top + sy, capRect.right, capRect.bottom + sy)
                bgPaint.color = lerpColor(skirtMid, skirtDark, t)
                canvas.drawRoundRect(sRect, rx, rx, bgPaint)
            }

            // Physically depressed pill cap
            val capScale = 1f - 0.045f * pressAnim
            canvas.save()
            canvas.translate(0f, capShiftY)
            canvas.scale(capScale, capScale, capRect.centerX(), capRect.centerY())

            if (effPressGlow > 0.01f) {
                val glowR = capRect.width() * 0.60f
                activeGlowPaint.shader = RadialGradient(
                    capRect.centerX(), capRect.centerY(), glowR,
                    Color.argb((effPressGlow * 96f).toInt().coerceIn(0, 255), Color.red(activeStroke), Color.green(activeStroke), Color.blue(activeStroke)),
                    Color.TRANSPARENT, Shader.TileMode.CLAMP,
                )
                canvas.drawCircle(capRect.centerX(), capRect.centerY(), glowR, activeGlowPaint)
                activeGlowPaint.shader = null
            }

            bgPaint.shader = LinearGradient(
                capRect.centerX(), capRect.top, capRect.centerX(), capRect.bottom,
                lerpColor(lerpColor(defaultBg, Color.WHITE, 0.14f * (1f - pressAnim)), pressedBg, effPressGlow * 0.65f),
                lerpColor(pressedBg, Color.BLACK, 0.10f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRoundRect(capRect, rx, rx, bgPaint)
            bgPaint.shader = null

            // Inner bevel dish
            val inset = (2.0f * density).coerceAtMost(capRect.height() * 0.16f)
            val innerRect = RectF(capRect.left + inset, capRect.top + inset, capRect.right - inset, capRect.bottom - inset)
            val innerRx = (rx - inset).coerceAtLeast(2f)
            bgPaint.shader = LinearGradient(
                innerRect.centerX(), innerRect.top, innerRect.centerX(), innerRect.bottom,
                lerpColor(pressedBg, Color.BLACK, 0.16f),
                lerpColor(pressedBg, defaultBg, 0.55f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRoundRect(innerRect, innerRx, innerRx, bgPaint)
            bgPaint.shader = null

            // Upper specular highlight arc
            val specPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = (1.5f * density).coerceAtLeast(1.4f)
                strokeCap = Paint.Cap.ROUND
                color = lerpColor(Color.argb(80, 255, 255, 255), activeStroke, effPressGlow * 0.65f)
            }
            canvas.drawLine(capRect.left + rx * 0.85f, capRect.top + 1.6f, capRect.right - rx * 0.85f, capRect.top + 1.6f, specPaint)

            // Crisp border
            val borderPaint = Paint(strokePaint).apply {
                strokeWidth = (1.2f + 0.9f * effPressGlow) * density.coerceAtLeast(1f)
                color = lerpColor(normalStroke, activeStroke, effPressGlow)
            }
            canvas.drawRoundRect(capRect, rx, rx, borderPaint)

            drawTextLabel(canvas, capRect.centerX(), capRect.centerY(), getLabel(), min(capRect.width(), capRect.height()) * 0.34f, capRect.width() - padX * 2, style)
            canvas.restore()
        } else if (isHotkeyButton) {
            drawNesGoldCircularHotkey(canvas, cx, cy, w, h, padding, style)
        } else {
            val rx = min(w, h) * 0.38f
            canvas.drawRoundRect(RectF(rect.left + 2f, rect.top + 3.5f, rect.right + 2f, rect.bottom + 3.5f), rx, rx, shadowPaint)

            if (buttonGlow > 0f) {
                bgPaint.color = pressedBg
                activeGlowPaint.alpha = (buttonGlow * 170).toInt()
                val glowRect = RectF(rect.left - 3f, rect.top - 3f, rect.right + 3f, rect.bottom + 3f)
                canvas.drawRoundRect(glowRect, rx + 3f, rx + 3f, activeGlowPaint)
                canvas.drawRoundRect(rect, rx, rx, bgPaint)
                canvas.drawRoundRect(rect, rx, rx, activeStrokePaint)
            } else {
                bgPaint.color = if (isToggledOn) defaultBg else Color.parseColor("#B3181B22")
                canvas.drawRoundRect(rect, rx, rx, bgPaint)
                canvas.drawRoundRect(rect, rx, rx, strokePaint)
            }

            val label = getLabel().ifBlank { "BTN" }
            drawTextLabel(canvas, cx, cy, label, min(w, h) * 0.35f, w - padding * 2, style)
        }

        canvas.restore()
    }


    private fun drawNesGoldCircularHotkey(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        w: Float,
        h: Float,
        padding: Float,
        style: ButtonColorStyle,
    ) {
        val density = resources.displayMetrics.density
        val isRewind = component == LayoutComponent.BUTTON_REWIND
        val isSpeedActive = isSpeedHotkeyComponent && (isToggledOn || targetDown || isStickyLocked)
        val isActive = if (isSpeedHotkeyComponent) isSpeedActive else (targetDown || isStickyLocked)

        val borderGlow = 0xFFEF4444.toInt()
        val accentTint = when (component) {
            LayoutComponent.BUTTON_PAUSE -> Color.WHITE
            LayoutComponent.BUTTON_QUICK_SAVE -> 0xFF38BDF8.toInt()
            LayoutComponent.BUTTON_QUICK_LOAD -> 0xFFA855F7.toInt()
            LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE -> 0xFFEF4444.toInt()
            LayoutComponent.BUTTON_REWIND -> 0xFFA855F7.toInt()
            LayoutComponent.BUTTON_SCREENSHOT -> 0xFF00E5FF.toInt()
            LayoutComponent.BUTTON_SWAP_SCREENS,
            LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK,
            LayoutComponent.BUTTON_RESET,
            LayoutComponent.BUTTON_POKEWALKER,
            -> 0xFFEF4444.toInt()
            LayoutComponent.BUTTON_HINGE -> 0xFFA855F7.toInt()
            LayoutComponent.BUTTON_TRANSLATE -> 0xFF00E5FF.toInt()
            LayoutComponent.BUTTON_MICROPHONE_TOGGLE,
            LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS,
            LayoutComponent.BUTTON_LOCK_ROTATION,
            -> 0xFF38BDF8.toInt()
            LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT -> Color.WHITE
            else -> Color.WHITE
        }
        val activeAccent = if (isRewind) {
            lerpColor(0xFF00E5FF.toInt(), accentTint, 0.35f)
        } else {
            lerpColor(borderGlow, accentTint, 0.35f)
        }
        val radius = (min(w, h) * 0.43f).coerceAtLeast(4f)
        val pulse = if (isSpeedHotkeyComponent && isToggledOn) hotkeyPulsePhase else 1.0f

        canvas.save()
        if (isActive && !targetDown) {
            canvas.scale(1.05f, 1.05f, cx, cy)
        }

        // Drop shadow
        canvas.drawCircle(cx + 1.2f, cy + 2.5f, radius, shadowPaint)

        // Radial glow halo when active (FF/RW pulse + active press)
        val glowStrength = if (isActive) 1.0f else buttonGlow.coerceIn(0f, 1f)
        if (glowStrength > 0.01f) {
            val haloRadius = radius * (1.36f + 0.28f * pulse)
            val haloAlpha = (0.42f * glowStrength * pulse * 255f).toInt().coerceIn(0, 255)
            val haloCenterColor = Color.argb(
                haloAlpha,
                Color.red(activeAccent),
                Color.green(activeAccent),
                Color.blue(activeAccent),
            )
            activeGlowPaint.shader = RadialGradient(
                cx,
                cy,
                haloRadius,
                intArrayOf(haloCenterColor, Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
            activeGlowPaint.alpha = 255
            canvas.drawCircle(cx, cy, haloRadius, activeGlowPaint)
            activeGlowPaint.shader = null
        }

        // Circular dark fill (0xCC111827 -> blended active accent)
        val idleBg = 0xCC111827.toInt()
        bgPaint.color = if (isActive) {
            lerpColor(idleBg, activeAccent, 0.22f + 0.14f * pulse)
        } else {
            idleBg
        }
        canvas.drawCircle(cx, cy, radius, bgPaint)

        // Circular rim (uniform 0xFFEF4444 crimson when idle; active glow uses activeAccent)
        val prevStrokeWidth = strokePaint.strokeWidth
        strokePaint.strokeWidth = if (isActive) {
            (1.6f * density).coerceAtLeast(3.0f)
        } else {
            (1.1f * density).coerceAtLeast(2.2f)
        }
        strokePaint.color = if (isActive) {
            lerpColor(borderGlow, activeAccent, 0.55f)
        } else {
            Color.argb(
                (0.55f * 255f).toInt(),
                Color.red(borderGlow),
                Color.green(borderGlow),
                Color.blue(borderGlow),
            )
        }
        canvas.drawCircle(cx, cy, radius, strokePaint)
        strokePaint.strokeWidth = prevStrokeWidth

        val iconTint = when {
            isActive -> lerpColor(activeAccent, Color.WHITE, 0.25f)
            !isToggledOn -> 0xFF808A98.toInt()
            else -> accentTint
        }
        iconPaint.color = iconTint
        textPaint.color = iconTint

        val iconSize = min(w, h) * 0.46f
        when (component) {
            LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE -> drawFastForwardIcon(canvas, cx, cy, iconSize)
            LayoutComponent.BUTTON_REWIND -> drawRewindIcon(canvas, cx, cy, iconSize)
            LayoutComponent.BUTTON_SCREENSHOT -> drawScreenshotIcon(canvas, cx, cy, iconSize)
            LayoutComponent.BUTTON_MICROPHONE_TOGGLE -> drawMicrophoneIcon(canvas, cx, cy, iconSize)
            LayoutComponent.BUTTON_PAUSE -> drawPauseIcon(canvas, cx, cy, iconSize)
            LayoutComponent.BUTTON_RESET -> drawResetIcon(canvas, cx, cy, iconSize)
            LayoutComponent.BUTTON_SWAP_SCREENS -> drawSwapIcon(canvas, cx, cy, iconSize)
            LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT -> drawTouchIcon(canvas, cx, cy, iconSize)
            LayoutComponent.BUTTON_QUICK_SAVE -> drawQuickSaveIcon(canvas, cx, cy, iconSize)
            LayoutComponent.BUTTON_QUICK_LOAD -> drawQuickLoadIcon(canvas, cx, cy, iconSize)
            LayoutComponent.BUTTON_HINGE -> drawHingeIcon(canvas, cx, cy, iconSize)
            LayoutComponent.BUTTON_TRANSLATE -> drawTranslateIcon(canvas, cx, cy, iconSize)
            LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS -> drawToggleExtraIcon(canvas, cx, cy, iconSize)
            LayoutComponent.BUTTON_LOCK_ROTATION -> drawLockRotationIcon(canvas, cx, cy, iconSize)
            LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK -> drawStickIcon(canvas, cx, cy, iconSize)
            LayoutComponent.BUTTON_POKEWALKER -> drawPokewalkerIcon(canvas, cx, cy, iconSize)
            else -> {
                val label = getLabel().ifBlank { "BTN" }
                drawTextLabel(canvas, cx, cy, label, min(w, h) * 0.35f, w - padding * 2, style)
            }
        }
        canvas.restore()
    }

    private fun drawTextLabel(canvas: Canvas, cx: Float, cy: Float, text: String, baseSize: Float, maxWidth: Float, style: ButtonColorStyle) {
        textPaint.textSize = baseSize
        val measured = textPaint.measureText(text)
        if (measured > maxWidth && maxWidth > 0f) {
            textPaint.textSize = baseSize * (maxWidth / measured)
        }
        textShadowPaint.textSize = textPaint.textSize

        val textY = cy - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(text, cx, textY + 1.5f, textShadowPaint)
        if (buttonGlow > 0f) {
            textPaint.color = when (style) {
                ButtonColorStyle.CLASSIC_WHITE, ButtonColorStyle.WII_CRYSTAL -> Color.parseColor("#0284C7")
                ButtonColorStyle.CRIMSON_RUBY -> Color.parseColor("#FF1744")
                ButtonColorStyle.MIDNIGHT_PURPLE -> Color.parseColor("#C084FC")
                ButtonColorStyle.GOLD_LUXURY -> Color.parseColor("#FFD700")
                ButtonColorStyle.EMERALD_MATRIX -> Color.parseColor("#00E676")
                ButtonColorStyle.VIRTUAL_BOY -> Color.parseColor("#FF0033")
                ButtonColorStyle.FAMICOM_RETRO -> Color.parseColor("#FFD700")
                ButtonColorStyle.NINTENDO_3DS_AQUA -> Color.parseColor("#00FFFF")
                ButtonColorStyle.SWITCH_OLED -> Color.parseColor("#0F172A")
                else -> Color.WHITE
            }
        } else {
            textPaint.color = when (style) {
                ButtonColorStyle.CLASSIC_WHITE, ButtonColorStyle.WII_CRYSTAL, ButtonColorStyle.SWITCH_OLED -> Color.parseColor("#0F172A")
                ButtonColorStyle.VIRTUAL_BOY -> Color.parseColor("#FF0033")
                ButtonColorStyle.FAMICOM_RETRO -> Color.parseColor("#FFD700")
                ButtonColorStyle.NINTENDO_3DS_AQUA -> Color.parseColor("#00FFFF")
                ButtonColorStyle.GAMEBOY_DMG -> Color.parseColor("#F2C9D8")
                else -> Color.WHITE
            }
        }
        canvas.drawText(text, cx, textY, textPaint)
    }

    private fun drawFaceButtonCap(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        w: Float,
        h: Float,
        faceComponent: LayoutComponent,
        style: ButtonColorStyle,
    ) {
        val faceInput = when (faceComponent) {
            LayoutComponent.BUTTON_A -> Input.A
            LayoutComponent.BUTTON_B -> Input.B
            LayoutComponent.BUTTON_X -> Input.X
            else -> Input.Y
        }
        val radius = min(w, h) * 0.44f

        val (cTop, cBottom) = when (style) {
            ButtonColorStyle.CLASSIC_WHITE -> Pair(Color.parseColor("#FFFFFF"), Color.parseColor("#CBD5E1"))
            ButtonColorStyle.CLASSIC_GREY -> Pair(Color.parseColor("#64748B"), Color.parseColor("#334155"))
            ButtonColorStyle.CRIMSON_RUBY -> Pair(Color.parseColor("#DC2626"), Color.parseColor("#5B090E"))
            ButtonColorStyle.MIDNIGHT_PURPLE -> Pair(Color.parseColor("#9333EA"), Color.parseColor("#3B0764"))
            ButtonColorStyle.GOLD_LUXURY -> Pair(Color.parseColor("#D97706"), Color.parseColor("#5C2B05"))
            ButtonColorStyle.EMERALD_MATRIX -> Pair(Color.parseColor("#059669"), Color.parseColor("#022C22"))
            ButtonColorStyle.WII_CRYSTAL -> Pair(Color.parseColor("#FFFFFF"), Color.parseColor("#DDE3EA"))
            ButtonColorStyle.WII_U_DARK -> Pair(Color.parseColor("#2C3240"), Color.parseColor("#151922"))
            ButtonColorStyle.SWITCH_NEON -> when (faceInput) {
                Input.A, Input.B -> Pair(Color.parseColor("#FF3E3E"), Color.parseColor("#B91C1C"))
                else -> Pair(Color.parseColor("#0AB9E6"), Color.parseColor("#0284C7"))
            }
            ButtonColorStyle.SWITCH_OLED -> Pair(Color.parseColor("#F8FAFC"), Color.parseColor("#CBD5E1"))
            ButtonColorStyle.VIRTUAL_BOY -> Pair(Color.parseColor("#2B0008"), Color.parseColor("#0A0002"))
            ButtonColorStyle.GAMECUBE_INDIGO -> when (faceInput) {
                Input.A -> Pair(Color.parseColor("#00B894"), Color.parseColor("#006266"))
                Input.B -> Pair(Color.parseColor("#D63031"), Color.parseColor("#740E10"))
                else -> Pair(Color.parseColor("#747D8C"), Color.parseColor("#2F3542"))
            }
            ButtonColorStyle.GAMEBOY_DMG -> Pair(Color.parseColor("#801336"), Color.parseColor("#4A0E17"))
            ButtonColorStyle.GBA_GLACIER -> Pair(Color.parseColor("#575FCF"), Color.parseColor("#2C2C54"))
            ButtonColorStyle.FAMICOM_RETRO -> Pair(Color.parseColor("#8B0000"), Color.parseColor("#4A0000"))
            ButtonColorStyle.NINTENDO_3DS_AQUA -> Pair(Color.parseColor("#00838F"), Color.parseColor("#004D40"))
            ButtonColorStyle.SNES_SUPER -> when (faceInput) {
                Input.A -> Pair(Color.parseColor("#DC2626"), Color.parseColor("#7F1D1D"))
                Input.B -> Pair(Color.parseColor("#F59E0B"), Color.parseColor("#78350F"))
                Input.X -> Pair(Color.parseColor("#2563EB"), Color.parseColor("#1E3A8A"))
                else -> Pair(Color.parseColor("#059669"), Color.parseColor("#064E3B"))
            }
            ButtonColorStyle.STORM_ARCADE_RETRO -> when (faceInput) {
                Input.A -> Pair(Color.parseColor("#2563EB"), Color.parseColor("#1E3A8A"))
                Input.B -> Pair(Color.parseColor("#D97706"), Color.parseColor("#78350F"))
                Input.X -> Pair(Color.parseColor("#DC2626"), Color.parseColor("#7F1D1D"))
                else -> Pair(Color.parseColor("#059669"), Color.parseColor("#064E3B"))
            }
            ButtonColorStyle.STORM_AURORA_SPECTRUM -> when (faceInput) {
                Input.A -> Pair(Color.parseColor("#FDA4AF"), Color.parseColor("#E11D48"))
                Input.B -> Pair(Color.parseColor("#6EE7B7"), Color.parseColor("#059669"))
                Input.X -> Pair(Color.parseColor("#7DD3FC"), Color.parseColor("#0284C7"))
                else -> Pair(Color.parseColor("#FDE047"), Color.parseColor("#D97706"))
            }
            ButtonColorStyle.STORM_CYBERPUNK_NEON -> when (faceInput) {
                Input.A -> Pair(Color.parseColor("#FCEE0A"), Color.parseColor("#857E02"))
                Input.B -> Pair(Color.parseColor("#FF003C"), Color.parseColor("#8A001F"))
                Input.X -> Pair(Color.parseColor("#00F0FF"), Color.parseColor("#007D85"))
                else -> Pair(Color.parseColor("#B026FF"), Color.parseColor("#5A008A"))
            }
            ButtonColorStyle.STORM_FROST_GLACIER -> when (faceInput) {
                Input.A -> Pair(Color.parseColor("#BAE6FD"), Color.parseColor("#0284C7"))
                Input.B -> Pair(Color.parseColor("#99F6E4"), Color.parseColor("#0D9488"))
                Input.X -> Pair(Color.parseColor("#A5F3FC"), Color.parseColor("#0891B2"))
                else -> Pair(Color.parseColor("#E0F2FE"), Color.parseColor("#0369A1"))
            }
            ButtonColorStyle.STORM_SAKURA_BLOSSOM -> when (faceInput) {
                Input.A -> Pair(Color.parseColor("#FB7185"), Color.parseColor("#BE123C"))
                Input.B -> Pair(Color.parseColor("#F472B6"), Color.parseColor("#DB2777"))
                Input.X -> Pair(Color.parseColor("#E879F9"), Color.parseColor("#A21CAF"))
                else -> Pair(Color.parseColor("#FBCFE8"), Color.parseColor("#E11D48"))
            }
            ButtonColorStyle.STORM_SOLAR_FUSION -> when (faceInput) {
                Input.A -> Pair(Color.parseColor("#FDE68A"), Color.parseColor("#D97706"))
                Input.B -> Pair(Color.parseColor("#FCD34D"), Color.parseColor("#B45309"))
                Input.X -> Pair(Color.parseColor("#FCA5A5"), Color.parseColor("#DC2626"))
                else -> Pair(Color.parseColor("#FED7AA"), Color.parseColor("#EA580C"))
            }
            ButtonColorStyle.POKEWALKER_CLASSIC -> when (faceInput) {
                Input.A -> Pair(Color.parseColor("#EF4444"), Color.parseColor("#991B1B"))
                Input.B -> Pair(Color.parseColor("#F8FAFC"), Color.parseColor("#CBD5E1"))
                Input.X -> Pair(Color.parseColor("#334155"), Color.parseColor("#0F172A"))
                else -> Pair(Color.parseColor("#9DB08E"), Color.parseColor("#47553F"))
            }
            ButtonColorStyle.POKEWALKER_JOHTO -> when (faceInput) {
                Input.A -> Pair(Color.parseColor("#F59E0B"), Color.parseColor("#B45309"))
                Input.B -> Pair(Color.parseColor("#CBD5E1"), Color.parseColor("#64748B"))
                Input.X -> Pair(Color.parseColor("#38BDF8"), Color.parseColor("#0284C7"))
                else -> Pair(Color.parseColor("#E53935"), Color.parseColor("#8E0000"))
            }
            else -> Pair(Color.parseColor("#334155"), Color.parseColor("#0F172A"))
        }

        val density = resources.displayMetrics.density
        val pressAnim = ((1f - buttonScale) / (1f - 0.86f)).coerceIn(0f, 1f).let { maxOf(it, pressDepth) }
        val effGlow = maxOf(pressAnim, buttonGlow)
        val r = min(w, h) * 0.41f
        val skirtDepth = (3.8f * density).coerceAtMost(r * 0.20f)
        val capY = cy + skirtDepth * 0.80f * pressAnim
        val capScale = 1f - 0.032f * pressAnim
        val capR = r * capScale

        val borderGlow = when (style) {
            ButtonColorStyle.SWITCH_NEON -> when (faceInput) {
                Input.A, Input.B -> Color.parseColor("#FF3E3E")
                else -> Color.parseColor("#0AB9E6")
            }
            ButtonColorStyle.GAMECUBE_INDIGO -> when (faceInput) {
                Input.A -> Color.parseColor("#00B894")
                Input.B -> Color.parseColor("#D63031")
                else -> Color.parseColor("#A4B0BE")
            }
            ButtonColorStyle.SNES_SUPER -> when (faceInput) {
                Input.A -> Color.parseColor("#FF1744")
                Input.B -> Color.parseColor("#FBBF24")
                Input.X -> Color.parseColor("#60A5FA")
                else -> Color.parseColor("#34D399")
            }
            ButtonColorStyle.STORM_ARCADE_RETRO -> when (faceInput) {
                Input.A -> Color.parseColor("#3B82F6")
                Input.B -> Color.parseColor("#FBBF24")
                Input.X -> Color.parseColor("#EF4444")
                else -> Color.parseColor("#10B981")
            }
            ButtonColorStyle.STORM_AURORA_SPECTRUM, ButtonColorStyle.STORM_SAKURA_BLOSSOM -> Color.parseColor("#FB7185")
            ButtonColorStyle.STORM_CYBERPUNK_NEON -> Color.parseColor("#FCEE0A")
            ButtonColorStyle.STORM_FROST_GLACIER -> Color.parseColor("#38BDF8")
            ButtonColorStyle.STORM_SOLAR_FUSION -> Color.parseColor("#F59E0B")
            ButtonColorStyle.POKEWALKER_CLASSIC -> Color.parseColor("#FF3B5C")
            ButtonColorStyle.POKEWALKER_JOHTO -> Color.parseColor("#F59E0B")
            else -> activeStrokePaint.color
        }

        // 1. Soft dark radial contact shadow socket + subtle rim stroke
        val sockCenterY = cy + skirtDepth * 0.45f
        val sockR = r + 5f * density
        val sockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
            shader = RadialGradient(
                cx, sockCenterY, sockR,
                intArrayOf(0xCC030509.toInt(), 0x88070B12.toInt(), Color.TRANSPARENT),
                floatArrayOf(0f, 0.65f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, sockCenterY, sockR, sockPaint)
        val sockRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = (1.5f * density).coerceAtLeast(1.5f)
            color = lerpColor(Color.argb(36, 255, 255, 255), Color.argb(140, Color.red(borderGlow), Color.green(borderGlow), Color.blue(borderGlow)), effGlow)
        }
        canvas.drawCircle(cx, cy + skirtDepth * 0.35f, r + 1.6f, sockRimPaint)

        // 2. Pressed radial glow halo
        if (effGlow > 0.01f) {
            val glowR = r * (1.16f + 0.14f * effGlow)
            activeGlowPaint.shader = RadialGradient(
                cx, capY, glowR,
                Color.argb((effGlow * 112f).toInt().coerceIn(0, 255), Color.red(borderGlow), Color.green(borderGlow), Color.blue(borderGlow)),
                Color.TRANSPARENT, Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(cx, capY, glowR, activeGlowPaint)
            activeGlowPaint.shader = null
        }

        // 3. 3-step extruded 3D dark skirt
        val baseSkirtY = cy + skirtDepth * (1f - 0.12f * pressAnim)
        val skirtDark = lerpColor(cBottom, Color.BLACK, 0.58f)
        val skirtMid = lerpColor(cBottom, Color.BLACK, 0.34f)
        val skirtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.FILL }
        skirtPaint.color = Color.argb(143, 0, 0, 0)
        canvas.drawCircle(cx, baseSkirtY + 2f, capR * 1.01f, skirtPaint)
        for (step in 3 downTo 1) {
            val t = step / 3f
            skirtPaint.color = lerpColor(skirtMid, skirtDark, t)
            canvas.drawCircle(cx, capY + (baseSkirtY - capY) * t, capR, skirtPaint)
        }

        // 4. Beveled outer vertical gradient cap
        val outerTop = if (effGlow > 0.5f) cBottom else lerpColor(cTop, Color.WHITE, 0.18f)
        val outerBot = if (effGlow > 0.5f) lerpColor(cBottom, cTop, 0.35f) else cBottom
        val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
            shader = LinearGradient(cx, capY - capR, cx, capY + capR, outerTop, outerBot, Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(cx, capY, capR, capPaint)

        // 5. Sculpted inner thumb dish (0.78f * capR)
        val dishR = capR * 0.78f
        val dishPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
            shader = LinearGradient(
                cx, capY - dishR, cx, capY + dishR,
                lerpColor(cBottom, Color.BLACK, 0.24f),
                lerpColor(cBottom, cTop, 0.65f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, capY, dishR, dishPaint)

        // 6. Upper specular highlight arc (205..335 deg)
        val specInset = (2.4f * density).coerceAtMost(capR * 0.15f)
        val specPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = (2.0f * density).coerceAtLeast(2.0f)
            strokeCap = Paint.Cap.ROUND
            color = lerpColor(Color.argb(76, 255, 255, 255), Color.argb(192, Color.red(borderGlow), Color.green(borderGlow), Color.blue(borderGlow)), effGlow)
        }
        canvas.drawArc(
            RectF(cx - capR + specInset, capY - capR + specInset, cx + capR - specInset, capY + capR - specInset),
            205f, 130f, false, specPaint,
        )

        // 7. Crisp border + pressed dish ring
        val borderStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = (1.4f + 1.1f * effGlow) * density.coerceAtLeast(1f)
            color = lerpColor(Color.argb(178, Color.red(borderGlow), Color.green(borderGlow), Color.blue(borderGlow)), borderGlow, effGlow)
        }
        canvas.drawCircle(cx, capY, (capR - 0.8f).coerceAtLeast(1f), borderStroke)
        if (effGlow > 0.01f) {
            val dishRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = (1.5f * density).coerceAtLeast(1.5f)
                color = Color.argb((effGlow * 108f).toInt().coerceIn(0, 255), Color.red(borderGlow), Color.green(borderGlow), Color.blue(borderGlow))
            }
            canvas.drawCircle(cx, capY, dishR, dishRim)
        }

        // 8. Label moved down to capY and scaled in sync
        val label = getLabel()
        textPaint.textSize = r * 0.92f
        textShadowPaint.textSize = textPaint.textSize
        val textBaselineOffset = (textPaint.descent() + textPaint.ascent()) / 2f
        textPaint.color = when (style) {
            ButtonColorStyle.CLASSIC_WHITE, ButtonColorStyle.WII_CRYSTAL -> if (buttonGlow > 0f) Color.parseColor("#0284C7") else Color.parseColor("#0F172A")
            ButtonColorStyle.SWITCH_OLED -> Color.parseColor("#0F172A")
            ButtonColorStyle.VIRTUAL_BOY -> Color.parseColor("#FF0033")
            ButtonColorStyle.FAMICOM_RETRO -> Color.parseColor("#FFD700")
            ButtonColorStyle.NINTENDO_3DS_AQUA -> Color.parseColor("#00FFFF")
            ButtonColorStyle.GAMEBOY_DMG -> if (buttonGlow > 0f) Color.WHITE else Color.parseColor("#F2C9D8")
            ButtonColorStyle.SNES_SUPER, ButtonColorStyle.STORM_ARCADE_RETRO, ButtonColorStyle.POKEWALKER_CLASSIC -> if (faceInput == Input.B) Color.parseColor("#0F172A") else Color.WHITE
            ButtonColorStyle.STORM_CYBERPUNK_NEON -> if (faceInput == Input.A) Color.parseColor("#0F172A") else Color.WHITE
            ButtonColorStyle.STORM_AURORA_SPECTRUM, ButtonColorStyle.STORM_FROST_GLACIER,
            ButtonColorStyle.STORM_SAKURA_BLOSSOM, ButtonColorStyle.STORM_SOLAR_FUSION -> Color.parseColor("#0F172A")
            else -> Color.WHITE
        }
        canvas.save()
        canvas.translate(cx, capY)
        canvas.scale(capScale, capScale)
        canvas.drawText(label, 0f, -textBaselineOffset + 2f, textShadowPaint)
        canvas.drawText(label, 0f, -textBaselineOffset, textPaint)
        canvas.restore()
    }

    private fun drawFastForwardIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val half = size / 2f
        val path = Path().apply {
            moveTo(cx - half * 0.85f, cy - half * 0.70f)
            lineTo(cx - half * 0.05f, cy)
            lineTo(cx - half * 0.85f, cy + half * 0.70f)
            close()
            moveTo(cx - half * 0.05f, cy - half * 0.70f)
            lineTo(cx + half * 0.75f, cy)
            lineTo(cx - half * 0.05f, cy + half * 0.70f)
            close()
        }
        canvas.drawPath(path, iconShadowPaint)
        canvas.drawPath(path, iconPaint)
    }

    private fun drawRewindIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val half = size / 2f
        val path = Path().apply {
            moveTo(cx + half * 0.85f, cy - half * 0.70f)
            lineTo(cx + half * 0.05f, cy)
            lineTo(cx + half * 0.85f, cy + half * 0.70f)
            close()
            moveTo(cx + half * 0.05f, cy - half * 0.70f)
            lineTo(cx - half * 0.75f, cy)
            lineTo(cx + half * 0.05f, cy + half * 0.70f)
            close()
        }
        canvas.drawPath(path, iconShadowPaint)
        canvas.drawPath(path, iconPaint)
    }

    private fun drawMicrophoneIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val r = size * 0.22f
        val bodyH = size * 0.48f

        val capsuleRect = RectF(cx - r, cy - bodyH * 0.65f, cx + r, cy + bodyH * 0.15f)
        canvas.drawRoundRect(capsuleRect, r, r, iconPaint)

        val cradlePaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val cradleRect = RectF(cx - r * 1.55f, cy - bodyH * 0.35f, cx + r * 1.55f, cy + bodyH * 0.35f)
        canvas.drawArc(cradleRect, 0f, 180f, false, cradlePaint)

        canvas.drawLine(cx, cy + bodyH * 0.35f, cx, cy + bodyH * 0.65f, cradlePaint)
        canvas.drawLine(cx - r * 1.2f, cy + bodyH * 0.65f, cx + r * 1.2f, cy + bodyH * 0.65f, cradlePaint)

        if (!isToggledOn) {
            val slashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3.5f
                color = Color.parseColor("#FF5252")
            }
            canvas.drawLine(cx - size * 0.35f, cy + size * 0.35f, cx + size * 0.35f, cy - size * 0.35f, slashPaint)
        }
    }

    private fun drawPauseIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val barW = size * 0.22f
        val barH = size * 0.70f
        val gap = size * 0.18f

        val leftRect = RectF(cx - gap / 2f - barW, cy - barH / 2f, cx - gap / 2f, cy + barH / 2f)
        val rightRect = RectF(cx + gap / 2f, cy - barH / 2f, cx + gap / 2f + barW, cy + barH / 2f)

        canvas.drawRoundRect(leftRect, 3.5f, 3.5f, iconPaint)
        canvas.drawRoundRect(rightRect, 3.5f, 3.5f, iconPaint)
    }

    private fun drawResetIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val r = size * 0.36f
        val arcPaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
        }
        val arcRect = RectF(cx - r, cy - r, cx + r, cy + r)
        canvas.drawArc(arcRect, 45f, 275f, false, arcPaint)

        // Bold Arrowhead at end of arc (around top right)
        val arrowPath = Path().apply {
            moveTo(cx + r * 0.6f, cy - r * 1.1f)
            lineTo(cx + r * 1.05f, cy - r * 0.6f)
            lineTo(cx + r * 0.45f, cy - r * 0.45f)
            close()
        }
        canvas.drawPath(arrowPath, iconPaint)
    }

    private fun drawSwapIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val h = size * 0.65f
        val off = size * 0.22f

        val arrowPaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        // Left arrow points UP
        canvas.drawLine(cx - off, cy + h / 2f, cx - off, cy - h / 2f, arrowPaint)
        canvas.drawLine(cx - off, cy - h / 2f, cx - off - size * 0.15f, cy - h / 2f + size * 0.15f, arrowPaint)
        canvas.drawLine(cx - off, cy - h / 2f, cx - off + size * 0.15f, cy - h / 2f + size * 0.15f, arrowPaint)

        // Right arrow points DOWN
        canvas.drawLine(cx + off, cy - h / 2f, cx + off, cy + h / 2f, arrowPaint)
        canvas.drawLine(cx + off, cy + h / 2f, cx + off - size * 0.15f, cy + h / 2f - size * 0.15f, arrowPaint)
        canvas.drawLine(cx + off, cy + h / 2f, cx + off + size * 0.15f, cy + h / 2f - size * 0.15f, arrowPaint)
    }

    private fun drawQuickSaveIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val w = size * 0.65f
        val h = size * 0.65f
        val diskRect = RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)

        val stroke = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
        }
        canvas.drawRoundRect(diskRect, 4f, 4f, stroke)

        // Arrow pointing UP inside disk
        val arrowPaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawLine(cx, cy + h * 0.25f, cx, cy - h * 0.22f, arrowPaint)
        canvas.drawLine(cx, cy - h * 0.22f, cx - w * 0.22f, cy - h * 0.02f, arrowPaint)
        canvas.drawLine(cx, cy - h * 0.22f, cx + w * 0.22f, cy - h * 0.02f, arrowPaint)
    }

    private fun drawQuickLoadIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val w = size * 0.65f
        val h = size * 0.65f
        val diskRect = RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)

        val stroke = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
        }
        canvas.drawRoundRect(diskRect, 4f, 4f, stroke)

        // Arrow pointing DOWN inside disk
        val arrowPaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawLine(cx, cy - h * 0.25f, cx, cy + h * 0.22f, arrowPaint)
        canvas.drawLine(cx, cy + h * 0.22f, cx - w * 0.22f, cy + h * 0.02f, arrowPaint)
        canvas.drawLine(cx, cy + h * 0.22f, cx + w * 0.22f, cy + h * 0.02f, arrowPaint)
    }

    private fun drawHingeIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val w = size * 0.75f
        val h = size * 0.32f
        val gap = size * 0.12f

        val topRect = RectF(cx - w / 2f, cy - h - gap / 2f, cx + w / 2f, cy - gap / 2f)
        val bottomRect = RectF(cx - w / 2f, cy + gap / 2f, cx + w / 2f, cy + h + gap / 2f)

        val stroke = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
        }
        canvas.drawRoundRect(topRect, 4f, 4f, stroke)
        canvas.drawRoundRect(bottomRect, 4f, 4f, stroke)

        // Hinge center bar
        canvas.drawLine(cx - w * 0.35f, cy, cx + w * 0.35f, cy, stroke)
    }

    private fun drawTouchIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val r = size * 0.18f
        canvas.drawCircle(cx, cy, r, iconPaint)

        val ringPaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
        }
        canvas.drawCircle(cx, cy, size * 0.40f, ringPaint)

        if (!isToggledOn) {
            val slashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3.5f
                color = Color.parseColor("#FF5252")
            }
            canvas.drawLine(cx - size * 0.35f, cy + size * 0.35f, cx + size * 0.35f, cy - size * 0.35f, slashPaint)
        }
    }

    private fun drawTranslateIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        me.magnum.melonds.ui.common.TranslateGlyphDrawer.draw(canvas, cx, cy, size * 0.88f, iconPaint.color)
    }

    private fun drawScreenshotIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val stroke = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
        }
        val w = size * 0.78f
        val h = size * 0.56f
        val body = RectF(cx - w / 2f, cy - h * 0.38f, cx + w / 2f, cy + h * 0.62f)
        canvas.drawRoundRect(body, 5f, 5f, stroke)

        val bumpW = w * 0.36f
        val bumpH = h * 0.24f
        val bump = RectF(cx - bumpW / 2f, body.top - bumpH, cx + bumpW / 2f, body.top)
        canvas.drawRoundRect(bump, 3f, 3f, stroke)

        canvas.drawCircle(cx, body.centerY(), size * 0.16f, stroke)
    }

    private fun drawToggleExtraIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val dotRadius = size * 0.09f
        val gap = size * 0.28f

        // Draw 2x2 or 3 horizontal dots representing extra buttons toggle
        val paint = Paint(iconPaint).apply {
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx - gap, cy, dotRadius, paint)
        canvas.drawCircle(cx, cy, dotRadius, paint)
        canvas.drawCircle(cx + gap, cy, dotRadius, paint)

        val framePaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
        }
        val rect = RectF(cx - gap * 1.5f, cy - gap * 0.65f, cx + gap * 1.5f, cy + gap * 0.65f)
        canvas.drawRoundRect(rect, 4f, 4f, framePaint)
    }

    private fun drawLockRotationIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val w = size * 0.55f
        val h = size * 0.45f
        val bodyRect = RectF(cx - w / 2f, cy - h / 2f + size * 0.1f, cx + w / 2f, cy + h / 2f + size * 0.1f)

        val bodyPaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
        }
        canvas.drawRoundRect(bodyRect, 3f, 3f, bodyPaint)

        // Shackle of padlock
        val shackleRadius = w * 0.28f
        val shackleRect = RectF(cx - shackleRadius, cy - h / 2f - size * 0.18f, cx + shackleRadius, cy - h / 2f + shackleRadius * 0.8f)
        val shacklePaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
        }
        canvas.drawArc(shackleRect, 180f, 180f, false, shacklePaint)

        // Keyhole dot
        val dotPaint = Paint(iconPaint).apply {
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy + size * 0.1f, size * 0.05f, dotPaint)
    }

    private fun drawStickIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val r = size * 0.44f
        val ringPaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
        }
        val capPaint = Paint(iconPaint).apply {
            style = Paint.Style.FILL
        }
        val capStroke = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.0f
        }

        canvas.drawCircle(cx, cy, r, ringPaint)
        canvas.drawCircle(cx, cy, r * 0.52f, capPaint)
        canvas.drawCircle(cx, cy, r * 0.52f, capStroke)
        canvas.drawCircle(cx, cy, r * 0.22f, ringPaint)
    }

    private fun drawPokewalkerIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val r = size * 0.45f
        val ringPaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
        }
        val fillPaint = Paint(iconPaint).apply {
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, r, ringPaint)
        // Equator band + LCD box + 3 tiny dots
        canvas.drawLine(cx - r, cy, cx + r, cy, ringPaint)
        val lcdRect = RectF(cx - r * 0.44f, cy - r * 0.48f, cx + r * 0.44f, cy + r * 0.20f)
        canvas.drawRoundRect(lcdRect, 3f, 3f, ringPaint)
        canvas.drawCircle(cx - r * 0.38f, cy + r * 0.48f, r * 0.11f, fillPaint)
        canvas.drawCircle(cx, cy + r * 0.50f, r * 0.15f, fillPaint)
        canvas.drawCircle(cx + r * 0.38f, cy + r * 0.48f, r * 0.11f, fillPaint)
    }
}
