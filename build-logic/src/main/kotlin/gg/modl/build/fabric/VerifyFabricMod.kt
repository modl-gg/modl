package gg.modl.build.fabric

import gg.modl.build.jar.ArchiveEntries
import gg.modl.build.jar.VerifyDistributionJar
import gg.modl.build.requirements.PluginRequirement
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import java.io.File

@CacheableTask
abstract class VerifyFabricMod : VerifyDistributionJar() {
    @get:Input
    abstract val modId: Property<String>

    @get:Input
    abstract val adapterIds: SetProperty<String>

    override fun inspect(jar: ArchiveEntries, payloadArchive: File): Findings {
        val result = FabricModJarCheck(
            FabricModJarCheck.Expectations(
                modId = modId.get(),
                version = expectedVersion.get(),
                adapterIds = adapterIds.get(),
                relocations = runtimeLoaded.get() + shaded.get(),
            )
        ).check(jar)
        return Findings(result.problems, result.adapters.joinToString("") { "  ${it.id}: Minecraft ${it.minecraft}, Java ${it.java}\n" })
    }

    override fun demandedBy(jar: ArchiveEntries): List<PluginRequirement> = FabricRequirements.demandedBy(jar)

    override fun ownEntry(entry: String): Boolean = FabricModJarCheck.isNestedJar(entry)
}
