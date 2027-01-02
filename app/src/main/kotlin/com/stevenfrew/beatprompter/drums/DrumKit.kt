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

	private val explicitMidiNoteMap: Map<Int, DrumKitPiece> = buildMap {
		pieces.values.forEach { piece ->
			piece.midiNotes.forEach { note -> putIfAbsent(note, piece) }
		}
	}

	fun getPiece(name: String): DrumKitPiece? = pieces[name.normalize()]

	/**
	 * Resolves a MIDI [note] number (`0..127`) to a piece in this kit, checking explicit
	 * `note=` / `notes=` mappings first and falling back to [GmDrumMap] defaults for pieces
	 * without explicit note assignments.
	 */
	fun getPieceForMidiNote(note: Int): DrumKitPiece? {
		explicitMidiNoteMap[note]?.let { return it }
		val aliases = GmDrumMap.aliasesForNote(note)
		if (aliases.isEmpty())
			return null
		return pieces.values.firstOrNull { piece ->
			piece.midiNotes.isEmpty() && aliases.contains(piece.normalizedName)
		}
	}
}
