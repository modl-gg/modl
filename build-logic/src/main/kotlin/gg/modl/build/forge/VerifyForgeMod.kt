package gg.modl.build.forge

import gg.modl.build.ArchiveEntries
import gg.modl.build.VerifyDistributionJar
import gg.modl.build.mods.ModdedLayout
import gg.modl.build.mods.ModsToml
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import java.io.File

@CacheableTask
abstract class VerifyForgeMod : VerifyDistributionJar() {
    @get:Input
    abstract val modId: Property<String>

    @get:Input
    abstract val minecraft: Property<String>

    @get:Input
    abstract val java: Property<Int>

    @get:Input
    abstract val nestedModules: SetProperty<String>

    override fun inspect(jar: ArchiveEntries, payloadArchive: File): Findings {
        val problems = ForgeModJarCheck(
            ForgeModJarCheck.Expectations(modId.get(), expectedVersion.get(), minecraft.get(), java.get(), nestedModules.get())
        ).check(jar)
        return Findings(problems, "  Minecraft ${minecraft.get()}, Java ${java.get()}\n")
    }

    override fun ownEntry(entry: String): Boolean =
        ADAPTER_PATHS.any(entry::startsWith) || entry.startsWith("${ForgeModLayout.JAR_IN_JAR_DIRECTORY}/") || entry == ForgeModLayout.MIXIN_CONFIG ||
            entry == ForgeModLayout.REFMAP || entry == ModsToml.PACK_METADATA

    private companion object {
        val ADAPTER_PATHS = listOf(ForgeModLayout.ROOT_PACKAGE, ModdedLayout.ADAPTER_PACKAGE).map { ForgeModLayout.internalName(it) + "/" }
    }
}
