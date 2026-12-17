package gg.modl.build.mods

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class WriteJavaConstants : DefaultTask() {
    @get:Input
    abstract val className: Property<String>

    @get:Input
    abstract val constants: MapProperty<String, String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun write() {
        val output = outputDirectory.get().asFile
        output.deleteRecursively()
        val file = output.resolve(JavaConstantsSource.path(className.get()))
        file.parentFile.mkdirs()
        file.writeText(JavaConstantsSource.render(className.get(), constants.get()))
    }
}
