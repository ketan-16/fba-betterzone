package com.fba.betterzone

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import android.view.animation.PathInterpolator
import kotlin.math.PI
import kotlin.math.sin

private val EASE = PathInterpolator(0.3f, 0f, 0.1f, 1f)

private fun View.animate(ms: Long, step: (Float) -> Unit) = ValueAnimator.ofFloat(0f, 1f).apply {
    duration = ms
    interpolator = EASE
    addUpdateListener { step(it.animatedFraction); invalidate() }
}

/** The big heart rate number, in the color of its zone, with the heart beside it. */
class HeroView(context: Context) : View(context) {
    private var text = "--"
    private var before = "--"
    private var accent = context.zoneColor(0)
    private var stale = false
    private var progress = 1f

    private val digits = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = context.resources.getFont(R.font.digits)
        textSize = context.pxf(122f)
    }
    private val unit = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = face(700)
        textSize = context.pxf(12f)
        textAlign = Paint.Align.CENTER
        color = context.getColor(R.color.text_secondary)
    }
    private val heart = context.getDrawable(R.drawable.ic_heart)!!.mutate()
    private val digitHeight = Rect().also { digits.getTextBounds("0", 0, 1, it) }.height()
    private val beat = animate(380) { progress = it }

    fun show(text: String, accent: Int, stale: Boolean) {
        if (text != this.text) {
            before = this.text
            this.text = text
            if (isLaidOut) beat.start() else progress = 1f
        }
        this.accent = accent
        this.stale = stale
        invalidate()
    }

    override fun onMeasure(width: Int, height: Int) =
        setMeasuredDimension(MeasureSpec.getSize(width), digitHeight + context.px(26))

    override fun onDraw(canvas: Canvas) {
        val gap = context.pxf(8f)
        val heartSize = context.pxf(32f)
        val numberWidth = digits.measureText(text)
        val left = (width - numberWidth - gap - heartSize) / 2
        val baseline = digitHeight + context.pxf(2f)

        digits.color = accent
        val strength = if (stale) 90 else 255
        // Digits that change roll upwards into place.
        val step = digits.measureText("0")
        for (i in text.indices) {
            val new = text[i].toString()
            val old = before.getOrNull(before.length - text.length + i)?.toString()
            val x = left + if (text == "--") i * digits.measureText("-") else i * step
            if (old == new || progress >= 1f) {
                digits.alpha = strength
                canvas.drawText(new, x, baseline, digits)
            } else {
                val travel = digitHeight * 0.45f
                digits.alpha = (strength * progress).toInt()
                canvas.drawText(new, x, baseline + travel * (1 - progress), digits)
                if (old != null && text != "--" && before != "--") {
                    digits.alpha = (strength * (1 - progress) * (1 - progress)).toInt()
                    canvas.drawText(old, x, baseline - travel * progress, digits)
                }
            }
        }

        val scale = 1f + if (text == "--") 0f else 0.16f * sin(PI * progress).toFloat()
        val cx = left + numberWidth + gap + heartSize / 2
        val cy = baseline - heartSize * 0.4f
        val half = (heartSize / 2 * scale).toInt()
        heart.setBounds(cx.toInt() - half, cy.toInt() - half, cx.toInt() + half, cy.toInt() + half)
        heart.setTint(accent)
        heart.draw(canvas)
        canvas.drawText("BPM", cx, baseline + context.pxf(18f), unit)
    }
}

/** Four bars, one per zone. The current one is thicker and in full color. */
class GaugeView(context: Context) : View(context) {
    private var current = 0
    private var progress = 1f
    private val from = FloatArray(5)
    private val level = FloatArray(5)
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val name = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = face(600)
        textSize = context.pxf(11f)
        textAlign = Paint.Align.CENTER
    }
    private val move = animate(280) { progress = it; blend() }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO   // The text above says the same.
    }

    fun show(zone: Int) {
        if (zone == current) return
        level.copyInto(from)
        current = zone
        if (isLaidOut) move.start() else { progress = 1f; blend() }
    }

    private fun blend() {
        for (zone in 1..4) level[zone] = from[zone] + ((if (zone == current) 1f else 0f) - from[zone]) * progress
    }

    override fun onMeasure(width: Int, height: Int) = setMeasuredDimension(MeasureSpec.getSize(width), context.px(30))

    override fun onDraw(canvas: Canvas) {
        val gap = context.pxf(6f)
        val each = (width - 3 * gap) / 4
        for (zone in 1..4) {
            val x = (zone - 1) * (each + gap)
            val height = context.pxf(6f + 4f * level[zone])
            bar.color = context.zoneColor(zone)
            bar.alpha = (255 * (0.22f + 0.78f * level[zone])).toInt()
            canvas.drawRoundRect(x, 0f, x + each, height, height / 2, height / 2, bar)
            name.color = context.getColor(if (zone == current) R.color.text else R.color.text_secondary)
            canvas.drawText("Z$zone", x + each / 2, height + context.pxf(16f), name)
        }
    }
}

/** How much of the session was spent in one zone. */
@SuppressLint("ViewConstructor")
class ShareView(context: Context, zone: Int) : View(context) {
    private var share = 0f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.zoneColor(zone) }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.grid) }

    fun show(share: Float) {
        if (share == this.share) return
        this.share = share
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val radius = height / 2f
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, track)
        if (share > 0) canvas.drawRoundRect(0f, 0f, maxOf(width * share, height.toFloat()), height.toFloat(), radius, radius, fill)
    }
}

/** The switch in Settings: black in light mode, gray in dark mode. */
class SwitchView(context: Context) : View(context) {
    private var position = 0f
    private var from = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val slide = animate(220) { position = from + ((if (on) 1f else 0f) - from) * it }
    var on = false
        private set

    fun show(on: Boolean, animated: Boolean) {
        this.on = on
        from = position
        if (animated) slide.start() else { position = if (on) 1f else 0f; invalidate() }
    }

    override fun onMeasure(width: Int, height: Int) = setMeasuredDimension(context.px(62), context.px(28))

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        paint.color = context.getColor(R.color.switch_off)
        canvas.drawRoundRect(0f, 0f, width.toFloat(), h, h / 2, h / 2, paint)
        paint.color = context.getColor(R.color.switch_on)
        paint.alpha = (255 * position).toInt()
        canvas.drawRoundRect(0f, 0f, width.toFloat(), h, h / 2, h / 2, paint)
        val edge = context.pxf(2f)
        val knob = context.pxf(36f)
        val x = edge + (width - knob - 2 * edge) * position
        paint.color = context.getColor(android.R.color.white)
        canvas.drawRoundRect(x, edge, x + knob, h - edge, h / 2 - edge, h / 2 - edge, paint)
    }
}
