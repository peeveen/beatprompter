package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.MidiFile
import com.stevenfrew.beatprompter.drums.midi.SmfParser
import org.w3c.dom.Element

/**
 * Validates and wraps cached Standard MIDI Files (`.mid` / `.smf`) as [MidiFile] items.
 */
class MidiFileParser(private val cachedCloudFile: CachedFile) : ContentParser<MidiFile> {
	override fun parse(element: Element?): MidiFile {
		if (element != null)
			return MidiFile(cachedCloudFile)
		if (SmfParser.hasSmfHeader(cachedCloudFile.file)) {
			try {
				SmfParser.parse(cachedCloudFile.file)
				return MidiFile(cachedCloudFile)
			} catch (_: Exception) {
				// Malformed SMF — fall through to rejection.
			}
		}
		throw InvalidBeatPrompterFileException(R.string.notAMidiFile, cachedCloudFile.name)
	}
}
