package gg.modl.build.mods

import gg.modl.build.ArchiveEntries
import gg.modl.build.ClassPaths
import org.objectweb.asm.AnnotationVisitor
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.Opcodes

object VoiceChatPluginCheck {
    val OPTIONAL_DEPENDENCIES = listOf(ModdedLayout.SIMPLE_VOICE_CHAT_MOD, ModdedLayout.PLASMO_VOICE_MOD)

    const val ANY_VERSION = "*"

    fun dependencies(): List<ModsTomlDependency> =
        OPTIONAL_DEPENDENCIES.map { ModsTomlDependency(it, required = false, versionRange = ANY_VERSION) }

    fun problems(
        label: String,
        jar: ArchiveEntries,
        dependencies: Map<String?, Map<String, String>>,
        isOptional: (Map<String, String>) -> Boolean,
    ): List<String> = buildList {
        val plugin = ModdedLayout.SIMPLE_VOICE_CHAT_PLUGIN
        val bytes = jar.bytes(ClassPaths.classEntry(plugin))
        if (bytes == null) {
            add("missing the Simple Voice Chat plugin $plugin")
        } else if ("L${ModdedLayout.SIMPLE_VOICE_CHAT_PLUGIN_ANNOTATION};" !in annotations(bytes)) {
            add("$plugin must carry ${ModdedLayout.SIMPLE_VOICE_CHAT_PLUGIN_ANNOTATION.replace('/', '.')} so Simple Voice Chat finds it")
        }
        OPTIONAL_DEPENDENCIES.forEach { modId ->
            val dependency = dependencies[modId]
            if (dependency == null || !isOptional(dependency)) add("$label must list $modId as an optional dependency")
        }
    }

    private fun annotations(bytes: ByteArray): Set<String> {
        val found = linkedSetOf<String>()
        ClassReader(bytes).accept(object : ClassVisitor(Opcodes.ASM9) {
            override fun visitAnnotation(descriptor: String, visible: Boolean): AnnotationVisitor? {
                found += descriptor
                return null
            }
        }, ClassReader.SKIP_CODE)
        return found
    }
}
