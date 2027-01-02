package com.stevenfrew.beatprompter.drums

/**
 * Controls how an unspecified drum fill selects among multiple fills associated with the active pattern:
 * [Cycle] advances sequentially; [Random] picks randomly.
 */
enum class DrumFillBehavior {
	Cycle, Random
}
