package gg.modl.build.fabric

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class WriteFabricAdapterInterface : DefaultTask() {
    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun write() {
        val output = outputDirectory.get().asFile
        output.deleteRecursively()
        val source = output.resolve(FabricModLayout.internalName(FabricModLayout.ADAPTER_INTERFACE) + JAVA_SUFFIX)
        source.parentFile.mkdirs()
        source.writeText(javaSource())
    }

    companion object {
        private const val JAVA_SUFFIX = ".java"

        fun javaSource(): String {
            val packageName = FabricModLayout.ADAPTER_INTERFACE.substringBeforeLast('.')
            val simpleName = FabricModLayout.ADAPTER_INTERFACE.substringAfterLast('.')
            return """
                |package $packageName;
                |
                |public interface $simpleName {
                |    String ENTRYPOINT = "${FabricModLayout.ADAPTER_ENTRYPOINT_KEY}";
                |
                |    void ${FabricModLayout.ADAPTER_METHOD}();
                |}
                |""".trimMargin()
        }
    }
}
