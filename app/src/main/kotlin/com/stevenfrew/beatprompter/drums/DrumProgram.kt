package com.stevenfrew.beatprompter.drums

import com.stevenfrew.beatprompter.util.normalize

/**
 * Parsed representation of a drum pattern file containing an optional [intro] and [outro] plus
 * named [patterns], [fills], and [transitions] in their declared order.
 */
data class DrumProgram(
	val name: String,
	val kitName: String,
	val intro: DrumSequence?,
	val patterns: Map<String, DrumSequence>,
	val patternOrder: List<String>,
	val fills: Map<String, DrumSequence>,
	val fillOrder: List<String>,
	val transitions: Map<String, DrumSequence>,
	val transitionOrder: List<String>,
	val outro: DrumSequence?,
	val defaultFillBehavior: DrumFillBehavior = DrumFillBehavior.Cycle,
	val defaultBreakBehavior: DrumBreakBehavior = DrumBreakBehavior.Ring,
	val defaultBpm: Double = 0.0
) {
	val normalizedName: String = name.normalize()
	val normalizedKitName: String = kitName.normalize()

	val allSequences: List<DrumSequence>
		get() = buildList {
			intro?.let { add(it) }
			addAll(patterns.values)
			addAll(fills.values)
			addAll(transitions.values)
			outro?.let { add(it) }
		}

	fun getPattern(id: String): DrumSequence? = patterns[id.normalize()]

	/**
	 * Resolves a 1-based pattern number, matching an explicit numeric pattern ID first before
	 * falling back to its position in [patternOrder].
	 */
	fun getPatternByNumber(oneBasedIndex: Int): DrumSequence? {
		if (oneBasedIndex < 1)
			return null
		val byName = patterns[oneBasedIndex.toString().normalize()]
		if (byName != null)
			return byName
		val key = patternOrder.getOrNull(oneBasedIndex - 1) ?: return null
		return patterns[key]
	}

	/**
	 * Returns the next pattern ID after [currentPatternId] in declaration order (wrapping around),
	 * or the first pattern if [currentPatternId] is null or unknown.
	 */
	fun getNextPatternId(currentPatternId: String?): String? {
		if (patternOrder.isEmpty())
			return null
		if (currentPatternId == null)
			return patternOrder.first()
		val idx = patternOrder.indexOf(currentPatternId.normalize())
		return if (idx < 0)
			patternOrder.first()
		else
			patternOrder[(idx + 1) % patternOrder.size]
	}

	/**
	 * Returns the previous pattern ID before [currentPatternId] in declaration order (wrapping around),
	 * or the first pattern if [currentPatternId] is null or unknown.
	 */
	fun getPreviousPatternId(currentPatternId: String?): String? {
		if (patternOrder.isEmpty())
			return null
		if (currentPatternId == null)
			return patternOrder.first()
		val idx = patternOrder.indexOf(currentPatternId.normalize())
		return if (idx < 0)
			patternOrder.first()
		else
			patternOrder[Math.floorMod(idx - 1, patternOrder.size)]
	}

	fun getFill(id: String): DrumSequence? = fills[id.normalize()]

	/**
	 * Returns fills explicitly associated with [patternId], or all fills in declaration order if none
	 * are specified on the pattern.
	 */
	fun getFillsForPattern(patternId: String?): List<DrumSequence> {
		val pattern = patternId?.let { patterns[it.normalize()] }
		if (pattern != null && pattern.associatedFills.isNotEmpty())
			return pattern.associatedFills.mapNotNull { fills[it.normalize()] }
		return fillOrder.mapNotNull { fills[it] }
	}

	/**
	 * Resolves an explicit `from->to` (or `from→to`) transition between [fromPatternId] and
	 * [toPatternId], or null if none is defined.
	 */
	fun getDirectTransition(fromPatternId: String, toPatternId: String): DrumSequence? =
		transitions[normalizeTransitionId("$fromPatternId->$toPatternId")]

	/**
	 * Resolves the transition sequence leading from [fromPatternId] into [toPatternId], checking
	 * an explicit `from->to` (or `from→to`) transition first, then source/target associated
	 * transitions, then the first declared transition (unless disabled via `transitions=none`).
	 */
	fun getTransition(fromPatternId: String?, toPatternId: String): DrumSequence? {
		val fromNorm = fromPatternId?.normalize()
		val toNorm = toPatternId.normalize()
		if (fromNorm != null) {
			getDirectTransition(fromNorm, toNorm)?.let { return it }
			val fromPattern = patterns[fromNorm]
			if (fromPattern != null) {
				if (fromPattern.disableDefaultTransition)
					return null
				fromPattern.associatedTransitions.firstNotNullOfOrNull {
					transitions[normalizeTransitionId(it)]
				}?.let { return it }
			}
		}
		val toPattern = patterns[toNorm]
		if (toPattern != null && !toPattern.disableDefaultTransition)
			toPattern.associatedTransitions.firstNotNullOfOrNull {
				transitions[normalizeTransitionId(it)]
			}?.let { return it }
		return transitionOrder.firstOrNull()?.let { transitions[it] }
	}

	companion object {
		private val TRANSITION_ARROW_REGEX = Regex("""\s*(?:->|\u2192)\s*""")

		/**
		 * Normalizes a transition identifier so both ASCII `->` and Unicode `→` (with optional
		 * surrounding whitespace) map to the canonical `from->to` key.
		 */
		fun normalizeTransitionId(id: String): String =
			id.normalize().replace(TRANSITION_ARROW_REGEX, "->")
	}
}
