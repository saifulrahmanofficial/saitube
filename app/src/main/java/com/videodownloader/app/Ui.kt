package com.videodownloader.app

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.videodownloader.app.Prefs.nightMode

/** Programmatic UI helpers: one warm-yellow accent, light + night themes. */
object Ui {
    const val ACCENT = 0xFFFFC926.toInt()
    private const val ACCENT_DARK_TEXT = 0xFF1A1A1A.toInt()

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun bg(context: Context): Int =
        if (context.nightMode) 0xFF121212.toInt() else 0xFFFBFBF8.toInt()

    fun cardBg(context: Context): Int =
        if (context.nightMode) 0xFF1E1E1E.toInt() else Color.WHITE

    fun textColor(context: Context): Int =
        if (context.nightMode) 0xFFF2F2F2.toInt() else 0xFF1A1A1A.toInt()

    fun subtextColor(context: Context): Int =
        if (context.nightMode) 0xFFAAAAAA.toInt() else 0xFF777777.toInt()

    fun iconTint(context: Context): Int =
        if (context.nightMode) 0xFFE8E8E8.toInt() else 0xFF333333.toInt()

    fun dividerColor(context: Context): Int =
        if (context.nightMode) 0xFF2C2C2C.toInt() else 0xFFE9E9E4.toInt()

    fun roundedRect(context: Context, fill: Int, radiusDp: Int, stroke: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp).toFloat()
            setColor(fill)
            if (stroke != 0) setStroke(dp(context, 1), stroke)
        }

    fun card(context: Context, radiusDp: Int = 16): GradientDrawable =
        roundedRect(context, cardBg(context), radiusDp, dividerColor(context))

    fun rippleCard(context: Context, radiusDp: Int = 16): RippleDrawable =
        RippleDrawable(
            ColorStateList.valueOf(0x22000000),
            card(context, radiusDp),
            null
        )

    fun applyStatusBar(activity: Activity) {
        val night = activity.nightMode
        activity.window.statusBarColor = bg(activity)
        activity.window.navigationBarColor =
            if (night) 0xFF1A1A1A.toInt() else Color.WHITE
        val flags = activity.window.decorView.systemUiVisibility
        activity.window.decorView.systemUiVisibility =
            if (night) flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
            else flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
    }

    fun text(
        context: Context, value: String, sizeSp: Float = 15f,
        bold: Boolean = false, color: Int = textColor(context),
        maxLines: Int = Int.MAX_VALUE
    ): TextView = TextView(context).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        if (maxLines != Int.MAX_VALUE) {
            this.maxLines = maxLines
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
    }

    fun icon(context: Context, resId: Int, sizeDp: Int = 24, tint: Int = iconTint(context)): ImageView =
        ImageView(context).apply {
            setImageResource(resId)
            setColorFilter(tint)
            layoutParams = LinearLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

    /** Solid yellow primary button with black text — the app accent. */
    fun accentButton(context: Context, label: String, onClick: () -> Unit): Button =
        Button(context).apply {
            text = label
            isAllCaps = false
            setTextColor(ACCENT_DARK_TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            background = roundedRect(context, ACCENT, 14)
            setOnClickListener { onClick() }
        }

    fun ghostButton(context: Context, label: String, onClick: () -> Unit): Button =
        Button(context).apply {
            text = label
            isAllCaps = false
            setTextColor(textColor(context))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            background = roundedRect(context, cardBg(context), 14, dividerColor(context))
            setOnClickListener { onClick() }
        }

    fun vertical(context: Context): LinearLayout =
        LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    fun horizontal(context: Context): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

    fun pad(view: View, context: Context, l: Int, t: Int, r: Int, b: Int) {
        view.setPadding(dp(context, l), dp(context, t), dp(context, r), dp(context, b))
    }

    fun toast(context: Context, message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun sectionTitle(context: Context, value: String): TextView =
        text(context, value, 17f, bold = true).apply {
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = dp(context, 18)
            lp.bottomMargin = dp(context, 8)
            layoutParams = lp
        }
}
