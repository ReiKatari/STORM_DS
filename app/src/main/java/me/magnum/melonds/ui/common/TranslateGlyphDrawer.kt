package me.magnum.melonds.ui.common

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/**
 * Renders the unified STORM DS bidirectional translation glyph (A / 文) directly with Canvas paths.
 */
object TranslateGlyphDrawer {
    fun draw(canvas: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
        if (size <= 1f) return
        val scale = size / 24f
        val ox = cx - size / 2f
        val oy = cy - size / 2f

        fun px(x: Float) = ox + x * scale
        fun py(y: Float) = oy + y * scale

        val primaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = (1.9f * scale).coerceAtLeast(1.5f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = (1.65f * scale).coerceAtLeast(1.3f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        val glyphPath = Path().apply {
            // 文 (top-left)
            moveTo(px(7.5f), py(3.2f))
            lineTo(px(7.5f), py(5.1f))
            moveTo(px(3.3f), py(5.3f))
            lineTo(px(11.7f), py(5.3f))
            moveTo(px(9.7f), py(5.5f))
            cubicTo(px(9.1f), py(8.3f), px(7.1f), py(10.7f), px(3.9f), py(12.2f))
            moveTo(px(5.4f), py(6.4f))
            cubicTo(px(6.8f), py(8.7f), px(8.7f), py(10.6f), px(11.1f), py(11.9f))

            // A (bottom-right)
            moveTo(px(13.6f), py(20.6f))
            lineTo(px(17.2f), py(11.8f))
            lineTo(px(20.8f), py(20.6f))
            moveTo(px(14.8f), py(17.8f))
            lineTo(px(19.6f), py(17.8f))
        }
        canvas.drawPath(glyphPath, primaryPaint)

        val arrowsPath = Path().apply {
            // Top-right swap arc + arrowhead
            moveTo(px(13.8f), py(5.1f))
            cubicTo(px(16.9f), py(5.1f), px(18.6f), py(6.4f), px(18.6f), py(9.3f))
            moveTo(px(16.8f), py(7.6f))
            lineTo(px(18.6f), py(9.5f))
            lineTo(px(20.3f), py(7.5f))

            // Bottom-left swap arc + arrowhead
            moveTo(px(10.2f), py(18.9f))
            cubicTo(px(7.1f), py(18.9f), px(5.4f), py(17.6f), px(5.4f), py(14.7f))
            moveTo(px(3.7f), py(16.5f))
            lineTo(px(5.4f), py(14.5f))
            lineTo(px(7.2f), py(16.4f))
        }
        canvas.drawPath(arrowsPath, arrowPaint)
    }
}
