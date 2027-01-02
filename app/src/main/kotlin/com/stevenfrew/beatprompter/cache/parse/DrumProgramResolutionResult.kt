package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.drums.DrumProgram

/**
 * Output of [DrumProgramResolver.resolve], carrying the resolved [program] (with any SMF sections
 * expanded into beat-offset hits), optional fallback [midiTempoBpm] read from the MIDI files, and
 * any resolution [errors].
 */
data class DrumProgramResolutionResult(
	val program: DrumProgram,
	val midiTempoBpm: Double,
	val errors: List<ContentParsingError>
)
