package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.Cache
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.midi.alias.AliasSet
import com.stevenfrew.beatprompter.util.normalize
import com.stevenfrew.beatprompter.util.splitAndTrim

abstract class MidiAliasesStateTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : ValueTag(name, lineNumber, position, value) {
	val midiAliasSets: Set<AliasSet> =
		value.splitAndTrim(",")
			.map { aliasSetName ->
				Cache.cachedCloudItems.midiAliasSets.firstOrNull {
					it.name.normalize() == aliasSetName.normalize()
				} ?: throw MalformedTagException(
					BeatPrompter.appResources.getString(
						R.string.no_such_midi_alias_set,
						aliasSetName
					)
				)
			}
			.toSet()
}
