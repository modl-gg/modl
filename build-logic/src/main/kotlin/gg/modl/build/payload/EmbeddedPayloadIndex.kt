package gg.modl.build.payload

import gg.modl.build.dependency.ResolvedLibrariesTask
import gg.modl.build.jar.JarContents
import gg.modl.build.sha256
import gg.modl.build.toHex
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

abstract class EmbeddedPayloadIndex : ResolvedLibrariesTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val packedFiles: ConfigurableFileCollection

    @get:Input
    abstract val payloadVersion: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun write() {
        val libraries = filesByLibrary()
        val index = ServerLibraryIndex(
            packed = (packedFiles.files + libraries.filterKeys { it.downloadFrom == null }.values)
                .map { ServerLibraryIndex.PackedLibrary(it.name, it.sha256().toHex(), it.length()) },
            central = libraries.mapNotNull { (library, file) ->
                library.downloadFrom?.takeUnless { JarContents.isMetadataOnly(file) }?.let { coordinates ->
                    ServerLibraryIndex.CentralLibrary(coordinates, file.sha256().toHex(), file.length())
                }
            },
        )
        val directory = outputDirectory.get().asFile
        directory.resolve(ServerLibraryIndex.FILE_NAME_IN_PAYLOAD).writeText(index.write())
        directory.resolve(EmbeddedPayloadArchive.VERSION_FILE).writeText("${payloadVersion.get()}\n")
    }
}
