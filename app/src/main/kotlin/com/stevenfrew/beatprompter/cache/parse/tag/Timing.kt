package com.stevenfrew.beatprompter.cache.parse.tag

@Target(AnnotationTarget.CLASS)
/**
 * Annotation for a tag that affects beat timing, audio playback, line count, or song structure,
 * so parsing errors on this tag block auto-sync.
 */
annotation class Timing
