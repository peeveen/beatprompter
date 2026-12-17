package com.stevenfrew.beatprompter.audio.tempo

import java.io.File

/**
 * Receives chunks of mono PCM samples in the range [-1, 1].
 */
fun interface PcmChunkConsumer {
	fun onSamples(monoSamples: FloatArray, count: Int)
}

/**
 * Decodes an audio file into a stream of mono PCM chunks without buffering the entire track in RAM.
 */
interface AudioPcmDecoder {
	fun decode(
		file: File,
		isCancelled: () -> Boolean = { false },
		onFormat: (sampleRate: Int) -> Unit,
		consumer: PcmChunkConsumer
	)
}
