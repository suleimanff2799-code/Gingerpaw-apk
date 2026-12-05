package app.gingerpaws

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

/** Draws the cat (crossfaded poses + procedural squash/rotation) and turns raw touches into gestures. */
class CatView(
    ctx: Context,
    private val sprites: Sprites,
    private val brain: CatBrain,
    private val cb: Callbacks,
) : View(ctx) {

    interface Callbacks {
        fun onTap(part: Int)          // 0 head, 1 body, 2 paws
        fun onDoubleTap()
        fun onExcited()
        fun onLongPress()
        fun onDragStart()
        fun onDragBy(dx: Float, dy: Float)
        fun onDragEnd()
        fun onFling(sign: Int)
    }

    var scale = 1f
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val heartPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE8556A.toInt(); textAlign = Paint.Align.CENTER }
    private val dst = RectF()
    private val groundY get() = height * 0.97f

    override fun onDraw(c: Canvas) {
        if (brain.fade < 1f) drawPose(c, brain.prev, 255)
        drawPose(c, brain.pose, (brain.fade * 255).toInt().coerceIn(0, 255))
        val now = SystemClock.uptimeMillis()
        if (brain.heartsUntil > now) {
            val p = 1f - (brain.heartsUntil - now) / 2000f
            heartPaint.textSize = width * 0.11f
            heartPaint.alpha = ((1f - p) * 255).toInt().coerceIn(0, 255)
            for (i in 0..2) {
                val hx = width / 2f + (i - 1) * width * 0.16f + sin((p * 6f + i)) * width * 0.02f
                val hy = height * 0.28f - p * height * 0.22f - (i % 2) * height * 0.05f
                c.drawText("♥", hx, hy, heartPaint)
            }
        }
    }

    private fun drawPose(c: Canvas, p: Pose, alpha: Int) {
        val b = sprites.get(p)
        val w = b.width * scale; val h = b.height * scale
        paint.alpha = alpha
        c.save()
        c.translate(width / 2f, groundY)
        c.rotate(brain.rot)
        val flip = if (p.faceRight) brain.dir < 0 else brain.mirror
        c.scale(brain.scaleX * (if (flip) -1f else 1f), brain.scaleY)
        c.translate(0f, brain.bob)
        dst.set(-w / 2f, -h, w / 2f, 0f)
        c.drawBitmap(b, null, dst, paint)
        c.restore()
    }

    /** -1 if outside the sprite, else 0 head / 1 body / 2 paws. */
    private fun hitPart(x: Float, y: Float): Int {
        val b = sprites.get(brain.pose)
        val w = b.width * scale; val h = b.height * scale
        val l = width / 2f - w / 2f; val t = groundY - h
        val m = 8f * resources.displayMetrics.density
        if (x < l - m || x > l + w + m || y < t - m || y > groundY + m) return -1
        val f = (y - t) / h
        return if (f < 0.38f) 0 else if (f < 0.78f) 1 else 2
    }

    private var part = -1
    private var downX = 0f; private var downY = 0f; private var lastX = 0f; private var lastY = 0f
    private var dragging = false; private var longFired = false
    private var vt: VelocityTracker? = null
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop * 1.5f
    private val taps = ArrayDeque<Long>()
    private val longRunnable = Runnable { if (!dragging) { longFired = true; cb.onLongPress() } }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                part = hitPart(e.x, e.y)
                if (part < 0) return false
                downX = e.rawX; downY = e.rawY; lastX = downX; lastY = downY
                dragging = false; longFired = false
                vt?.recycle(); vt = VelocityTracker.obtain().also { it.addMovement(e) }
                postDelayed(longRunnable, ViewConfiguration.getLongPressTimeout().toLong())
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                vt?.addMovement(e)
                if (!dragging && !longFired && hypot(e.rawX - downX, e.rawY - downY) > slop) {
                    dragging = true; removeCallbacks(longRunnable); cb.onDragStart()
                }
                if (dragging) {
                    cb.onDragBy(e.rawX - lastX, e.rawY - lastY)
                    lastX = e.rawX; lastY = e.rawY
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longRunnable)
                val v = vt
                if (dragging) {
                    v?.computeCurrentVelocity(1000)
                    val vx = v?.xVelocity ?: 0f; val vy = v?.yVelocity ?: 0f
                    if (abs(vx) > 2200f && abs(vx) > abs(vy)) cb.onFling(if (vx > 0) 1 else -1) else cb.onDragEnd()
                } else if (!longFired && e.actionMasked == MotionEvent.ACTION_UP) {
                    registerTap(part)
                }
                v?.recycle(); vt = null; dragging = false
            }
        }
        return true
    }

    private fun registerTap(part: Int) {
        val now = SystemClock.uptimeMillis()
        val prevTap = taps.lastOrNull() ?: 0L
        taps.addLast(now)
        while (taps.isNotEmpty() && now - taps.first() > 2500) taps.removeFirst()
        when {
            taps.size >= 4 -> { taps.clear(); cb.onExcited() }
            now - prevTap < 320 -> cb.onDoubleTap()
            else -> cb.onTap(part)
        }
    }
}
