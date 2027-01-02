package com.stevenfrew.beatprompter.drums

/**
 * Default General MIDI (GM) drum note mappings used as a fallback when a [DrumKitPiece] does not
 * declare explicit `note=` / `notes=` MIDI note numbers.
 */
object GmDrumMap {
	private val noteToPieceAliases: Map<Int, Set<String>> = mapOf(
		35 to setOf("kick", "bd", "bass", "bassdrum", "bass_drum", "kick2"),
		36 to setOf("kick", "bd", "bass", "bassdrum", "bass_drum", "kick1"),
		37 to setOf("sidestick", "side_stick", "rim", "rimshot", "crossstick", "cross_stick"),
		38 to setOf("snare", "sd", "snaredrum", "snare_drum", "snare1"),
		39 to setOf("clap", "handclap", "hand_clap"),
		40 to setOf("snare", "sd", "snaredrum", "snare_drum", "snare2"),
		41 to setOf("tom_floor", "floor_tom", "floortom", "tom_low_floor", "tom4"),
		42 to setOf("hh_closed", "hihat_closed", "closed_hihat", "closed_hh", "chh", "hhc", "hihat", "hh"),
		43 to setOf("tom_floor", "floor_tom", "floortom", "tom3", "tom_low"),
		44 to setOf("hh_pedal", "hihat_pedal", "pedal_hihat", "pedal_hh", "phh", "hh_closed", "hihat_closed"),
		45 to setOf("tom_low", "low_tom", "tom3", "tom2"),
		46 to setOf("hh_open", "hihat_open", "open_hihat", "open_hh", "ohh", "hho"),
		47 to setOf("tom_mid", "mid_tom", "tom2"),
		48 to setOf("tom_mid", "mid_tom", "tom_hi_mid", "tom1", "tom2"),
		49 to setOf("crash", "crash1", "crash_cymbal"),
		50 to setOf("tom_high", "high_tom", "tom1"),
		51 to setOf("ride", "ride1", "ride_cymbal"),
		52 to setOf("china", "chinese", "china_cymbal"),
		53 to setOf("ride_bell", "bell"),
		54 to setOf("tambourine", "tamb"),
		55 to setOf("splash", "splash_cymbal"),
		56 to setOf("cowbell"),
		57 to setOf("crash2", "crash"),
		59 to setOf("ride2", "ride")
	)

	/** Returns the normalized piece name aliases associated with GM MIDI [note], if any. */
	fun aliasesForNote(note: Int): Set<String> = noteToPieceAliases[note] ?: emptySet()
}
