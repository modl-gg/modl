package gg.modl.build.forgefamily

import gg.modl.build.jar.ArchiveEntries
import gg.modl.build.jar.VerifyDistributionJar
import gg.modl.build.mods.ForgeFamilyExpectations
import gg.modl.build.mods.ForgeFamilyRequirements
import gg.modl.build.mods.ModAdapter
import gg.modl.build.requirements.PluginRequirement
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import java.io.File

@CacheableTask
abstract class VerifyForgeFamilyMod : VerifyDistributionJar() {
    @get:Input
    abstract val loader: Property<ForgeFamilyLoader>

    @get:Input
    abstract val modId: Property<String>

    @get:Input
    abstract val adapters: ListProperty<ModAdapter>

    @get:Input
    abstract val java: Property<Int>

    @get:Input
    abstract val nestedModules: SetProperty<String>

    override fun inspect(jar: ArchiveEntries, payloadArchive: File): Findings {
        val expected = ForgeFamilyExpectations(modId.get(), expectedVersion.get(), adapters.get(), java.get(), nestedModules.get())
        val problems = loader.get().jarCheck.problems(jar, expected)
        return Findings(problems, adapters.get().joinToString("") { "  ${it.id}: Minecraft ${it.minecraft}, Java ${it.java}\n" })
    }

    override fun demandedBy(jar: ArchiveEntries): List<PluginRequirement> =
        ForgeFamilyRequirements.demandedBy(jar, loader.get().loader, loader.get().mod, modId.get(), adapters.get())

    override fun ownEntry(entry: String): Boolean = loader.get().jarCheck.ownEntry(entry, adapters.get())
}
