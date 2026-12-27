package com.fba.betterzone

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

// Small building blocks for the screens. Sizes are in dp, text sizes in sp.

const val FILL = MATCH_PARENT
const val WRAP = WRAP_CONTENT

fun Context.px(dp: Int): Int = pxf(dp.toFloat()).roundToInt()
fun Context.pxf(dp: Float): Float = dp * resources.displayMetrics.density
private fun Context.size(dp: Int) = if (dp > 0) px(dp) else dp

/** 0 means "no zone yet". */
fun Context.zoneColor(zone: Int): Int = getColor(
    when (zone) {
        1 -> R.color.zone1
        2 -> R.color.zone2
        3 -> R.color.zone3
        4 -> R.color.zone4
        else -> R.color.text_secondary
    }
)

fun face(weight: Int): Typeface = Typeface.create(Typeface.DEFAULT, weight, false)

fun Context.label(text: CharSequence, size: Float, weight: Int = 400, color: Int = R.color.text) = TextView(this).apply {
    this.text = text
    setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
    typeface = face(weight)
    setTextColor(getColor(color))
}

/** Only touches the view when the text is different, which saves a layout pass every second. */
fun TextView.show(value: CharSequence) {
    if (!text.contentEquals(value)) text = value
}

fun Context.round(color: Int, radius: Int) = GradientDrawable().apply {
    setColor(getColor(color))
    cornerRadius = pxf(radius.toFloat())
}

/** Adds the touch ripple. */
fun Context.pressable(shape: Drawable) = RippleDrawable(ColorStateList.valueOf(getColor(R.color.press)), shape, shape.constantState?.newDrawable())

fun Context.column(content: LinearLayout.() -> Unit = {}) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    content()
}

fun Context.row(content: LinearLayout.() -> Unit = {}) = LinearLayout(this).apply {
    gravity = Gravity.CENTER_VERTICAL
    content()
}

fun View.pad(left: Int, top: Int = left, right: Int = left, bottom: Int = top) =
    setPadding(context.px(left), context.px(top), context.px(right), context.px(bottom))

fun <V : View> LinearLayout.add(
    view: V, width: Int = FILL, height: Int = WRAP, weight: Float = 0f,
    left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0, gravity: Int = -1,
): V {
    val params = LinearLayout.LayoutParams(context.size(width), context.size(height), weight)
    params.setMargins(context.px(left), context.px(top), context.px(right), context.px(bottom))
    params.gravity = gravity
    addView(view, params)
    return view
}

fun Context.icon(image: Int, color: Int = R.color.text) = ImageView(this).apply {
    setImageResource(image)
    imageTintList = ColorStateList.valueOf(getColor(color))
}

/** An icon that can be tapped, on a round [background] or on nothing. */
fun Context.iconButton(image: Int, description: String, background: Drawable?, action: () -> Unit) = icon(image).apply {
    contentDescription = description
    this.background = if (background != null) pressable(background)
    else RippleDrawable(ColorStateList.valueOf(getColor(R.color.press)), null, round(R.color.text, 22))
    scaleType = ImageView.ScaleType.CENTER
    setOnClickListener { action() }
    announceAsButton()
}

/** Lets TalkBack call a custom view a button. */
fun View.announceAsButton() {
    accessibilityDelegate = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = Button::class.java.name
        }
    }
}

/** The main button: an icon and a word in a pill. */
class PillButton(context: Context) : LinearLayout(context) {
    private val icon = add(context.icon(R.drawable.ic_radio), 22, 22)
    private val label = add(context.label("", 17f, 600), WRAP, left = 8)
    private var shown: Any? = null

    init {
        gravity = Gravity.CENTER
        isClickable = true
        announceAsButton()
    }

    fun show(text: String, image: Int, prominent: Boolean) {
        if (shown == text to image) return
        shown = text to image
        val color = if (prominent) R.color.text_inverse else R.color.text
        label.text = text
        label.setTextColor(context.getColor(color))
        icon.setImageResource(image)
        icon.imageTintList = ColorStateList.valueOf(context.getColor(color))
        background = context.pressable(context.round(if (prominent) R.color.text else R.color.raised, 28))
    }
}

/** 65 seconds become "1:05". */
fun duration(ms: Long): String {
    val s = maxOf(0, ms / 1000)
    fun two(n: Long) = n.toString().padStart(2, '0')
    return if (s >= 3600) "${s / 3600}:${two(s % 3600 / 60)}:${two(s % 60)}" else "${s / 60}:${two(s % 60)}"
}
