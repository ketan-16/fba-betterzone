package com.fba.betterzone

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

/** A screen that slides up over the main one, with grouped lists like the ones in Settings. */
abstract class SheetActivity : Activity() {
    /** Everything below the title. */
    protected lateinit var content: LinearLayout
        private set
    protected lateinit var done: TextView
        private set

    abstract val name: String
    abstract val doneText: String
    /** Short sheets leave the main screen visible behind them. */
    open val isTall: Boolean get() = true
    open fun done() = finish()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        title = name
        window.setDecorFitsSystemWindows(false)
        content = column()
        content.pad(16, 4, 16, 24)
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            addView(content)
        }
        done = label(doneText, 17f, 600).apply {
            gravity = Gravity.CENTER
            pad(18, 0)
            background = pressable(round(if (isDark()) R.color.sheet_card else R.color.floating, 22))
            setOnClickListener { done() }
            announceAsButton()
        }
        val header = FrameLayout(this).apply {
            pad(16, 16, 16, 8)
            val heading = label(name, 17f, 600)
            heading.isAccessibilityHeading = true
            addView(heading, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))
            addView(done, FrameLayout.LayoutParams(WRAP, px(44), Gravity.END or Gravity.CENTER_VERTICAL))
        }
        val sheet = column {
            background = GradientDrawable().apply {
                setColor(getColor(R.color.sheet))
                val r = pxf(30f)
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            clipToOutline = true
            isClickable = true
            add(header)
            add(scroll, height = if (isTall) 0 else WRAP, weight = if (isTall) 1f else 0f)
        }
        setContentView(FrameLayout(this).apply {
            addView(sheet, FrameLayout.LayoutParams(FILL, if (isTall) FILL else WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
            if (canLeave) setOnClickListener { finish() }
            setOnApplyWindowInsetsListener { root, insets ->
                val edge = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                val keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom
                root.setPadding(edge.left, edge.top + px(10), edge.right, 0)
                val wide = root.width - edge.left - edge.right > px(MAX_WIDTH)
                sheet.layoutParams.width = if (wide) px(MAX_WIDTH) else FILL
                scroll.setPadding(0, 0, 0, maxOf(edge.bottom, keyboard))
                sheet.requestLayout()
                WindowInsets.CONSUMED
            }
            addOnLayoutChangeListener { root, l, _, r, _, oldL, _, oldR, _ ->
                if (r - l != oldR - oldL) root.post { root.requestApplyInsets() }
            }
        })
        fill()
    }

    /** False when the sheet has to be completed. */
    open val canLeave: Boolean get() = true

    abstract fun fill()

    private fun isDark() = resources.configuration.isNightModeActive

    // Lists

    /** A rounded group of rows, with small text above and below. Returns the text below. */
    protected fun section(header: String?, footer: String?, rows: LinearLayout.() -> Unit): TextView {
        if (header != null) {
            val title = label(header, 16f, 600, R.color.text_secondary)
            title.isAccessibilityHeading = true
            content.add(title, left = 16, top = 20)
        }
        val group = column(rows)
        for (i in group.childCount - 1 downTo 1) {
            val line = View(this).apply { setBackgroundColor(getColor(R.color.line)) }
            val params = LinearLayout.LayoutParams(FILL, maxOf(1, px(1) / 2))
            params.setMargins(px(16), 0, px(16), 0)
            group.addView(line, i, params)
        }
        group.background = round(R.color.sheet_card, 26)
        group.clipToOutline = true
        content.add(group, top = 10)
        val below = label(footer.orEmpty(), 13f, 400, R.color.text_secondary)
        if (footer == null) below.visibility = View.GONE
        content.add(below, left = 16, top = 8, right = 16)
        return below
    }

    private fun touchable(): Drawable =
        RippleDrawable(ColorStateList.valueOf(getColor(R.color.press)), null, ColorDrawable(Color.WHITE))

    private fun LinearLayout.line(text: String, value: View?, color: Int = R.color.text): LinearLayout = add(row {
        minimumHeight = px(52)
        pad(16, 6)
        add(label(text, 17f, 400, color), 0, weight = 1f)
        if (value != null) add(value, WRAP, left = 12)
    })

    protected fun LinearLayout.value(text: String): TextView {
        val value = label("", 17f, 400, R.color.text_secondary)
        line(text, value)
        return value
    }

    protected fun LinearLayout.button(text: String, color: Int = R.color.text, action: (View) -> Unit): View =
        line(text, null, color).apply {
            background = touchable()
            setOnClickListener { action(this) }
            announceAsButton()
        }

    /** A row that opens a menu. */
    protected fun LinearLayout.choice(text: String, value: TextView, action: (View) -> Unit): View {
        value.setCompoundDrawablesRelative(null, null, getDrawable(R.drawable.ic_updown)!!.apply {
            setTint(getColor(R.color.text))
            setBounds(0, 0, px(18), px(18))
        }, null)
        value.compoundDrawablePadding = px(2)
        return line(text, value).apply {
            background = touchable()
            setOnClickListener { action(value) }
            announceAsButton()
        }
    }

    protected fun LinearLayout.toggle(text: String, on: Boolean, action: (Boolean) -> Unit) {
        val switch = SwitchView(context)
        switch.show(on, animated = false)
        line(text, switch).apply {
            background = touchable()
            setOnClickListener {
                switch.show(!switch.on, animated = true)
                action(switch.on)
            }
            accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = Switch::class.java.name
                    info.isCheckable = true
                    @Suppress("DEPRECATION")
                    info.isChecked = switch.on
                }
            }
        }
    }

    private companion object {
        const val MAX_WIDTH = 600
    }
}
