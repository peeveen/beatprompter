package com.stevenfrew.beatprompter.audio.tempo

import com.stevenfrew.beatprompter.cache.parse.ContentParsingError

/**
 * Output produced by [BpmSyncRewriter.apply]: the rewritten song text (or `null` if no beat lines
 * were synced to audio) and any coverage or matcher warnings.
 */
data class BpmRewriteOutput(
	val syncedSongContent: String?,
	val warnings: List<ContentParsingError>
)
