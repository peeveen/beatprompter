package com.stevenfrew.beatprompter.audio.tempo

import com.stevenfrew.beatprompter.cache.parse.ContentParsingError

sealed interface AutoSyncResult {
	data class ParseErrors(val errors: List<ContentParsingError>) : AutoSyncResult
	data class NoAudioSynced(val variation: String) : AutoSyncResult
	data class Success(
		val variation: String,
		val syncedSongContent: String,
		val warnings: List<ContentParsingError>,
	) : AutoSyncResult
}
