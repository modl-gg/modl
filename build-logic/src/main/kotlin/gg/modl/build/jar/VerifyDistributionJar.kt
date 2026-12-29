package gg.modl.build.jar

import gg.modl.build.payload.EmbeddedPayloadPin
import gg.modl.build.requirements.PluginRequirement
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.artifacts.Configuration
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File
import gg.modl.build.requirements.PluginRequirementsCheck
import gg.modl.build.sha256
import gg.modl.build.toHex

abstract class VerifyDistributionJar : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val distributionJar: RegularFileProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val payload: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val bundledFiles: ConfigurableFileCollection

    @get:Input
    abstract val bundledModules: ListProperty<PackedModule>

    @get:Classpath
    abstract val packedFiles: ConfigurableFileCollection

    @get:Input
    abstract val packedModules: ListProperty<PackedModule>

    @get:Input
    abstract val hosts: SetProperty<ModuleHost>

    @get:Input
    abstract val expectedVersion: Property<String>

    @get:Input
    abstract val runtimeLoaded: ListProperty<PackageRelocation>

    @get:Input
    abstract val shaded: ListProperty<PackageRelocation>

    @get:Input
    abstract val shadedLibraries: SetProperty<ShadedLibrary>

    @get:OutputFile
    abstract val report: RegularFileProperty

    init {
        shadedLibraries.convention(emptySet())
        bundledModules.convention(emptyList())
    }

    fun packs(runtimeClasspath: Configuration) {
        val artifacts = runtimeClasspath.incoming.artifacts
        packedFiles.from(artifacts.artifactFiles)
        packedModules.set(artifacts.resolvedArtifacts.map(PackedModule::of))
    }

    fun bundles(runtimeLoadedLibraries: Configuration) {
        val artifacts = runtimeLoadedLibraries.incoming.artifacts
        bundledFiles.from(artifacts.artifactFiles)
        bundledModules.set(artifacts.resolvedArtifacts.map(PackedModule::of))
    }

    protected class Findings(val problems: List<String>, val summary: String)

    protected abstract fun inspect(jar: ArchiveEntries, payloadArchive: File): Findings

    protected abstract fun demandedBy(jar: ArchiveEntries): List<PluginRequirement>

    protected open fun ownEntry(entry: String): Boolean = false

    @TaskAction
    fun verify() {
        val jarFile = distributionJar.get().asFile
        val payloadArchive = payload.files.singleOrNull()
            ?: throw GradleException("expected one embedded server payload, found ${payload.files.map { it.name }}")
        val pin = EmbeddedPayloadPin(expectedVersion.get(), payloadArchive.sha256().toHex(), payloadArchive.length())
        if (pin.fileName != payloadArchive.name) {
            throw GradleException("The embedded server payload is ${payloadArchive.name}, but modl ${pin.version} needs ${pin.fileName}")
        }
        val jar = ArchiveEntries.read(jarFile)
        val check = DistributionJarCheck(
            DistributionJarCheck.Expectations(
                hosts = hosts.get(),
                modules = modules(),
                bundledLibraries = bundledLibraries(),
                payload = pin,
                runtimeLoaded = runtimeLoaded.get(),
                shaded = shaded.get(),
                shadedLibraries = shadedLibraries.get(),
            )
        )
        val findings = inspect(jar, payloadArchive)
        val problems = check.check(jar, ::ownEntry) + PluginRequirementsCheck.problems(jar, ::demandedBy) + findings.problems
        if (problems.isNotEmpty()) {
            throw GradleException("${jarFile.name} failed verification:\n" + problems.joinToString("\n") { "  $it" })
        }
        report.get().asFile.writeText(
            "${jarFile.name}: ${jar.files.size} entries from ${packedModules.get().size} modules, pins ${pin.fileName}\n" + findings.summary
        )
    }

    private fun modules(): List<DistributionJarCheck.Module> = packedModules.get().map { module ->
        DistributionJarCheck.Module(module.component, module.host, module.vendored, ArchiveEntries.read(fileOf(module, packedFiles)), module.thirdPartyData)
    }

    private fun bundledLibraries(): List<DistributionJarCheck.BundledLibrary> = bundledModules.get().map { module ->
        val file = fileOf(module, bundledFiles)
        DistributionJarCheck.BundledLibrary(module.component, module.vendored, file.sha256().toHex(), ArchiveEntries.read(file), module.thirdPartyData)
    }

    private fun fileOf(module: PackedModule, files: ConfigurableFileCollection): File =
        files.files.singleOrNull { it.name == module.fileName }
            ?: throw GradleException("${module.component} resolves to ${module.fileName}, which is not exactly one file on its classpath")
}
