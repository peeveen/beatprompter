package com.stevenfrew.beatprompter.mock

import com.stevenfrew.beatprompter.graphics.bitmaps.BitmapFactory
import com.stevenfrew.beatprompter.graphics.fonts.FontManager
import com.stevenfrew.beatprompter.mock.graphics.MockBitmapFactory
import com.stevenfrew.beatprompter.mock.graphics.MockFontManager
import com.stevenfrew.beatprompter.util.PlatformUtils

class MockPlatformUtils : PlatformUtils {
	override val bitmapFactory: BitmapFactory = MockBitmapFactory()
	override val fontManager: FontManager = MockFontManager()
	override fun parseColor(colorString: String): Int {
		if (colorString.startsWith("#")) {
			val hex = colorString.substring(1)
			return when (hex.length) {
				6 -> (0xFF000000L or hex.toLong(16)).toInt()
				8 -> hex.toLong(16).toInt()
				else -> throw IllegalArgumentException("Unknown color: $colorString")
			}
		}
		return NAMED_COLORS[colorString.lowercase()]
			?: throw IllegalArgumentException("Unknown color: $colorString")
	}

	companion object {
		private val NAMED_COLORS = mapOf(
			"black" to 0xFF000000.toInt(),
			"darkgray" to 0xFF444444.toInt(),
			"darkgrey" to 0xFF444444.toInt(),
			"gray" to 0xFF888888.toInt(),
			"grey" to 0xFF888888.toInt(),
			"lightgray" to 0xFFCCCCCC.toInt(),
			"lightgrey" to 0xFFCCCCCC.toInt(),
			"white" to 0xFFFFFFFF.toInt(),
			"red" to 0xFFFF0000.toInt(),
			"green" to 0xFF00FF00.toInt(),
			"blue" to 0xFF0000FF.toInt(),
			"yellow" to 0xFFFFFF00.toInt(),
			"cyan" to 0xFF00FFFF.toInt(),
			"aqua" to 0xFF00FFFF.toInt(),
			"magenta" to 0xFFFF00FF.toInt(),
			"fuchsia" to 0xFFFF00FF.toInt(),
			"purple" to 0xFF800080.toInt(),
			"maroon" to 0xFF800000.toInt(),
			"navy" to 0xFF000080.toInt(),
			"olive" to 0xFF808000.toInt(),
			"silver" to 0xFFC0C0C0.toInt(),
			"teal" to 0xFF008080.toInt(),
			"lime" to 0xFF00FF00.toInt()
		)
	}
}
