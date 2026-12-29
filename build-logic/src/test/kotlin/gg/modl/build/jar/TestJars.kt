package gg.modl.build.jar

import gg.modl.build.mods.ModdedLayout
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object TestJars {
    fun archive(entries: Map<String, ByteArray>): ArchiveEntries = ArchiveEntries.read("test.jar", zipped(entries))

    fun write(jar: File, entries: Map<String, ByteArray>): File = jar.apply { writeBytes(zipped(entries)) }

    fun zipped(entries: Map<String, ByteArray>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    fun classEntry(binaryName: String): String = ClassPaths.classEntry(binaryName)

    fun classFile(
        name: String = "gg.modl.Example",
        java: Int = 17,
        interfaces: List<String> = emptyList(),
        references: List<String> = emptyList(),
        strings: List<String> = emptyList(),
        annotations: List<String> = emptyList(),
    ): ByteArray {
        val writer = ClassWriter(0)
        writer.visit(java + JAVA_1_0_OFFSET, Opcodes.ACC_PUBLIC, ClassPaths.internalName(name), null, "java/lang/Object",
            interfaces.map(ClassPaths::internalName).toTypedArray())
        annotations.forEach { writer.visitAnnotation("L${ClassPaths.internalName(it)};", false).visitEnd() }
        references.forEachIndexed { index, type -> writer.visitField(Opcodes.ACC_PRIVATE, "field$index", "L${ClassPaths.internalName(type)};", null, null).visitEnd() }
        val method = writer.visitMethod(Opcodes.ACC_STATIC, "constants", "()V", null, null)
        method.visitCode()
        strings.forEach {
            method.visitLdcInsn(it)
            method.visitInsn(Opcodes.POP)
        }
        method.visitInsn(Opcodes.RETURN)
        method.visitMaxs(1, 0)
        method.visitEnd()
        writer.visitEnd()
        return writer.toByteArray()
    }

    fun voicePlugin(java: Int, annotated: Boolean = true): Pair<String, ByteArray> =
        classEntry(ModdedLayout.SIMPLE_VOICE_CHAT_PLUGIN) to classFile(ModdedLayout.SIMPLE_VOICE_CHAT_PLUGIN, java,
            annotations = if (annotated) listOf(ModdedLayout.SIMPLE_VOICE_CHAT_PLUGIN_ANNOTATION) else emptyList())

    private const val JAVA_1_0_OFFSET = 44
}
