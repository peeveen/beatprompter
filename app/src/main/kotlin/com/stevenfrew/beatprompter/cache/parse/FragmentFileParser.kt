package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.FragmentFile
import org.w3c.dom.Element

/**
 * Parser for fragment files. Checks if a text file starts with a {fragment: name} tag.
 */
class FragmentFileParser(private val cachedCloudFile: CachedFile) :
	ContentParser<FragmentFile> {

	override fun parse(element: Element?): FragmentFile {
		FragmentFile.readFragmentInfoFromAttributes(element, cachedCloudFile)?.also {
			return it
		}
		val rawContent = if (cachedCloudFile.file.exists()) cachedCloudFile.file.readText() else ""
		val firstLine = rawContent.split('\r', '\n').firstOrNull { it.trim().isNotEmpty() }?.trim() ?: ""
		val match = FragmentFile.FRAGMENT_HEADER_REGEX.find(firstLine)
			?: throw InvalidBeatPrompterFileException(R.string.noTitleFound)

		val fragmentName = match.groupValues[1].trim()
		if (fragmentName.isBlank()) {
			throw InvalidBeatPrompterFileException(R.string.noTitleFound)
		}

		return FragmentFile(cachedCloudFile, fragmentName, emptyList())
	}
}
