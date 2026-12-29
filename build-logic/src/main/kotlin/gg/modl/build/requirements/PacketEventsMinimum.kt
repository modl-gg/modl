package gg.modl.build.requirements

import gg.modl.build.jar.ArchiveEntries
import gg.modl.build.jar.ClassPaths
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.FieldVisitor
import org.objectweb.asm.Opcodes

object PacketEventsMinimum {
    const val RUNTIME_CLASS = "gg.modl.minecraft.core.packet.PacketEventsMinimum"
    const val ENFORCING_CLASS = "gg.modl.minecraft.core.packet.PacketEventsVersion"
    const val ENFORCED_FIELD = "MINIMUM"

    fun runtimeConstants(minimum: String): Map<String, String> = mapOf("VERSION" to minimum)

    fun enforcedBy(jar: ArchiveEntries): String {
        val bytes = requireNotNull(jar.bytes(ClassPaths.classEntry(ENFORCING_CLASS))) { "missing $ENFORCING_CLASS, which refuses an older PacketEvents" }
        return requireNotNull(constant(bytes)) { "$ENFORCING_CLASS has no constant $ENFORCED_FIELD" }
    }

    private fun constant(bytes: ByteArray): String? {
        var found: String? = null
        ClassReader(bytes).accept(object : ClassVisitor(Opcodes.ASM9) {
            override fun visitField(access: Int, name: String, descriptor: String, signature: String?, value: Any?): FieldVisitor? {
                if (name == ENFORCED_FIELD) found = value as? String
                return null
            }
        }, ClassReader.SKIP_CODE)
        return found
    }
}
