package com.stevenfrew.beatprompter.audio.tempo

import java.io.File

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
