package com.stevenfrew.beatprompter.audio.tempo

import android.os.Handler
import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.cache.parse.InvalidBeatPrompterFileException
import com.stevenfrew.beatprompter.cache.parse.SongParser
import com.stevenfrew.beatprompter.cache.parse.SupportFileResolver
import com.stevenfrew.beatprompter.graphics.DisplaySettings
import com.stevenfrew.beatprompter.song.ScrollingMode
import com.stevenfrew.beatprompter.song.SongInfo
import com.stevenfrew.beatprompter.song.load.SongLoadCancelEvent
import com.stevenfrew.beatprompter.song.load.SongLoadInfo
import com.stevenfrew.beatprompter.util.bestScrollingMode

sealed interface AutoSyncResult {
	data class ParseErrors(val errors: List<ContentParsingError>) : AutoSyncResult
	data class NoAudioSynced(val variation: String) : AutoSyncResult
	data class Success(
		val variation: String,
		val syncedSongContent: String,
		val warnings: List<ContentParsingError>,
	) : AutoSyncResult
}

/**
 * Runs a two-pass auto-sync analysis for a single variation of a [SongInfo]:
 * 1. Fast validation pass (`autoSyncBpm = false`) to abort immediately if the song or any included
 *    fragment has parsing errors.
 * 2. Audio-synced pass (`autoSyncBpm = true`) that produces the rewritten song text and any
 *    song-vs-audio coverage warnings.
 */
object AutoSyncAnalyzer {
	fun analyze(
		songInfo: SongInfo,
		variation: String,
		displaySettings: DisplaySettings,
		supportFileResolver: SupportFileResolver,
		connectedMidiDevices: Set<String> = emptySet(),
		cancelEvent: SongLoadCancelEvent? = null,
		progressHandler: Handler? = null,
		audioPcmDecoder: AudioPcmDecoder = AndroidAudioPcmDecoder
	): AutoSyncResult {
		if (songInfo.errors.any { it.blocksAutoSync })
			return AutoSyncResult.ParseErrors(songInfo.errors.distinct())

		val scrollMode = if (songInfo.isBeatScrollable(variation))
			ScrollingMode.Beat
		else
			songInfo.bestScrollingMode(variation)

		val preCheckLoadInfo = SongLoadInfo(
			songInfo = songInfo,
			variation = variation,
			songLoadMode = scrollMode,
			nativeDisplaySettings = displaySettings,
			sourceDisplaySettings = displaySettings,
			autoSyncBpm = false
		)
		val preCheckParser = SongParser(
			songLoadInfo = preCheckLoadInfo,
			supportFileResolver = supportFileResolver,
			songLoadCancelEvent = cancelEvent,
			connectedMidiDevices = connectedMidiDevices,
			audioPcmDecoder = audioPcmDecoder
		)
		try {
			val preCheckSong = preCheckParser.parse()
			preCheckSong.recycleGraphics()
		} catch (e: InvalidBeatPrompterFileException) {
			return AutoSyncResult.ParseErrors(
				listOf(ContentParsingError(-1, null, e.message ?: e.toString()))
			)
		}
		if (preCheckParser.errors.any { it.blocksAutoSync })
			return AutoSyncResult.ParseErrors((songInfo.errors + preCheckParser.errors).distinct())

		if (!songInfo.isBeatScrollable(variation))
			return AutoSyncResult.NoAudioSynced(variation)

		val syncLoadInfo = preCheckLoadInfo.copy(autoSyncBpm = true)
		val syncParser = SongParser(
			songLoadInfo = syncLoadInfo,
			supportFileResolver = supportFileResolver,
			songLoadCancelEvent = cancelEvent,
			songLoadHandler = progressHandler,
			connectedMidiDevices = connectedMidiDevices,
			audioPcmDecoder = audioPcmDecoder
		)
		val syncedSong = syncParser.parse()
		val syncedContent = try {
			syncedSong.syncedSongContent
		} finally {
			syncedSong.recycleGraphics()
		}
		return if (syncedContent != null)
			AutoSyncResult.Success(variation, syncedContent, (songInfo.errors + syncParser.errors).distinct())
		else
			AutoSyncResult.NoAudioSynced(variation)
	}
}
