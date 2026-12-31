package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.Timing
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type
import com.stevenfrew.beatprompter.util.splitAndTrim

@Timing
@TagName("var", "variable")
@TagType(Type.Directive)
/**
 * Tag that defines an ad-hoc variable value.
 */
class VariableTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String,
	sourceFile: String? = null
) : ValueTag(name, lineNumber, position, value, sourceFile) {
	val variableName: String
	val variableValue: String

	init {
		val bits = value.splitAndTrim(",")
		if (bits.isEmpty() || bits[0].isBlank())
			throw MalformedTagException(R.string.invalid_variable_tag_name)
		val rawVarName = bits[0]
		if (!rawVarName[0].isLetter() || rawVarName.endsWith("?"))
			throw MalformedTagException(R.string.invalid_variable_tag_name)
		if (rawVarName.lowercase() in RESERVED_NAMES)
			throw MalformedTagException(R.string.reserved_variable_name, rawVarName)
		variableName = rawVarName
		variableValue = if (bits.size > 1) bits.subList(1, bits.size).joinToString(",") else ""
	}

	companion object {
		const val TITLE_VARIABLE = "title"
		const val SYMTITLE_VARIABLE = "symtitle"
		const val USER_VARIABLE = "user"
		const val VARIATION_VARIABLE = "variation"
		const val KEY_VARIABLE = "key"
		const val KEY_UNICODE_VARIABLE = "keyunicode"
		const val KEY_TONIC_VARIABLE = "keytonic"
		const val KEY_TONIC_UNICODE_VARIABLE = "keytonicunicode"
		const val KEY_MODE_VARIABLE = "keymode"
		val KEY_VARIABLES = setOf(
			KEY_VARIABLE,
			KEY_UNICODE_VARIABLE,
			KEY_TONIC_VARIABLE,
			KEY_TONIC_UNICODE_VARIABLE,
			KEY_MODE_VARIABLE
		)
		val RESERVED_NAMES = setOf(TITLE_VARIABLE, USER_VARIABLE, VARIATION_VARIABLE) + KEY_VARIABLES
	}
}
