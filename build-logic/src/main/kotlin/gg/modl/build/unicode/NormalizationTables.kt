package gg.modl.build.unicode

class NormalizationTables private constructor(
    val folds: Array<IntArray?>,
    val skeletons: Array<IntArray?>,
    val properties: IntArray,
    val scriptSets: List<LongArray>,
    val compositions: List<Composition>,
) {
    class Composition(val base: Int, val mark: Int, val composite: Int)

    companion object {
        const val SPACE = 0x20
        const val CLASS_SEPARATOR = 0
        const val CLASS_LETTER = 1
        const val CLASS_UPPER_LETTER = 2
        const val CLASS_DIGIT = 3
        const val CLASS_MARK = 4
        const val CLASS_BITS = 3
        const val FLAG_NONSPACING_MARK = 1 shl CLASS_BITS
        const val FLAG_OPTIONAL_MARKS = 1 shl (CLASS_BITS + 1)
        const val SCRIPT_SHIFT = CLASS_BITS + 2
        const val EVERY_SCRIPT = 0
        const val MAX_SEQUENCE = 1023

        private const val LATIN = "Latin"
        private const val MAX_ROUNDS = 32
        private val NONSPACING_MARK_CATEGORIES = setOf("Mn", "Me")
        private val WORD_MARK_CATEGORIES = NONSPACING_MARK_CATEGORIES + "Mc"
        private val DROPPED_CATEGORIES = setOf("Cc", "Cs")
        private val UPPER_CATEGORIES = setOf("Lu", "Lt")
        private const val DIGIT_CATEGORY = "Nd"
        private val SCRIPT_FREE = setOf("Common", "Inherited", "Unknown")
        private val OPTIONAL_MARK_SCRIPTS = SCRIPT_FREE + setOf(LATIN, "Greek", "Cyrillic", "Arabic", "Hebrew")
        private const val JAPANESE = "~Jpan"
        private const val KOREAN = "~Kore"
        private const val HAN_WITH_BOPOMOFO = "~Hanb"
        private val AUGMENTED = mapOf(
            "Han" to listOf(JAPANESE, KOREAN, HAN_WITH_BOPOMOFO),
            "Hiragana" to listOf(JAPANESE),
            "Katakana" to listOf(JAPANESE),
            "Hangul" to listOf(KOREAN),
            "Bopomofo" to listOf(HAN_WITH_BOPOMOFO),
        )
        private val EMPTY = IntArray(0)

        fun build(database: UnicodeCharacterDatabase): NormalizationTables {
            val folding = Folding(database)
            val folds = arrayOfNulls<IntArray>(UnicodeCharacterDatabase.CODE_POINTS)
            for (codePoint in 0 until UnicodeCharacterDatabase.CODE_POINTS) {
                val folded = folding.fold(codePoint)
                if (!(folded.size == 1 && folded[0] == codePoint)) {
                    folds[codePoint] = folded
                }
            }
            val scriptBits = scriptBits(database)
            val scriptSets = mutableListOf(LongArray(scriptWords(scriptBits)) { -1L })
            val setIndex = mutableMapOf<List<Long>, Int>()
            val properties = IntArray(UnicodeCharacterDatabase.CODE_POINTS) { codePoint ->
                val scripts = if (isNonspacingMark(database, codePoint)) {
                    markScriptSet(database, codePoint, scriptBits)
                } else {
                    scriptSetOf(database.script(codePoint), scriptBits)
                }
                val index = if (scripts == null) EVERY_SCRIPT else setIndex.getOrPut(scripts.toList()) {
                    scriptSets.add(scripts)
                    scriptSets.size - 1
                }
                characterClass(database, codePoint) or markFlags(database, codePoint) or (index shl SCRIPT_SHIFT)
            }
            val skeletons = arrayOfNulls<IntArray>(UnicodeCharacterDatabase.CODE_POINTS)
            for (codePoint in 0 until UnicodeCharacterDatabase.CODE_POINTS) {
                if (folds[codePoint] == null && foreignWordCharacter(database, codePoint)) {
                    skeletons[codePoint] = folding.asciiLookalike(codePoint, alphanumeric = true)
                }
            }
            return NormalizationTables(folds, skeletons, properties, scriptSets, compositions(database, folds))
        }

        private fun compositions(database: UnicodeCharacterDatabase, folds: Array<IntArray?>): List<Composition> {
            val compositions = (0 until UnicodeCharacterDatabase.CODE_POINTS).mapNotNull { composite ->
                database.canonicalDecomposition(composite)
                    ?.takeIf { it.size == 2 && !database.isCompositionExcluded(composite) }
                    ?.let { Composition(it[0], it[1], composite) }
                    ?.takeIf { composesInFoldedText(database, folds, it) }
            }.sortedWith(compareBy<Composition>({ it.base }, { it.mark }))
            compositions.zipWithNext().forEach { (first, second) ->
                check(first.base != second.base || first.mark != second.mark) {
                    "U+%04X and U+%04X compose from the same pair".format(first.composite, second.composite)
                }
            }
            return compositions
        }

        private fun composesInFoldedText(database: UnicodeCharacterDatabase, folds: Array<IntArray?>, composition: Composition): Boolean =
            isNonspacingMark(database, composition.mark) &&
                !isNonspacingMark(database, composition.base) &&
                keepsMark(database, composition.base, composition.mark) &&
                listOf(composition.base, composition.mark, composition.composite).all { folds[it] == null }

        private fun foreignWordCharacter(database: UnicodeCharacterDatabase, codePoint: Int): Boolean {
            val script = database.script(codePoint) ?: return false
            return script != LATIN && script !in SCRIPT_FREE && characterClass(database, codePoint) != CLASS_SEPARATOR
        }

        private fun characterClass(database: UnicodeCharacterDatabase, codePoint: Int): Int {
            val category = database.category(codePoint)
            return when {
                database.isDefaultIgnorable(codePoint) -> CLASS_SEPARATOR
                category in UPPER_CATEGORIES -> CLASS_UPPER_LETTER
                category.startsWith("L") -> CLASS_LETTER
                category in WORD_MARK_CATEGORIES -> CLASS_MARK
                category == DIGIT_CATEGORY -> CLASS_DIGIT
                else -> CLASS_SEPARATOR
            }
        }

        private fun markFlags(database: UnicodeCharacterDatabase, codePoint: Int): Int = when {
            isNonspacingMark(database, codePoint) -> FLAG_NONSPACING_MARK
            takesOptionalMarks(database, codePoint) -> FLAG_OPTIONAL_MARKS
            else -> 0
        }

        private fun isNonspacingMark(database: UnicodeCharacterDatabase, codePoint: Int): Boolean =
            database.category(codePoint) in NONSPACING_MARK_CATEGORIES

        private fun takesOptionalMarks(database: UnicodeCharacterDatabase, codePoint: Int): Boolean =
            database.script(codePoint)?.let { it in OPTIONAL_MARK_SCRIPTS } ?: true

        private fun markScripts(database: UnicodeCharacterDatabase, mark: Int): Set<String> =
            database.scriptExtensions(mark) - SCRIPT_FREE

        private fun keepsMark(database: UnicodeCharacterDatabase, base: Int, mark: Int): Boolean =
            !takesOptionalMarks(database, base) && database.script(base)?.let { it in markScripts(database, mark) } ?: false

        private fun scriptBits(database: UnicodeCharacterDatabase): Map<String, Int> {
            val names = database.scriptNames().filterNot { it in SCRIPT_FREE } + listOf(JAPANESE, KOREAN, HAN_WITH_BOPOMOFO)
            return names.withIndex().associate { (index, name) -> name to index }
        }

        private fun markScriptSet(database: UnicodeCharacterDatabase, mark: Int, bits: Map<String, Int>): LongArray {
            val words = LongArray(scriptWords(bits))
            markScripts(database, mark).forEach { name -> setBit(words, bits.getValue(name)) }
            return words
        }

        private fun setBit(words: LongArray, bit: Int) {
            words[bit / Long.SIZE_BITS] = words[bit / Long.SIZE_BITS] or (1L shl (bit % Long.SIZE_BITS))
        }

        private fun scriptWords(bits: Map<String, Int>): Int = (bits.size + Long.SIZE_BITS - 1) / Long.SIZE_BITS

        private fun scriptSetOf(script: String?, bits: Map<String, Int>): LongArray? {
            if (script == null || script in SCRIPT_FREE) {
                return null
            }
            val words = LongArray(scriptWords(bits))
            (listOf(script) + AUGMENTED[script].orEmpty()).forEach { name -> setBit(words, bits.getValue(name)) }
            return words
        }
    }

    private class Folding(private val database: UnicodeCharacterDatabase) {
        fun fold(codePoint: Int): IntArray {
            val base = base(codePoint)
            if (base.none { latinLookalike(it) != null }) {
                return base
            }
            val folded = base.flatMap { (latinLookalike(it) ?: intArrayOf(it)).asList() }.toIntArray()
            check(folded.size <= MAX_SEQUENCE) { "U+%04X folds to more than $MAX_SEQUENCE code points".format(codePoint) }
            return folded
        }

        fun asciiLookalike(codePoint: Int, alphanumeric: Boolean): IntArray? {
            val prototype = database.prototype(codePoint) ?: return null
            val folded = withoutDroppedMarks(prototype.flatMap { fold(it).asList() }.toIntArray())
            val ascii = folded.isNotEmpty() && folded.all { isAsciiLetter(it) || (alphanumeric && isAsciiDigit(it)) }
            return folded.takeIf { ascii && !(it.size == 1 && it[0] == codePoint) }
        }

        private fun latinLookalike(codePoint: Int): IntArray? =
            if (codePoint < ASCII_END || database.script(codePoint) != LATIN) null else asciiLetters(codePoint)

        private fun asciiLetters(codePoint: Int): IntArray? {
            val prototype = database.prototype(codePoint) ?: return null
            val folded = withoutDroppedMarks(prototype.flatMap { base(it).asList() }.toIntArray())
            return folded.takeIf { it.isNotEmpty() && it.all(::isAsciiLetter) }
        }

        private fun withoutDroppedMarks(sequence: IntArray): IntArray {
            var base: Int? = null
            val kept = sequence.filter { current ->
                if (isNonspacingMark(database, current)) {
                    base?.let { keepsMark(database, it, current) } ?: true
                } else {
                    base = current
                    true
                }
            }
            return if (kept.size == sequence.size) sequence else kept.toIntArray()
        }

        private fun keepsAMark(sequence: IntArray): Boolean {
            var base: Int? = null
            return sequence.any { current ->
                if (isNonspacingMark(database, current)) {
                    base?.let { keepsMark(database, it, current) } ?: false
                } else {
                    base = current
                    false
                }
            }
        }

        private fun base(codePoint: Int): IntArray {
            var sequence = intArrayOf(codePoint)
            repeat(MAX_ROUNDS) {
                var changed = false
                val next = ArrayList<Int>(sequence.size)
                sequence.forEach { current ->
                    val stepped = step(current)
                    if (stepped == null) {
                        next.add(current)
                    } else {
                        changed = true
                        stepped.forEach(next::add)
                    }
                }
                if (!changed) {
                    check(sequence.size <= MAX_SEQUENCE) { "U+%04X folds to more than $MAX_SEQUENCE code points".format(codePoint) }
                    return sequence
                }
                sequence = withoutDroppedMarks(next.toIntArray())
            }
            throw IllegalStateException("U+%04X does not reach a fixed point within $MAX_ROUNDS rounds".format(codePoint))
        }

        private fun step(codePoint: Int): IntArray? {
            val category = database.category(codePoint)
            return when {
                database.isDefaultIgnorable(codePoint) -> EMPTY
                database.isWhiteSpace(codePoint) -> if (codePoint == SPACE) null else intArrayOf(SPACE)
                category in DROPPED_CATEGORIES -> EMPTY
                isNonspacingMark(database, codePoint) -> database.decomposition(codePoint)
                else -> decomposition(codePoint) ?: database.caseFolding(codePoint)
            }
        }

        private fun decomposition(codePoint: Int): IntArray? =
            database.decomposition(codePoint)?.takeUnless { keepsAMark(it) && !database.isCompositionExcluded(codePoint) }

        private fun isAsciiLetter(codePoint: Int): Boolean = codePoint in 'a'.code..'z'.code

        private fun isAsciiDigit(codePoint: Int): Boolean = codePoint in '0'.code..'9'.code

        private companion object {
            const val ASCII_END = 0x80
        }
    }
}
