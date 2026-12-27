package com.fba.betterzone

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.format.DateFormat
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import java.util.Date
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

enum class Period(val title: String, val span: Long, val maxGap: Long, val step: Long, val empty: String) {
    TwoMinutes("Last 2 minutes", 120_000, 10_000, 60_000, "The chart will appear here"),
    Hour("Last hour", 3_600_000, 60_000, 900_000, "The last hour fills in as you train"),
    Day("Last 24 hours", 86_400_000, 900_000, 21_600_000, "History fills in while BetterZone is connected");

    val points: List<Point>
        get() = when (this) {
            TwoMinutes -> HeartRate.recent
            Hour -> HeartRate.hour.points
            Day -> HeartRate.day.points
        }
}

/** Heart rate over time. Swipe sideways, or tap, to change the period. */
class ChartView(context: Context) : View(context) {
    var period = Period.TwoMinutes
        private set
    var onPeriod: () -> Unit = {}

    private var accent = context.zoneColor(0)
    private var now = 0L
    /** Which period is in view. Between whole numbers while swiping. */
    private var page = 0f
    private var settle: ValueAnimator? = null

    private val time = DateFormat.getTimeFormat(context)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val area = Paint(Paint.ANTI_ALIAS_FLAG)
    private var areaColor = 0
    private val grid = Paint().apply { color = context.getColor(R.color.grid); strokeWidth = context.pxf(0.7f) }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val small = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = context.pxf(11f)
        color = context.getColor(R.color.text_secondary)
    }
    private val message = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = context.pxf(15f)
        color = context.getColor(R.color.text_secondary)
    }
    private val path = Path()

    fun show(accent: Int, now: Long) {
        this.accent = accent
        this.now = now
        val bpms = period.points
        contentDescription = "${period.title}. " +
            if (bpms.isEmpty()) period.empty else "Average ${bpms.averageBpm()}, maximum ${bpms.maxOf { it.bpm }}"
        invalidate()
    }

    override fun onMeasure(width: Int, height: Int) = setMeasuredDimension(MeasureSpec.getSize(width), context.px(210))

    private val plotWidth get() = width - context.pxf(36f)
    private val plotHeight get() = height - context.pxf(42f)

    override fun onDraw(canvas: Canvas) {
        val top = maxOf(200, (HeartRate.maxBpm ?: 0) + 10)
        val first = page.toInt()
        for (index in first..minOf(first + 1, Period.entries.lastIndex)) {
            val offset = (index - page) * width
            if (abs(offset) >= width) continue
            canvas.save()
            canvas.clipRect(0f, 0f, width.toFloat(), height.toFloat())
            canvas.translate(offset, 0f)
            drawPeriod(canvas, Period.entries[index], top)
            canvas.restore()
        }
        drawDots(canvas)
    }

    private fun drawPeriod(canvas: Canvas, period: Period, top: Int) {
        val w = plotWidth
        val h = plotHeight
        fun x(at: Long) = w - (now - at).toFloat() / period.span * w
        fun y(bpm: Int) = h - (bpm - LOW).coerceAtLeast(0).toFloat() / (top - LOW) * h

        for (bpm in 60..180 step 40) {
            canvas.drawLine(0f, y(bpm), w, y(bpm), grid)
            canvas.drawText(bpm.toString(), w + context.pxf(6f), y(bpm) + context.pxf(4f), small)
        }
        // Full minutes and hours in the phone's own time zone.
        val zone = TimeZone.getDefault().getOffset(now)
        var tick = (now - period.span + zone) / period.step * period.step - zone
        while (tick <= now) {
            if (tick >= now - period.span) {
                canvas.drawLine(x(tick), 0f, x(tick), h, grid)
                val text = time.format(Date(tick))
                if (x(tick) + small.measureText(text) < width) canvas.drawText(text, x(tick) + context.pxf(4f), h + context.pxf(14f), small)
            }
            tick += period.step
        }

        val points = period.points
        if (points.size < 2) {
            val text = StaticLayout.Builder.obtain(period.empty, 0, period.empty.length, message, w.toInt())
                .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
            canvas.save()
            canvas.translate(0f, (h - text.height) / 2)
            text.draw(canvas)
            canvas.restore()
            return
        }

        canvas.save()
        canvas.clipRect(-context.pxf(2f), 0f, w + context.pxf(2f), h)
        line.color = accent
        line.strokeWidth = context.pxf(if (period == Period.TwoMinutes) 3f else 2f)
        // Breaks the line where data is missing instead of joining the gaps.
        var from = 0
        for (i in 1..points.size) {
            if (i < points.size && points[i].time - points[i - 1].time <= period.maxGap) continue
            smooth(points, from, i - 1, ::x, ::y)
            if (period == Period.TwoMinutes) {
                fillBelow(canvas, x(points[from].time), x(points[i - 1].time), h)
                smooth(points, from, i - 1, ::x, ::y)
            }
            canvas.drawPath(path, line)
            from = i
        }
        canvas.restore()
    }

    /** A Catmull-Rom curve through the points. */
    private inline fun smooth(points: List<Point>, from: Int, to: Int, x: (Long) -> Float, y: (Int) -> Float) {
        path.rewind()
        path.moveTo(x(points[from].time), y(points[from].bpm))
        if (from == to) path.lineTo(x(points[from].time) + 0.1f, y(points[from].bpm))
        for (i in from until to) {
            val a = points[maxOf(i - 1, from)]
            val b = points[i]
            val c = points[i + 1]
            val d = points[minOf(i + 2, to)]
            path.cubicTo(
                x(b.time) + (x(c.time) - x(a.time)) / 6, y(b.bpm) + (y(c.bpm) - y(a.bpm)) / 6,
                x(c.time) - (x(d.time) - x(b.time)) / 6, y(c.bpm) - (y(d.bpm) - y(b.bpm)) / 6,
                x(c.time), y(c.bpm),
            )
        }
    }

    private fun fillBelow(canvas: Canvas, left: Float, right: Float, bottom: Float) {
        if (areaColor != accent) {
            areaColor = accent
            val color = accent and 0xFFFFFF
            area.shader = LinearGradient(0f, 0f, 0f, bottom, color or (0x73 shl 24), color, Shader.TileMode.CLAMP)
        }
        path.lineTo(right, bottom)
        path.lineTo(left, bottom)
        path.close()
        canvas.drawPath(path, area)
    }

    private fun drawDots(canvas: Canvas) {
        val small = context.pxf(6f)
        val wide = context.pxf(10f)
        val count = Period.entries.size
        var x = (width - count * small - wide - (count - 1) * small) / 2
        val bottom = height.toFloat()
        for (i in 0 until count) {
            val near = (1 - abs(page - i)).coerceIn(0f, 1f)
            dot.color = context.getColor(if (near > 0.5f) R.color.text else R.color.text_secondary)
            dot.alpha = (255 * (0.4f + 0.6f * near)).toInt()
            canvas.drawRoundRect(x, bottom - small, x + small + wide * near, bottom, small / 2, small / 2, dot)
            x += small + wide * near + small
        }
    }

    // Swiping

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val flick = ViewConfiguration.get(context).scaledMinimumFlingVelocity * 4
    private var downX = 0f
    private var downY = 0f
    private var downPage = 0f
    private var swiping = false
    private var speed: VelocityTracker? = null

    init {
        setOnClickListener { go((period.ordinal + 1) % Period.entries.size) }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        speed?.addMovement(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                settle?.cancel()
                downX = event.x
                downY = event.y
                downPage = page
                swiping = false
                speed = VelocityTracker.obtain().apply { addMovement(event) }
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                if (!swiping && abs(dx) > slop && abs(dx) > abs(event.y - downY)) {
                    swiping = true
                    downX = event.x
                    parent.requestDisallowInterceptTouchEvent(true)
                } else if (swiping) {
                    page = (downPage - dx / width).coerceIn(0f, Period.entries.lastIndex.toFloat())
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                speed?.computeCurrentVelocity(1000)
                val velocity = speed?.xVelocity ?: 0f
                speed?.recycle()
                speed = null
                if (swiping) {
                    go(if (abs(velocity) > flick) downPage.roundToInt() - (if (velocity > 0) 1 else -1) else page.roundToInt())
                } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                    performClick()
                } else {
                    go(page.roundToInt())
                }
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    private fun go(index: Int) {
        val target = index.coerceIn(0, Period.entries.lastIndex)
        period = Period.entries[target]
        onPeriod()
        settle = ValueAnimator.ofFloat(page, target.toFloat()).apply {
            duration = 260
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { page = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private companion object {
        const val LOW = 40
    }
}

fun List<Point>.averageBpm(): Int = (sumOf { it.bpm }.toDouble() / size).roundToInt()
