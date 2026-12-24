package com.stevenfrew.beatprompter.ui

import android.content.Context
import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.graphics.bitmaps.Bitmap
import com.stevenfrew.beatprompter.set.PlaylistNode
import com.stevenfrew.beatprompter.util.Utils

class SongListAdapter(
	values: List<PlaylistNode>,
	private val imageDictionary: Map<String, Bitmap>,
	private val missingIconBitmap: android.graphics.Bitmap,
	context: Context,
	private val resolveVariation: ((PlaylistNode) -> String)? = null
) : AbstractSongListAdapter<PlaylistNode>(values, context) {
	override val showBeatIcons = BeatPrompter.preferences.showBeatStyleIcons
	override val showRating = BeatPrompter.preferences.showRatingInSongList
	override val showYear = BeatPrompter.preferences.showYearInSongList
	override val showVotes = false
	override val songIconDisplayPosition = BeatPrompter.preferences.songIconDisplayPosition
	override val showMusicIcon = BeatPrompter.preferences.showMusicIcon

	override fun getIconBitmap(
		icon: String?,
		tags: Set<String>,
	) = Utils.getIconBitmap(icon, tags, imageDictionary, missingIconBitmap)

	override fun isBeatScrollable(item: PlaylistNode): Boolean =
		resolveVariation?.let { item.songInfo.isBeatScrollable(it(item)) }
			?: item.songInfo.isBeatScrollable

	override fun isSmoothScrollable(item: PlaylistNode): Boolean =
		resolveVariation?.let { item.songInfo.isSmoothScrollable(it(item)) }
			?: item.songInfo.isSmoothScrollable

	override fun hasAudio(item: PlaylistNode): Boolean =
		resolveVariation?.let { item.songInfo.hasAudio(it(item)) }
			?: super.hasAudio(item)

	override fun getKeySignature(item: PlaylistNode): String? =
		resolveVariation?.let { item.songInfo.getKeySignature(it(item)) }
			?: item.songInfo.keySignature

	override fun getTags(item: PlaylistNode): Set<String> =
		resolveVariation?.let { item.songInfo.getTags(it(item)) }
			?: item.songInfo.tags
}
