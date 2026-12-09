package com.stevenfrew.beatprompter.cache

import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.util.normalize
import com.stevenfrew.beatprompter.util.removeControlCharacters
import org.w3c.dom.Document
import org.w3c.dom.Element

@CacheXmlTag("fragment")
/**
 * A fragment (include) file in our cache.
 */
class FragmentFile internal constructor(
	cachedFile: CachedFile,
	val fragmentName: String,
	errors: List<ContentParsingError>
) : CachedTextFile(cachedFile, errors) {
	val normalizedFragmentName: String = fragmentName.normalize()

	fun getRawContent(): String {
		val text = if (file.exists()) file.readText().removeControlCharacters() else ""
		val match = FRAGMENT_HEADER_REGEX.find(text)
		return if (match != null)
			text.substring(match.range.last + 1).trimStart('\r', '\n')
		else
			text
	}

	fun getRawSourceLines(): List<SourceLine> {
		if (!file.exists()) return emptyList()
		val rawLines = file.readText().removeControlCharacters().lines()
		var headerFound = false
		val result = mutableListOf<SourceLine>()
		rawLines.forEachIndexed { idx, lineStr ->
			val lineNum = idx + 1
			if (!headerFound) {
				val trimmed = lineStr.trim()
				if (trimmed.isNotEmpty() && !trimmed.startsWith('#')) {
					val match = FRAGMENT_HEADER_REGEX.find(trimmed)
					if (match != null) {
						headerFound = true
						return@forEachIndexed
					}
				}
			}
			result.add(SourceLine(lineStr, lineNum, fragmentName))
		}
		return result
	}

	override fun writeToXML(doc: Document, element: Element) {
		super.writeToXML(doc, element)
		element.setAttribute(FRAGMENT_NAME_ATTRIBUTE, fragmentName)
	}

	companion object {
		private const val FRAGMENT_NAME_ATTRIBUTE = "fragmentName"
		val FRAGMENT_HEADER_REGEX = Regex("""\{\s*fragment\s*:\s*([^}]+)\}""", RegexOption.IGNORE_CASE)

		fun readFragmentInfoFromAttributes(element: Element?, cachedFile: CachedFile): FragmentFile? =
			if (element?.hasAttribute(FRAGMENT_NAME_ATTRIBUTE) == true) {
				val fragmentName = element.getAttribute(FRAGMENT_NAME_ATTRIBUTE)
				FragmentFile(cachedFile, fragmentName, emptyList())
			} else null
	}
}
