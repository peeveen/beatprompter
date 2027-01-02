package com.stevenfrew.beatprompter.cache.parse.tag.find

import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.song.CommentTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.DrumBreakTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.DrumFillTag
import com.stevenfrew.beatprompter.util.splitAndTrim

/**
 * Finds directive tags, i.e. those that are inside curly brackets.
 */
object DirectiveFinder
	: EnclosedTagFinder(
	'{',
	'}',
	Type.Directive,
	false,
	true
) {
	// We made this dumb decision to format the comment tag this way.
	// We're stuck with it. Let's reparse it for the new file parsing system.
	private val commentTagNamesWithAudienceMarkers = CommentTag::class
		.annotations
		.asSequence()
		.filterIsInstance<TagName>()
		.map { it.names.toList() }
		.flatMap { it.asSequence() }
		.map { "$it${CommentTag.AUDIENCE_SEPARATOR}" }
		.toList()

	// Allow parameterless {drum_fill} and {drum_break} tags to carry a beat offset directly,
	// e.g. {drum_fill;>>} or {drum_break;<<<}.
	private val drumActionTagNames = listOf(
		DrumFillTag::class,
		DrumBreakTag::class
	).flatMap { cls ->
		cls.annotations.filterIsInstance<TagName>().flatMap { it.names.toList() }
	}.map { it.lowercase() }.toSet()

	override fun findTag(text: String): FoundTag? =
		super.findTag(text)?.let { foundTag ->
			val semiIndex = if (foundTag.value.isEmpty()) foundTag.name.indexOf(';') else -1
			when {
				commentTagNamesWithAudienceMarkers.any { foundTag.name.startsWith(it) } -> {
					val newAudience = foundTag
						.name
						.splitAndTrim(CommentTag.AUDIENCE_SEPARATOR)
						.asSequence()
						.drop(1)
						.joinToString(CommentTag.AUDIENCE_SEPARATOR)
					FoundTag(
						foundTag.start,
						foundTag.end,
						"comment",
						"$newAudience${CommentTag.AUDIENCE_END_MARKER}${foundTag.value}",
						foundTag.type
					)
				}

				semiIndex > 0 && foundTag.name.substring(0, semiIndex).trim().lowercase() in drumActionTagNames ->
					FoundTag(
						foundTag.start,
						foundTag.end,
						foundTag.name.substring(0, semiIndex).trim(),
						foundTag.name.substring(semiIndex),
						foundTag.type
					)

				else -> foundTag
			}
		}
}
