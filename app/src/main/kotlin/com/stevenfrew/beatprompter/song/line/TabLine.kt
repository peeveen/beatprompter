package com.stevenfrew.beatprompter.song.line

import android.graphics.Paint
import com.stevenfrew.beatprompter.cache.parse.tab.Tab
import com.stevenfrew.beatprompter.graphics.DisplaySettings
import com.stevenfrew.beatprompter.graphics.tab.TabRenderer
import com.stevenfrew.beatprompter.song.ScrollingMode

class TabLine internal constructor(
	val tab: Tab,
	lineTime: Long,
	lineDuration: Long,
	scrollMode: ScrollingMode,
	displaySettings: DisplaySettings,
	pixelPosition: Int,
	inChorusSection: Boolean,
	scrollTimes: Pair<Long, Long>
) : Line(
	lineTime,
	lineDuration,
	scrollMode,
	pixelPosition,
	inChorusSection,
	scrollTimes.first,
	scrollTimes.second,
	displaySettings
) {
	private val tabRect = TabRenderer.getTabDimensions(tab, displaySettings.screenSize)

	override val measurements = LineMeasurements(
		1,
		tabRect.width,
		tabRect.height,
		intArrayOf(tabRect.height),
		lineTime,
		lineDuration,
		scrollTimes.first,
		scrollMode
	)

	override fun renderGraphics(paint: Paint) =
		repeat(measurements.lines) { idx ->
			val graphic = graphics[idx]
			val canvas = canvasses[idx].nativeCanvas
			val renderTime = if (tab.mode == com.stevenfrew.beatprompter.cache.parse.tag.song.TabMode.Animated) System.currentTimeMillis() else lineTime
			TabRenderer.renderTab(
				tab,
				canvas,
				paint,
				tabRect.width,
				tabRect.height,
				renderTime
			)
			if (tab.mode == com.stevenfrew.beatprompter.cache.parse.tag.song.TabMode.Static) {
				graphic.lastDrawnLine = this
			} else {
				graphic.lastDrawnLine = null
			}
		}
}
