package com.stevenfrew.beatprompter.drums

import com.stevenfrew.beatprompter.util.normalize

/**
 * A named collection of [DrumKitPiece] definitions keyed by normalized piece name.
 */
data class DrumKit(
	val name: String,
	val pieces: Map<String, DrumKitPiece>,
	val lineNumber: Int = 1
) {
	val normalizedName: String = name.normalize()

	fun getPiece(name: String): DrumKitPiece? = pieces[name.normalize()]
}
