package com.stevenfrew.beatprompter.drums.audio

/**
 * In-memory, playback-ready drum kit holding decoded [LoadedDrumPiece] arrays at [sampleRate]
 * and fast normalized-name lookup into [pieces].
 */
class LoadedDrumKit(
	val sampleRate: Int,
	val pieceIndexByName: Map<String, Int>,
	val pieces: Array<LoadedDrumPiece>
) {
	/** Returns the index into [pieces] for [normalizedPieceName], or `-1` if not found. */
	fun pieceIndex(normalizedPieceName: String): Int = pieceIndexByName[normalizedPieceName] ?: -1
}
