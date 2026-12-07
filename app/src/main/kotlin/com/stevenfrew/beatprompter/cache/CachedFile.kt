package com.stevenfrew.beatprompter.cache

import com.stevenfrew.beatprompter.cache.parse.AudioFileParser
import com.stevenfrew.beatprompter.cache.parse.CircularIncludeException
import com.stevenfrew.beatprompter.cache.parse.FragmentFileParser
import com.stevenfrew.beatprompter.cache.parse.FragmentNotFoundException
import com.stevenfrew.beatprompter.cache.parse.IncludeException
import com.stevenfrew.beatprompter.cache.parse.ImageFileParser
import com.stevenfrew.beatprompter.cache.parse.InvalidBeatPrompterFileException
import com.stevenfrew.beatprompter.cache.parse.MidiAliasFileParser
import com.stevenfrew.beatprompter.cache.parse.SetListFileParser
import com.stevenfrew.beatprompter.cache.parse.SongInfoParser
import com.stevenfrew.beatprompter.cache.parse.TextContentProvider
import com.stevenfrew.beatprompter.storage.SuccessfulDownloadResult
import com.stevenfrew.beatprompter.util.normalize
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
		val INCLUDE_TAG_REGEX = Regex("""\{\s*include\s*:\s*([^}]+)\}""", RegexOption.IGNORE_CASE)
		val UNRESOLVED_OPTIONAL_PARAM_REGEX = Regex("""\[\[%[0-9]+\?]]""", RegexOption.IGNORE_CASE)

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
			text: String,
			includeStack: Set<String>,
			includeErrors: MutableList<IncludeException>
		): String {
			var result = text
			INCLUDE_TAG_REGEX.findAll(text).forEach { match ->
				val fullTag = match.value
				val tagContent = match.groupValues[1].trim()
				val tokens = tagContent.splitAndTrim(",")
				val fragmentName = tokens.firstOrNull() ?: ""
				val parameters = tokens.drop(1)
				val normalized = fragmentName.normalize()

				if (includeStack.contains(normalized)) {
					includeErrors.add(CircularIncludeException(fragmentName))
					result = result.replace(fullTag, "")
				} else {
					val fragmentFile = Cache.getFragment(fragmentName)
					if (fragmentFile == null) {
						includeErrors.add(FragmentNotFoundException(fragmentName))
						result = result.replace(fullTag, "")
					} else {
						var fragmentRaw = fragmentFile.getRawContent()
						parameters.forEachIndexed { idx, param ->
							val placeholderRegex = Regex("""\[\[%${idx + 1}\??]]""", RegexOption.IGNORE_CASE)
							fragmentRaw = placeholderRegex.replace(fragmentRaw) { param }
						}
						fragmentRaw = UNRESOLVED_OPTIONAL_PARAM_REGEX.replace(fragmentRaw, "")
						val fragmentContent = expandIncludes(
							fragmentRaw,
							includeStack + normalized,
							includeErrors
						)
						result = result.replace(fullTag, fragmentContent)
					}
				}
			}
			return result
		}
	}

	val includeErrors = mutableListOf<IncludeException>()

	override fun getContent(): String {
		includeErrors.clear()
		if (!file.exists()) return ""
		val rawText = file.readText()
		return expandIncludes(rawText, emptySet(), includeErrors)
	}
}
