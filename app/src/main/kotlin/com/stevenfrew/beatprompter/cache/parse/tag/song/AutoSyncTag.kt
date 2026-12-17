package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.OncePerFile
import com.stevenfrew.beatprompter.cache.parse.tag.Tag
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.Timing
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

@Timing
@OncePerFile
@TagName("auto_sync", "autosync")
@TagType(Type.Directive)
/**
 * Tag that enables audio-guided auto-sync by default for this song variation.
 */
class AutoSyncTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int
) : Tag(name, lineNumber, position)
