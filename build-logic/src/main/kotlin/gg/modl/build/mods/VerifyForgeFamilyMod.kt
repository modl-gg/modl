package gg.modl.build.mods

import gg.modl.build.ArchiveEntries
import gg.modl.build.VerifyDistributionJar
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import java.io.File

@CacheableTask
abstract class VerifyForgeFamilyMod : VerifyDistributionJar() {
    @get:Input
    abstract val loader: Property<ModLoader>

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
        val problems = ForgeFamilyMod.of(loader.get()).problems(jar, expected)
        return Findings(problems, adapters.get().joinToString("") { "  ${it.id}: Minecraft ${it.minecraft}, Java ${java.get()}\n" })
    }

    override fun ownEntry(entry: String): Boolean = ForgeFamilyMod.of(loader.get()).ownEntry(entry, adapters.get())
}
