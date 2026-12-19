package com.stevenfrew.beatprompter.audio.tempo

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Streaming RIFF/WAVE decoder supporting 8/16/24/32-bit PCM and 32/64-bit IEEE float
 * (including WAVE_FORMAT_EXTENSIBLE), mixing channels down to mono in fixed-size chunks.
 */
object WavPcmDecoder : AudioPcmDecoder {
	private const val FORMAT_PCM = 1
	private const val FORMAT_IEEE_FLOAT = 3
	private const val FORMAT_EXTENSIBLE = 0xFFFE
	private const val CHUNK_FRAMES = 4096

	fun isWavFile(file: File): Boolean {
		if (!file.exists() || file.length() < 12)
			return false
		val header = ByteArray(12)
		RandomAccessFile(file, "r").use {
			if (it.read(header) < 12)
				return false
		}
		return header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
			header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte() &&
			header[8] == 'W'.code.toByte() && header[9] == 'A'.code.toByte() &&
			header[10] == 'V'.code.toByte() && header[11] == 'E'.code.toByte()
	}

	override fun decode(
		file: File,
		isCancelled: () -> Boolean,
		onFormat: (sampleRate: Int) -> Unit,
		consumer: PcmChunkConsumer
	) {
		RandomAccessFile(file, "r").use { raf ->
			val header = ByteArray(12)
			if (raf.read(header) < 12)
				throw IOException("'${file.name}' is too short to be a WAV file.")
			val riff = String(header, 0, 4, Charsets.US_ASCII)
			val wave = String(header, 8, 4, Charsets.US_ASCII)
			if (riff != "RIFF" || wave != "WAVE")
				throw IOException("'${file.name}' is not a RIFF/WAVE file.")

			var format = 0
			var channels = 0
			var sampleRate = 0
			var bitsPerSample = 0
			var dataOffset = -1L
			var dataSize = 0L

			val chunkHeader = ByteArray(8)
			val chunkBuf = ByteBuffer.wrap(chunkHeader).order(ByteOrder.LITTLE_ENDIAN)
			val fileLength = raf.length()

			while (raf.filePointer + 8 <= fileLength) {
				if (raf.read(chunkHeader) < 8)
					break
				val id = String(chunkHeader, 0, 4, Charsets.US_ASCII)
				val size = chunkBuf.getInt(4).toLong() and 0xFFFFFFFFL
				val payloadStart = raf.filePointer
				val next = payloadStart + size + (size and 1L)

				if (id == "fmt " && size >= 16) {
					val fmtBytes = ByteArray(minOf(size, 40L).toInt())
					raf.readFully(fmtBytes)
					val fmt = ByteBuffer.wrap(fmtBytes).order(ByteOrder.LITTLE_ENDIAN)
					format = fmt.getShort(0).toInt() and 0xFFFF
					channels = fmt.getShort(2).toInt() and 0xFFFF
					sampleRate = fmt.getInt(4)
					bitsPerSample = fmt.getShort(14).toInt() and 0xFFFF
					if (format == FORMAT_EXTENSIBLE && fmtBytes.size >= 26)
						format = fmt.getShort(24).toInt() and 0xFFFF
				} else if (id == "data") {
					dataOffset = payloadStart
					dataSize = minOf(size, fileLength - payloadStart)
				}

				if (next <= payloadStart || next > fileLength)
					break
				raf.seek(next)
			}

			if (dataOffset < 0 || channels < 1 || sampleRate < 1 || bitsPerSample < 8)
				throw IOException("WAV file '${file.name}' is missing valid 'fmt ' or 'data' chunks.")

			val bytesPerSample = bitsPerSample / 8
			val frameBytes = bytesPerSample * channels
			if (!isSupportedFormat(format, bitsPerSample) || frameBytes <= 0)
				throw IOException("Unsupported WAV format $format at $bitsPerSample bits.")

			onFormat(sampleRate)
			raf.seek(dataOffset)

			val rawBuf = ByteArray(CHUNK_FRAMES * frameBytes)
			val bb = ByteBuffer.wrap(rawBuf).order(ByteOrder.LITTLE_ENDIAN)
			val monoBuf = FloatArray(CHUNK_FRAMES)
			var remaining = dataSize

			while (remaining >= frameBytes && !isCancelled()) {
				val toRead = minOf(remaining, rawBuf.size.toLong()).toInt()
				val alignedToRead = (toRead / frameBytes) * frameBytes
				if (alignedToRead <= 0)
					break
				val bytesRead = raf.read(rawBuf, 0, alignedToRead)
				if (bytesRead < frameBytes)
					break
				val framesRead = bytesRead / frameBytes
				for (frame in 0 until framesRead) {
					var sum = 0.0
					val frameOffset = frame * frameBytes
					for (ch in 0 until channels)
						sum += readSample(rawBuf, bb, frameOffset + ch * bytesPerSample, format, bitsPerSample)
					monoBuf[frame] = (sum / channels).toFloat()
				}
				consumer.onSamples(monoBuf, framesRead)
				remaining -= bytesRead
			}
		}
	}

	private fun isSupportedFormat(format: Int, bitsPerSample: Int): Boolean =
		(format == FORMAT_PCM && bitsPerSample in setOf(8, 16, 24, 32)) ||
			(format == FORMAT_IEEE_FLOAT && bitsPerSample in setOf(32, 64))

	private fun readSample(
		data: ByteArray,
		bb: ByteBuffer,
		offset: Int,
		format: Int,
		bitsPerSample: Int
	): Double = when {
		format == FORMAT_IEEE_FLOAT && bitsPerSample == 32 -> bb.getFloat(offset).toDouble()
		format == FORMAT_IEEE_FLOAT && bitsPerSample == 64 -> bb.getDouble(offset)
		format == FORMAT_PCM && bitsPerSample == 8 -> ((data[offset].toInt() and 0xFF) - 128) / 128.0
		format == FORMAT_PCM && bitsPerSample == 16 -> bb.getShort(offset) / 32768.0
		format == FORMAT_PCM && bitsPerSample == 24 -> {
			val raw = (data[offset].toInt() and 0xFF) or
				((data[offset + 1].toInt() and 0xFF) shl 8) or
				((data[offset + 2].toInt() and 0xFF) shl 16)
			((raw shl 8) shr 8) / 8388608.0
		}
		format == FORMAT_PCM && bitsPerSample == 32 -> bb.getInt(offset) / 2147483648.0
		else -> 0.0
	}
}
