package gg.modl.build.unicode

import java.util.BitSet

class UnicodeCharacterDatabase private constructor(
    private val categories: Array<String>,
    private val decompositions: Map<Int, IntArray>,
    private val compatibilityDecompositions: BitSet,
    private val caseFoldings: Map<Int, IntArray>,
    private val whiteSpace: BitSet,
    private val defaultIgnorable: BitSet,
    private val scripts: Array<String?>,
    private val scriptExtensions: Map<Int, Set<String>>,
    private val compositionExclusions: BitSet,
    private val confusables: Map<Int, IntArray>,
) {
    fun category(codePoint: Int): String = categories[codePoint]

    fun decomposition(codePoint: Int): IntArray? = decompositions[codePoint]

    fun canonicalDecomposition(codePoint: Int): IntArray? =
        decompositions[codePoint]?.takeUnless { compatibilityDecompositions[codePoint] }

    fun caseFolding(codePoint: Int): IntArray? = caseFoldings[codePoint]

    fun isWhiteSpace(codePoint: Int): Boolean = whiteSpace[codePoint]

    fun isDefaultIgnorable(codePoint: Int): Boolean = defaultIgnorable[codePoint]

    fun script(codePoint: Int): String? = scripts[codePoint]

    fun scriptExtensions(codePoint: Int): Set<String> = scriptExtensions[codePoint] ?: setOfNotNull(scripts[codePoint])

    fun isCompositionExcluded(codePoint: Int): Boolean = compositionExclusions[codePoint]

    fun prototype(codePoint: Int): IntArray? = confusables[codePoint]

    fun scriptNames(): List<String> = (scripts.filterNotNull() + scriptExtensions.values.flatten()).distinct().sorted()

    companion object {
        const val CODE_POINTS = 0x110000
        const val UNASSIGNED = "Cn"
        private const val COMPATIBILITY_TAG = "<"
        private const val RANGE_FIRST = ", First>"
        private const val RANGE_LAST = ", Last>"
        private const val WHITE_SPACE = "White_Space"
        private const val DEFAULT_IGNORABLE = "Default_Ignorable_Code_Point"
        private val CASE_FOLDING_STATUSES = setOf("C", "F")
        private const val SCRIPT_PROPERTY = "sc"

        fun parse(files: Map<UnicodeSource, String>): UnicodeCharacterDatabase {
            val categories = Array(CODE_POINTS) { UNASSIGNED }
            val decompositions = sortedMapOf<Int, IntArray>()
            val compatibilityDecompositions = BitSet(CODE_POINTS)
            parseUnicodeData(files.getValue(UnicodeSource.UNICODE_DATA), categories, decompositions, compatibilityDecompositions)
            val scripts = arrayOfNulls<String>(CODE_POINTS)
            records(files.getValue(UnicodeSource.SCRIPTS)).forEach { fields ->
                range(fields[0]).forEach { scripts[it] = fields[1] }
            }
            return UnicodeCharacterDatabase(
                categories = categories,
                decompositions = decompositions,
                compatibilityDecompositions = compatibilityDecompositions,
                caseFoldings = caseFoldings(files.getValue(UnicodeSource.CASE_FOLDING)),
                whiteSpace = property(files.getValue(UnicodeSource.PROP_LIST), WHITE_SPACE),
                defaultIgnorable = property(files.getValue(UnicodeSource.DERIVED_CORE_PROPERTIES), DEFAULT_IGNORABLE),
                scripts = scripts,
                scriptExtensions = scriptExtensions(
                    files.getValue(UnicodeSource.SCRIPT_EXTENSIONS),
                    scriptNames(files.getValue(UnicodeSource.PROPERTY_VALUE_ALIASES)),
                ),
                compositionExclusions = members(files.getValue(UnicodeSource.COMPOSITION_EXCLUSIONS)),
                confusables = confusables(files.getValue(UnicodeSource.CONFUSABLES)),
            )
        }

        private fun parseUnicodeData(
            text: String,
            categories: Array<String>,
            decompositions: MutableMap<Int, IntArray>,
            compatibilityDecompositions: BitSet,
        ) {
            var rangeStart: Int? = null
            records(text).forEach { fields ->
                val codePoint = fields[0].toInt(HEX)
                val name = fields[1]
                val category = fields[2]
                when {
                    name.endsWith(RANGE_FIRST) -> rangeStart = codePoint
                    name.endsWith(RANGE_LAST) -> {
                        val start = rangeStart ?: throw IllegalArgumentException("UnicodeData.txt closes a range at ${fields[0]} it never opened")
                        (start..codePoint).forEach { categories[it] = category }
                        rangeStart = null
                    }
                    else -> categories[codePoint] = category
                }
                decomposition(fields[5])?.let { decompositions[codePoint] = it }
                if (fields[5].startsWith(COMPATIBILITY_TAG)) {
                    compatibilityDecompositions.set(codePoint)
                }
            }
        }

        private fun decomposition(field: String): IntArray? {
            val mapping = if (field.startsWith(COMPATIBILITY_TAG)) field.substringAfter('>') else field
            return codePoints(mapping).takeIf { it.isNotEmpty() }
        }

        private fun caseFoldings(text: String): Map<Int, IntArray> {
            val foldings = sortedMapOf<Int, IntArray>()
            records(text).filter { it[1] in CASE_FOLDING_STATUSES }.forEach { foldings[it[0].toInt(HEX)] = codePoints(it[2]) }
            return foldings
        }

        private fun property(text: String, name: String): BitSet {
            val members = BitSet(CODE_POINTS)
            records(text).filter { it[1] == name }.forEach { fields -> range(fields[0]).forEach(members::set) }
            return members
        }

        private fun scriptNames(text: String): Map<String, String> =
            records(text).filter { it[0] == SCRIPT_PROPERTY }.associate { it[1] to it[2] }

        private fun scriptExtensions(text: String, names: Map<String, String>): Map<Int, Set<String>> {
            val extensions = sortedMapOf<Int, Set<String>>()
            records(text).forEach { fields ->
                val scripts = fields[1].split(' ').filter(String::isNotEmpty).map { alias ->
                    names[alias] ?: throw IllegalArgumentException("ScriptExtensions.txt names the unknown script $alias")
                }.toSortedSet()
                range(fields[0]).forEach { extensions[it] = scripts }
            }
            return extensions
        }

        private fun members(text: String): BitSet {
            val members = BitSet(CODE_POINTS)
            records(text).forEach { fields -> range(fields[0]).forEach(members::set) }
            return members
        }

        private fun confusables(text: String): Map<Int, IntArray> {
            val prototypes = sortedMapOf<Int, IntArray>()
            records(text).forEach { prototypes[it[0].toInt(HEX)] = codePoints(it[1]) }
            return prototypes
        }

        private fun records(text: String): List<List<String>> =
            text.lineSequence()
                .map { it.removePrefix(BYTE_ORDER_MARK).substringBefore('#').trim() }
                .filter(String::isNotEmpty)
                .map { line -> line.split(';').map(String::trim) }
                .toList()

        private fun range(field: String): IntRange {
            val bounds = field.split("..")
            val first = bounds[0].toInt(HEX)
            return first..(if (bounds.size > 1) bounds[1].toInt(HEX) else first)
        }

        private fun codePoints(field: String): IntArray =
            field.trim().split(' ').filter(String::isNotEmpty).map { it.toInt(HEX) }.toIntArray()

        private const val HEX = 16
        private const val BYTE_ORDER_MARK = "\uFEFF"
    }
}
