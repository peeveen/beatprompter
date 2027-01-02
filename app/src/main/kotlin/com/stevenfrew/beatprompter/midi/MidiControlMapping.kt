package com.stevenfrew.beatprompter.midi

enum class MidiControlAction {
	PageDown,
	PageUp,
	LineDown,
	LineUp,
	Left,
	Right,
	Volume,
	DrumNextPattern,
	DrumPreviousPattern,
	DrumSelectPattern,
	DrumFill,
	DrumBreak,
	DrumEnd
}

data class MidiControlMapping(
	val controller: Int,
	val value: Int? = null,
	val channel: Int? = null
) {
	fun matches(
		incomingController: Byte,
		incomingValue: Byte,
		incomingChannel: Byte,
		ignoreValue: Boolean = false
	): Boolean {
		val cc = incomingController.toInt() and 0x7F
		val v = incomingValue.toInt() and 0x7F
		val ch = incomingChannel.toInt() and 0x0F
		if (cc != controller)
			return false
		if (channel != null && ch != channel)
			return false
		if (!ignoreValue && value != null && v != value)
			return false
		return true
	}

	fun serialize(): String {
		val ch = channel?.toString() ?: ANY_TOKEN
		val v = value?.toString() ?: ANY_TOKEN
		return "$ch,$controller,$v"
	}

	fun formatDisplay(
		anyChannelLabel: String,
		anyValueLabel: String,
		includeValue: Boolean
	): String {
		val chStr = if (channel != null) "Ch ${channel + 1}" else anyChannelLabel
		return if (includeValue) {
			val valStr = value?.toString() ?: anyValueLabel
			"$chStr · CC $controller = $valStr"
		} else
			"$chStr · CC $controller"
	}

	companion object {
		private const val ANY_TOKEN = "*"
		private const val BANK_SELECT_MSB_CC = 0
		private const val BANK_SELECT_LSB_CC = 32

		fun isReservedBankSelectController(controller: Int): Boolean =
			controller == BANK_SELECT_MSB_CC || controller == BANK_SELECT_LSB_CC

		fun parse(raw: String?): MidiControlMapping? {
			if (raw.isNullOrBlank())
				return null
			val parts = raw.split(",")
			if (parts.size != 3)
				return null
			val channel = if (parts[0] == ANY_TOKEN)
				null
			else
				parts[0].toIntOrNull()?.takeIf { it in 0..15 } ?: return null
			val controller = parts[1].toIntOrNull()?.takeIf {
				it in 0..127 && !isReservedBankSelectController(it)
			} ?: return null
			val value = if (parts[2] == ANY_TOKEN)
				null
			else
				parts[2].toIntOrNull()?.takeIf { it in 0..127 } ?: return null
			return MidiControlMapping(controller, value, channel)
		}

		fun ccValueToVolumePercent(value: Byte): Int =
			(((value.toInt() and 0x7F) * 100) + 63) / 127
	}
}

data class MidiControlMappings(
	val pageDown: MidiControlMapping? = null,
	val pageUp: MidiControlMapping? = null,
	val lineDown: MidiControlMapping? = null,
	val lineUp: MidiControlMapping? = null,
	val left: MidiControlMapping? = null,
	val right: MidiControlMapping? = null,
	val volume: MidiControlMapping? = null,
	val drumNextPattern: MidiControlMapping? = null,
	val drumPreviousPattern: MidiControlMapping? = null,
	val drumSelectPattern: MidiControlMapping? = null,
	val drumFill: MidiControlMapping? = null,
	val drumBreak: MidiControlMapping? = null,
	val drumEnd: MidiControlMapping? = null
) {
	fun matchingActions(
		controller: Byte,
		value: Byte,
		channel: Byte
	): List<MidiControlAction> = buildList {
		if (pageDown?.matches(controller, value, channel) == true) add(MidiControlAction.PageDown)
		if (pageUp?.matches(controller, value, channel) == true) add(MidiControlAction.PageUp)
		if (lineDown?.matches(controller, value, channel) == true) add(MidiControlAction.LineDown)
		if (lineUp?.matches(controller, value, channel) == true) add(MidiControlAction.LineUp)
		if (left?.matches(controller, value, channel) == true) add(MidiControlAction.Left)
		if (right?.matches(controller, value, channel) == true) add(MidiControlAction.Right)
		if (volume?.matches(controller, value, channel, ignoreValue = true) == true)
			add(MidiControlAction.Volume)
		if (drumNextPattern?.matches(controller, value, channel) == true)
			add(MidiControlAction.DrumNextPattern)
		if (drumPreviousPattern?.matches(controller, value, channel) == true)
			add(MidiControlAction.DrumPreviousPattern)
		if (drumSelectPattern?.matches(controller, value, channel, ignoreValue = true) == true)
			add(MidiControlAction.DrumSelectPattern)
		if (drumFill?.matches(controller, value, channel) == true)
			add(MidiControlAction.DrumFill)
		if (drumBreak?.matches(controller, value, channel) == true)
			add(MidiControlAction.DrumBreak)
		if (drumEnd?.matches(controller, value, channel) == true)
			add(MidiControlAction.DrumEnd)
	}
}
