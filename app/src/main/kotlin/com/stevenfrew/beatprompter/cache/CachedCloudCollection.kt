package com.stevenfrew.beatprompter.cache

import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.Logger
import com.stevenfrew.beatprompter.cache.parse.InvalidBeatPrompterFileException
import com.stevenfrew.beatprompter.cache.parse.SongInfoParser
import com.stevenfrew.beatprompter.cache.parse.TextContentParser
import com.stevenfrew.beatprompter.cache.parse.tag.song.VariableTag
import com.stevenfrew.beatprompter.chord.KeySignatureDefinition
import com.stevenfrew.beatprompter.comm.midi.message.MidiMessage
import com.stevenfrew.beatprompter.midi.alias.Alias
import com.stevenfrew.beatprompter.midi.alias.AliasSet
import com.stevenfrew.beatprompter.storage.FileInfo
import com.stevenfrew.beatprompter.storage.ItemInfo
import com.stevenfrew.beatprompter.util.Utils
import com.stevenfrew.beatprompter.util.flattenAll
import com.stevenfrew.beatprompter.util.normalize
import com.stevenfrew.beatprompter.util.splitAndTrim
import org.w3c.dom.Document
import org.w3c.dom.Element
import kotlin.reflect.full.findAnnotation

/**
 * The file cache.
 */
class CachedCloudCollection {
	private var items = mutableMapOf<String, CachedItem>()

	val folders: List<CachedFolder>
		get() =
			items.values.filterIsInstance<CachedFolder>()

	val songFiles: List<SongFile>
		get() =
			items.values.filterIsInstance<SongFile>()

	val setListFiles: List<SetListFile>
		get() =
			items.values.filterIsInstance<SetListFile>()

	val fragmentFiles: List<FragmentFile>
		get() =
			items.values.filterIsInstance<FragmentFile>()

	fun getFragment(name: String): FragmentFile? =
		fragmentFiles.firstOrNull { it.normalizedFragmentName == name.normalize() }

	val midiAliasFiles: List<MidiAliasFile>
		get() =
			items.values.filterIsInstance<MidiAliasFile>()

	internal val midiAliasSets: List<AliasSet>
		get() = midiAliasFiles.map { it.aliasSet }

	internal val defaultMidiAliasSet: AliasSet
		get() = midiAliasSets.first { it.name == DEFAULT_MIDI_ALIAS_SET_NAME }

	internal val midiCommands: List<Alias>
		get() = midiAliasSets.flatMap { it.aliases.filter { alias -> alias.commandName != null } }

	val midiCommandPaletteFiles: List<MidiCommandPaletteFile>
		get() = items.values.filterIsInstance<MidiCommandPaletteFile>()

	val sortedMidiCommandPalettes: List<MidiCommandPaletteEntry>
		get() = midiCommandPaletteFiles.flatMap { it.entries }.sortedBy { it.palette }

	val activeMidiCommandPalettes: List<MidiCommandPaletteEntry>
		get() = sortedMidiCommandPalettes.filter { it.palette.buttons.isNotEmpty() }

	private val audioFiles: List<AudioFile>
		get() =
			items.values.filterIsInstance<AudioFile>()

	val imageFiles: List<ImageFile>
		get() =
			items.values.filterIsInstance<ImageFile>()

	val initialMidiMessages: List<MidiMessage>
		get() =
			midiAliasSets.flatMap { set ->
				set.aliases
					.filter { it.withSongLoad }
					.map { set to it }
			}
				.sortedBy { it.second.withSongLoadOrder }
				.flatMap {
					it.second.resolve(
						it.first,
						midiAliasSets,
						intArrayOf(),
						MidiMessage.getChannelFromBitmask(BeatPrompter.preferences.defaultMIDIOutputChannel)
					).first
				}

	fun writeToXML(doc: Document, root: Element) =
		items.values.forEach { item ->
			doc.createElement(item::class.findAnnotation<CacheXmlTag>()!!.tag).also {
				item.writeToXML(doc, it)
				root.appendChild(it)
			}
		}

	operator fun get(id: String): CachedItem? = items[id]

	fun add(cachedItem: CachedItem) {
		items[cachedItem.id] = cachedItem
	}

	fun updateItem(fileInfo: FileInfo) {
		items[fileInfo.id]?.update(fileInfo)
	}

	fun remove(file: ItemInfo) = items.remove(file.id)

	fun compareWithCacheVersion(file: FileInfo): CacheComparisonResult =
		items[file.id]?.let { matchedItem ->
			if (matchedItem is CachedFile &&
				(matchedItem.lastModified != file.lastModified ||
					(file.contentHash.isNotEmpty() && matchedItem.contentHash != file.contentHash))
			)
				CacheComparisonResult.Newer
			else if (file.subfolderIds.size != matchedItem.subfolderIds.size ||
				!file.subfolderIds.containsAll(matchedItem.subfolderIds)
			)
				CacheComparisonResult.Relocated
			else
				CacheComparisonResult.Same
		} ?: CacheComparisonResult.Newer

	fun removeNonExistent(storageIDs: Set<String>): List<CachedItem> {
		val removed = items.values.filterNot { storageIDs.contains(it.id) }
		// Delete no-longer-existing files.
		removed.filterIsInstance<CachedFile>().forEach { f ->
			if (!f.file.delete())
				Logger.log({ "Failed to delete file: ${f.file.name}" }, true)
		}
		// Keep remaining files.
		items = items.filter { storageIDs.contains(it.value.id) }.toMutableMap()
		return removed
	}

	fun reparseSongFiles(onSongReparsing: (SongFile) -> Unit = {}) =
		songFiles.forEach { songFile ->
			onSongReparsing(songFile)
			val baseFile = CachedFile(songFile)
			val reparsed = try {
				SongInfoParser(baseFile).parse()
			} catch (_: InvalidBeatPrompterFileException) {
				Logger.log("Failed to re-parse song file: ${songFile.name}")
				IrrelevantFile(baseFile)
			}
			items[reparsed.id] = reparsed
		}

	fun clear() = items.clear()

	private inline fun <reified TCachedFileType : CachedFile> getMappedFiles(
		files: List<CachedFile>,
		filenames: Array<out String>
	): List<TCachedFileType> = filenames.map {
		files.filter { file ->
			file.normalizedName.equals(it.normalize(), ignoreCase = true)
		}
	}
		.flattenAll()
		.filterIsInstance<TCachedFileType>()

	fun getMappedAudioFiles(vararg filenames: String): List<AudioFile> =
		getMappedFiles(audioFiles, filenames)

	fun getMappedImageFiles(vararg filenames: String): List<ImageFile> =
		getMappedFiles(imageFiles, filenames)

	fun getReferencedFragmentFiles(
		cachedFile: CachedFile,
		visitedFragmentNames: MutableSet<String> = mutableSetOf()
	): List<FragmentFile> {
		val variableValues = mutableMapOf<String, MutableSet<String>>()
		if (cachedFile is SongFile) {
			variableValues.getOrPut(VariableTag.TITLE_VARIABLE) { mutableSetOf() }.add(cachedFile.title)
			variableValues.getOrPut(VariableTag.SYMTITLE_VARIABLE) { mutableSetOf() }
				.add(Utils.makeDefaultSymbolicTitle(cachedFile.title))
			cachedFile.variationSongInfo.values.forEach { info ->
				variableValues.getOrPut(VariableTag.BPM_VARIABLE) { mutableSetOf() }
					.add(VariableTag.formatBpm(info.bpm))
				variableValues.getOrPut(VariableTag.BPM_INTEGER_VARIABLE) { mutableSetOf() }
					.add(VariableTag.formatBpmInteger(info.bpm))
				KeySignatureDefinition.getKeySignature(
					info.key,
					info.firstChord,
					info.capo,
					info.transposes
				)?.also { keySig ->
					variableValues.getOrPut(VariableTag.KEY_VARIABLE) { mutableSetOf() }
						.add(keySig.getDisplayString(useUnicodeAccidentals = false, includeExplicitMajor = true))
					variableValues.getOrPut(VariableTag.KEY_UNICODE_VARIABLE) { mutableSetOf() }
						.add(keySig.getDisplayString(useUnicodeAccidentals = true, includeExplicitMajor = true))
					variableValues.getOrPut(VariableTag.KEY_TONIC_VARIABLE) { mutableSetOf() }
						.add(keySig.getTonicDisplayString(useUnicodeAccidentals = false))
					variableValues.getOrPut(VariableTag.KEY_TONIC_UNICODE_VARIABLE) { mutableSetOf() }
						.add(keySig.getTonicDisplayString(useUnicodeAccidentals = true))
					variableValues.getOrPut(VariableTag.KEY_MODE_VARIABLE) { mutableSetOf() }
						.add(keySig.mode)
					variableValues.getOrPut(VariableTag.KEY_MODE_NAME_VARIABLE) { mutableSetOf() }
						.add(keySig.modeName)
				}
			}
		}
		return collectReferencedFragmentFiles(
			cachedFile,
			visitedFragmentNames,
			variableValues,
			emptyList()
		)
	}

	private fun collectReferencedFragmentFiles(
		cachedFile: CachedFile,
		visitedFragmentNames: MutableSet<String>,
		variableValues: MutableMap<String, MutableSet<String>>,
		parameters: List<String>
	): List<FragmentFile> {
		if (!cachedFile.file.exists()) return emptyList()
		val result = mutableListOf<FragmentFile>()
		if (cachedFile is SongFile && visitedFragmentNames.add("global".normalize())) {
			val globalFragment = getFragment("Global")
			if (globalFragment != null) {
				result.add(globalFragment)
				result.addAll(
					collectReferencedFragmentFiles(
						globalFragment,
						visitedFragmentNames,
						variableValues,
						emptyList()
					)
				)
			}
		}
		val rawLines = cachedFile.file.readText().lines()
		for (rawLine in rawLines) {
			val trimmed = rawLine.trim()
			if (trimmed.isEmpty() || trimmed.startsWith('#'))
				continue

			var lineText = trimmed
			if (parameters.isNotEmpty()) {
				parameters.forEachIndexed { idx, param ->
					val placeholderRegex = Regex("""\[\[%${idx + 1}\??]]""", RegexOption.IGNORE_CASE)
					lineText = placeholderRegex.replace(lineText) { param }
				}
				lineText = CachedFile.UNRESOLVED_OPTIONAL_PARAM_REGEX.replace(lineText, "")
			}

			VARIABLE_TAG_REGEX.findAll(lineText).forEach { match ->
				val bits = match.groupValues[1].splitAndTrim(",")
				if (bits.isNotEmpty() && bits[0].isNotBlank()) {
					val varName = bits[0].lowercase()
					val varValue = if (bits.size > 1) bits.drop(1).joinToString(",") else ""
					variableValues.getOrPut(varName) { mutableSetOf() }.add(varValue)
				}
			}

			CachedFile.INCLUDE_TAG_REGEX.findAll(lineText).forEach { match ->
				val tagContent = match.groupValues[1].trim()
				val resolvedContents = expandVariablePlaceholders(tagContent, variableValues)
				for (resolvedContent in resolvedContents) {
					val tokens = resolvedContent.splitAndTrim(",")
					val rawFragmentName = tokens.firstOrNull() ?: ""
					val isOptionalInclude = rawFragmentName.endsWith("?")
					val fragmentName =
						if (isOptionalInclude) rawFragmentName.dropLast(1).trim() else rawFragmentName
					val normalized = fragmentName.normalize()
					val includeParams = tokens.drop(1)
					if (normalized.isNotBlank() && visitedFragmentNames.add(normalized)) {
						val fragmentFile = getFragment(fragmentName)
						if (fragmentFile != null) {
							result.add(fragmentFile)
							result.addAll(
								collectReferencedFragmentFiles(
									fragmentFile,
									visitedFragmentNames,
									variableValues,
									includeParams
								)
							)
						}
					}
				}
			}
		}
		return result
	}

	private fun expandVariablePlaceholders(
		text: String,
		variableValues: Map<String, Set<String>>,
		remainingDepth: Int = 8
	): List<String> {
		if (remainingDepth <= 0) return emptyList()
		val match = TextContentParser.PLACEHOLDER_REGEX.find(text) ?: return listOf(text)
		val rawName = match.groupValues[1].trim()
		val isOptional = rawName.endsWith("?")
		val cleanName = (if (isOptional) rawName.dropLast(1) else rawName).lowercase()
		val candidates = variableValues[cleanName]?.takeIf { it.isNotEmpty() }
			?: if (isOptional) setOf("") else return emptyList()
		val prefix = text.substring(0, match.range.first)
		val suffix = text.substring(match.range.last + 1)
		return candidates.flatMap { value ->
			expandVariablePlaceholders(prefix + value + suffix, variableValues, remainingDepth - 1)
		}
	}

	fun getFilesToRefresh(
		fileToRefresh: CachedFile?,
		includeDependencies: Boolean
	): List<CachedFile> =
		mutableListOf<CachedFile>().apply {
			if (fileToRefresh is SongFile && includeDependencies) {
				addAll(getReferencedFragmentFiles(fileToRefresh))
				add(fileToRefresh)
				addAll(fileToRefresh.variationSongInfo.values.flatMap {
					it.audioFiles.flatMap { audioFile ->
						getMappedAudioFiles(
							audioFile
						)
					}
				})
				addAll(fileToRefresh.imageFiles.flatMap { getMappedImageFiles(it) })
			} else if (fileToRefresh != null)
				add(fileToRefresh)
		}

	private fun getParentFolderIDs(subfolderID: String): Set<String> =
		// Get subfolder IDs ...
		((items[subfolderID] as? CachedFolder)?.subfolderIds ?: listOf())
			.toMutableSet().also { resultSet ->
				resultSet.toSet().forEach {
					resultSet.addAll(getParentFolderIDs(it))
				}
			}

	fun isFilterOnly(file: SongFile): Boolean =
	// If a FILE is marked as filter-only, then it SHOULD actually be shown if it is
		// in the root folder (in which case, there will be a blank ID).
		if (file.isFilterOnly)
			file.subfolderIds.any { it.isNotBlank() }
		// Now ... if any of the FOLDERS that the file is in contain a file called ".filter_only"
		// then we treat this file as "filter only". This also applies to any parent folders of
		// those folders.
		else
			file.subfolderIds.toMutableSet().apply {
				toSet().forEach {
					addAll(getParentFolderIDs(it))
				}
			}.let { folderIDs ->
				items.values.any {
					it.name.equals(
						FILTER_ONLY_FILENAME,
						true
					) && it.subfolderIds.count { id -> id.isNotBlank() } > 0 && it.subfolderIds.intersect(
						folderIDs
					).isNotEmpty()
				}
			}

	private fun getSubfolderIDs(folderID: String): Set<String> =
		folders.filter { it.subfolderIds.contains(folderID) }.map { it.id }.toMutableSet().apply {
			toSet().forEach {
				addAll(getSubfolderIDs(it))
			}
		}

	fun getSongsInFolder(folder: CachedFolder): List<SongFile> =
		mutableSetOf(folder.id).apply {
			toSet().forEach {
				addAll(getSubfolderIDs(it))
			}
		}.let { folderIDs ->
			songFiles.filter { it.subfolderIds.intersect(folderIDs).isNotEmpty() }
		}

	companion object {
		const val FILTER_ONLY_FILENAME = ".filter_only"

		// This MUST match the name in the default MIDI aliases resource file.
		private const val DEFAULT_MIDI_ALIAS_SET_NAME = "Defaults"
		private val VARIABLE_TAG_REGEX =
			Regex("""\{\s*(?:var|variable)\s*:\s*([^}]+)\}""", RegexOption.IGNORE_CASE)
	}
}
