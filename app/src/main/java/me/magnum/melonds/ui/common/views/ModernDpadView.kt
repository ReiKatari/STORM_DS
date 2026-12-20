package me.magnum.melonds.ui.common.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import me.magnum.melonds.domain.model.Input
import kotlin.math.min

class ModernDpadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr), IAnimatedInputView {

    init {
        ButtonThemeManager.init(context)
    }

    // Recessed rounded-cross socket housing (authentic Nintendo D-Pad bezel, no Genesis circular disc)
    private val socketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#4D0A0C12")
    }

    private val socketStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.6f
        color = Color.parseColor("#40FFFFFF")
    }

    // Analog stick mode track paints (only used when virtual_stick / floating_stick mode is active)
    private val stickTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#330F1117")
    }

    private val stickTrackStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.parseColor("#33FFFFFF")
    }

    // Main D-Pad Body
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E6232730")
    }

    private val bevelLightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.5f
        color = Color.parseColor("#80FFFFFF")
    }

    private val bevelDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.5f
        color = Color.parseColor("#80000000")
    }

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#59000000")
    }

    // Center concave dish
    private val centerDishPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#CC1A1C22")
    }

    private val centerDishRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        color = Color.parseColor("#4DFFFFFF")
    }

    // Active Arm Press Glow
    private val activeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#6600E5FF")
    }

    private val activeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        color = Color.parseColor("#FF00E5FF")
    }

    // Directional Arrow Indicators
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F0F4F8")
    }

    private val arrowShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#80000000")
    }

    private val dpadInputs = listOf(Input.UP, Input.LEFT, Input.DOWN, Input.RIGHT)
    private val directionScales = mutableMapOf<Input, Float>()
    private val directionGlows = mutableMapOf<Input, Float>()
    private val directionAnimators = mutableMapOf<Input, ValueAnimator>()
    private val directionTargetDown = mutableMapOf<Input, Boolean>()
    private var tiltX = 0f
    private var tiltY = 0f
    private var targetTiltX = 0f
    private var targetTiltY = 0f
    private var tiltAnimator: ValueAnimator? = null
    private val specularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val stickyLockedInputs = mutableSetOf<Input>()
    private val holdTimerRunnables = mutableMapOf<Input, Runnable>()
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private var floatingOriginX = 0f
    private var floatingOriginY = 0f
    private var floatingThumbX = 0f
    private var floatingThumbY = 0f
    private var isFloatingStickActive = false

    fun updateFloatingStickState(active: Boolean, originX: Float, originY: Float, thumbX: Float, thumbY: Float) {
        isFloatingStickActive = active
        floatingOriginX = originX
        floatingOriginY = originY
        floatingThumbX = thumbX
        floatingThumbY = thumbY
        invalidate()
    }

    init {
        dpadInputs.forEach { input ->
            directionScales[input] = 1.0f
            directionGlows[input] = 0.0f
            directionTargetDown[input] = false
        }
    }

    private fun animateDirection(input: Input, pressed: Boolean) {
        directionAnimators.remove(input)?.cancel()
        val startScale = directionScales[input] ?: 1.0f
        val startGlow = directionGlows[input] ?: 0.0f
        val endScale = if (pressed) 0.88f else 1.0f
        val endGlow = if (pressed || input in stickyLockedInputs) 1.0f else 0.0f
        val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (pressed) 75L else 165L
            interpolator = if (pressed) {
                android.view.animation.DecelerateInterpolator()
            } else {
                android.view.animation.OvershootInterpolator(2.1f)
            }
            addUpdateListener { va ->
                val t = va.animatedValue as Float
                directionScales[input] = startScale + (endScale - startScale) * t
                directionGlows[input] = (startGlow + (endGlow - startGlow) * t).coerceIn(0f, 1f)
                invalidate()
            }
        }
        directionAnimators[input] = anim
        anim.start()
    }

    private fun animateTilt(nx: Float, ny: Float) {
        if (nx == targetTiltX && ny == targetTiltY) return
        targetTiltX = nx
        targetTiltY = ny
        tiltAnimator?.cancel()
        val sx = tiltX
        val sy = tiltY
        tiltAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (nx == 0f && ny == 0f) 160L else 75L
            interpolator = if (nx == 0f && ny == 0f) {
                android.view.animation.OvershootInterpolator(1.8f)
            } else {
                android.view.animation.DecelerateInterpolator()
            }
            addUpdateListener { va ->
                val t = va.animatedValue as Float
                tiltX = sx + (nx - sx) * t
                tiltY = sy + (ny - sy) * t
                invalidate()
            }
        }
        tiltAnimator?.start()
    }

    override fun updatePressedInputs(pressedInputs: Set<Input>) {
        dpadInputs.forEach { input ->
            val isPressed = input in pressedInputs
            val wasDown = directionTargetDown[input] == true

            if (isPressed && !wasDown) {
                directionTargetDown[input] = true
                animateDirection(input, true)
                val holdRunnable = Runnable {
                    stickyLockedInputs.add(input)
                    invalidate()
                }
                holdTimerRunnables[input] = holdRunnable
                mainHandler.postDelayed(holdRunnable, 3000L)
            } else if (!isPressed && wasDown) {
                directionTargetDown[input] = false
                holdTimerRunnables.remove(input)?.let { mainHandler.removeCallbacks(it) }
                if (input in stickyLockedInputs) {
                    stickyLockedInputs.remove(input)
                }
                animateDirection(input, false)
            }
        }
        val nx = (if (Input.RIGHT in pressedInputs) 1f else 0f) - (if (Input.LEFT in pressedInputs) 1f else 0f)
        val ny = (if (Input.DOWN in pressedInputs) 1f else 0f) - (if (Input.UP in pressedInputs) 1f else 0f)
        animateTilt(nx, ny)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        val size = min(w, h)
        val cx = w / 2f
        val cy = h / 2f
        val armWidth = size * 0.29f
        val armLength = size * 0.43f
        val cornerRadius = size * 0.05f

        val style = ButtonThemeManager.currentStyle
        when (style) {
            ButtonColorStyle.CLASSIC_WHITE -> {
                bodyPaint.color = Color.parseColor("#F2FFFFFF")
                bevelLightPaint.color = Color.parseColor("#80CBD5E1")
                centerDishPaint.color = Color.parseColor("#E2E8F0")
                stickTrackPaint.color = Color.parseColor("#33E2E8F0")
                stickTrackStrokePaint.color = Color.parseColor("#4DE2E8F0")
            }
            ButtonColorStyle.CLASSIC_GREY -> {
                bodyPaint.color = Color.parseColor("#E65A6577")
                bevelLightPaint.color = Color.parseColor("#80D1D5DB")
                centerDishPaint.color = Color.parseColor("#CC475569")
                stickTrackPaint.color = Color.parseColor("#33475569")
                stickTrackStrokePaint.color = Color.parseColor("#4D94A3B8")
            }
            ButtonColorStyle.CRIMSON_RUBY -> {
                bodyPaint.color = Color.parseColor("#E68F0E17")
                bevelLightPaint.color = Color.parseColor("#80FF2A37")
                centerDishPaint.color = Color.parseColor("#CC5C060D")
                stickTrackPaint.color = Color.parseColor("#332D0608")
                stickTrackStrokePaint.color = Color.parseColor("#4DE50914")
            }
            ButtonColorStyle.MIDNIGHT_PURPLE -> {
                bodyPaint.color = Color.parseColor("#E6491979")
                bevelLightPaint.color = Color.parseColor("#80C084FC")
                centerDishPaint.color = Color.parseColor("#CC2D0B4E")
                stickTrackPaint.color = Color.parseColor("#331F1738")
                stickTrackStrokePaint.color = Color.parseColor("#4DC084FC")
            }
            ButtonColorStyle.GOLD_LUXURY -> {
                bodyPaint.color = Color.parseColor("#E6B45309")
                bevelLightPaint.color = Color.parseColor("#80FBBF24")
                centerDishPaint.color = Color.parseColor("#CC78350F")
                stickTrackPaint.color = Color.parseColor("#332A200B")
                stickTrackStrokePaint.color = Color.parseColor("#4DD4A017")
            }
            ButtonColorStyle.EMERALD_MATRIX -> {
                bodyPaint.color = Color.parseColor("#E6047857")
                bevelLightPaint.color = Color.parseColor("#8034D399")
                centerDishPaint.color = Color.parseColor("#CC064E3B")
                stickTrackPaint.color = Color.parseColor("#33052614")
                stickTrackStrokePaint.color = Color.parseColor("#4D00E676")
            }
            ButtonColorStyle.WII_CRYSTAL -> {
                bodyPaint.color = Color.parseColor("#F2FFFFFF")
                bevelLightPaint.color = Color.parseColor("#80CBD5E1")
                centerDishPaint.color = Color.parseColor("#E2E8F0")
                stickTrackPaint.color = Color.parseColor("#33FFFFFF")
                stickTrackStrokePaint.color = Color.parseColor("#6600D2FF")
            }
            ButtonColorStyle.WII_U_DARK -> {
                bodyPaint.color = Color.parseColor("#E61E222B")
                bevelLightPaint.color = Color.parseColor("#80475569")
                centerDishPaint.color = Color.parseColor("#CC111318")
                stickTrackPaint.color = Color.parseColor("#331E222B")
                stickTrackStrokePaint.color = Color.parseColor("#4D38BDF8")
            }
            ButtonColorStyle.SWITCH_NEON, ButtonColorStyle.SWITCH_OLED -> {
                bodyPaint.color = Color.parseColor("#E61E293B")
                bevelLightPaint.color = Color.parseColor("#8064748B")
                centerDishPaint.color = Color.parseColor("#CC0F172A")
                stickTrackPaint.color = Color.parseColor("#330F172A")
                stickTrackStrokePaint.color = Color.parseColor("#4D38BDF8")
            }
            ButtonColorStyle.VIRTUAL_BOY -> {
                bodyPaint.color = Color.parseColor("#E61A0005")
                bevelLightPaint.color = Color.parseColor("#80FF0033")
                centerDishPaint.color = Color.parseColor("#CC0A0002")
                stickTrackPaint.color = Color.parseColor("#40000000")
                stickTrackStrokePaint.color = Color.parseColor("#66FF0033")
            }
            ButtonColorStyle.GAMECUBE_INDIGO -> {
                bodyPaint.color = Color.parseColor("#E63C3B6E")
                bevelLightPaint.color = Color.parseColor("#806C5CE7")
                centerDishPaint.color = Color.parseColor("#CC2A2952")
                stickTrackPaint.color = Color.parseColor("#333C3B6E")
                stickTrackStrokePaint.color = Color.parseColor("#4D6C5CE7")
            }
            ButtonColorStyle.GAMEBOY_DMG -> {
                bodyPaint.color = Color.parseColor("#E65A5A66")
                bevelLightPaint.color = Color.parseColor("#808E8E93")
                centerDishPaint.color = Color.parseColor("#CC3A3A44")
                stickTrackPaint.color = Color.parseColor("#338E8E93")
                stickTrackStrokePaint.color = Color.parseColor("#4D5856D6")
            }
            ButtonColorStyle.GBA_GLACIER -> {
                bodyPaint.color = Color.parseColor("#E64A69BD")
                bevelLightPaint.color = Color.parseColor("#80706FD3")
                centerDishPaint.color = Color.parseColor("#CC2C2C54")
                stickTrackPaint.color = Color.parseColor("#334A69BD")
                stickTrackStrokePaint.color = Color.parseColor("#4D6A89CC")
            }
            ButtonColorStyle.FAMICOM_RETRO -> {
                bodyPaint.color = Color.parseColor("#E68B0000")
                bevelLightPaint.color = Color.parseColor("#80FFD700")
                centerDishPaint.color = Color.parseColor("#CC4A0000")
                stickTrackPaint.color = Color.parseColor("#33B8860B")
                stickTrackStrokePaint.color = Color.parseColor("#4DDAA520")
            }
            ButtonColorStyle.NINTENDO_3DS_AQUA -> {
                bodyPaint.color = Color.parseColor("#E6004D40")
                bevelLightPaint.color = Color.parseColor("#8000D2D3")
                centerDishPaint.color = Color.parseColor("#CC002B24")
                stickTrackPaint.color = Color.parseColor("#33004E64")
                stickTrackStrokePaint.color = Color.parseColor("#4D00A896")
            }
            ButtonColorStyle.POKEWALKER_CLASSIC -> {
                bodyPaint.color = Color.parseColor("#E6D92B2B")
                bevelLightPaint.color = Color.parseColor("#80FFFFFF")
                centerDishPaint.color = Color.parseColor("#CC991B1B")
                stickTrackPaint.color = Color.parseColor("#33D92B2B")
                stickTrackStrokePaint.color = Color.parseColor("#66FF3B5C")
            }
            ButtonColorStyle.POKEWALKER_JOHTO -> {
                bodyPaint.color = Color.parseColor("#E6B45309")
                bevelLightPaint.color = Color.parseColor("#80FDE68A")
                centerDishPaint.color = Color.parseColor("#CC78350F")
                stickTrackPaint.color = Color.parseColor("#33B45309")
                stickTrackStrokePaint.color = Color.parseColor("#66F59E0B")
            }
            else -> {
                bodyPaint.color = Color.parseColor("#E6232730")
                bevelLightPaint.color = Color.parseColor("#66FFFFFF")
                centerDishPaint.color = Color.parseColor("#CC1A1C22")
                stickTrackPaint.color = Color.parseColor("#330F1117")
                stickTrackStrokePaint.color = Color.parseColor("#33FFFFFF")
            }
        }

        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val controlMode = prefs.getString("left_control_mode", null)
            ?: if (prefs.getBoolean("pref_touch_dpad_stick_mode", false)) "virtual_stick" else "dpad"

        if (controlMode == "floating_stick") {
            if (!isFloatingStickActive) {
                // Invisible at rest: only draw a whisper-subtle corner dot so user knows region is active
                stickTrackStrokePaint.alpha = 32
                canvas.drawCircle(cx, cy, armLength * 0.22f, stickTrackStrokePaint)
                stickTrackStrokePaint.alpha = 255
                return
            }
            val baseCx = floatingOriginX.coerceIn(armLength * 0.3f, width - armLength * 0.3f)
            val baseCy = floatingOriginY.coerceIn(armLength * 0.3f, height - armLength * 0.3f)
            val maxTravel = armLength * 0.55f
            val dx = floatingThumbX - baseCx
            val dy = floatingThumbY - baseCy
            val dist = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
            val clampedDist = dist.coerceAtMost(maxTravel)
            val stickCx = baseCx + (dx / dist) * clampedDist
            val stickCy = baseCy + (dy / dist) * clampedDist
            val stickRadius = armLength * 0.48f

            canvas.drawCircle(baseCx, baseCy, armLength * 0.88f, stickTrackPaint)
            canvas.drawCircle(baseCx, baseCy, armLength * 0.88f, stickTrackStrokePaint)
            canvas.drawCircle(stickCx + 2.5f, stickCy + 4.5f, stickRadius, shadowPaint)
            activeGlowPaint.color = Color.parseColor("#6600E5FF")
            canvas.drawCircle(stickCx, stickCy, stickRadius * 1.15f, activeGlowPaint)
            canvas.drawCircle(stickCx, stickCy, stickRadius, bodyPaint)
            canvas.drawCircle(stickCx, stickCy, stickRadius, bevelLightPaint)
            canvas.drawCircle(stickCx, stickCy, stickRadius * 0.65f, centerDishPaint)
            return
        }

        val isStickMode = controlMode == "virtual_stick"

        if (isStickMode) {
            // Draw outer circular track
            canvas.drawCircle(cx, cy, armLength * 1.05f, stickTrackPaint)
            canvas.drawCircle(cx, cy, armLength * 1.05f, stickTrackStrokePaint)

            // Draw directional tick marks on ring
            val tickLen = armLength * 0.12f
            canvas.drawLine(cx, cy - armLength * 1.05f, cx, cy - armLength * 1.05f + tickLen, stickTrackStrokePaint)
            canvas.drawLine(cx, cy + armLength * 1.05f, cx, cy + armLength * 1.05f - tickLen, stickTrackStrokePaint)
            canvas.drawLine(cx - armLength * 1.05f, cy, cx - armLength * 1.05f + tickLen, cy, stickTrackStrokePaint)
            canvas.drawLine(cx + armLength * 1.05f, cy, cx + armLength * 1.05f - tickLen, cy, stickTrackStrokePaint)

            val offsetX = ((directionGlows[Input.RIGHT] ?: 0f) - (directionGlows[Input.LEFT] ?: 0f)) * (armLength * 0.38f)
            val offsetY = ((directionGlows[Input.DOWN] ?: 0f) - (directionGlows[Input.UP] ?: 0f)) * (armLength * 0.38f)
            val stickCx = cx + offsetX
            val stickCy = cy + offsetY
            val stickRadius = armLength * 0.58f

            // Shadow
            canvas.drawCircle(stickCx + 2.5f, stickCy + 4.5f, stickRadius, shadowPaint)

            // Active glow
            val hasGlow = dpadInputs.any { (directionGlows[it] ?: 0f) > 0f }
            if (hasGlow) {
                activeGlowPaint.color = Color.parseColor("#6600E5FF")
                canvas.drawCircle(stickCx, stickCy, stickRadius * 1.15f, activeGlowPaint)
            }

            // Cap body & bevel
            canvas.drawCircle(stickCx, stickCy, stickRadius, bodyPaint)
            canvas.drawCircle(stickCx, stickCy, stickRadius, bevelLightPaint)

            // Concave thumb dish
            canvas.drawCircle(stickCx, stickCy, stickRadius * 0.68f, centerDishPaint)
            canvas.drawCircle(stickCx, stickCy, stickRadius * 0.68f, centerDishRimPaint)
            canvas.drawCircle(stickCx, stickCy, stickRadius * 0.25f, bevelLightPaint)
            return
        }

        // Draw authentic rounded-cross socket housing (ZERO Sega Genesis circular outer disc)
        val socketPad = size * 0.038f
        val shw = (armWidth / 2f) + socketPad
        val shl = armLength + socketPad
        val scr = cornerRadius + socketPad * 0.45f
        val socketPath = Path().apply {
            moveTo(cx - shw + scr, cy - shl)
            lineTo(cx + shw - scr, cy - shl)
            quadTo(cx + shw, cy - shl, cx + shw, cy - shl + scr)
            lineTo(cx + shw, cy - shw)
            lineTo(cx + shl - scr, cy - shw)
            quadTo(cx + shl, cy - shw, cx + shl, cy - shw + scr)
            lineTo(cx + shl, cy + shw - scr)
            quadTo(cx + shl, cy + shw, cx + shl - scr, cy + shw)
            lineTo(cx + shw, cy + shw)
            lineTo(cx + shw, cy + shl - scr)
            quadTo(cx + shw, cy + shl, cx + shw - scr, cy + shl)
            lineTo(cx - shw + scr, cy + shl)
            quadTo(cx - shw, cy + shl, cx - shw, cy + shl - scr)
            lineTo(cx - shw, cy + shw)
            lineTo(cx - shl + scr, cy + shw)
            quadTo(cx - shl, cy + shw, cx - shl, cy + shw - scr)
            lineTo(cx - shl, cy - shw + scr)
            quadTo(cx - shl, cy - shw, cx - shl + scr, cy - shw)
            lineTo(cx - shw, cy - shw)
            lineTo(cx - shw, cy - shl + scr)
            quadTo(cx - shw, cy - shl, cx - shw + scr, cy - shl)
            close()
        }
        socketPaint.color = stickTrackPaint.color
        socketStrokePaint.color = stickTrackStrokePaint.color
        canvas.drawPath(socketPath, socketPaint)
        canvas.drawPath(socketPath, socketStrokePaint)

        // Build authentic cross path
        val hw = armWidth / 2f
        val hl = armLength

        val crossPath = Path().apply {
            moveTo(cx - hw + cornerRadius, cy - hl)
            lineTo(cx + hw - cornerRadius, cy - hl)
            quadTo(cx + hw, cy - hl, cx + hw, cy - hl + cornerRadius)
            lineTo(cx + hw, cy - hw)
            lineTo(cx + hl - cornerRadius, cy - hw)
            quadTo(cx + hl, cy - hw, cx + hl, cy - hw + cornerRadius)
            lineTo(cx + hl, cy + hw - cornerRadius)
            quadTo(cx + hl, cy + hw, cx + hl - cornerRadius, cy + hw)
            lineTo(cx + hw, cy + hw)
            lineTo(cx + hw, cy + hl - cornerRadius)
            quadTo(cx + hw, cy + hl, cx + hw - cornerRadius, cy + hl)
            lineTo(cx - hw + cornerRadius, cy + hl)
            quadTo(cx - hw, cy + hl, cx - hw, cy + hl - cornerRadius)
            lineTo(cx - hw, cy + hw)
            lineTo(cx - hl + cornerRadius, cy + hw)
            quadTo(cx - hl, cy + hw, cx - hl, cy + hw - cornerRadius)
            lineTo(cx - hl, cy - hw + cornerRadius)
            quadTo(cx - hl, cy - hw, cx - hl + cornerRadius, cy - hw)
            lineTo(cx - hw, cy - hw)
            lineTo(cx - hw, cy - hl + cornerRadius)
            quadTo(cx - hw, cy - hl, cx - hw + cornerRadius, cy - hl)
            close()
        }

        // 3D volumetric depression & quadrant/diagonal tilt + dynamic shadow compression
        val maxGlow = dpadInputs.maxOf { directionGlows[it] ?: 0f }.coerceIn(0f, 1f)
        val avgScale = dpadInputs.map { directionScales[it] ?: 1f }.average().toFloat().coerceIn(0.86f, 1.05f)
        val pressDepth = ((1.0f - avgScale) / 0.12f).coerceIn(0f, 1f)
        val shadowOffX = 2.5f * (1f - 0.55f * pressDepth) - tiltX * 1.2f
        val shadowOffY = 4.5f * (1f - 0.65f * pressDepth) - tiltY * 1.2f
        val oldShadowAlpha = shadowPaint.alpha
        shadowPaint.alpha = (89 * (1f - 0.35f * pressDepth)).toInt().coerceIn(24, 120)

        canvas.save()
        canvas.translate(shadowOffX, shadowOffY)
        canvas.scale(0.98f + 0.02f * avgScale, 0.98f + 0.02f * avgScale, cx, cy)
        canvas.drawPath(crossPath, shadowPaint)
        canvas.restore()
        shadowPaint.alpha = oldShadowAlpha

        canvas.save()
        canvas.scale(avgScale, avgScale, cx, cy)
        canvas.translate(0f, pressDepth * 2.0f) // Straight inward depression without sideways skew

        // Draw main body with subtle 3D tilt shading & bevels
        canvas.drawPath(crossPath, bodyPaint)
        val specCx = cx - armLength * 0.28f + tiltX * armLength * 0.36f
        val specCy = cy - armLength * 0.28f + tiltY * armLength * 0.36f
        specularPaint.shader = RadialGradient(
            specCx, specCy, armLength * 1.2f,
            intArrayOf(Color.argb((48 + 30 * maxGlow).toInt(), 255, 255, 255), Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(crossPath, specularPaint)
        canvas.drawPath(crossPath, bevelLightPaint)

        // Draw individual arm active states / glows
        dpadInputs.forEach { input ->
            val glow = directionGlows[input] ?: 0.0f
            if (glow > 0f) {
                val glowCol = when (style) {
                    ButtonColorStyle.CLASSIC_WHITE -> Color.parseColor("#6638BDF8")
                    ButtonColorStyle.CLASSIC_GREY -> Color.parseColor("#6694A3B8")
                    ButtonColorStyle.CRIMSON_RUBY -> Color.parseColor("#66FF1744")
                    ButtonColorStyle.MIDNIGHT_PURPLE -> Color.parseColor("#66C084FC")
                    ButtonColorStyle.GOLD_LUXURY -> Color.parseColor("#66FFD700")
                    ButtonColorStyle.EMERALD_MATRIX -> Color.parseColor("#6600E676")
                    ButtonColorStyle.WII_CRYSTAL -> Color.parseColor("#6600D2FF")
                    ButtonColorStyle.WII_U_DARK -> Color.parseColor("#6638BDF8")
                    ButtonColorStyle.SWITCH_NEON -> when (input) {
                        Input.RIGHT, Input.DOWN -> Color.parseColor("#66FF3E3E")
                        else -> Color.parseColor("#660AB9E6")
                    }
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
                activeGlowPaint.color = glowCol
                activeGlowPaint.alpha = (glow * 180).toInt()

                val armRect = when (input) {
                    Input.UP -> RectF(cx - hw, cy - hl, cx + hw, cy - hw)
                    Input.DOWN -> RectF(cx - hw, cy + hw, cx + hw, cy + hl)
                    Input.LEFT -> RectF(cx - hl, cy - hw, cx - hw, cy + hw)
                    Input.RIGHT -> RectF(cx + hw, cy - hw, cx + hl, cy + hw)
                    else -> null
                }
                if (armRect != null) {
                    val recessPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        this.style = Paint.Style.FILL
                        shader = when (input) {
                            Input.UP -> LinearGradient(cx, cy - hl, cx, cy - hw, Color.argb((glow * 135).toInt(), 0, 0, 0), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                            Input.DOWN -> LinearGradient(cx, cy + hl, cx, cy + hw, Color.argb((glow * 135).toInt(), 0, 0, 0), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                            Input.LEFT -> LinearGradient(cx - hl, cy, cx - hw, cy, Color.argb((glow * 135).toInt(), 0, 0, 0), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                            Input.RIGHT -> LinearGradient(cx + hl, cy, cx + hw, cy, Color.argb((glow * 135).toInt(), 0, 0, 0), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                            else -> null
                        }
                    }
                    canvas.drawRoundRect(armRect, cornerRadius, cornerRadius, recessPaint)
                    canvas.drawRoundRect(armRect, cornerRadius, cornerRadius, activeGlowPaint)
                }
            }
        }

        // Center concave circular dish (Nintendo DS authentic)
        val dishRadius = size * 0.13f
        canvas.drawCircle(cx, cy, dishRadius, centerDishPaint)
        canvas.drawCircle(cx, cy, dishRadius, centerDishRimPaint)

        // Draw arrows on each arm
        val arrowDist = (hl + hw) / 2f * 0.95f
        val arrowSize = size * 0.055f

        arrowPaint.color = when (style) {
            ButtonColorStyle.CLASSIC_WHITE, ButtonColorStyle.WII_CRYSTAL -> Color.parseColor("#0F172A")
            ButtonColorStyle.VIRTUAL_BOY -> Color.parseColor("#FF0033")
            ButtonColorStyle.FAMICOM_RETRO -> Color.parseColor("#FFD700")
            ButtonColorStyle.NINTENDO_3DS_AQUA -> Color.parseColor("#00FFFF")
            else -> Color.parseColor("#F0F4F8")
        }

        drawArrow(canvas, cx, cy - arrowDist, arrowSize, 0f)
        drawArrow(canvas, cx + arrowDist, cy, arrowSize, 90f)
        drawArrow(canvas, cx, cy + arrowDist, arrowSize, 180f)
        drawArrow(canvas, cx - arrowDist, cy, arrowSize, 270f)
        canvas.restore()
    }

    private fun drawArrow(canvas: Canvas, x: Float, y: Float, size: Float, angle: Float) {
        canvas.save()
        canvas.rotate(angle, x, y)

        val path = Path().apply {
            moveTo(x, y - size)
            lineTo(x + size * 0.85f, y + size * 0.6f)
            lineTo(x, y + size * 0.2f)
            lineTo(x - size * 0.85f, y + size * 0.6f)
            close()
        }

        canvas.drawPath(path, arrowShadowPaint)
        canvas.drawPath(path, arrowPaint)

        canvas.restore()
    }

    private val prefListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "pref_touch_dpad_stick_mode" || key == "button_color_theme") {
            postInvalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
            .registerOnSharedPreferenceChangeListener(prefListener)
    }

    override fun onDetachedFromWindow() {
        directionAnimators.values.forEach { it.cancel() }
        directionAnimators.clear()
        tiltAnimator?.cancel()
        tiltAnimator = null
        holdTimerRunnables.values.forEach { mainHandler.removeCallbacks(it) }
        holdTimerRunnables.clear()
        stickyLockedInputs.clear()
        super.onDetachedFromWindow()
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
            .unregisterOnSharedPreferenceChangeListener(prefListener)
    }
}
