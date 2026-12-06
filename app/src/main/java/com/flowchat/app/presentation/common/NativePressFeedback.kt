package com.flowchat.app.presentation.common

import android.R.attr.state_enabled
import android.R.attr.state_focused
import android.R.attr.state_hovered
import android.R.attr.state_pressed
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.widget.TextView
import androidx.core.graphics.ColorUtils

internal fun TextView.dimTextOnPress() {
    val original = textColors
    val normal = original.getColorForState(intArrayOf(state_enabled), original.defaultColor)
    val disabled = original.getColorForState(intArrayOf(-state_enabled), original.defaultColor)
    val focused = original.getColorForState(intArrayOf(state_enabled, state_focused), normal)
    setTextColor(ColorStateList(
        arrayOf(intArrayOf(state_enabled, state_pressed), intArrayOf(-state_enabled), intArrayOf(state_focused), intArrayOf()),
        intArrayOf(ColorUtils.setAlphaComponent(normal, Color.alpha(normal) * 3 / 5), disabled, focused, normal)
    ))
}

internal fun Context.roundedActionShape(color: Int) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = 12f * resources.displayMetrics.density
}

internal fun Context.roundedActionRipple(color: Int, content: Drawable? = null, showPress: Boolean = true): RippleDrawable {
    val highlight = ColorUtils.setAlphaComponent(color, 0x22)
    val focus = ColorUtils.setAlphaComponent(color, 0x55)
    val rippleColors = ColorStateList(
        arrayOf(intArrayOf(-state_enabled), intArrayOf(state_pressed), intArrayOf(state_focused), intArrayOf(state_hovered), intArrayOf()),
        intArrayOf(Color.TRANSPARENT, if (showPress) highlight else Color.TRANSPARENT, focus, highlight, Color.TRANSPARENT)
    )
    return RippleDrawable(rippleColors, content, roundedActionShape(Color.WHITE))
}

internal fun View.setActionBackground(drawable: Drawable) {
    val start = paddingStart
    val top = paddingTop
    val end = paddingEnd
    val bottom = paddingBottom
    minimumWidth = maxOf(minimumWidth, background?.minimumWidth ?: 0)
    minimumHeight = maxOf(minimumHeight, background?.minimumHeight ?: 0)
    background = drawable
    setPaddingRelative(start, top, end, bottom)
}
