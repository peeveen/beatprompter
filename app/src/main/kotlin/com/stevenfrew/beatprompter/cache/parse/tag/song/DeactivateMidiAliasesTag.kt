package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

@TagName("deactivate_midi_aliases", "deactivatemidialiases")
@TagType(Type.Directive)
/**
 * Tag that deactivates one or more MIDI alias sets from this point onwards.
 */
class DeactivateMidiAliasesTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : MidiAliasesStateTag(name, lineNumber, position, value)
