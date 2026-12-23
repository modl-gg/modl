package gg.modl.build.unicode

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

object UnicodeTablesFormat {
    const val MAGIC = "MODLUCT4"
    const val BLOCK_BITS = 7
    const val IDENTITY = -1
    const val LENGTH_SHIFT = 21
    private const val PAYLOAD_LIMIT = 1 shl LENGTH_SHIFT

    fun write(unicodeVersion: String, tables: NormalizationTables): ByteArray {
        val sequences = SequencePool()
        val folds = encodeMappings(tables.folds, sequences)
        val skeletons = encodeMappings(tables.skeletons, sequences)
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.write(MAGIC.toByteArray(Charsets.US_ASCII))
            out.writeUTF(unicodeVersion)
            out.writeInt(BLOCK_BITS)
            out.writeInt(tables.scriptSets.first().size)
            out.writeInt(tables.scriptSets.size)
            tables.scriptSets.forEach { set -> set.forEach(out::writeLong) }
            out.writeInt(sequences.size)
            sequences.values().forEach(out::writeInt)
            writeTable(out, folds)
            writeTable(out, skeletons)
            writeTable(out, tables.properties)
            out.writeInt(tables.compositions.size)
            tables.compositions.forEach { composition ->
                out.writeInt(composition.base)
                out.writeInt(composition.mark)
                out.writeInt(composition.composite)
            }
        }
        return bytes.toByteArray()
    }

    private fun encodeMappings(mappings: Array<IntArray?>, sequences: SequencePool): IntArray =
        IntArray(mappings.size) { codePoint ->
            val mapping = mappings[codePoint]
            when {
                mapping == null -> IDENTITY
                mapping.size == 1 -> (1 shl LENGTH_SHIFT) or mapping[0]
                else -> (mapping.size shl LENGTH_SHIFT) or sequences.offsetOf(mapping)
            }
        }

    private fun writeTable(out: DataOutputStream, values: IntArray) {
        val blockSize = 1 shl BLOCK_BITS
        val blockOffsets = mutableMapOf<List<Int>, Int>()
        val data = mutableListOf<Int>()
        val index = IntArray(values.size / blockSize) { block ->
            val content = values.copyOfRange(block * blockSize, (block + 1) * blockSize).asList()
            blockOffsets.getOrPut(content) {
                data.addAll(content)
                data.size - blockSize
            }
        }
        out.writeInt(index.size)
        index.forEach(out::writeInt)
        out.writeInt(data.size)
        data.forEach(out::writeInt)
    }

    private class SequencePool {
        private val offsets = mutableMapOf<List<Int>, Int>()
        private val pool = mutableListOf<Int>()

        val size: Int
            get() = pool.size

        fun offsetOf(sequence: IntArray): Int = offsets.getOrPut(sequence.asList()) {
            val offset = pool.size
            check(offset + sequence.size < PAYLOAD_LIMIT) { "The sequence pool outgrew ${PAYLOAD_LIMIT} code points" }
            pool.addAll(sequence.asList())
            offset
        }

        fun values(): List<Int> = pool
    }
}
