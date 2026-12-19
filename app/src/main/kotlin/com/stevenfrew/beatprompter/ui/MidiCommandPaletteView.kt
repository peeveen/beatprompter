package com.stevenfrew.beatprompter.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import com.stevenfrew.beatprompter.cache.MidiCommandPaletteEntry
import com.stevenfrew.beatprompter.cache.MidiCommandPaletteFile
import com.stevenfrew.beatprompter.midi.alias.Alias
import com.stevenfrew.beatprompter.midi.alias.AliasSet

class MidiCommandPaletteView(context: Context) : LinearLayout(context) {
	init {
		orientation = VERTICAL
		layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
		val pad = dp(4)
		setPadding(pad, pad, pad, pad)
	}

	fun bind(
		entry: MidiCommandPaletteEntry,
		aliasSets: List<AliasSet>,
		isLandscape: Boolean,
		onCommandClicked: (Alias) -> Unit,
		onPaletteLongClicked: (MidiCommandPaletteEntry) -> Unit
	) {
		removeAllViews()
		setOnLongClickListener {
			onPaletteLongClicked(entry)
			true
		}
		val buttons = entry.palette.buttons
		val rowSizes = MidiCommandPaletteLayout.computeRowSizes(buttons.size, isLandscape)
		val margin = dp(5)
		val cornerRadius = dp(12).toFloat()
		val buttonPadding = dp(10)

		var buttonIndex = 0
		for (rowSize in rowSizes) {
			val row = LinearLayout(context).apply {
				orientation = HORIZONTAL
				layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
			}
			repeat(rowSize) {
				val buttonDef = buttons[buttonIndex++]
				val resolvedAlias = MidiCommandPaletteFile.resolveAlias(buttonDef.commandName, aliasSets)
				val displayText =
					buttonDef.label ?: resolvedAlias?.commandName ?: resolvedAlias?.name ?: buttonDef.commandName
				val bgColor = buttonDef.color ?: DEFAULT_BUTTON_COLOR
				val isLight = ColorUtils.calculateLuminance(bgColor) > 0.45
				val textColor = if (isLight) DARK_TEXT_COLOR else Color.WHITE
				val rippleColor = if (isLight) DARK_RIPPLE_COLOR else LIGHT_RIPPLE_COLOR
				val strokeColor = if (isLight) DARK_STROKE_COLOR else LIGHT_STROKE_COLOR

				val contentDrawable = GradientDrawable().apply {
					shape = GradientDrawable.RECTANGLE
					this.cornerRadius = cornerRadius
					setColor(bgColor)
					setStroke(dp(1), strokeColor)
				}
				val maskDrawable = GradientDrawable().apply {
					shape = GradientDrawable.RECTANGLE
					this.cornerRadius = cornerRadius
					setColor(Color.WHITE)
				}

				val padView = AppCompatTextView(context).apply {
					text = displayText
					gravity = Gravity.CENTER
					setTextColor(textColor)
					setTypeface(typeface, Typeface.BOLD)
					maxLines = 3
					ellipsize = TextUtils.TruncateAt.END
					setPadding(buttonPadding, buttonPadding, buttonPadding, buttonPadding)
					background = if (resolvedAlias != null)
						RippleDrawable(
							ColorStateList.valueOf(rippleColor),
							contentDrawable,
							maskDrawable
						)
					else
						contentDrawable
					elevation = dp(2).toFloat()
					TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
						this,
						12,
						32,
						2,
						TypedValue.COMPLEX_UNIT_SP
					)
					layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply {
						setMargins(margin, margin, margin, margin)
					}
					if (resolvedAlias != null) {
						isClickable = true
						isFocusable = true
						setOnClickListener { onCommandClicked(resolvedAlias) }
					} else
						alpha = 0.4f
					isLongClickable = true
					setOnLongClickListener {
						onPaletteLongClicked(entry)
						true
					}
				}
				row.addView(padView)
			}
			addView(row)
		}
	}

	private fun dp(value: Int): Int =
		TypedValue.applyDimension(
			TypedValue.COMPLEX_UNIT_DIP,
			value.toFloat(),
			resources.displayMetrics
		).toInt()

	companion object {
		private val DEFAULT_BUTTON_COLOR = Color.rgb(0x37, 0x47, 0x4F)
		private val DARK_TEXT_COLOR = Color.rgb(0x11, 0x11, 0x11)
		private val DARK_RIPPLE_COLOR = Color.argb(0x33, 0x00, 0x00, 0x00)
		private val LIGHT_RIPPLE_COLOR = Color.argb(0x55, 0xFF, 0xFF, 0xFF)
		private val DARK_STROKE_COLOR = Color.argb(0x28, 0x00, 0x00, 0x00)
		private val LIGHT_STROKE_COLOR = Color.argb(0x28, 0xFF, 0xFF, 0xFF)
	}
}
