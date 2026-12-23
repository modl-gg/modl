package gg.modl.build.domains

object Punycode {
    const val ACE_PREFIX = "xn--"

    private const val BASE = 36
    private const val T_MIN = 1
    private const val T_MAX = 26
    private const val SKEW = 38
    private const val DAMP = 700
    private const val INITIAL_BIAS = 72
    private const val INITIAL_N = 128
    private const val DELIMITER = '-'
    private const val DIGIT_OFFSET = 26

    fun decode(encoded: String): String {
        val delimiter = encoded.lastIndexOf(DELIMITER)
        val output = mutableListOf<Int>()
        if (delimiter > 0) {
            encoded.substring(0, delimiter).forEach { basic ->
                require(basic.code < INITIAL_N) { "\"$encoded\" has a non-basic code point before its delimiter" }
                output += basic.code
            }
        }
        var n = INITIAL_N
        var i = 0L
        var bias = INITIAL_BIAS
        var position = if (delimiter > 0) delimiter + 1 else 0
        while (position < encoded.length) {
            val previous = i
            var weight = 1L
            var k = BASE
            while (true) {
                require(position < encoded.length) { "\"$encoded\" ends inside a code point" }
                val digit = digitOf(encoded[position++], encoded)
                i += digit * weight
                require(i <= Int.MAX_VALUE) { "\"$encoded\" overflows" }
                val threshold = (k - bias).coerceIn(T_MIN, T_MAX)
                if (digit < threshold) break
                weight *= BASE - threshold
                k += BASE
            }
            val points = output.size + 1
            bias = adapt(i - previous, points, previous == 0L)
            n += (i / points).toInt()
            i %= points
            output.add(i.toInt(), n)
            i++
        }
        return buildString { output.forEach(::appendCodePoint) }
    }

    private fun digitOf(character: Char, encoded: String): Int = when (character) {
        in '0'..'9' -> character - '0' + DIGIT_OFFSET
        in 'a'..'z' -> character - 'a'
        in 'A'..'Z' -> character - 'A'
        else -> throw IllegalArgumentException("\"$encoded\" holds '$character', which is not a Punycode digit")
    }

    private fun adapt(delta: Long, points: Int, first: Boolean): Int {
        var scaled = if (first) delta / DAMP else delta / 2
        scaled += scaled / points
        var k = 0
        while (scaled > ((BASE - T_MIN) * T_MAX) / 2) {
            scaled /= BASE - T_MIN
            k += BASE
        }
        return (k + (BASE - T_MIN + 1) * scaled / (scaled + SKEW)).toInt()
    }
}
