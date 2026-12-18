package com.stevenfrew.beatprompter.cache.parse.tag

@Target(AnnotationTarget.CLASS)
/**
 * Annotation that tells the parser that this tag cannot share a line with other content.
 */
annotation class NoOtherLineContent(
	val disallowedContent: DisallowedLineContent = DisallowedLineContent.Anything
)
