package com.stevenfrew.beatprompter.midi

import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.R
import kotlin.math.abs

data class EventOffset(
	val amount: Int,
	val offsetType: EventOffsetType,
	val sourceFileLineNumber: Int,
	val sourceFile: String? = null
) {
	constructor(lineNumber: Int) : this(0, EventOffsetType.Milliseconds, lineNumber)

	init {
		require(!(abs(amount) > 16 && offsetType == EventOffsetType.Beats)) {
			BeatPrompter.appResources.getString(
				R.string.max_midi_offset_exceeded
			)
		}
		require(!(abs(amount) > 10000 && offsetType == EventOffsetType.Milliseconds)) {
			BeatPrompter.appResources.getString(
				R.string.max_midi_offset_exceeded
			)
		}
	}

	companion object {
		fun parse(offsetString: String, lineNumber: Int, allowMilliseconds: Boolean = true): EventOffset =
			offsetString.trim().takeUnless { it.isEmpty() }?.let { trimmed ->
				if (allowMilliseconds)
					trimmed.toIntOrNull()?.let { return EventOffset(it, EventOffsetType.Milliseconds, lineNumber) }
				val chars = trimmed.toCharArray()
				if (chars.any { it != '<' && it != '>' })
					throw IllegalArgumentException(
						if (allowMilliseconds)
							BeatPrompter.appResources.getString(R.string.non_beat_characters_in_midi_offset)
						else
							BeatPrompter.appResources.getString(R.string.drums_invalid_directive, offsetString)
					)
				val upDiff = chars.count { it == '>' }
				val downDiff = chars.count { it == '<' }
				EventOffset(upDiff - downDiff, EventOffsetType.Beats, lineNumber)
			} ?: EventOffset(lineNumber)
	}
}
