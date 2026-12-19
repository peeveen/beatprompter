package com.stevenfrew.beatprompter.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.TextView
import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.MidiCommandPaletteEntry
import com.stevenfrew.beatprompter.midi.alias.AliasSet

class MidiCommandPaletteListAdapter(
	private val values: List<MidiCommandPaletteEntry>,
	private val aliasSets: List<AliasSet>,
	context: Context
) : ArrayAdapter<MidiCommandPaletteEntry>(context, -1, values) {
	private val layoutId =
		if (BeatPrompter.preferences.largePrint)
			R.layout.midi_alias_list_item_large
		else
			R.layout.midi_alias_list_item
	private val inflater = context
		.getSystemService(Context.LAYOUT_INFLATER_SERVICE) as LayoutInflater

	override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
		(convertView ?: inflater.inflate(layoutId, parent, false)).also {
			val titleView = it.findViewById<TextView>(R.id.alias_file_name)
			val errorIcon = it.findViewById<ImageView>(R.id.erroricon)
			val entry = values[position]
			errorIcon.visibility =
				if (entry.getErrors(aliasSets).isEmpty()) View.GONE else View.VISIBLE
			titleView.text = entry.palette.name
		}
}
