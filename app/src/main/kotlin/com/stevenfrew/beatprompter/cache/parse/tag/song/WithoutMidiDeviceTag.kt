package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.DisallowedLineContent
import com.stevenfrew.beatprompter.cache.parse.tag.EndedBy
import com.stevenfrew.beatprompter.cache.parse.tag.NoOtherLineContent
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

@EndedBy(EndWithoutMidiDeviceTag::class)
@TagName("without_midi_device", "withoutmididevice")
@TagType(Type.Directive)
@OncePerLine
@NoOtherLineContent(DisallowedLineContent.Anything)
/**
 * Tag that defines the start of a section excluded when a named MIDI device is connected.
 */
class WithoutMidiDeviceTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : MidiDeviceSectionTag(
	name,
	lineNumber,
	position,
	value
)
