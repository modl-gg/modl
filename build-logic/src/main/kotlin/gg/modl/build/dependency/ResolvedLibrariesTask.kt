package gg.modl.build.dependency

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import java.io.File
import java.io.Serializable

abstract class ResolvedLibrariesTask : DefaultTask() {
    @get:Input
    abstract val resolvedLibraries: ListProperty<ResolvedLibrary>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val resolvedFiles: ConfigurableFileCollection

    fun librariesOf(classpath: Provider<out Configuration>) {
        val artifacts = classpath.flatMap { it.incoming.artifacts.resolvedArtifacts }
        resolvedLibraries.addAll(artifacts.map { results -> results.map(ResolvedLibrary::of) })
        resolvedFiles.from(artifacts.map { results -> results.map(ResolvedArtifactResult::getFile) })
    }

    protected fun filesByLibrary(): Map<ResolvedLibrary, File> {
        val files = resolvedFiles.files.associateBy(File::getName)
        return resolvedLibraries.get().associateWith { files.getValue(it.fileName) }
    }
}

data class ResolvedLibrary(val fileName: String, val downloadFrom: MavenCoordinates?) : Serializable {
    companion object {
        fun of(result: ResolvedArtifactResult): ResolvedLibrary {
            val fileName = result.file.name
            return when (val component = result.id.componentIdentifier) {
                is ModuleComponentIdentifier -> ResolvedLibrary(
                    fileName,
                    MavenCoordinates.ofFile(component.group, component.module, component.version, fileName),
                )
                is ProjectComponentIdentifier -> ResolvedLibrary(fileName, null)
                else -> throw GradleException(
                    "${result.id.displayName} is neither a Maven module nor a project of this build, so the " +
                        "plugin can neither download it from Maven Central nor pack it"
                )
            }
        }
    }
}
