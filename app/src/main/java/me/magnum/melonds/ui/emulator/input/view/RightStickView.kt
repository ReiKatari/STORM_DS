package me.magnum.melonds.ui.emulator.input.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import me.magnum.melonds.R
import me.magnum.melonds.domain.model.layout.RightStickMode
import me.magnum.melonds.ui.common.views.ButtonColorStyle
import me.magnum.melonds.ui.common.views.ButtonThemeManager
import kotlin.math.min

class RightStickView(context: Context) : View(context) {
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#66111622")
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.parseColor("#8000E5FF")
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = Color.parseColor("#55FFFFFF")
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E6F8FAFC")
    }
    private val thumbStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        color = Color.parseColor("#FF00E5FF")
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        color = Color.parseColor("#0F172A")
    }
    private val modeTagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        color = Color.parseColor("#CCFFFFFF")
    }

    private var axisX = 0f
    private var axisY = 0f
    private var stickMode: RightStickMode = RightStickMode.TOUCH_CAMERA
    val travelRadius: Float get() = min(width, height) * 0.30f

    init {
        ButtonThemeManager.init(context)
        contentDescription = context.getString(R.string.input_right_stick)
    }

    fun setAxes(x: Float, y: Float) {
        if (axisX == x && axisY == y) return
        axisX = x.coerceIn(-1f, 1f)
        axisY = y.coerceIn(-1f, 1f)
        invalidate()
    }

    fun setStickMode(mode: RightStickMode) {
        if (stickMode == mode) return
        stickMode = mode
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        if (size <= 0f) return
        val cx = width / 2f
        val cy = height / 2f

        val accent = when (ButtonThemeManager.currentStyle) {
            ButtonColorStyle.CLASSIC_WHITE -> Color.parseColor("#0284C7")
            ButtonColorStyle.CRIMSON_RUBY -> Color.parseColor("#FF1744")
            ButtonColorStyle.MIDNIGHT_PURPLE -> Color.parseColor("#C084FC")
            ButtonColorStyle.GOLD_LUXURY -> Color.parseColor("#FFD700")
            ButtonColorStyle.EMERALD_MATRIX -> Color.parseColor("#00E676")
            ButtonColorStyle.VIRTUAL_BOY -> Color.parseColor("#FF0033")
            ButtonColorStyle.POKEWALKER_CLASSIC -> Color.parseColor("#FF3B5C")
            ButtonColorStyle.POKEWALKER_JOHTO -> Color.parseColor("#F59E0B")
            else -> Color.parseColor("#00E5FF")
        }
        ringPaint.color = accent
        ringPaint.alpha = 150
        thumbStrokePaint.color = accent
        tickPaint.color = accent
        tickPaint.alpha = 110

        val outerRadius = size * 0.47f
        canvas.drawCircle(cx, cy, outerRadius, basePaint)
        canvas.drawCircle(cx, cy, outerRadius, ringPaint)

        val tickLen = size * 0.06f
        canvas.drawLine(cx, cy - outerRadius, cx, cy - outerRadius + tickLen, tickPaint)
        canvas.drawLine(cx, cy + outerRadius, cx, cy + outerRadius - tickLen, tickPaint)
        canvas.drawLine(cx - outerRadius, cy, cx - outerRadius + tickLen, cy, tickPaint)
        canvas.drawLine(cx + outerRadius, cy, cx + outerRadius - tickLen, cy, tickPaint)

        val modeTag = when (stickMode) {
            RightStickMode.DPAD -> "D-PAD"
            RightStickMode.ABXY -> "ABXY"
            RightStickMode.TOUCH_CAMERA -> "CAM"
            RightStickMode.L_R -> "L/R"
        }
        modeTagPaint.textSize = (size * 0.095f).coerceAtLeast(10f)
        canvas.drawText(modeTag, cx, cy + outerRadius * 0.78f, modeTagPaint)

        val thumbX = cx + axisX * travelRadius
        val thumbY = cy + axisY * travelRadius
        val thumbRadius = size * 0.19f
        canvas.drawCircle(thumbX, thumbY, thumbRadius, thumbPaint)
        canvas.drawCircle(thumbX, thumbY, thumbRadius, thumbStrokePaint)

        labelPaint.textSize = (thumbRadius * 0.95f).coerceAtLeast(12f)
        val textOffset = (labelPaint.descent() + labelPaint.ascent()) / 2f
        canvas.drawText("R", thumbX, thumbY - textOffset, labelPaint)
    }
}
