package com.stevenfrew.beatprompter.cache

/**
 * A cached Standard MIDI File (`.mid` / `.smf`) usable by drum pattern sections.
 */
@CacheXmlTag("midifile")
class MidiFile internal constructor(cachedFile: CachedFile) : CachedFile(cachedFile)
