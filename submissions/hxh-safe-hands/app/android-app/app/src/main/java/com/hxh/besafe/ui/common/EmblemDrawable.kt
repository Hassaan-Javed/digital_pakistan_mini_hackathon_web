package com.hxh.besafe.ui.common

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import com.hxh.besafe.data.model.IncidentLevel
import kotlin.math.cos
import kotlin.math.sin

/**
 * Shape- and colour-coded SafeHands level emblems (shared with the Next.js Responder Map):
 *   Level 1 Warning     -> Amber Triangle
 *   Level 2 Danger      -> Orange Diamond
 *   Level 3 Catastrophe -> Red Octagon
 */
class EmblemDrawable(
    private val level: IncidentLevel,
    private val withBorder: Boolean = true,
) : Drawable() {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = level.emblemColorHex
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val size = minOf(b.width(), b.height()).toFloat()
        if (size <= 0f) return
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()
        val r = size * 0.44f
        strokePaint.strokeWidth = size * 0.08f
        textPaint.textSize = size * 0.42f

        val path = Path()
        when (level) {
            IncidentLevel.WARNING -> {
                // Upward triangle
                path.moveTo(cx, cy - r * 1.05f)
                path.lineTo(cx + r * 1.02f, cy + r * 0.80f)
                path.lineTo(cx - r * 1.02f, cy + r * 0.80f)
                path.close()
            }
            IncidentLevel.DANGER -> {
                // Diamond
                path.moveTo(cx, cy - r * 1.05f)
                path.lineTo(cx + r * 1.05f, cy)
                path.lineTo(cx, cy + r * 1.05f)
                path.lineTo(cx - r * 1.05f, cy)
                path.close()
            }
            IncidentLevel.CATASTROPHE -> {
                // Regular octagon
                for (i in 0 until 8) {
                    val angle = Math.toRadians(22.5 + i * 45.0)
                    val px = cx + (r * cos(angle)).toFloat()
                    val py = cy + (r * sin(angle)).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
        }

        if (withBorder) canvas.drawPath(path, strokePaint)
        canvas.drawPath(path, fillPaint)

        val textY = cy - (textPaint.descent() + textPaint.ascent()) / 2f +
            if (level == IncidentLevel.WARNING) size * 0.09f else 0f
        canvas.drawText(level.code.toString(), cx, textY, textPaint)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        strokePaint.alpha = alpha
        textPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        fun toBitmap(level: IncidentLevel, sizePx: Int = 96): Bitmap {
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val d = EmblemDrawable(level)
            d.setBounds(0, 0, sizePx, sizePx)
            d.draw(canvas)
            return bmp
        }
    }
}
