package com.stevenfrew.beatprompter.audio.tempo

/**
 * A beat-bearing line within a [SyncAudioSegment] whose effective BPM can be assigned by an
 * [AutoSyncMatcher].
 *
 * All BeatPrompter variation/user/MIDI conditionals, `{include}` expansions, `{bpb}`/`{bpl}`/`{bars}`
 * settings, shorthand `,` bar markers, and `{scrollbeat}` rollover math have already been resolved.
 *
 * @param id Stable 0-based identifier of this beat line within [SyncableSong].
 * @param sourceLineNumber 1-based line number in the main song file, or `null` if the line
 *        originated from an `{include}` fragment.
 * @param lyricText Cleaned lyric text (tags stripped) for semantic/agentic matchers.
 * @param chords Ordered chord symbols on this line.
 * @param comments Comment texts attached to or immediately preceding this line.
 * @param inChorus Whether this line is inside a `{soc}`/`{eoc}` chorus section.
 * @param beatCount Number of newly generated beats governed by this line's effective BPM
 *        (including any rollover beats it generates for the following line).
 * @param clockAdvanceBeats Number of this line's beats that actually advance the audio clock before
 *        the next beat line (equal to [beatCount] unless trailing rollover beats are discarded by a
 *        following `{pause}` or `{beatstart}`).
 * @param bpb Beats per bar active on this line.
 * @param authoredBpm Authored BPM active on this line prior to auto-sync.
 * @param hasInlineBpmTag Whether the source line itself contains an explicit `{bpm:...}` tag.
 * @param precedingFixedNanos Fixed non-beat time in nanoseconds (e.g. from `{pause:...}` or
 *        pre-audio rollover beats) elapsed between the previous beat line (or audio start) and the
 *        start of this line's newly generated beats.
 */
data class SyncBeatLine(
	val id: Int,
	val sourceLineNumber: Int?,
	val lyricText: String,
	val chords: List<String>,
	val comments: List<String>,
	val inChorus: Boolean,
	val beatCount: Int,
	val clockAdvanceBeats: Int = beatCount,
	val bpb: Int,
	val authoredBpm: Double,
	val hasInlineBpmTag: Boolean,
	val precedingFixedNanos: Long = 0L
) {
	val precedingFixedSeconds: Double get() = precedingFixedNanos / 1_000_000_000.0
}
