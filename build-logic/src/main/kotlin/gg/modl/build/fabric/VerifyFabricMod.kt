package gg.modl.build.fabric

import gg.modl.build.EmbeddedPayloadPin
import gg.modl.build.PluginJarContents
import gg.modl.build.PluginRelocations
import gg.modl.build.sha256
import gg.modl.build.toHex
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class VerifyFabricMod : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val modJar: RegularFileProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val payload: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val bundledLibraries: ConfigurableFileCollection

    @get:Input
    abstract val modId: Property<String>

    @get:Input
    abstract val expectedVersion: Property<String>

    @get:Input
    abstract val adapterIds: SetProperty<String>

    @get:Input
    abstract val requiredLicenses: ListProperty<String>

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun verify() {
        val jar = modJar.get().asFile
        val archive = payload.files.singleOrNull()
            ?: throw GradleException("expected one embedded server payload, found ${payload.files.map { it.name }}")
        val pin = EmbeddedPayloadPin(expectedVersion.get(), archive.sha256().toHex(), archive.length())
        if (pin.fileName != archive.name) throw GradleException("The embedded server payload is ${archive.name}, not ${pin.fileName}")
        val check = FabricModJarCheck(
            FabricModJarCheck.Expectations(
                modId = modId.get(),
                version = expectedVersion.get(),
                adapterIds = adapterIds.get(),
                bundledLibraries = bundledLibraries.files.map { it.name }.toSet(),
                bundledLibraryClasses = bundledLibraries.files.flatMap { ArchiveEntries.read(it).classes().keys }.toSet(),
                requiredFiles = requiredLicenses.get().map { "${PluginJarContents.LICENSES_DIRECTORY}/$it" },
                payload = pin,
                runtimeLoaded = PluginRelocations.SHARED_CLASS_LOADER,
                shaded = FabricRelocations.SHADED_ONLY,
            )
        )
        val result = check.check(ArchiveEntries.read(jar))
        if (result.problems.isNotEmpty()) {
            throw GradleException("${jar.name} failed verification:\n" + result.problems.joinToString("\n") { "  $it" })
        }
        report.get().asFile.writeText(
            "${jar.name}: modl ${expectedVersion.get()}\n" +
                result.adapters.joinToString("") { "  ${it.id}: Minecraft ${it.minecraft}, Java ${it.java}\n" }
        )
    }
}
