package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

@TagName("activate_midi_aliases", "activatemidialiases")
@TagType(Type.Directive)
/**
 * Tag that activates one or more MIDI alias sets from this point onwards.
 */
class ActivateMidiAliasesTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : MidiAliasesStateTag(name, lineNumber, position, value)
