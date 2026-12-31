package com.stevenfrew.beatprompter.midi.alias

import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.R

internal sealed interface MidiExpression {
	val maxArgumentIndex: Int
	fun evaluate(arguments: IntArray, source: String): Int

	data class Literal(val value: Int) : MidiExpression {
		override val maxArgumentIndex: Int = -1
		override fun evaluate(arguments: IntArray, source: String): Int = value
	}

	data class Argument(val index: Int) : MidiExpression {
		override val maxArgumentIndex: Int = index
		override fun evaluate(arguments: IntArray, source: String): Int =
			if (index < arguments.size)
				arguments[index]
			else
				throw ResolutionException(BeatPrompter.appResources.getString(R.string.not_enough_parameters_supplied))
	}

	data class Negate(val operand: MidiExpression) : MidiExpression {
		override val maxArgumentIndex: Int = operand.maxArgumentIndex
		override fun evaluate(arguments: IntArray, source: String): Int = -operand.evaluate(arguments, source)
	}

	data class BitNot(val operand: MidiExpression) : MidiExpression {
		override val maxArgumentIndex: Int = operand.maxArgumentIndex
		override fun evaluate(arguments: IntArray, source: String): Int = operand.evaluate(arguments, source).inv()
	}

	enum class BinaryOp { Add, Subtract, Multiply, Divide, Modulo, ShiftLeft, ShiftRight, BitAnd, BitXor, BitOr }

	data class Binary(val op: BinaryOp, val left: MidiExpression, val right: MidiExpression) : MidiExpression {
		override val maxArgumentIndex: Int = maxOf(left.maxArgumentIndex, right.maxArgumentIndex)
		override fun evaluate(arguments: IntArray, source: String): Int {
			val l = left.evaluate(arguments, source)
			val r = right.evaluate(arguments, source)
			return when (op) {
				BinaryOp.Add -> l + r
				BinaryOp.Subtract -> l - r
				BinaryOp.Multiply -> l * r
				BinaryOp.Divide ->
					if (r == 0) throw ResolutionException(BeatPrompter.appResources.getString(R.string.midi_expression_division_by_zero, source))
					else l / r
				BinaryOp.Modulo ->
					if (r == 0) throw ResolutionException(BeatPrompter.appResources.getString(R.string.midi_expression_division_by_zero, source))
					else l % r
				BinaryOp.ShiftLeft -> l shl r
				BinaryOp.ShiftRight -> l shr r
				BinaryOp.BitAnd -> l and r
				BinaryOp.BitXor -> l xor r
				BinaryOp.BitOr -> l or r
			}
		}
	}
}

internal object MidiExpressionParser {
	private sealed interface Token {
		data class Number(val value: Int) : Token
		data class Arg(val index: Int) : Token
		data object LParen : Token
		data object RParen : Token
		data object Plus : Token
		data object Minus : Token
		data object Star : Token
		data object Slash : Token
		data object Percent : Token
		data object Shl : Token
		data object Shr : Token
		data object Amp : Token
		data object Caret : Token
		data object Pipe : Token
		data object Tilde : Token
		data object Eof : Token
	}

	fun parse(source: String): MidiExpression {
		val tokens = tokenize(source)
		val parser = Parser(source, tokens)
		return parser.parseExpression()
	}

	private fun invalidExpression(source: String): Nothing =
		throw ValueException(BeatPrompter.appResources.getString(R.string.invalid_midi_expression, source))

	private fun Char.isHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'
	private fun Char.isWordChar(): Boolean = isLetterOrDigit() || this == '_'

	private fun tokenize(source: String): List<Token> {
		val tokens = mutableListOf<Token>()
		var i = 0
		while (i < source.length) {
			val ch = source[i]
			when {
				ch.isWhitespace() -> i++
				ch == '(' -> { tokens.add(Token.LParen); i++ }
				ch == ')' -> { tokens.add(Token.RParen); i++ }
				ch == '+' -> { tokens.add(Token.Plus); i++ }
				ch == '-' -> { tokens.add(Token.Minus); i++ }
				ch == '*' -> { tokens.add(Token.Star); i++ }
				ch == '/' -> { tokens.add(Token.Slash); i++ }
				ch == '%' -> { tokens.add(Token.Percent); i++ }
				ch == '&' -> { tokens.add(Token.Amp); i++ }
				ch == '^' -> { tokens.add(Token.Caret); i++ }
				ch == '|' -> { tokens.add(Token.Pipe); i++ }
				ch == '~' -> { tokens.add(Token.Tilde); i++ }
				ch == '<' ->
					if (i + 1 < source.length && source[i + 1] == '<') { tokens.add(Token.Shl); i += 2 }
					else invalidExpression(source)
				ch == '>' ->
					if (i + 1 < source.length && source[i + 1] == '>') { tokens.add(Token.Shr); i += 2 }
					else invalidExpression(source)
				ch == '?' -> {
					i++
					val start = i
					while (i < source.length && source[i].isDigit()) i++
					if (i == start || (i < source.length && source[i].isWordChar()))
						throw ValueException(BeatPrompter.appResources.getString(R.string.not_a_valid_argument_index))
					val argNum = source.substring(start, i).toIntOrNull()
					if (argNum == null || argNum <= 0)
						throw ValueException(BeatPrompter.appResources.getString(R.string.not_a_valid_argument_index))
					tokens.add(Token.Arg(argNum - 1))
				}
				ch.isHexDigit() -> {
					val [token, nextIndex] = readNumber(source, i)
					tokens.add(token)
					i = nextIndex
				}
				else -> invalidExpression(source)
			}
		}
		tokens.add(Token.Eof)
		return tokens
	}

	private fun readNumber(source: String, start: Int): Pair<Token.Number, Int> {
		var i = start
		if (source[i] == '0' && i + 1 < source.length && (source[i + 1] == 'x' || source[i + 1] == 'X')) {
			i += 2
			val hexStart = i
			while (i < source.length && source[i].isHexDigit()) i++
			if (i == hexStart || (i < source.length && source[i].isWordChar()))
				invalidExpression(source)
			val value = source.substring(hexStart, i).toUIntOrNull(16)?.toInt() ?: invalidExpression(source)
			return Token.Number(value) to i
		}
		while (i < source.length && source[i].isHexDigit()) i++
		val digits = source.substring(start, i)
		if (i < source.length && (source[i] == 'h' || source[i] == 'H')) {
			i++
			if (i < source.length && source[i].isWordChar())
				invalidExpression(source)
			val value = digits.toUIntOrNull(16)?.toInt() ?: invalidExpression(source)
			return Token.Number(value) to i
		}
		if ((i < source.length && source[i].isWordChar()) || !digits.all { it.isDigit() })
			invalidExpression(source)
		val value = digits.toIntOrNull() ?: invalidExpression(source)
		return Token.Number(value) to i
	}

	private class Parser(private val source: String, private val tokens: List<Token>) {
		private var pos = 0
		private fun peek(): Token = tokens[pos]
		private fun consume(): Token = tokens[pos++]

		fun parseExpression(): MidiExpression =
			parseBitOr().also {
				if (peek() != Token.Eof) invalidExpression(source)
			}

		private fun parseBitOr(): MidiExpression {
			var expr = parseBitXor()
			while (peek() == Token.Pipe) {
				consume()
				expr = MidiExpression.Binary(MidiExpression.BinaryOp.BitOr, expr, parseBitXor())
			}
			return expr
		}

		private fun parseBitXor(): MidiExpression {
			var expr = parseBitAnd()
			while (peek() == Token.Caret) {
				consume()
				expr = MidiExpression.Binary(MidiExpression.BinaryOp.BitXor, expr, parseBitAnd())
			}
			return expr
		}

		private fun parseBitAnd(): MidiExpression {
			var expr = parseShift()
			while (peek() == Token.Amp) {
				consume()
				expr = MidiExpression.Binary(MidiExpression.BinaryOp.BitAnd, expr, parseShift())
			}
			return expr
		}

		private fun parseShift(): MidiExpression {
			var expr = parseAdd()
			while (peek() == Token.Shl || peek() == Token.Shr) {
				val op = if (consume() == Token.Shl) MidiExpression.BinaryOp.ShiftLeft else MidiExpression.BinaryOp.ShiftRight
				expr = MidiExpression.Binary(op, expr, parseAdd())
			}
			return expr
		}

		private fun parseAdd(): MidiExpression {
			var expr = parseMul()
			while (peek() == Token.Plus || peek() == Token.Minus) {
				val op = if (consume() == Token.Plus) MidiExpression.BinaryOp.Add else MidiExpression.BinaryOp.Subtract
				expr = MidiExpression.Binary(op, expr, parseMul())
			}
			return expr
		}

		private fun parseMul(): MidiExpression {
			var expr = parseUnary()
			while (peek() == Token.Star || peek() == Token.Slash || peek() == Token.Percent) {
				val op = when (consume()) {
					Token.Star -> MidiExpression.BinaryOp.Multiply
					Token.Slash -> MidiExpression.BinaryOp.Divide
					else -> MidiExpression.BinaryOp.Modulo
				}
				expr = MidiExpression.Binary(op, expr, parseUnary())
			}
			return expr
		}

		private fun parseUnary(): MidiExpression =
			when (peek()) {
				Token.Minus -> { consume(); MidiExpression.Negate(parseUnary()) }
				Token.Plus -> { consume(); parseUnary() }
				Token.Tilde -> { consume(); MidiExpression.BitNot(parseUnary()) }
				else -> parsePrimary()
			}

		private fun parsePrimary(): MidiExpression =
			when (val token = peek()) {
				is Token.Number -> { consume(); MidiExpression.Literal(token.value) }
				is Token.Arg -> { consume(); MidiExpression.Argument(token.index) }
				Token.LParen -> {
					consume()
					val expr = parseBitOr()
					if (peek() != Token.RParen) invalidExpression(source)
					consume()
					expr
				}
				else -> invalidExpression(source)
			}
	}
}
