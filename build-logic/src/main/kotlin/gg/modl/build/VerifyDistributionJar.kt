package gg.modl.build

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

abstract class VerifyDistributionJar : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val distributionJar: RegularFileProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val payload: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val bundledLibraries: ConfigurableFileCollection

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

    @get:OutputFile
    abstract val report: RegularFileProperty

    fun packs(runtimeClasspath: Configuration) {
        val artifacts = runtimeClasspath.incoming.artifacts
        packedFiles.from(artifacts.artifactFiles)
        packedModules.set(artifacts.resolvedArtifacts.map(PackedModule::of))
    }

    protected class Findings(val problems: List<String>, val summary: String)

    protected abstract fun inspect(jar: ArchiveEntries, payloadArchive: File): Findings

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
                bundledLibraries = bundledLibraries.files.sortedBy { it.name }
                    .map { DistributionJarCheck.BundledLibrary(it.sha256().toHex(), ArchiveEntries.read(it)) },
                payload = pin,
                runtimeLoaded = runtimeLoaded.get(),
                shaded = shaded.get(),
            )
        )
        val findings = inspect(jar, payloadArchive)
        val problems = check.check(jar, ::ownEntry) + findings.problems
        if (problems.isNotEmpty()) {
            throw GradleException("${jarFile.name} failed verification:\n" + problems.joinToString("\n") { "  $it" })
        }
        report.get().asFile.writeText(
            "${jarFile.name}: ${jar.files.size} entries from ${packedModules.get().size} modules, pins ${pin.fileName}\n" + findings.summary
        )
    }

    private fun modules(): List<DistributionJarCheck.Module> {
        val files = packedFiles.files.groupBy { it.name }
        return packedModules.get().map { module ->
            val file = files[module.fileName]?.singleOrNull()
                ?: throw GradleException("${module.component} packs ${module.fileName}, which is not exactly one file on the classpath")
            DistributionJarCheck.Module(module.component, module.host, ArchiveEntries.read(file))
        }
    }
}
