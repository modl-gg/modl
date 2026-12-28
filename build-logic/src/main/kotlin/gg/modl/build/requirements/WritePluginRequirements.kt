package gg.modl.build.requirements

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class WritePluginRequirements : DefaultTask() {
    @get:Input
    abstract val requirements: ListProperty<PluginRequirement>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun write() {
        outputDirectory.get().asFile.resolve(PluginRequirements.FILE_NAME).writeText(PluginRequirements(requirements.get()).write())
    }
}
