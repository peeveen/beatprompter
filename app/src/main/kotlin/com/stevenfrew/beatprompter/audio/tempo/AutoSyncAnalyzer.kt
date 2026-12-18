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
import com.stevenfrew.beatprompter.song.load.SongLoadCancelledException
import com.stevenfrew.beatprompter.song.load.SongLoadInfo
import com.stevenfrew.beatprompter.util.bestScrollingMode

/**
 * Orchestrates offline auto-sync analysis for a single variation of a [SongInfo]:
 * 1. Parses and validates the variation (`autoSyncBpm = false`), aborting immediately if any
 *    blocking timing/structural parse errors exist in the song or any included fragment.
 * 2. Hands the extracted [SyncableSong] to the configured [AutoSyncMatcher].
 * 3. Applies the returned per-line BPMs via [BpmSyncRewriter] to produce the rewritten song text
 *    and song-vs-audio coverage warnings.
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
		audioPcmDecoder: AudioPcmDecoder = AndroidAudioPcmDecoder,
		autoSyncMatcher: AutoSyncMatcher = DspAutoSyncMatcher.Default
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
			songLoadHandler = progressHandler,
			connectedMidiDevices = connectedMidiDevices,
			audioPcmDecoder = audioPcmDecoder,
			autoSyncMatcher = autoSyncMatcher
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

		val syncableSong = preCheckParser.buildSyncableSong()
		if (syncableSong.segments.isEmpty())
			return AutoSyncResult.NoAudioSynced(variation)

		val matchResult = autoSyncMatcher.match(
			song = syncableSong,
			audioPcmDecoder = audioPcmDecoder,
			isCancelled = { cancelEvent?.isCancelled == true }
		)
		if (cancelEvent?.isCancelled == true)
			throw SongLoadCancelledException()

		val rewriteOutput = BpmSyncRewriter.apply(syncableSong, matchResult)
		val syncedContent = rewriteOutput.syncedSongContent
		return if (syncedContent != null)
			AutoSyncResult.Success(
				variation = variation,
				syncedSongContent = syncedContent,
				warnings = (songInfo.errors + preCheckParser.errors + rewriteOutput.warnings).distinct()
			)
		else
			AutoSyncResult.NoAudioSynced(variation)
	}

	/**
	 * Lightweight, graphics-free extraction of a [SyncableSong] for a single variation, useful for
	 * offline research tools and custom [AutoSyncMatcher] experiments.
	 */
	fun extractSyncableSong(
		songInfo: SongInfo,
		variation: String,
		displaySettings: DisplaySettings,
		supportFileResolver: SupportFileResolver,
		connectedMidiDevices: Set<String> = emptySet(),
		cancelEvent: SongLoadCancelEvent? = null
	): SyncableSong {
		val scrollMode = if (songInfo.isBeatScrollable(variation))
			ScrollingMode.Beat
		else
			songInfo.bestScrollingMode(variation)
		val loadInfo = SongLoadInfo(
			songInfo = songInfo,
			variation = variation,
			songLoadMode = scrollMode,
			nativeDisplaySettings = displaySettings,
			sourceDisplaySettings = displaySettings,
			autoSyncBpm = false
		)
		return SongParser(
			songLoadInfo = loadInfo,
			supportFileResolver = supportFileResolver,
			songLoadCancelEvent = cancelEvent,
			connectedMidiDevices = connectedMidiDevices
		).extractSyncableSong()
	}
}
