package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.drums.DrumHit
import com.stevenfrew.beatprompter.drums.DrumKit
import com.stevenfrew.beatprompter.drums.DrumProgram
import com.stevenfrew.beatprompter.drums.DrumSequence
import com.stevenfrew.beatprompter.drums.midi.SmfParser

/**
 * Resolves any Standard MIDI File (`midi=...`) sections in a [DrumProgram] against a [DrumKit] and
 * [SupportFileResolver], mapping MIDI Note-On events to beat-offset [DrumHit]s.
 */
object DrumProgramResolver {
	private const val EPSILON = 1e-4

	/**
	 * Returns a [DrumProgramResolutionResult] with all MIDI-backed sequences in [program] expanded
	 * into beat-offset hits for [kit]. Error line numbers are attributed to [errorLineNumber] if
	 * provided (e.g. a song's `{drums:...}` tag), or to each section's own line number otherwise.
	 */
	fun resolve(
		program: DrumProgram,
		kit: DrumKit,
		supportFileResolver: SupportFileResolver,
		errorLineNumber: Int? = null,
		blocksAutoSync: Boolean = true
	): DrumProgramResolutionResult {
		val errors = mutableListOf<ContentParsingError>()
		var firstMidiTempoBpm = 0.0

		fun resolveSequence(seq: DrumSequence): DrumSequence {
			val midiFilename = seq.midiFilename ?: return seq
			val normalizedName = seq.normalizedMidiFilename ?: return seq
			val lineNum = errorLineNumber ?: seq.lineNumber
			val matches = supportFileResolver.getMappedMidiFiles(normalizedName)
			when {
				matches.isEmpty() || !matches.first().file.exists() -> {
					errors.add(
						ContentParsingError(
							lineNum,
							R.string.drum_file_missing_midi,
							midiFilename,
							blocksAutoSync = blocksAutoSync
						)
					)
					return seq
				}
				matches.size > 1 -> {
					errors.add(
						ContentParsingError(
							lineNum,
							R.string.multipleFilenameMatches,
							midiFilename,
							blocksAutoSync = blocksAutoSync
						)
					)
					return seq
				}
			}

			val smfData = try {
				SmfParser.parse(matches.first().file)
			} catch (_: Exception) {
				errors.add(
					ContentParsingError(
						lineNum,
						R.string.drum_file_invalid_midi,
						midiFilename,
						blocksAutoSync = blocksAutoSync
					)
				)
				return seq
			}

			if (firstMidiTempoBpm <= 0.0 && smfData.tempoBpm > 0.0)
				firstMidiTempoBpm = smfData.tempoBpm

			val lengthInBeats = seq.explicitLengthInBeats ?: smfData.lengthInBeats
			val hits = smfData.notes.mapNotNull { noteEvent ->
				if (noteEvent.beatOffset < -EPSILON || noteEvent.beatOffset >= lengthInBeats - EPSILON)
					return@mapNotNull null
				val piece = kit.getPieceForMidiNote(noteEvent.note) ?: return@mapNotNull null
				DrumHit(
					pieceName = piece.name,
					stepIndex = -1,
					velocity = noteEvent.velocity,
					lineNumber = seq.lineNumber,
					beatOffset = noteEvent.beatOffset.coerceAtLeast(0.0)
				)
			}

			return seq.copy(
				hits = hits,
				explicitLengthInBeats = lengthInBeats
			)
		}

		val resolvedProgram = program.copy(
			intro = program.intro?.let { resolveSequence(it) },
			patterns = program.patterns.mapValues { resolveSequence(it.value) },
			fills = program.fills.mapValues { resolveSequence(it.value) },
			transitions = program.transitions.mapValues { resolveSequence(it.value) },
			outro = program.outro?.let { resolveSequence(it) }
		)
		return DrumProgramResolutionResult(resolvedProgram, firstMidiTempoBpm, errors)
	}
}
