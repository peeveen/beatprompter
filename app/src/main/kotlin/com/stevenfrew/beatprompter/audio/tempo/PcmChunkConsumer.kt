package com.stevenfrew.beatprompter.audio.tempo

/**
 * Receives chunks of mono PCM samples in the range [-1, 1].
 */
fun interface PcmChunkConsumer {
	fun onSamples(monoSamples: FloatArray, count: Int)
}
