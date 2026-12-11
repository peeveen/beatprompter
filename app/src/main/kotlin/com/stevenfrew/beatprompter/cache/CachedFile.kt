package com.stevenfrew.beatprompter.cache

import com.stevenfrew.beatprompter.cache.parse.AudioFileParser
import com.stevenfrew.beatprompter.cache.parse.CircularIncludeException
import com.stevenfrew.beatprompter.cache.parse.FragmentFileParser
import com.stevenfrew.beatprompter.cache.parse.FragmentNotFoundException
import com.stevenfrew.beatprompter.cache.parse.ImageFileParser
import com.stevenfrew.beatprompter.cache.parse.IncludeException
import com.stevenfrew.beatprompter.cache.parse.InvalidBeatPrompterFileException
import com.stevenfrew.beatprompter.cache.parse.MidiAliasFileParser
import com.stevenfrew.beatprompter.cache.parse.SetListFileParser
import com.stevenfrew.beatprompter.cache.parse.SongInfoParser
import com.stevenfrew.beatprompter.cache.parse.TextContentProvider
import com.stevenfrew.beatprompter.storage.SuccessfulDownloadResult
import com.stevenfrew.beatprompter.util.normalize
import com.stevenfrew.beatprompter.util.removeControlCharacters
import com.stevenfrew.beatprompter.util.splitAndTrim
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import java.util.Date

/**
 * A description of a cached storage file. Basically a file on the filesystem, and relevant info about
 * it's source.
 */
open class CachedFile : CachedItem, TextContentProvider {
	val file: File
	val lastModified: Date
	val contentHash: String

	constructor(
		file: File,
		id: String,
		name: String,
		lastModified: Date,
		contentHash: String,
		subfolderIDs: List<String>
	) : super(id, name, subfolderIDs) {
		this.file = file
		this.contentHash = contentHash
		this.lastModified = lastModified
	}

	constructor(cachedFile: CachedFile) : this(
		cachedFile.file,
		cachedFile.id,
		cachedFile.name,
		cachedFile.lastModified,
		cachedFile.contentHash,
		cachedFile.subfolderIds
	)

	constructor(element: Element) : super(element) {
		lastModified = Date(element.getAttribute(CACHED_FILE_LAST_MODIFIED_ATTRIBUTE_NAME).toLong())
		file = File(element.getAttribute(CACHED_FILE_PATH_ATTRIBUTE_NAME))
		contentHash = element.getAttribute(CONTENT_HASH_ATTRIBUTE_NAME)
	}

	override fun writeToXML(doc: Document, element: Element) {
		super.writeToXML(doc, element)
		element.setAttribute(CACHED_FILE_PATH_ATTRIBUTE_NAME, file.absolutePath)
		element.setAttribute(CACHED_FILE_LAST_MODIFIED_ATTRIBUTE_NAME, "${lastModified.time}")
		element.setAttribute(CONTENT_HASH_ATTRIBUTE_NAME, contentHash)
	}

	companion object {
		private const val CACHED_FILE_PATH_ATTRIBUTE_NAME = "path"
		private const val CACHED_FILE_LAST_MODIFIED_ATTRIBUTE_NAME = "lastModified"
		private const val CONTENT_HASH_ATTRIBUTE_NAME = "contentHash"
		val INCLUDE_TAG_REGEX = Regex("""\{\s*include\s*:\s*([^}]*)\}""", RegexOption.IGNORE_CASE)
		val UNRESOLVED_OPTIONAL_PARAM_REGEX = Regex("""\[\[%[0-9]+\?]]""", RegexOption.IGNORE_CASE)

		fun applyFragmentParameters(
			fragSourceLines: List<SourceLine>,
			parameters: List<String>
		): List<SourceLine> =
			fragSourceLines.map { fragLine ->
				var fText = fragLine.text
				parameters.forEachIndexed { idx, param ->
					val placeholderRegex =
						Regex("""\[\[%${idx + 1}\??]]""", RegexOption.IGNORE_CASE)
					fText = placeholderRegex.replace(fText) { param }
				}
				fText = UNRESOLVED_OPTIONAL_PARAM_REGEX.replace(fText, "")
				fragLine.copy(text = fText)
			}

		fun createCachedCloudFile(result: SuccessfulDownloadResult): CachedFile =
			try {
				AudioFileParser(result.cachedCloudFile).parse()
			} catch (_: InvalidBeatPrompterFileException) {
				try {
					ImageFileParser(result.cachedCloudFile).parse()
				} catch (_: InvalidBeatPrompterFileException) {
					try {
						FragmentFileParser(result.cachedCloudFile).parse()
					} catch (_: InvalidBeatPrompterFileException) {
						try {
							MidiAliasFileParser(result.cachedCloudFile).parse()
						} catch (_: InvalidBeatPrompterFileException) {
							try {
								SongInfoParser(result.cachedCloudFile).parse()
							} catch (_: InvalidBeatPrompterFileException) {
								try {
									SetListFileParser(result.cachedCloudFile).parse()
								} catch (_: InvalidBeatPrompterFileException) {
									IrrelevantFile(result.cachedCloudFile)
								}
							}
						}
					}
				}
			}

		fun expandIncludes(
			lines: List<SourceLine>,
			includeStack: Set<String>,
			includeErrors: MutableList<IncludeException>
		): List<SourceLine> {
			val result = mutableListOf<SourceLine>()
			for (sourceLine in lines) {
				val text = sourceLine.text
				val matches = INCLUDE_TAG_REGEX.findAll(text).toList()
				if (matches.isEmpty()) {
					result.add(sourceLine)
				} else {
					var lineExpanded = false
					var currentLineText = text
					val expandedLinesForThisSourceLine = mutableListOf<SourceLine>()

					for (match in matches) {
						val fullTag = match.value
						val tagContent = match.groupValues[1].trim()
						val tokens = tagContent.splitAndTrim(",")
						val rawFragmentName = tokens.firstOrNull() ?: ""
						val isOptionalInclude = rawFragmentName.endsWith("?")
						val fragmentName =
							if (isOptionalInclude) rawFragmentName.dropLast(1).trim() else rawFragmentName
						val parameters = tokens.drop(1)
						val normalized = fragmentName.normalize()

						if (includeStack.contains(normalized)) {
							includeErrors.add(CircularIncludeException(fragmentName, sourceLine))
							currentLineText = currentLineText.replace(fullTag, "")
						} else {
							val fragmentFile = Cache.getFragment(fragmentName)
							if (fragmentFile == null) {
								if (!isOptionalInclude)
									includeErrors.add(FragmentNotFoundException(fragmentName, sourceLine))
								currentLineText = currentLineText.replace(fullTag, "")
							} else {
								val fragSourceLines =
									applyFragmentParameters(fragmentFile.getRawSourceLines(), parameters)
								val expandedFragLines = expandIncludes(
									fragSourceLines,
									includeStack + normalized,
									includeErrors
								)
								val tagIndex = currentLineText.indexOf(fullTag)
								val prefix = currentLineText.substring(0, tagIndex)
								val suffix = currentLineText.substring(tagIndex + fullTag.length)

								if (expandedFragLines.isEmpty()) {
									val newText = prefix + suffix
									if (newText.isNotBlank()) {
										expandedLinesForThisSourceLine.add(sourceLine.copy(text = newText))
										lineExpanded = true
									}
								} else if (expandedFragLines.size == 1) {
									val firstFrag = expandedFragLines.first()
									expandedLinesForThisSourceLine.add(firstFrag.copy(text = prefix + firstFrag.text + suffix))
									lineExpanded = true
								} else {
									expandedFragLines.forEachIndexed { idx, fragLine ->
										when (idx) {
											0 -> expandedLinesForThisSourceLine.add(fragLine.copy(text = prefix + fragLine.text))
											expandedFragLines.size - 1 -> expandedLinesForThisSourceLine.add(
												fragLine.copy(
													text = fragLine.text + suffix
												)
											)

											else -> expandedLinesForThisSourceLine.add(fragLine)
										}
									}
									lineExpanded = true
								}
							}
						}
					}
					if (lineExpanded) {
						result.addAll(expandedLinesForThisSourceLine)
					} else {
						result.add(sourceLine.copy(text = currentLineText))
					}
				}
			}
			return result
		}
	}

	open val isSongFile: Boolean = true
	val includeErrors = mutableListOf<IncludeException>()

	override fun getUnexpandedSourceLines(): List<SourceLine> {
		if (!file.exists()) return emptyList()
		val rawLines = file.readText().removeControlCharacters().lines()
			.mapIndexed { idx, line -> SourceLine(line, idx + 1, null) }
		return if (isSongFile)
			listOf(SourceLine("{include: Global?}", 1, null)) + rawLines
		else
			rawLines
	}

	override fun getSourceLines(): List<SourceLine> {
		includeErrors.clear()
		val initialLines = getUnexpandedSourceLines()
		return if (initialLines.isEmpty())
			emptyList()
		else
			expandIncludes(initialLines, emptySet(), includeErrors)
	}

	override fun getContent(): String {
		return getSourceLines().joinToString("\n") { it.text }
	}
}
