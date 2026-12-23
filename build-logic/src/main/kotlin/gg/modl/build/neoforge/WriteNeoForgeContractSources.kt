package gg.modl.build.neoforge

import gg.modl.build.JavaConstantsSource
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class WriteNeoForgeContractSources : DefaultTask() {
    @get:Input
    abstract val modId: Property<String>

    @get:Input
    abstract val adapters: MapProperty<String, String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun write() {
        val output = outputDirectory.get().asFile
        output.deleteRecursively()
        sources(modId.get(), adapters.get()).forEach { (className, source) ->
            val file = output.resolve(NeoForgeModLayout.internalName(className) + JAVA_SUFFIX)
            file.parentFile.mkdirs()
            file.writeText(source)
        }
    }

    companion object {
        private const val JAVA_SUFFIX = ".java"

        fun sources(modId: String, adapters: Map<String, String>): Map<String, String> = linkedMapOf(
            NeoForgeModLayout.ADAPTER_INTERFACE to adapterInterfaceSource(),
            NeoForgeModLayout.ADAPTERS_CLASS to adaptersSource(adapters),
            NeoForgeModLayout.MOD_IDS_CLASS to modIdsSource(modId),
        )

        fun adapterInterfaceSource(): String = """
            |package ${packageOf(NeoForgeModLayout.ADAPTER_INTERFACE)};
            |
            |import ${NeoForgeModLayout.EVENT_BUS_CLASS};
            |
            |public interface ${simpleNameOf(NeoForgeModLayout.ADAPTER_INTERFACE)} {
            |    void ${NeoForgeModLayout.ADAPTER_METHOD}(${simpleNameOf(NeoForgeModLayout.EVENT_BUS_CLASS)} modBus);
            |}
            |""".trimMargin()

        fun adaptersSource(adapters: Map<String, String>): String {
            val simpleName = simpleNameOf(NeoForgeModLayout.ADAPTERS_CLASS)
            return buildString {
                appendLine("package ${packageOf(NeoForgeModLayout.ADAPTERS_CLASS)};")
                appendLine()
                appendLine("import org.jspecify.annotations.Nullable;")
                appendLine()
                appendLine("public final class $simpleName {")
                appendLine("    private $simpleName() {")
                appendLine("    }")
                appendLine()
                lookup("adapterId", adapters.mapValues { it.value })
                appendLine()
                lookup("adapterClass", adapters.mapValues { NeoForgeModLayout.adapterClass(it.value) }, "throw new IllegalStateException(\"modl has no adapter for Minecraft \" + minecraft)")
                appendLine()
                appendLine("    public static String mixinList(String adapterId) {")
                appendLine("        return ${JavaConstantsSource.javaString("/" + NeoForgeModLayout.MIXIN_LISTS_DIRECTORY + "/")} + adapterId + ${JavaConstantsSource.javaString(NeoForgeModLayout.MIXIN_LIST_SUFFIX)};")
                appendLine("    }")
                appendLine("}")
            }
        }

        private fun StringBuilder.lookup(method: String, values: Map<String, String>, otherwise: String? = null) {
            appendLine("    public static ${if (otherwise == null) "@Nullable " else ""}String $method(String minecraft) {")
            appendLine("        switch (minecraft) {")
            values.forEach { (minecraft, value) -> appendLine("            case ${JavaConstantsSource.javaString(minecraft)}: return ${JavaConstantsSource.javaString(value)};") }
            appendLine("            default: ${otherwise ?: "return null"};")
            appendLine("        }")
            appendLine("    }")
        }

        fun modIdsSource(modId: String): String = JavaConstantsSource.render(NeoForgeModLayout.MOD_IDS_CLASS, NeoForgeModLayout.modIds(modId))

        private fun packageOf(className: String): String = className.substringBeforeLast('.')

        private fun simpleNameOf(className: String): String = className.substringAfterLast('.')
    }
}
