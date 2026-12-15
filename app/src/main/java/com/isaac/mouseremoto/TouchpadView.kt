package com.isaac.mouseremoto

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.max

/**
 * Touchpad:
 *  - 1 dedo: mover el puntero
 *  - toque: clic izquierdo · toque con 2 dedos: clic derecho · 3 dedos: clic central
 *  - 2 dedos arrastrando: scroll
 *  - mantener pulsado (sin mover) y luego arrastrar: arrastrar / seleccionar
 */
class TouchpadView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    interface Listener {
        fun onMove(dx: Float, dy: Float)
        fun onScroll(dy: Float)
        fun onTap(fingers: Int)
        fun onDragStart()
        fun onDragEnd()
    }

    var listener: Listener? = null

    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val handlerMain = Handler(Looper.getMainLooper())
    private var lastX = 0f
    private var lastY = 0f
    private var downTime = 0L
    private var maxFingers = 1
    private var moved = false
    private var totalMove = 0f
    private var dragging = false

    private val longPress = Runnable {
        if (!moved && maxFingers == 1) {
            dragging = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            invalidate()
            listener?.onDragStart()
        }
    }

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1B242A") }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#37474F"); style = Paint.Style.STROKE; strokeWidth = 3f
    }
    private val dragBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFB300"); style = Paint.Style.STROKE; strokeWidth = 6f
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#546E7A"); textAlign = Paint.Align.CENTER
        textSize = 15f * resources.displayMetrics.scaledDensity
    }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        val r = 18f * resources.displayMetrics.density
        rect.set(2f, 2f, width - 2f, height - 2f)
        canvas.drawRoundRect(rect, r, r, bg)
        canvas.drawRoundRect(rect, r, r, if (dragging) dragBorder else border)
        val cx = width / 2f
        val cy = height / 2f
        val lh = text.textSize * 1.5f
        canvas.drawText("TOUCHPAD", cx, cy - lh * 1.5f, text)
        canvas.drawText("1 dedo: mover · toque: clic", cx, cy - lh * 0.3f, text)
        canvas.drawText("2 dedos: scroll · toque 2 dedos: clic derecho", cx, cy + lh * 0.7f, text)
        canvas.drawText("mantén pulsado y arrastra: seleccionar", cx, cy + lh * 1.7f, text)
    }

    private fun centroid(e: MotionEvent, skip: Int = -1): Pair<Float, Float> {
        var sx = 0f
        var sy = 0f
        var n = 0
        for (i in 0 until e.pointerCount) {
            if (i == skip) continue
            sx += e.getX(i); sy += e.getY(i); n++
        }
        return if (n == 0) Pair(lastX, lastY) else Pair(sx / n, sy / n)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = e.x; lastY = e.y
                downTime = e.eventTime
                maxFingers = 1; moved = false; totalMove = 0f
                handlerMain.postDelayed(longPress, 450)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                maxFingers = max(maxFingers, e.pointerCount)
                if (!dragging) handlerMain.removeCallbacks(longPress)
                val (cx, cy) = centroid(e)
                lastX = cx; lastY = cy
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val (cx, cy) = centroid(e, e.actionIndex)
                lastX = cx; lastY = cy
            }
            MotionEvent.ACTION_MOVE -> {
                val (cx, cy) = centroid(e)
                val dx = cx - lastX
                val dy = cy - lastY
                lastX = cx; lastY = cy
                totalMove += abs(dx) + abs(dy)
                if (totalMove > slop && !moved) {
                    moved = true
                    if (!dragging) handlerMain.removeCallbacks(longPress)
                }
                if (e.pointerCount >= 2) {
                    listener?.onScroll(dy)
                } else if (maxFingers == 1) {
                    listener?.onMove(dx, dy)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                handlerMain.removeCallbacks(longPress)
                if (dragging) {
                    dragging = false
                    invalidate()
                    listener?.onDragEnd()
                } else if (e.actionMasked == MotionEvent.ACTION_UP && !moved && e.eventTime - downTime < 300) {
                    listener?.onTap(maxFingers)
                }
            }
        }
        return true
    }
}
