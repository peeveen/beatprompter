package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.MidiCommandPaletteFile
import com.stevenfrew.beatprompter.cache.parse.tag.find.DirectiveFinder
import com.stevenfrew.beatprompter.cache.parse.tag.midi.palette.MidiCommandPaletteTag
import com.stevenfrew.beatprompter.cache.parse.tag.midi.palette.PaletteButtonTag
import com.stevenfrew.beatprompter.midi.palette.MidiCommandPalette
import com.stevenfrew.beatprompter.midi.palette.MidiCommandPaletteButton

@ParseTags(
	MidiCommandPaletteTag::class,
	PaletteButtonTag::class
)
class MidiCommandPaletteFileParser(private val cachedCloudFile: CachedFile) :
	TextContentParser<MidiCommandPaletteFile>(cachedCloudFile, true, false, false, DirectiveFinder) {
	private val palettes = mutableListOf<MidiCommandPalette>()
	private var currentPaletteName: String? = null
	private var currentPaletteOrder: Int? = null
	private var currentPaletteStartLine: Int = 1
	private val currentButtons = mutableListOf<MidiCommandPaletteButton>()

	private fun finishCurrentPalette(endLineNumber: Int) {
		val name = currentPaletteName ?: return
		if (currentButtons.isEmpty())
			addError(ContentParsingError(currentPaletteStartLine, R.string.midi_command_palette_no_buttons))
		palettes.add(
			MidiCommandPalette(
				name,
				currentPaletteOrder,
				currentButtons.toList(),
				currentPaletteStartLine,
				endLineNumber
			)
		)
		currentButtons.clear()
	}

	override fun parseLine(line: TextContentLine<MidiCommandPaletteFile>): Boolean {
		line.tags.asSequence().apply {
			filterIsInstance<MidiCommandPaletteTag>()
				.firstOrNull()
				?.also {
					finishCurrentPalette(it.lineNumber - 1)
					currentPaletteName = it.paletteName
					currentPaletteOrder = it.order
					currentPaletteStartLine = it.lineNumber
				}

			filterIsInstance<PaletteButtonTag>()
				.firstOrNull()
				?.also {
					if (currentPaletteName == null)
						addError(ContentParsingError(it, R.string.no_midi_command_palette_name_defined))
					else if (currentButtons.size >= MidiCommandPalette.MAX_BUTTONS)
						addError(
							ContentParsingError(
								it,
								R.string.midi_command_palette_too_many_buttons,
								MidiCommandPalette.MAX_BUTTONS
							)
						)
					else
						currentButtons.add(MidiCommandPaletteButton(it.commandName, it.label, it.color, it.lineNumber))
				}
		}
		return true
	}

	override fun getResult(): MidiCommandPaletteFile {
		finishCurrentPalette(Int.MAX_VALUE)
		if (palettes.isEmpty())
			throw InvalidBeatPrompterFileException(R.string.no_midi_command_palette_name_defined)
		return MidiCommandPaletteFile(cachedCloudFile, palettes.toList(), errors)
	}
}
