package com.example.ohmsistor

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View

class ResistorOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var resistorRect: RectF? = null
    private var bandRects: List<RectF> = emptyList()
    private var detectionConfidence: Float = 0f

    private val resistorPaint = Paint().apply {
        color = Color.GREEN
        style = Paint.Style.STROKE
        strokeWidth = 8f
        isAntiAlias = true
    }

    private val bandPaint = Paint().apply {
        color = Color.YELLOW
        style = Paint.Style.STROKE
        strokeWidth = 4f
        isAntiAlias = true
    }

    private val textPaint = Paint().apply {
        color = Color.WHITE
        textSize = 40f
        isAntiAlias = true
        setShadowLayer(4f, 2f, 2f, Color.BLACK)
    }

    private val backgroundPaint = Paint().apply {
        color = Color.parseColor("#80000000")
        style = Paint.Style.FILL
    }

    fun setDetection(rect: RectF?, bands: List<RectF> = emptyList(), confidence: Float = 0f) {
        resistorRect = rect
        bandRects = bands
        detectionConfidence = confidence
        invalidate()
    }

    fun clearDetection() {
        resistorRect = null
        bandRects = emptyList()
        detectionConfidence = 0f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        resistorRect?.let { rect ->
            // Draw resistor body rectangle
            canvas.drawRect(rect, resistorPaint)

            // Draw corner indicators for better visibility
            val cornerLength = 30f

            // Top-left corner
            canvas.drawLine(rect.left, rect.top, rect.left + cornerLength, rect.top, resistorPaint)
            canvas.drawLine(rect.left, rect.top, rect.left, rect.top + cornerLength, resistorPaint)

            // Top-right corner
            canvas.drawLine(rect.right, rect.top, rect.right - cornerLength, rect.top, resistorPaint)
            canvas.drawLine(rect.right, rect.top, rect.right, rect.top + cornerLength, resistorPaint)

            // Bottom-left corner
            canvas.drawLine(rect.left, rect.bottom, rect.left + cornerLength, rect.bottom, resistorPaint)
            canvas.drawLine(rect.left, rect.bottom, rect.left, rect.bottom - cornerLength, resistorPaint)

            // Bottom-right corner
            canvas.drawLine(rect.right, rect.bottom, rect.right - cornerLength, rect.bottom, resistorPaint)
            canvas.drawLine(rect.right, rect.bottom, rect.right, rect.bottom - cornerLength, resistorPaint)

            // Draw detected color bands
            for (bandRect in bandRects) {
                canvas.drawRect(bandRect, bandPaint)
            }

            // Draw label
            val label = "Resistor Terdeteksi"
            val confidence = String.format("%.1f%%", detectionConfidence * 100)

            val labelX = rect.left
            val labelY = rect.top - 20f

            // Draw background for text
            val textBounds = Rect()
            textPaint.getTextBounds(label, 0, label.length, textBounds)
            val bgRect = RectF(
                labelX - 10f,
                labelY - textBounds.height() - 10f,
                labelX + textBounds.width() + 10f,
                labelY + 10f
            )
            canvas.drawRoundRect(bgRect, 8f, 8f, backgroundPaint)

            // Draw text
            canvas.drawText(label, labelX, labelY, textPaint)

            // Draw confidence if bands detected
            if (bandRects.isNotEmpty()) {
                val bandsLabel = "${bandRects.size} gelang terdeteksi"
                canvas.drawText(bandsLabel, labelX, labelY + 50f, textPaint)
            }
        }
    }
}