package com.stevenfrew.beatprompter.audio.tempo

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Decodes WAV files directly via [WavPcmDecoder] and all other Android-supported audio formats
 * (MP3, M4A/AAC, OGG/Vorbis, FLAC, Opus, etc.) via [MediaExtractor] and [MediaCodec].
 */
object AndroidAudioPcmDecoder : AudioPcmDecoder {
	private const val DEQUEUE_TIMEOUT_US = 10_000L

	override fun decode(
		file: File,
		isCancelled: () -> Boolean,
		onFormat: (sampleRate: Int) -> Unit,
		consumer: PcmChunkConsumer
	) {
		if (WavPcmDecoder.isWavFile(file)) {
			WavPcmDecoder.decode(file, isCancelled, onFormat, consumer)
			return
		}

		val extractor = MediaExtractor()
		var codec: MediaCodec? = null
		try {
			extractor.setDataSource(file.absolutePath)
			val trackIndex = (0 until extractor.trackCount).firstOrNull { index ->
				extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
			} ?: throw IOException("No audio track found in '${file.name}'.")

			extractor.selectTrack(trackIndex)
			val inputFormat = extractor.getTrackFormat(trackIndex)
			val mime = inputFormat.getString(MediaFormat.KEY_MIME)
				?: throw IOException("Missing MIME type in '${file.name}'.")

			var sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
			var channels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
			var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
			var formatNotified = false

			codec = MediaCodec.createDecoderByType(mime).apply {
				configure(inputFormat, null, null, 0)
				start()
			}

			val bufferInfo = MediaCodec.BufferInfo()
			var inputEos = false
			var outputEos = false
			var monoBuf = FloatArray(4096)

			while (!outputEos && !isCancelled()) {
				if (!inputEos) {
					val inputIndex = codec.dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
					if (inputIndex >= 0) {
						val inputBuffer = codec.getInputBuffer(inputIndex)!!
						val sampleSize = extractor.readSampleData(inputBuffer, 0)
						if (sampleSize < 0) {
							codec.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
							inputEos = true
						} else {
							codec.queueInputBuffer(inputIndex, 0, sampleSize, extractor.sampleTime, 0)
							extractor.advance()
						}
					}
				}

				val outputIndex = codec.dequeueOutputBuffer(bufferInfo, DEQUEUE_TIMEOUT_US)
				when {
					outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
						val outFormat = codec.outputFormat
						if (outFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE))
							sampleRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
						if (outFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT))
							channels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
						if (outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING))
							pcmEncoding = outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
						if (!formatNotified) {
							onFormat(sampleRate)
							formatNotified = true
						}
					}

					outputIndex >= 0 -> {
						if (!formatNotified) {
							onFormat(sampleRate)
							formatNotified = true
						}
						val outputBuffer = codec.getOutputBuffer(outputIndex)
						if (outputBuffer != null && bufferInfo.size > 0 && channels > 0) {
							outputBuffer.position(bufferInfo.offset)
							outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
							val slice = outputBuffer.slice().order(ByteOrder.LITTLE_ENDIAN)
							val frames = mixPcmBufferToMono(slice, bufferInfo.size, channels, pcmEncoding) { needed ->
								if (monoBuf.size < needed)
									monoBuf = FloatArray(needed)
								monoBuf
							}
							if (frames > 0)
								consumer.onSamples(monoBuf, frames)
						}
						codec.releaseOutputBuffer(outputIndex, false)
						if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0)
							outputEos = true
					}
				}
			}
		} finally {
			try {
				codec?.stop()
			} catch (_: Exception) {
			}
			try {
				codec?.release()
			} catch (_: Exception) {
			}
			extractor.release()
		}
	}

	private fun mixPcmBufferToMono(
		buffer: ByteBuffer,
		byteCount: Int,
		channels: Int,
		pcmEncoding: Int,
		provideBuffer: (Int) -> FloatArray
	): Int {
		val bytesPerSample = when (pcmEncoding) {
			AudioFormat.ENCODING_PCM_8BIT -> 1
			AudioFormat.ENCODING_PCM_FLOAT -> 4
			else -> 2
		}
		val frameBytes = bytesPerSample * channels
		val frames = byteCount / frameBytes
		if (frames <= 0)
			return 0
		val mono = provideBuffer(frames)
		when (pcmEncoding) {
			AudioFormat.ENCODING_PCM_FLOAT -> {
				val fb = buffer.asFloatBuffer()
				for (frame in 0 until frames) {
					var sum = 0f
					repeat(channels) { sum += fb.get() }
					mono[frame] = sum / channels
				}
			}
			AudioFormat.ENCODING_PCM_8BIT ->
				for (frame in 0 until frames) {
					var sum = 0f
					repeat(channels) { sum += ((buffer.get().toInt() and 0xFF) - 128) / 128f }
					mono[frame] = sum / channels
				}
			else -> {
				val sb = buffer.asShortBuffer()
				for (frame in 0 until frames) {
					var sum = 0f
					repeat(channels) { sum += sb.get() / 32768f }
					mono[frame] = sum / channels
				}
			}
		}
		return frames
	}
}
