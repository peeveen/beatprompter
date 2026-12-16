package com.stevenfrew.beatprompter.song

import com.github.peeveen.ultimateguitar.Song
import com.github.peeveen.ultimateguitar.SongFetcher
import com.github.peeveen.ultimateguitar.TabInfo
import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.cache.parse.TextContentProvider
import com.stevenfrew.beatprompter.midi.SongTrigger
import com.stevenfrew.beatprompter.util.Utils.sortableString
import com.stevenfrew.beatprompter.util.normalize
import java.util.Date
import kotlin.math.roundToInt

class UltimateGuitarSongInfo(private val tabInfo: TabInfo) : SongInfoProvider, SongInfo {
	override val songInfo = this
	override val title = tabInfo.songName
	override val artist = tabInfo.artistName
	override val normalizedTitle = title.normalize()
	override val normalizedArtist = artist.normalize()
	override val sortableTitle = sortableString(title)
	override val sortableArtist = sortableString(artist)
	override val votes get() = tabInfo.votes
	override val id get() = tabInfo.tabUrl
	override val icon get() = null
	override val rating get() = tabInfo.rating.roundToInt()
	override val year = null
	override val lastModified = Date()
	override val variationSongInfo =
		mapOf(BeatPrompter.appResources.getString(R.string.defaultVariationName) to VariationSongInfo(bars = 4))
	override val lines = 1
	override val capo get() = getSong()?.tabView?.meta?.capo ?: 0
	override fun getCapo(variation: String): Int = capo
	override val programChangeTrigger = SongTrigger.DEAD_TRIGGER
	override val songSelectTrigger = SongTrigger.DEAD_TRIGGER
	override val chords = listOf<String>()
	override val tags = setOf<String>()
	override val errors = listOf<ContentParsingError>()
	override val songContentProvider
		get() = object : TextContentProvider {
			override fun getContent(): String {
				val songContent = getSong()?.toChordPro()?.fold("") { a, v -> a + "\n" + v } ?: ""
				return songContent
			}
		}
	override val keySignature = tabInfo.key.ifBlank { null }
	override fun getBaseKeySignature(variation: String): String? = keySignature
	override fun getKeySignature(variation: String): String? = keySignature
	override val defaultVariation = ""
	override fun matchesTrigger(trigger: SongTrigger): Boolean = false

	private var fetchedSong: Song? = null
	private fun getSong(): Song? {
		if (fetchedSong != null)
			return fetchedSong
		fetchedSong = SongFetcher.fetch(tabInfo)
		return fetchedSong
	}
}
