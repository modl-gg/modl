package gg.modl.build.jvm

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class GenerateJavaConstants : DefaultTask() {
    @get:Input
    abstract val className: Property<String>

    @get:Input
    abstract val constants: MapProperty<String, String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val qualifiedName = className.get()
        val output = outputDirectory.get().asFile
        output.deleteRecursively()
        val source = output.resolve(JavaConstantsSource.path(qualifiedName))
        source.parentFile.mkdirs()
        source.writeText(JavaConstantsSource.render(qualifiedName, constants.get()))
    }
}
