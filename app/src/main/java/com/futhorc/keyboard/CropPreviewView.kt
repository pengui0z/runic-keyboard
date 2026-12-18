package com.futhorc.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * WhatsApp-style crop preview for a wallpaper. The frame matches the keyboard
 * strip's aspect ratio; the user pans and pinches the media underneath it.
 * The exported values are normalised to the frame so the IME can apply the
 * same crop at any screen size.
 */
class CropPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var bitmap: Bitmap? = null
        private set

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x66FFFFFF
        strokeWidth = 1f
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    private var scalePx = 0f
    private var dxPx = 0f
    private var dyPx = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                dragging = false
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val before = scalePx
                if (before <= 0f) return true
                val factor = detector.scaleFactor
                scalePx *= factor
                val fx = detector.focusX
                val fy = detector.focusY
                val ratio = scalePx / before
                dxPx = fx - (fx - dxPx) * ratio
                dyPx = fy - (fy - dyPx) * ratio
                clamp()
                invalidate()
                return true
            }
        },
    )

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = (width / ASPECT).roundToInt()
        setMeasuredDimension(width, height)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (bitmap != null && (scalePx <= 0f || oldw == 0)) resetToCover() else clamp()
        invalidate()
    }

    fun setImage(image: Bitmap?, restored: WallpaperCrop? = null) {
        bitmap = image
        if (image == null) {
            scalePx = 0f
            dxPx = 0f
            dyPx = 0f
        } else if (width > 0 && height > 0) {
            if (restored != null) applyCrop(restored) else resetToCover()
        }
        invalidate()
    }

    fun resetToCover() {
        val image = bitmap ?: return
        if (width <= 0 || height <= 0) return
        scalePx = max(width.toFloat() / image.width, height.toFloat() / image.height)
        dxPx = (width - image.width * scalePx) / 2f
        dyPx = (height - image.height * scalePx) / 2f
        clamp()
        invalidate()
    }

    fun currentCrop(): WallpaperCrop? {
        if (bitmap == null || width <= 0 || height <= 0 || scalePx <= 0f) return null
        return WallpaperCrop(
            scale = scalePx / width,
            dx = dxPx / width,
            dy = dyPx / height,
        )
    }

    private fun applyCrop(crop: WallpaperCrop) {
        if (width <= 0 || height <= 0) return
        scalePx = crop.scale * width
        dxPx = crop.dx * width
        dyPx = crop.dy * height
        clamp()
        invalidate()
    }

    /** Keep the media covering the whole frame, like a real crop tool. */
    private fun clamp() {
        val image = bitmap ?: return
        if (width <= 0 || height <= 0) return
        val minScale = max(width.toFloat() / image.width, height.toFloat() / image.height)
        if (scalePx < minScale) scalePx = minScale

        val scaledWidth = image.width * scalePx
        val scaledHeight = image.height * scalePx
        dxPx = if (scaledWidth <= width) {
            (width - scaledWidth) / 2f
        } else {
            dxPx.coerceIn(width - scaledWidth, 0f)
        }
        dyPx = if (scaledHeight <= height) {
            (height - scaledHeight) / 2f
        } else {
            dyPx.coerceIn(height - scaledHeight, 0f)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(0xFF101014.toInt())
        val image = bitmap
        if (image != null && scalePx > 0f) {
            canvas.save()
            canvas.translate(dxPx, dyPx)
            canvas.scale(scalePx, scalePx)
            canvas.drawBitmap(image, 0f, 0f, bitmapPaint)
            canvas.restore()
        }

        val thirdW = width / 3f
        val thirdH = height / 3f
        canvas.drawLine(thirdW, 0f, thirdW, height.toFloat(), gridPaint)
        canvas.drawLine(thirdW * 2f, 0f, thirdW * 2f, height.toFloat(), gridPaint)
        canvas.drawLine(0f, thirdH, width.toFloat(), thirdH, gridPaint)
        canvas.drawLine(0f, thirdH * 2f, width.toFloat(), thirdH * 2f, gridPaint)
        canvas.drawRect(0.5f, 0.5f, width - 0.5f, height - 0.5f, borderPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        var handled = scaleDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                dragging = true
                handled = true
            }
            MotionEvent.ACTION_POINTER_DOWN -> dragging = false
            MotionEvent.ACTION_MOVE -> if (!scaleDetector.isInProgress && dragging) {
                dxPx += event.x - lastX
                dyPx += event.y - lastY
                lastX = event.x
                lastY = event.y
                clamp()
                invalidate()
                handled = true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return handled
    }

    companion object {
        /** Close to the real keyboard strip so the crop transfers cleanly. */
        const val ASPECT = 2.2f
    }
}
