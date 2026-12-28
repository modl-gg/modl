package gg.modl.build

import gg.modl.build.requirements.PluginHostRequirements
import gg.modl.build.requirements.PluginRequirement
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import java.io.File

@CacheableTask
abstract class VerifyPluginJar : VerifyDistributionJar() {
    @get:Input
    abstract val platformJava: MapProperty<ModuleHost, Int>

    override fun inspect(jar: ArchiveEntries, payloadArchive: File): Findings {
        val problems = PluginDescriptorCheck.problems(jar, hosts.get()) + EmbeddedPayloadArchive.problems(payloadArchive, expectedVersion.get())
        return Findings(problems, "serves ${hosts.get().sorted().joinToString(", ")}\n")
    }

    override fun demandedBy(jar: ArchiveEntries): List<PluginRequirement> = PluginHostRequirements.demandedBy(jar, platformJava.get())
}
