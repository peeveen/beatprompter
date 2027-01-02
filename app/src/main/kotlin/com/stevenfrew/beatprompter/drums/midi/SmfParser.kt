package com.stevenfrew.beatprompter.drums.midi

import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.round

/**
 * Lightweight parser for Standard MIDI Files (`.mid` / `.smf`, Format 0 and Format 1) that extracts
 * tempo-independent drum Note-On events in quarter-note beats along with tempo and bar length.
 */
object SmfParser {
	private const val DRUM_CHANNEL = 9 // 0-based MIDI channel 10
	private const val NOTE_OFF_OVERHANG_TOLERANCE = 0.125
	private const val WHOLE_BEAT_SNAP_TOLERANCE = 0.01
	private const val EPSILON = 1e-4

	/** Returns `true` if [file] begins with the 4-byte `"MThd"` Standard MIDI File header magic. */
	fun hasSmfHeader(file: File): Boolean {
		if (!file.exists() || !file.isFile || file.length() < 14L)
			return false
		return try {
			file.inputStream().use { stream ->
				val magic = ByteArray(4)
				stream.read(magic) == 4 && isChunkType(magic, 0, "MThd")
			}
		} catch (_: Exception) {
			false
		}
	}

	/** Parses a Standard MIDI File from [file]. Throws [IllegalArgumentException] if invalid. */
	fun parse(file: File): SmfData = parse(file.readBytes())

	/** Parses a Standard MIDI File from raw [bytes]. Throws [IllegalArgumentException] if invalid. */
	fun parse(bytes: ByteArray): SmfData {
		if (bytes.size < 14 || !isChunkType(bytes, 0, "MThd"))
			throw IllegalArgumentException("Not a Standard MIDI File (missing MThd header)")

		val reader = ByteReader(bytes)
		reader.skip(4) // "MThd"
		val headerLength = reader.readUInt32()
		if (headerLength < 6L || reader.remaining < headerLength)
			throw IllegalArgumentException("Invalid SMF header length: $headerLength")

		val format = reader.readUInt16()
		val trackCount = reader.readUInt16()
		val division = reader.readUInt16()
		if (headerLength > 6L)
			reader.skip((headerLength - 6L).toInt())

		if (format != 0 && format != 1)
			throw IllegalArgumentException("Unsupported SMF format: $format")
		if ((division and 0x8000) != 0)
			throw IllegalArgumentException("SMPTE time division is not supported")
		val ppqn = division and 0x7FFF
		if (ppqn <= 0)
			throw IllegalArgumentException("Invalid SMF PPQN: $ppqn")

		val allNotes = mutableListOf<SmfNoteEvent>()
		var tempoBpm = 0.0
		var timeSigNum = 4
		var timeSigDen = 4
		var hasTimeSig = false
		var overallMaxEndTick = 0L
		var drumChannelMaxEndTick = 0L
		var parsedTracks = 0

		while (parsedTracks < trackCount && reader.remaining >= 8) {
			val isTrack = isChunkType(bytes, reader.pos, "MTrk")
			reader.skip(4)
			val chunkLength = reader.readUInt32().toInt()
			if (chunkLength < 0 || reader.remaining < chunkLength)
				throw IllegalArgumentException("Truncated SMF chunk")

			val chunkEnd = reader.pos + chunkLength
			if (!isTrack) {
				reader.pos = chunkEnd
				continue
			}
			parsedTracks++

			var absoluteTick = 0L
			var runningStatus = 0
			var trackHasDrumChannelNote = false

			while (reader.pos < chunkEnd) {
				val delta = reader.readVlq(chunkEnd)
				absoluteTick += delta
				if (reader.pos >= chunkEnd)
					break

				val statusOrData = reader.readUInt8()
				when {
					statusOrData == 0xFF -> {
						runningStatus = 0
						if (reader.pos >= chunkEnd)
							break
						val metaType = reader.readUInt8()
						val metaLen = reader.readVlq(chunkEnd).toInt()
						if (metaLen < 0 || reader.pos + metaLen > chunkEnd)
							throw IllegalArgumentException("Truncated SMF meta event")
						val metaStart = reader.pos
						reader.pos += metaLen

						when (metaType) {
							0x2F -> {
								overallMaxEndTick = max(overallMaxEndTick, absoluteTick)
								if (trackHasDrumChannelNote)
									drumChannelMaxEndTick = max(drumChannelMaxEndTick, absoluteTick)
								reader.pos = chunkEnd
							}
							0x51 -> if (metaLen == 3 && tempoBpm == 0.0) {
								val usPerQuarter =
									((bytes[metaStart].toInt() and 0xFF) shl 16) or
										((bytes[metaStart + 1].toInt() and 0xFF) shl 8) or
										(bytes[metaStart + 2].toInt() and 0xFF)
								if (usPerQuarter > 0)
									tempoBpm = 60_000_000.0 / usPerQuarter.toDouble()
							}
							0x58 -> if (metaLen >= 2 && !hasTimeSig) {
								val num = bytes[metaStart].toInt() and 0xFF
								val denPow = bytes[metaStart + 1].toInt() and 0xFF
								if (num > 0 && denPow in 0..6) {
									timeSigNum = num
									timeSigDen = 1 shl denPow
									hasTimeSig = true
								}
							}
						}
					}

					statusOrData == 0xF0 || statusOrData == 0xF7 -> {
						runningStatus = 0
						val sysexLen = reader.readVlq(chunkEnd).toInt()
						if (sysexLen < 0 || reader.pos + sysexLen > chunkEnd)
							throw IllegalArgumentException("Truncated SMF SysEx event")
						reader.pos += sysexLen
					}

					else -> {
						val status: Int
						val data1: Int
						if ((statusOrData and 0x80) != 0) {
							status = statusOrData
							runningStatus = status
							if (reader.pos >= chunkEnd)
								throw IllegalArgumentException("Truncated SMF channel event")
							data1 = reader.readUInt8()
						} else {
							if (runningStatus < 0x80)
								throw IllegalArgumentException("Missing SMF running status")
							status = runningStatus
							data1 = statusOrData
						}

						val eventType = status and 0xF0
						val channel = status and 0x0F
						val data2 = if (eventType != 0xC0 && eventType != 0xD0) {
							if (reader.pos >= chunkEnd)
								throw IllegalArgumentException("Truncated SMF channel event")
							reader.readUInt8()
						} else 0

						if (eventType == 0x90 && (data2 and 0x7F) > 0) {
							val velocity = (data2 and 0x7F) / 127.0f
							val beatOffset = absoluteTick.toDouble() / ppqn.toDouble()
							allNotes.add(SmfNoteEvent(beatOffset, data1 and 0x7F, velocity, channel))
							if (channel == DRUM_CHANNEL)
								trackHasDrumChannelNote = true
						}
					}
				}
			}

			overallMaxEndTick = max(overallMaxEndTick, absoluteTick)
			if (trackHasDrumChannelNote)
				drumChannelMaxEndTick = max(drumChannelMaxEndTick, absoluteTick)
			reader.pos = chunkEnd
		}

		// Prefer MIDI channel 10 (GM drums) when present so multi-track files ignore melodic tracks.
		val drumNotes = allNotes.filter { it.channel == DRUM_CHANNEL }
		val selectedNotes = (if (drumNotes.isNotEmpty()) drumNotes else allNotes)
			.sortedBy { it.beatOffset }
		val effectiveEndTick = if (drumNotes.isNotEmpty() && drumChannelMaxEndTick > 0L)
			drumChannelMaxEndTick
		else
			overallMaxEndTick

		val lengthInBeats = computeLengthInBeats(
			selectedNotes,
			effectiveEndTick.toDouble() / ppqn.toDouble(),
			timeSigNum,
			timeSigDen
		)

		return SmfData(
			ppqn = ppqn,
			notes = selectedNotes,
			lengthInBeats = lengthInBeats,
			tempoBpm = tempoBpm,
			timeSignatureNumerator = timeSigNum,
			timeSignatureDenominator = timeSigDen
		)
	}

	private fun computeLengthInBeats(
		notes: List<SmfNoteEvent>,
		rawEndBeat: Double,
		timeSigNum: Int,
		timeSigDen: Int
	): Double {
		val lastNoteBeat = notes.maxOfOrNull { it.beatOffset } ?: -1.0
		if (notes.isEmpty() && rawEndBeat <= EPSILON)
			return 0.0

		var endBeat = rawEndBeat
		// Snap tiny note-off overhang (e.g. 4.02 beats with no hits at/after 4.0) back to the beat boundary.
		val floored = floor(endBeat)
		if (floored > 0.0 && endBeat - floored <= NOTE_OFF_OVERHANG_TOLERANCE && lastNoteBeat < floored - EPSILON)
			endBeat = floored

		// If the track ends cleanly on a whole beat past the last Note-On (e.g. a 2-beat fill or 4-beat bar),
		// trust that exact beat length.
		if (endBeat > lastNoteBeat + EPSILON && abs(endBeat - round(endBeat)) <= WHOLE_BEAT_SNAP_TOLERANCE)
			return round(endBeat).coerceAtLeast(1.0)

		val barBeats = (timeSigNum.toDouble() * 4.0 / timeSigDen.toDouble()).takeIf { it > 0.0 } ?: 4.0
		val effectiveEnd = max(endBeat, lastNoteBeat + EPSILON)
		return (ceil(effectiveEnd / barBeats) * barBeats).coerceAtLeast(barBeats)
	}

	private fun isChunkType(bytes: ByteArray, offset: Int, tag: String): Boolean =
		offset + 4 <= bytes.size &&
			bytes[offset] == tag[0].code.toByte() &&
			bytes[offset + 1] == tag[1].code.toByte() &&
			bytes[offset + 2] == tag[2].code.toByte() &&
			bytes[offset + 3] == tag[3].code.toByte()

	private class ByteReader(private val data: ByteArray) {
		var pos: Int = 0
		val remaining: Int get() = data.size - pos

		fun skip(count: Int) {
			pos += count
		}

		fun readUInt8(): Int = data[pos++].toInt() and 0xFF

		fun readUInt16(): Int = (readUInt8() shl 8) or readUInt8()

		fun readUInt32(): Long =
			(readUInt8().toLong() shl 24) or
				(readUInt8().toLong() shl 16) or
				(readUInt8().toLong() shl 8) or
				readUInt8().toLong()

		fun readVlq(limit: Int): Long {
			var result = 0L
			var count = 0
			while (pos < limit) {
				val b = readUInt8()
				result = (result shl 7) or (b and 0x7F).toLong()
				count++
				if ((b and 0x80) == 0)
					return result
				if (count >= 4)
					throw IllegalArgumentException("SMF VLQ exceeds 4 bytes")
			}
			throw IllegalArgumentException("Truncated SMF VLQ")
		}
	}
}
