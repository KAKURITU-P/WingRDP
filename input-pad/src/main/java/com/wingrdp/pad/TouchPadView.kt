package com.wingrdp.pad

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import kotlin.math.exp
import kotlin.math.hypot

/**
 * Trackpad with a right-edge scroll strip and bottom click buttons.
 * Top area: move cursor, tap = left click, long-press = left button hold/drag.
 * Bottom strip: left/right click buttons (press and hold supported).
 * Two-finger tap = right click, two-finger drag = scroll.
 */
class TouchPadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    interface Listener {
        fun onMove(dx: Int, dy: Int)
        fun onTap(btn: String)
        fun onButton(btn: String, down: Boolean)
        fun onScroll(dx: Int, dy: Int)
    }

    private enum class Gesture {
        IDLE,
        MOVE,
        SCROLL,
        TWO_FINGER_SCROLL,
        BUTTON_LEFT,
        BUTTON_RIGHT,
    }

    var listener: Listener? = null
    var sensitivity = 1.8f
    var scrollFactor = 1.5f
    var naturalScroll = false
    var scrollInertia = false

    private val handler = Handler(Looper.getMainLooper())
    private var gesture = Gesture.IDLE
    private var activePointerId = NO_POINTER
    private var movePointerId = NO_POINTER
    private var scrollPointerA = NO_POINTER
    private var scrollPointerB = NO_POINTER
    private var longPressFired = false
    private var suppressTap = false
    private var leftButtonHeld = false

    private var lastX = 0f
    private var lastY = 0f
    private var lastA_X = 0f
    private var lastA_Y = 0f
    private var lastB_X = 0f
    private var lastB_Y = 0f
    private var downTime = 0L
    private var totalDist = 0f
    private var scrollRemainderX = 0f
    private var scrollRemainderY = 0f
    private var twoFingerScrollSent = false
    private var scrollVelocityX = 0f
    private var scrollVelocityY = 0f
    private var lastScrollEventTime = 0L
    private var flingVelocityX = 0f
    private var flingVelocityY = 0f
    private var flingRemainderX = 0f
    private var flingRemainderY = 0f
    private var lastFlingTimeMs = 0L
    private var flinging = false

    private val buttonStripHeightPx = 48f * resources.displayMetrics.density

    private val longPressRunnable = Runnable {
        if (gesture == Gesture.MOVE && activePointerId != NO_POINTER &&
            totalDist < TAP_MAX_DIST
        ) {
            longPressFired = true
            leftButtonHeld = true
            suppressTap = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            listener?.onButton("left", true)
        }
    }

    private val flingRunnable = object : Runnable {
        override fun run() {
            if (!flinging) return
            val now = SystemClock.uptimeMillis()
            val dtMs = (now - lastFlingTimeMs).coerceIn(1L, 100L)
            lastFlingTimeMs = now
            val dt = dtMs / 1000f

            val scaledX = flingVelocityX * dt + flingRemainderX
            val scaledY = flingVelocityY * dt + flingRemainderY
            val scrollX = scaledX.toInt()
            val scrollY = scaledY.toInt()
            flingRemainderX = scaledX - scrollX
            flingRemainderY = scaledY - scrollY
            if (scrollX != 0 || scrollY != 0) listener?.onScroll(scrollX, scrollY)

            val friction = exp(-FLING_FRICTION_PER_SEC * dt.toDouble()).toFloat()
            flingVelocityX *= friction
            flingVelocityY *= friction
            if (hypot(flingVelocityX, flingVelocityY) >= FLING_MIN_VELOCITY) {
                handler.postDelayed(this, FLING_FRAME_MS)
            } else {
                flinging = false
                flingVelocityX = 0f
                flingVelocityY = 0f
                flingRemainderX = 0f
                flingRemainderY = 0f
            }
        }
    }

    private val bgPaint = Paint().apply {
        color = ContextCompat.getColor(context, R.color.touch_bg)
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.touch_lane)
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.touch_lane_alt)
        strokeWidth = 3f
    }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.key_pressed)
        textAlign = Paint.Align.CENTER
    }
    private val scrollPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.touch_handle)
        textAlign = Paint.Align.CENTER
    }
    private val scrollAreaPaint = Paint().apply {
        color = ContextCompat.getColor(context, R.color.touch_scroll)
    }
    private val buttonPaint = Paint().apply {
        color = ContextCompat.getColor(context, R.color.key)
    }
    private val buttonPressedPaint = Paint().apply {
        color = ContextCompat.getColor(context, R.color.key_pressed)
    }
    private val trackpadLabel = resources.getString(R.string.trackpad_area_label)
    private val scrollLabel = resources.getString(R.string.trackpad_scroll)

    private fun moveAreaBottom(): Float = (height - buttonStripHeightPx).coerceAtLeast(0f)

    private fun scrollLeft(): Float = width * (1f - SCROLL_STRIP_RATIO)

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        val bottom = moveAreaBottom()
        val sLeft = scrollLeft()
        val buttonRight = sLeft

        // Scroll strip (full height)
        canvas.drawRect(sLeft, 0f, width.toFloat(), height.toFloat(), scrollAreaPaint)
        canvas.drawLine(sLeft, 0f, sLeft, height.toFloat(), dividerPaint)

        // Bottom button strip (left of scroll strip)
        canvas.drawRect(0f, bottom, buttonRight, height.toFloat(), buttonPaint)
        canvas.drawLine(0f, bottom, buttonRight, bottom, dividerPaint)
        val midX = buttonRight / 2f
        canvas.drawLine(midX, bottom, midX, height.toFloat(), dividerPaint)

        val leftPressed = gesture == Gesture.BUTTON_LEFT
        val rightPressed = gesture == Gesture.BUTTON_RIGHT
        if (leftPressed) canvas.drawRect(0f, bottom, midX, height.toFloat(), buttonPressedPaint)
        if (rightPressed) canvas.drawRect(midX, bottom, buttonRight, height.toFloat(), buttonPressedPaint)

        // Move area guide
        val moveCenterX = sLeft / 2f
        val radius = width / 4f
        val moveCenterY = (bottom - radius - 16f * resources.displayMetrics.density)
            .coerceAtLeast(radius)
        if (radius > 0f) canvas.drawCircle(moveCenterX, moveCenterY, radius, ringPaint)

        guidePaint.textSize = 30f
        canvas.drawText(trackpadLabel, moveCenterX, centeredBaseline(moveCenterY, guidePaint), guidePaint)

        scrollPaint.textSize = minOf(22f, (width - sLeft) * 0.17f)
        canvas.drawText(scrollLabel, (sLeft + width) / 2f,
            centeredBaseline(height / 2f, scrollPaint), scrollPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> handleDown(event)
            MotionEvent.ACTION_POINTER_DOWN -> handlePointerDown(event)
            MotionEvent.ACTION_MOVE -> handleMove(event)
            MotionEvent.ACTION_POINTER_UP -> handlePointerUp(event)
            MotionEvent.ACTION_UP -> finishGesture(event, cancelled = false)
            MotionEvent.ACTION_CANCEL -> finishGesture(event, cancelled = true)
        }
        return true
    }

    private fun handleDown(event: MotionEvent) {
        stopScrollFling()
        handler.removeCallbacks(longPressRunnable)
        resetGestureState()

        val id = event.getPointerId(event.actionIndex)
        val x = event.getX(event.actionIndex)
        val y = event.getY(event.actionIndex)
        activePointerId = id
        downTime = event.eventTime
        lastX = x
        lastY = y
        totalDist = 0f

        val inViewY = y >= 0f && y < height.toFloat()
        if (inViewY && y >= moveAreaBottom()) {
            if (isScrollZone(x)) {
                gesture = Gesture.SCROLL
            } else if (x < scrollLeft() / 2f) {
                gesture = Gesture.BUTTON_LEFT
                listener?.onButton("left", true)
                invalidate()
            } else {
                gesture = Gesture.BUTTON_RIGHT
                listener?.onButton("right", true)
                invalidate()
            }
        } else if (inViewY && isScrollZone(x)) {
            gesture = Gesture.SCROLL
        } else {
            gesture = Gesture.MOVE
            if (inViewY) handler.postDelayed(longPressRunnable, LONG_PRESS_TIME)
        }
    }

    private fun handlePointerDown(event: MotionEvent) {
        val newId = event.getPointerId(event.actionIndex)
        val x = event.getX(event.actionIndex)
        val y = event.getY(event.actionIndex)
        when (gesture) {
            Gesture.MOVE, Gesture.SCROLL -> {
                handler.removeCallbacks(longPressRunnable)
                if (leftButtonHeld) {
                    // Keep left button held; ignore extra finger for simplicity.
                    return
                }
                val firstId = activePointerId
                val firstIndex = event.findPointerIndex(firstId)
                if (firstIndex < 0) return

                gesture = Gesture.TWO_FINGER_SCROLL
                scrollPointerA = firstId
                scrollPointerB = newId
                lastA_X = event.getX(firstIndex)
                lastA_Y = event.getY(firstIndex)
                lastB_X = event.getX(event.actionIndex)
                lastB_Y = event.getY(event.actionIndex)
                scrollRemainderX = 0f
                scrollRemainderY = 0f
                twoFingerScrollSent = false
                resetScrollVelocity(event.eventTime)
                totalDist = 0f
                downTime = event.eventTime
                activePointerId = NO_POINTER
            }
            Gesture.BUTTON_LEFT, Gesture.BUTTON_RIGHT -> {
                if (movePointerId == NO_POINTER && y < moveAreaBottom() && !isScrollZone(x)) {
                    movePointerId = newId
                    setLastPosition(event, newId)
                }
            }
            Gesture.TWO_FINGER_SCROLL, Gesture.IDLE -> Unit
        }
    }

    private fun handleMove(event: MotionEvent) {
        when (gesture) {
            Gesture.MOVE -> moveActivePointer(event)
            Gesture.SCROLL -> scrollActivePointer(event)
            Gesture.TWO_FINGER_SCROLL -> scrollWithTwoPointers(event)
            Gesture.BUTTON_LEFT, Gesture.BUTTON_RIGHT -> moveHeldButtonPointer(event)
            Gesture.IDLE -> Unit
        }
    }

    private fun moveHeldButtonPointer(event: MotionEvent) {
        if (movePointerId == NO_POINTER) return
        val index = event.findPointerIndex(movePointerId)
        if (index < 0) return
        val x = event.getX(index)
        val y = event.getY(index)
        emitMove(x - lastX, y - lastY)
        lastX = x
        lastY = y
    }

    private fun moveActivePointer(event: MotionEvent) {
        val index = event.findPointerIndex(activePointerId)
        if (index < 0) return
        val x = event.getX(index)
        val y = event.getY(index)
        val dx = x - lastX
        val dy = y - lastY
        totalDist += hypot(dx, dy)
        if (totalDist >= TAP_MAX_DIST && !leftButtonHeld) {
            handler.removeCallbacks(longPressRunnable)
        }
        emitMove(dx, dy)
        lastX = x
        lastY = y
    }

    private fun scrollActivePointer(event: MotionEvent) {
        val index = event.findPointerIndex(activePointerId)
        if (index < 0) return
        val x = event.getX(index)
        val y = event.getY(index)
        val direction = if (naturalScroll) -1f else 1f
        val rawDy = (y - lastY) * scrollFactor * direction
        val scaledY = rawDy + scrollRemainderY
        val scrollY = scaledY.toInt()
        scrollRemainderY = scaledY - scrollY
        recordScrollVelocity(0f, rawDy, event.eventTime)
        if (scrollY != 0) listener?.onScroll(0, scrollY)
        lastX = x
        lastY = y
    }

    private fun scrollWithTwoPointers(event: MotionEvent) {
        val indexA = event.findPointerIndex(scrollPointerA)
        val indexB = event.findPointerIndex(scrollPointerB)
        if (indexA < 0 || indexB < 0) return
        val ax = event.getX(indexA)
        val ay = event.getY(indexA)
        val bx = event.getX(indexB)
        val by = event.getY(indexB)
        val midDx = (ax + bx - lastA_X - lastB_X) / 2f
        val midDy = (ay + by - lastA_Y - lastB_Y) / 2f
        totalDist += hypot(midDx, midDy)

        val direction = if (naturalScroll) -1f else 1f
        val rawDx = midDx * scrollFactor * direction
        val rawDy = midDy * scrollFactor * direction
        val scaledX = rawDx + scrollRemainderX
        val scaledY = rawDy + scrollRemainderY
        val scrollX = scaledX.toInt()
        val scrollY = scaledY.toInt()
        scrollRemainderX = scaledX - scrollX
        scrollRemainderY = scaledY - scrollY
        recordScrollVelocity(rawDx, rawDy, event.eventTime)
        if (scrollX != 0 || scrollY != 0) {
            twoFingerScrollSent = true
            listener?.onScroll(scrollX, scrollY)
        }

        lastA_X = ax
        lastA_Y = ay
        lastB_X = bx
        lastB_Y = by
    }

    private fun handlePointerUp(event: MotionEvent) {
        val liftedId = event.getPointerId(event.actionIndex)
        when (gesture) {
            Gesture.TWO_FINGER_SCROLL -> handleTwoFingerPointerUp(event, liftedId)
            Gesture.MOVE, Gesture.SCROLL -> {
                if (liftedId == activePointerId) {
                    val remainingId = remainingPointerId(event, liftedId)
                    if (remainingId == NO_POINTER) {
                        if (leftButtonHeld) {
                            listener?.onButton("left", false)
                            leftButtonHeld = false
                        }
                        gesture = Gesture.IDLE
                        activePointerId = NO_POINTER
                    } else {
                        activePointerId = remainingId
                        setLastPosition(event, remainingId)
                        suppressTap = true
                    }
                }
            }
            Gesture.BUTTON_LEFT, Gesture.BUTTON_RIGHT -> {
                if (liftedId == movePointerId) movePointerId = NO_POINTER
            }
            Gesture.IDLE -> Unit
        }
    }

    private fun handleTwoFingerPointerUp(event: MotionEvent, liftedId: Int) {
        if (event.pointerCount == 2) {
            if (!twoFingerScrollSent && totalDist < TAP_MAX_DIST && event.eventTime - downTime < TAP_MAX_TIME) {
                listener?.onTap("right")
            }
            val remainingId = remainingPointerId(event, liftedId)
            scrollPointerA = NO_POINTER
            scrollPointerB = NO_POINTER
            if (remainingId == NO_POINTER) {
                gesture = Gesture.IDLE
                return
            }
            activePointerId = remainingId
            setLastPosition(event, remainingId)
            val inButtonStrip = lastY >= moveAreaBottom()
            gesture = when {
                inButtonStrip && isScrollZone(lastX) -> Gesture.SCROLL
                inButtonStrip && lastX < scrollLeft() / 2f -> {
                    listener?.onButton("left", true)
                    Gesture.BUTTON_LEFT
                }
                inButtonStrip -> {
                    listener?.onButton("right", true)
                    Gesture.BUTTON_RIGHT
                }
                isScrollZone(lastX) -> Gesture.SCROLL
                else -> Gesture.MOVE
            }
            if (gesture == Gesture.BUTTON_LEFT || gesture == Gesture.BUTTON_RIGHT) invalidate()
            downTime = event.eventTime
            totalDist = 0f
            suppressTap = true
            return
        }

        if (liftedId == scrollPointerA || liftedId == scrollPointerB) {
            val previousId = if (liftedId == scrollPointerA) scrollPointerB else scrollPointerA
            val replacement = untrackedPointerId(event, liftedId, previousId)
            if (replacement == NO_POINTER) {
                gesture = Gesture.IDLE
                scrollPointerA = NO_POINTER
                scrollPointerB = NO_POINTER
            } else if (liftedId == scrollPointerA) {
                scrollPointerA = replacement
                setLastScrollPositions(event)
            } else {
                scrollPointerB = replacement
                setLastScrollPositions(event)
            }
        }
    }

    private fun finishGesture(event: MotionEvent, cancelled: Boolean) {
        handler.removeCallbacks(longPressRunnable)
        val wasScrollGesture = gesture == Gesture.SCROLL ||
            gesture == Gesture.TWO_FINGER_SCROLL || twoFingerScrollSent
        val velocityX = scrollVelocityX
        val velocityY = scrollVelocityY
        val recentScroll = lastScrollEventTime != 0L &&
            event.eventTime - lastScrollEventTime <= FLING_RECENT_MS
        when (gesture) {
            Gesture.MOVE -> {
                if (leftButtonHeld) {
                    listener?.onButton("left", false)
                    leftButtonHeld = false
                } else if (!cancelled && !suppressTap && !longPressFired &&
                    totalDist < TAP_MAX_DIST && event.eventTime - downTime < TAP_MAX_TIME
                ) {
                    listener?.onTap("left")
                }
            }
            Gesture.BUTTON_LEFT -> {
                listener?.onButton("left", false)
                invalidate()
            }
            Gesture.BUTTON_RIGHT -> {
                listener?.onButton("right", false)
                invalidate()
            }
            Gesture.SCROLL, Gesture.TWO_FINGER_SCROLL, Gesture.IDLE -> Unit
        }
        resetGestureState()
        if (!cancelled && wasScrollGesture && recentScroll) {
            startScrollFling(velocityX, velocityY)
        }
    }

    private fun remainingPointerId(
        event: MotionEvent,
        excludedId: Int,
        preferredId: Int = NO_POINTER,
    ): Int {
        if (preferredId != NO_POINTER && preferredId != excludedId &&
            event.findPointerIndex(preferredId) >= 0
        ) return preferredId
        for (index in 0 until event.pointerCount) {
            val id = event.getPointerId(index)
            if (id != excludedId) return id
        }
        return NO_POINTER
    }

    private fun untrackedPointerId(
        event: MotionEvent,
        excludedA: Int,
        excludedB: Int,
    ): Int {
        for (index in 0 until event.pointerCount) {
            val id = event.getPointerId(index)
            if (id != excludedA && id != excludedB) return id
        }
        return NO_POINTER
    }

    private fun setLastPosition(event: MotionEvent, pointerId: Int) {
        val index = event.findPointerIndex(pointerId)
        if (index < 0) return
        lastX = event.getX(index)
        lastY = event.getY(index)
    }

    private fun setLastScrollPositions(event: MotionEvent) {
        val indexA = event.findPointerIndex(scrollPointerA)
        val indexB = event.findPointerIndex(scrollPointerB)
        if (indexA < 0 || indexB < 0) return
        lastA_X = event.getX(indexA)
        lastA_Y = event.getY(indexA)
        lastB_X = event.getX(indexB)
        lastB_Y = event.getY(indexB)
    }

    private fun isScrollZone(x: Float): Boolean =
        x >= scrollLeft()

    private fun centeredBaseline(centerY: Float, paint: Paint): Float =
        centerY - (paint.descent() + paint.ascent()) / 2f

    private fun emitMove(dx: Float, dy: Float) {
        listener?.onMove((dx * sensitivity).toInt(), (dy * sensitivity).toInt())
    }

    private fun recordScrollVelocity(dx: Float, dy: Float, eventTime: Long) {
        val dtMs = if (lastScrollEventTime == 0L) {
            16L
        } else {
            (eventTime - lastScrollEventTime).coerceIn(1L, 100L)
        }
        lastScrollEventTime = eventTime
        val dt = dtMs / 1000f
        scrollVelocityX = scrollVelocityX * 0.65f + (dx / dt) * 0.35f
        scrollVelocityY = scrollVelocityY * 0.65f + (dy / dt) * 0.35f
    }

    private fun resetScrollVelocity(eventTime: Long = 0L) {
        scrollVelocityX = 0f
        scrollVelocityY = 0f
        lastScrollEventTime = eventTime
    }

    private fun startScrollFling(velocityX: Float, velocityY: Float) {
        if (!scrollInertia) return
        if (hypot(velocityX, velocityY) < FLING_MIN_VELOCITY) return
        handler.removeCallbacks(flingRunnable)
        flingVelocityX = velocityX
        flingVelocityY = velocityY
        flingRemainderX = 0f
        flingRemainderY = 0f
        lastFlingTimeMs = SystemClock.uptimeMillis()
        flinging = true
        handler.post(flingRunnable)
    }

    fun stopScrollFling() {
        handler.removeCallbacks(flingRunnable)
        flinging = false
        flingVelocityX = 0f
        flingVelocityY = 0f
        flingRemainderX = 0f
        flingRemainderY = 0f
    }

    private fun resetGestureState() {
        gesture = Gesture.IDLE
        activePointerId = NO_POINTER
        movePointerId = NO_POINTER
        scrollPointerA = NO_POINTER
        scrollPointerB = NO_POINTER
        longPressFired = false
        suppressTap = false
        leftButtonHeld = false
        totalDist = 0f
        scrollRemainderX = 0f
        scrollRemainderY = 0f
        twoFingerScrollSent = false
        resetScrollVelocity()
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(longPressRunnable)
        stopScrollFling()
        resetGestureState()
        super.onDetachedFromWindow()
    }

    companion object {
        private const val NO_POINTER = -1
        private const val SCROLL_STRIP_RATIO = 0.16f
        private const val TAP_MAX_DIST = 24f
        private const val TAP_MAX_TIME = 250L
        private const val LONG_PRESS_TIME = 400L
        private const val FLING_MIN_VELOCITY = 80f
        private const val FLING_FRICTION_PER_SEC = 4.0f
        private const val FLING_FRAME_MS = 16L
        private const val FLING_RECENT_MS = 150L
    }
}
