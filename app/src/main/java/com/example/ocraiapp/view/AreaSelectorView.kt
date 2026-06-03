package com.example.ocraiapp.view

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.Rect
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

class AreaSelectorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x99000000.toInt()
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }

    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 5f
        strokeCap = Paint.Cap.ROUND
    }

    private val handleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCC6200EE.toInt()
        style = Paint.Style.FILL
    }

    private val handleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }

    private val clearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = android.graphics.PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }

    // selection bounds
    private var selLeft = 0f
    private var selTop = 0f
    private var selRight = 0f
    private var selBottom = 0f
    private var hasSelection = false

    // touch tracking
    private enum class TouchMode { NONE, DRAG_CORNER, DRAG_EDGE, MOVE, CREATE }
    private var touchMode = TouchMode.NONE

    // which corner/edge is being dragged (0=TL, 1=TR, 2=BL, 3=BR)
    private var activeCorner = -1
    // which edge: 0=top, 1=bottom, 2=left, 3=right
    private var activeEdge = -1

    private var lastTouchX = 0f
    private var lastTouchY = 0f

    private val handleRadius = 32f
    private val handleDrawRadius = 16f

    private var onAreaSelected: ((Boolean) -> Unit)? = null

    fun setOnAreaSelectedListener(callback: (Boolean) -> Unit) {
        onAreaSelected = callback
    }

    fun getSelectionRect(): Rect? {
        if (!hasSelection) return null
        val l = minOf(selLeft, selRight).toInt()
        val t = minOf(selTop, selBottom).toInt()
        val r = maxOf(selLeft, selRight).toInt()
        val b = maxOf(selTop, selBottom).toInt()
        if (r - l < 20 || b - t < 20) return null
        return Rect(l, t, r, b)
    }

    fun reset() {
        hasSelection = false
        selLeft = 0f
        selTop = 0f
        selRight = 0f
        selBottom = 0f
        invalidate()
        onAreaSelected?.invoke(false)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!hasSelection) {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), maskPaint)
            return
        }

        val left = minOf(selLeft, selRight)
        val top = minOf(selTop, selBottom)
        val right = maxOf(selLeft, selRight)
        val bottom = maxOf(selTop, selBottom)

        val selBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val selCanvas = Canvas(selBitmap)
        selCanvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), maskPaint)
        selCanvas.drawRect(left, top, right, bottom, clearPaint)
        canvas.drawBitmap(selBitmap, 0f, 0f, null)
        selBitmap.recycle()

        if (right - left > 4 && bottom - top > 4) {
            canvas.drawRect(left, top, right, bottom, borderPaint)

            val r = handleDrawRadius
            // top-left circle
            canvas.drawCircle(left, top, r, handleFillPaint)
            canvas.drawCircle(left, top, r, handleStrokePaint)
            // top-right circle
            canvas.drawCircle(right, top, r, handleFillPaint)
            canvas.drawCircle(right, top, r, handleStrokePaint)
            // bottom-left circle
            canvas.drawCircle(left, bottom, r, handleFillPaint)
            canvas.drawCircle(left, bottom, r, handleStrokePaint)
            // bottom-right circle
            canvas.drawCircle(right, bottom, r, handleFillPaint)
            canvas.drawCircle(right, bottom, r, handleStrokePaint)
        }
    }

    private fun hitCorner(x: Float, y: Float): Int {
        val left = minOf(selLeft, selRight)
        val top = minOf(selTop, selBottom)
        val right = maxOf(selLeft, selRight)
        val bottom = maxOf(selTop, selBottom)

        val corners = arrayOf(
            PointF(left, top),      // 0: TL
            PointF(right, top),     // 1: TR
            PointF(left, bottom),   // 2: BL
            PointF(right, bottom)   // 3: BR
        )
        for (i in corners.indices) {
            if (abs(x - corners[i].x) < handleRadius && abs(y - corners[i].y) < handleRadius) {
                return i
            }
        }
        return -1
    }

    private fun hitEdge(x: Float, y: Float): Int {
        val left = minOf(selLeft, selRight)
        val top = minOf(selTop, selBottom)
        val right = maxOf(selLeft, selRight)
        val bottom = maxOf(selTop, selBottom)

        if (x in left..right && abs(y - top) < handleRadius) return 0    // top
        if (x in left..right && abs(y - bottom) < handleRadius) return 1 // bottom
        if (y in top..bottom && abs(x - left) < handleRadius) return 2   // left
        if (y in top..bottom && abs(x - right) < handleRadius) return 3  // right
        return -1
    }

    private fun hitInside(x: Float, y: Float): Boolean {
        val left = minOf(selLeft, selRight)
        val top = minOf(selTop, selBottom)
        val right = maxOf(selLeft, selRight)
        val bottom = maxOf(selTop, selBottom)
        return x in left..right && y in top..bottom
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val pointerCount = event.pointerCount

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val x = event.getX(0)
                val y = event.getY(0)
                lastTouchX = x
                lastTouchY = y

                if (hasSelection) {
                    val corner = hitCorner(x, y)
                    if (corner >= 0) {
                        touchMode = TouchMode.DRAG_CORNER
                        activeCorner = corner
                        return true
                    }
                    val edge = hitEdge(x, y)
                    if (edge >= 0) {
                        touchMode = TouchMode.DRAG_EDGE
                        activeEdge = edge
                        return true
                    }
                    if (hitInside(x, y)) {
                        touchMode = TouchMode.MOVE
                        return true
                    }
                }

                // start new selection
                touchMode = TouchMode.CREATE
                selLeft = x
                selTop = y
                selRight = x
                selBottom = y
                hasSelection = true
                invalidate()
                onAreaSelected?.invoke(false)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (pointerCount >= 2) {
                    handlePinch(event)
                    return true
                }

                val x = event.getX(0)
                val y = event.getY(0)
                val dx = x - lastTouchX
                val dy = y - lastTouchY

                when (touchMode) {
                    TouchMode.CREATE -> {
                        selRight = x.coerceIn(0f, width.toFloat())
                        selBottom = y.coerceIn(0f, height.toFloat())
                        invalidate()
                    }
                    TouchMode.DRAG_CORNER -> {
                        val cx = x.coerceIn(0f, width.toFloat())
                        val cy = y.coerceIn(0f, height.toFloat())
                        when (activeCorner) {
                            0 -> { selLeft = cx; selTop = cy }
                            1 -> { selRight = cx; selTop = cy }
                            2 -> { selLeft = cx; selBottom = cy }
                            3 -> { selRight = cx; selBottom = cy }
                        }
                        invalidate()
                    }
                    TouchMode.DRAG_EDGE -> {
                        when (activeEdge) {
                            0 -> selTop = y.coerceIn(0f, height.toFloat())
                            1 -> selBottom = y.coerceIn(0f, height.toFloat())
                            2 -> selLeft = x.coerceIn(0f, width.toFloat())
                            3 -> selRight = x.coerceIn(0f, width.toFloat())
                        }
                        invalidate()
                    }
                    TouchMode.MOVE -> {
                        val w = selRight - selLeft
                        val h = selBottom - selTop
                        var newLeft = selLeft + dx
                        var newTop = selTop + dy
                        // clamp to view bounds
                        if (newLeft < 0) newLeft = 0f
                        if (newTop < 0) newTop = 0f
                        if (newLeft + w > width) newLeft = width - w
                        if (newTop + h > height) newTop = height - h
                        selLeft = newLeft
                        selTop = newTop
                        selRight = newLeft + w
                        selBottom = newTop + h
                        invalidate()
                    }
                    else -> {}
                }

                lastTouchX = x
                lastTouchY = y
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (touchMode == TouchMode.CREATE || touchMode == TouchMode.DRAG_CORNER
                    || touchMode == TouchMode.DRAG_EDGE
                ) {
                    // normalize so selLeft/selTop is top-left
                    val l = minOf(selLeft, selRight)
                    val t = minOf(selTop, selBottom)
                    val r = maxOf(selLeft, selRight)
                    val b = maxOf(selTop, selBottom)
                    selLeft = l; selTop = t; selRight = r; selBottom = b

                    if (selRight - selLeft < 20 || selBottom - selTop < 20) {
                        hasSelection = false
                        onAreaSelected?.invoke(false)
                    } else {
                        onAreaSelected?.invoke(true)
                    }
                }
                touchMode = TouchMode.NONE
                invalidate()
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                if (pointerCount >= 2 && hasSelection) {
                    touchMode = TouchMode.NONE // pinch will take over
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private var pinchLastDist = 0f

    private fun handlePinch(event: MotionEvent) {
        if (event.pointerCount < 2) return

        val x0 = event.getX(0)
        val y0 = event.getY(0)
        val x1 = event.getX(1)
        val y1 = event.getY(1)
        val dist = kotlin.math.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0))

        if (pinchLastDist <= 0f) {
            pinchLastDist = dist
            return
        }

        val scale = dist / pinchLastDist
        pinchLastDist = dist

        val cx = (selLeft + selRight) / 2f
        val cy = (selTop + selBottom) / 2f
        val halfW = (selRight - selLeft) / 2f * scale
        val halfH = (selBottom - selTop) / 2f * scale

        var newLeft = cx - halfW
        var newRight = cx + halfW
        var newTop = cy - halfH
        var newBottom = cy + halfH

        // clamp
        if (newLeft < 0) { newRight -= newLeft; newLeft = 0f }
        if (newTop < 0) { newBottom -= newTop; newTop = 0f }
        if (newRight > width) { newLeft -= (newRight - width); newRight = width.toFloat() }
        if (newBottom > height) { newTop -= (newBottom - height); newBottom = height.toFloat() }
        newLeft = newLeft.coerceIn(0f, width.toFloat())
        newTop = newTop.coerceIn(0f, height.toFloat())

        // min size
        if (newRight - newLeft > 30 && newBottom - newTop > 30) {
            selLeft = newLeft
            selTop = newTop
            selRight = newRight
            selBottom = newBottom
            invalidate()
        }

        lastTouchX = x0
        lastTouchY = y0
    }
}
