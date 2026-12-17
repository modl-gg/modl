package gg.modl.build.fabric

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class WriteFabricContractSources : DefaultTask() {
    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun write() {
        val output = outputDirectory.get().asFile
        output.deleteRecursively()
        sources().forEach { (className, source) ->
            val file = output.resolve(FabricModLayout.internalName(className) + JAVA_SUFFIX)
            file.parentFile.mkdirs()
            file.writeText(source)
        }
    }

    companion object {
        const val MOD_IDS_CLASS = "gg.modl.minecraft.fabric.FabricModIds"
        private const val JAVA_SUFFIX = ".java"

        fun sources(): Map<String, String> = linkedMapOf(
            FabricModLayout.ADAPTER_INTERFACE to adapterInterfaceSource(),
            MOD_IDS_CLASS to modIdsSource(),
        )

        fun adapterInterfaceSource(): String = """
            |package ${packageOf(FabricModLayout.ADAPTER_INTERFACE)};
            |
            |public interface ${simpleNameOf(FabricModLayout.ADAPTER_INTERFACE)} {
            |    String ENTRYPOINT = "${FabricModLayout.ADAPTER_ENTRYPOINT_KEY}";
            |
            |    void ${FabricModLayout.ADAPTER_METHOD}();
            |}
            |""".trimMargin()

        fun modIdsSource(): String {
            val simpleName = simpleNameOf(MOD_IDS_CLASS)
            return """
                |package ${packageOf(MOD_IDS_CLASS)};
                |
                |public final class $simpleName {
                |    public static final String MINECRAFT = "${FabricModLayout.MINECRAFT_MOD}";
                |    public static final String LOADER = "${FabricModLayout.LOADER_MOD}";
                |    public static final String PACKET_EVENTS = "${FabricModLayout.PACKET_EVENTS_MOD}";
                |    public static final String FABRIC_PROXY_LITE = "${FabricModLayout.FABRIC_PROXY_LITE_MOD}";
                |    public static final String FABRIC_PROXY_LITE_NAME = "${FabricModLayout.FABRIC_PROXY_LITE_NAME}";
                |
                |    private $simpleName() {
                |    }
                |}
                |""".trimMargin()
        }

        private fun packageOf(className: String): String = className.substringBeforeLast('.')

        private fun simpleNameOf(className: String): String = className.substringAfterLast('.')
    }
}
