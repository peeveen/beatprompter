package com.stevenfrew.beatprompter.cache.parse.tab

sealed class TabTechnique {
	object None : TabTechnique()
	object HammerOn : TabTechnique()
	object PullOff : TabTechnique()
	data class Slide(val targetFret: Int?, val isUp: Boolean) : TabTechnique()
	data class Bend(val targetFret: Int?, val releaseFret: Int?) : TabTechnique()
}
