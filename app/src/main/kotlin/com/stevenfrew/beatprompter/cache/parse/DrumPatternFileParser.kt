package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.DrumPatternFile
import com.stevenfrew.beatprompter.cache.parse.tag.drums.BreakBehaviorTag
import com.stevenfrew.beatprompter.cache.parse.tag.drums.DrumBpmTag
import com.stevenfrew.beatprompter.cache.parse.tag.drums.DrumFileTag
import com.stevenfrew.beatprompter.cache.parse.tag.drums.DrumKitRefTag
import com.stevenfrew.beatprompter.cache.parse.tag.drums.DrumSectionTag
import com.stevenfrew.beatprompter.cache.parse.tag.drums.FillBehaviorTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.DirectiveFinder
import com.stevenfrew.beatprompter.drums.DrumBreakBehavior
import com.stevenfrew.beatprompter.drums.DrumFillBehavior
import com.stevenfrew.beatprompter.drums.DrumHit
import com.stevenfrew.beatprompter.drums.DrumProgram
import com.stevenfrew.beatprompter.drums.DrumSectionKind
import com.stevenfrew.beatprompter.drums.DrumSequence
import com.stevenfrew.beatprompter.util.normalize

/**
 * Parses a drum pattern text file (`{drum_file:...}`, `{kit:...}`, section tags, and ASCII step grids)
 * into a [DrumPatternFile].
 */
@ParseTags(
	DrumFileTag::class,
	DrumKitRefTag::class,
	DrumBpmTag::class,
	FillBehaviorTag::class,
	BreakBehaviorTag::class,
	DrumSectionTag::class
)
class DrumPatternFileParser(private val cachedCloudFile: CachedFile) :
	TextContentParser<DrumPatternFile>(cachedCloudFile, true, false, false, DirectiveFinder) {
	private var drumFileName: String? = null
	private var drumFileLineNumber: Int = 1
	private var kitName: String? = null
	private var defaultBpm: Double = 0.0
	private var defaultFillBehavior = DrumFillBehavior.Cycle
	private var defaultBreakBehavior = DrumBreakBehavior.Ring

	private var intro: DrumSequence? = null
	private var outro: DrumSequence? = null
	private val patterns = LinkedHashMap<String, DrumSequence>()
	private val patternOrder = mutableListOf<String>()
	private val fills = LinkedHashMap<String, DrumSequence>()
	private val fillOrder = mutableListOf<String>()
	private val transitions = LinkedHashMap<String, DrumSequence>()
	private val transitionOrder = mutableListOf<String>()

	private var currentSection: DrumSectionTag? = null
	private var currentExpectedSteps: Int? = null
	private var currentMaxSteps: Int = 0
	private val currentHits = mutableListOf<DrumHit>()

	private fun finishCurrentSection() {
		val section = currentSection ?: return
		val totalSteps = currentMaxSteps
		if (totalSteps > 0 || section.midiFilename != null) {
			val seq = DrumSequence(
				kind = section.kind,
				id = section.sectionId,
				subdivision = section.subdivision,
				totalSteps = totalSteps,
				swing = section.swing,
				hits = currentHits.sortedBy { it.stepIndex },
				associatedFills = section.associatedFills,
				associatedTransitions = section.associatedTransitions,
				disableDefaultTransition = section.disableDefaultTransition,
				lineNumber = section.lineNumber,
				midiFilename = section.midiFilename,
				explicitLengthInBeats = section.explicitBeats
			)
			val key = seq.normalizedId
			when (section.kind) {
				DrumSectionKind.Intro -> intro = seq
				DrumSectionKind.Outro -> outro = seq
				DrumSectionKind.Pattern -> {
					if (!patterns.containsKey(key))
						patternOrder.add(key)
					patterns[key] = seq
				}
				DrumSectionKind.Fill -> {
					if (!fills.containsKey(key))
						fillOrder.add(key)
					fills[key] = seq
				}
				DrumSectionKind.Transition -> {
					if (!transitions.containsKey(key))
						transitionOrder.add(key)
					transitions[key] = seq
				}
			}
		}
		currentSection = null
		currentExpectedSteps = null
		currentMaxSteps = 0
		currentHits.clear()
	}

	override fun parseLine(line: TextContentLine<DrumPatternFile>): Boolean {
		line.tags.asSequence().apply {
			filterIsInstance<DrumFileTag>().firstOrNull()?.also {
				drumFileName = it.drumFileName
				drumFileLineNumber = it.lineNumber
			}
			filterIsInstance<DrumKitRefTag>().firstOrNull()?.also {
				kitName = it.kitName
			}
			filterIsInstance<DrumBpmTag>().firstOrNull()?.also {
				defaultBpm = it.bpm
			}
			filterIsInstance<FillBehaviorTag>().firstOrNull()?.also {
				defaultFillBehavior = it.behavior
			}
			filterIsInstance<BreakBehaviorTag>().firstOrNull()?.also {
				defaultBreakBehavior = it.behavior
			}
			filterIsInstance<DrumSectionTag>().firstOrNull()?.also {
				finishCurrentSection()
				currentSection = it
			}
		}

		val remainingText = line.lineWithNoTags.trim()
		if (remainingText.isNotEmpty())
			parseGridLine(remainingText, line.lineNumber, line.sourceFile)
		return true
	}

	private fun parseGridLine(text: String, lineNumber: Int, sourceFile: String?) {
		val section = currentSection
		if (section == null) {
			addError(ContentParsingError(lineNumber, sourceFile, R.string.drum_file_grid_outside_section))
			return
		}
		if (section.midiFilename != null) {
			addError(ContentParsingError(lineNumber, sourceFile, R.string.drum_file_grid_in_midi_section))
			return
		}
		val colonIdx = text.indexOf(':')
		if (colonIdx <= 0) {
			addError(ContentParsingError(lineNumber, sourceFile, R.string.drum_file_invalid_grid_line, text))
			return
		}
		val pieceName = text.substring(0, colonIdx).trim()
		val gridPart = text.substring(colonIdx + 1)
		if (pieceName.isBlank()) {
			addError(ContentParsingError(lineNumber, sourceFile, R.string.drum_file_invalid_grid_line, text))
			return
		}

		var stepIndex = 0
		for (ch in gridPart) {
			if (ch.isWhitespace() || ch == '|')
				continue
			val velocity = parseStepVelocity(ch)
			if (velocity == null)
				addError(ContentParsingError(lineNumber, sourceFile, R.string.drum_file_invalid_step_char, ch.toString()))
			else if (velocity > 0f)
				currentHits.add(DrumHit(pieceName, stepIndex, velocity, lineNumber))
			stepIndex++
		}

		if (stepIndex == 0) {
			addError(ContentParsingError(lineNumber, sourceFile, R.string.drum_file_invalid_grid_line, text))
			return
		}
		val expected = currentExpectedSteps
		if (expected == null)
			currentExpectedSteps = stepIndex
		else if (stepIndex != expected)
			addError(
				ContentParsingError(
					lineNumber,
					sourceFile,
					R.string.drum_file_mismatched_step_count,
					stepIndex,
					expected
				)
			)
		if (stepIndex > currentMaxSteps)
			currentMaxSteps = stepIndex
	}

	override fun getResult(): DrumPatternFile {
		finishCurrentSection()
		val name = drumFileName
			?: throw InvalidBeatPrompterFileException(R.string.drum_file_no_name_defined)
		val resolvedKit = kitName ?: ""
		if (resolvedKit.isBlank())
			addError(ContentParsingError(drumFileLineNumber, R.string.drum_file_no_kit_defined))
		if (patterns.isEmpty())
			addError(ContentParsingError(drumFileLineNumber, R.string.drum_file_no_patterns_defined))

		patterns.values.forEach { pattern ->
			pattern.associatedFills.forEach { fillRef ->
				if (!fills.containsKey(fillRef.normalize()))
					addError(
						ContentParsingError(
							pattern.lineNumber,
							R.string.drum_file_unknown_fill_ref,
							pattern.id,
							fillRef
						)
					)
			}
			pattern.associatedTransitions.forEach { transRef ->
				if (!transitions.containsKey(DrumProgram.normalizeTransitionId(transRef)))
					addError(
						ContentParsingError(
							pattern.lineNumber,
							R.string.drum_file_unknown_transition_ref,
							pattern.id,
							transRef
						)
					)
			}
		}

		val program = DrumProgram(
			name = name,
			kitName = resolvedKit,
			intro = intro,
			patterns = patterns.toMap(),
			patternOrder = patternOrder.toList(),
			fills = fills.toMap(),
			fillOrder = fillOrder.toList(),
			transitions = transitions.toMap(),
			transitionOrder = transitionOrder.toList(),
			outro = outro,
			defaultFillBehavior = defaultFillBehavior,
			defaultBreakBehavior = defaultBreakBehavior,
			defaultBpm = defaultBpm
		)
		return DrumPatternFile(cachedCloudFile, program, errors)
	}

	companion object {
		fun parseStepVelocity(ch: Char): Float? = when (ch) {
			'.', '-' -> 0.0f
			'g', 'G' -> 0.35f
			'x', 'o' -> 0.75f
			'X', 'O' -> 1.0f
			in '1'..'9' -> (ch - '0') / 9.0f
			else -> null
		}
	}
}
