package com.stevenfrew.beatprompter.drums.audio

/**
 * Decoded mono float PCM sample buffer and precomputed stereo panning gains ([gainLeft],
 * [gainRight]) and integer [chokeGroupId] for a single kit piece ready for real-time mixing.
 */
class LoadedDrumPiece(
	val name: String,
	val samples: FloatArray,
	val gainLeft: Float,
	val gainRight: Float,
	val chokeGroupId: Int
)
