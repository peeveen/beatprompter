package com.stevenfrew.beatprompter.cache

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.midi.alias.Alias
import com.stevenfrew.beatprompter.midi.alias.AliasSet
import com.stevenfrew.beatprompter.midi.palette.MidiCommandPalette
import com.stevenfrew.beatprompter.util.normalize

data class MidiCommandPaletteEntry(
	val file: MidiCommandPaletteFile,
	val palette: MidiCommandPalette,
	val indexInFile: Int
) {
	val key: String = "${file.id}#$indexInFile"
	val normalizedPaletteName: String = palette.name.normalize()

	fun getErrors(aliasSets: List<AliasSet>): List<ContentParsingError> =
		file.getErrorsForPalette(indexInFile, aliasSets)
}

@CacheXmlTag("midicommandpalette")
class MidiCommandPaletteFile internal constructor(
	cachedFile: CachedFile,
	val palettes: List<MidiCommandPalette>,
	errors: List<ContentParsingError>
) : CachedTextFile(cachedFile, errors) {
	val entries: List<MidiCommandPaletteEntry> =
		palettes.mapIndexed { index, palette -> MidiCommandPaletteEntry(this, palette, index) }

	fun getAllErrors(aliasSets: List<AliasSet>): List<ContentParsingError> {
		val allAliases = aliasSets.flatMap { it.aliases }
		val resolutionErrors = palettes.flatMap { getResolutionErrors(it, allAliases) }
		return errors + resolutionErrors
	}

	fun getErrorsForPalette(indexInFile: Int, aliasSets: List<AliasSet>): List<ContentParsingError> {
		val palette = palettes.getOrNull(indexInFile) ?: return emptyList()
		val allAliases = aliasSets.flatMap { it.aliases }
		val parseErrors = errors.filter { error ->
			val inRange = error.lineNumber in palette.startLineNumber..palette.endLineNumber
			val beforeFirst = indexInFile == 0 && error.lineNumber < palette.startLineNumber
			inRange || beforeFirst
		}
		return parseErrors + getResolutionErrors(palette, allAliases)
	}

	private fun getResolutionErrors(
		palette: MidiCommandPalette,
		allAliases: List<Alias>
	): List<ContentParsingError> =
		palette.buttons.mapNotNull { button ->
			if (resolveFromAliases(button.commandName, allAliases) != null)
				null
			else if (allAliases.any {
					(it.normalizedName == button.commandName.normalize()) && (it.parameterCount > 0)
				})
				ContentParsingError(
					button.lineNumber,
					R.string.midi_command_palette_alias_has_parameters,
					button.commandName
				)
			else
				ContentParsingError(
					button.lineNumber,
					R.string.midi_command_palette_unknown_command,
					button.commandName
				)
		}

	companion object {
		fun resolveAlias(commandName: String, aliasSets: List<AliasSet>): Alias? =
			resolveFromAliases(commandName, aliasSets.flatMap { it.aliases })

		private fun resolveFromAliases(commandName: String, allAliases: List<Alias>): Alias? {
			val normalized = commandName.normalize()
			return allAliases.firstOrNull { !it.isWildcard && it.normalizedName == normalized && it.parameterCount == 0 }
				?: allAliases.firstOrNull { !it.isWildcard && it.commandName?.normalize() == normalized && it.parameterCount == 0 }
		}
	}
}
