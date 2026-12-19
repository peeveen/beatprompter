package com.stevenfrew.beatprompter.audio.tempo

/**
 * Pluggable tempo/BPM matching strategy for BeatPrompter auto-sync.
 *
 * Implementations receive a variation-resolved [SyncableSong] (including all audio segments,
 * beat counts, lyrics, chords, comments, and authored BPMs) and return per-line effective BPMs
 * in an [AutoSyncMatchResult]. The shared [BpmSyncRewriter] handles `{bpm}` tag rewriting and
 * coverage checks, and [com.stevenfrew.beatprompter.cache.parse.SongParser] applies the same
 * BPMs directly during live playback.
 */
interface AutoSyncMatcher {
	fun match(
		song: SyncableSong,
		audioPcmDecoder: AudioPcmDecoder = AndroidAudioPcmDecoder,
		isCancelled: () -> Boolean = { false }
	): AutoSyncMatchResult
}
