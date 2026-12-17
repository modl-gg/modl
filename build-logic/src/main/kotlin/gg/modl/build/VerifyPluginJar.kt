package gg.modl.build

import org.gradle.api.tasks.CacheableTask
import java.io.File

@CacheableTask
abstract class VerifyPluginJar : VerifyDistributionJar() {
    override fun inspect(jar: ArchiveEntries, payloadArchive: File): Findings {
        val problems = PluginDescriptorCheck.problems(jar, hosts.get()) + EmbeddedPayloadArchive.problems(payloadArchive, expectedVersion.get())
        return Findings(problems, "serves ${hosts.get().sorted().joinToString(", ")}\n")
    }
}
