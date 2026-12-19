package com.stevenfrew.beatprompter.ui

import android.annotation.SuppressLint
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.recyclerview.widget.RecyclerView
import com.stevenfrew.beatprompter.cache.MidiCommandPaletteEntry
import com.stevenfrew.beatprompter.midi.alias.Alias
import com.stevenfrew.beatprompter.midi.alias.AliasSet

class SongListCarouselAdapter(
	private val songListPageView: View,
	private val onCommandClicked: (Alias) -> Unit,
	private val onPaletteLongClicked: (MidiCommandPaletteEntry) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
	var palettes: List<MidiCommandPaletteEntry> = emptyList()
		private set
	private var aliasSets: List<AliasSet> = emptyList()
	private var isLandscape: Boolean = false

	val isCarouselEnabled: Boolean
		get() = palettes.isNotEmpty()

	fun paletteForPosition(position: Int): MidiCommandPaletteEntry? =
		if (position == 0) null else palettes.getOrNull(position - 1)

	@SuppressLint("NotifyDataSetChanged")
	fun updateData(
		newPalettes: List<MidiCommandPaletteEntry>,
		newAliasSets: List<AliasSet>,
		landscape: Boolean
	) {
		palettes = newPalettes
		aliasSets = newAliasSets
		isLandscape = landscape
		notifyDataSetChanged()
	}

	override fun getItemCount(): Int = 1 + palettes.size

	override fun getItemViewType(position: Int): Int =
		if (position == 0) VIEW_TYPE_SONG_LIST else VIEW_TYPE_PALETTE

	override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
		if (viewType == VIEW_TYPE_SONG_LIST)
			SongListViewHolder(
				FrameLayout(parent.context).apply {
					layoutParams = ViewGroup.LayoutParams(
						ViewGroup.LayoutParams.MATCH_PARENT,
						ViewGroup.LayoutParams.MATCH_PARENT
					)
				}
			)
		else
			PaletteViewHolder(MidiCommandPaletteView(parent.context))

	override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
		when (holder) {
			is SongListViewHolder -> {
				val container = holder.container
				if (songListPageView.parent !== container) {
					(songListPageView.parent as? ViewGroup)?.removeView(songListPageView)
					container.removeAllViews()
					container.addView(
						songListPageView,
						FrameLayout.LayoutParams(
							FrameLayout.LayoutParams.MATCH_PARENT,
							FrameLayout.LayoutParams.MATCH_PARENT
						)
					)
				}
			}

			is PaletteViewHolder -> {
				val palette = paletteForPosition(position) ?: return
				holder.paletteView.bind(
					palette,
					aliasSets,
					isLandscape,
					onCommandClicked,
					onPaletteLongClicked
				)
			}
		}
	}

	private class SongListViewHolder(val container: FrameLayout) : RecyclerView.ViewHolder(container)
	private class PaletteViewHolder(val paletteView: MidiCommandPaletteView) :
		RecyclerView.ViewHolder(paletteView)

	companion object {
		private const val VIEW_TYPE_SONG_LIST = 0
		private const val VIEW_TYPE_PALETTE = 1
	}
}
