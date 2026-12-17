package gg.modl.build.neoforge

import gg.modl.build.ArchiveEntries
import gg.modl.build.VerifyDistributionJar
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import java.io.File

@CacheableTask
abstract class VerifyNeoForgeMod : VerifyDistributionJar() {
    @get:Input
    abstract val modId: Property<String>

    @get:Input
    abstract val adapters: ListProperty<NeoForgeModJarCheck.Adapter>

    @get:Input
    abstract val java: Property<Int>

    override fun inspect(jar: ArchiveEntries, payloadArchive: File): Findings {
        val problems = NeoForgeModJarCheck(
            NeoForgeModJarCheck.Expectations(modId.get(), expectedVersion.get(), adapters.get(), java.get())
        ).check(jar)
        return Findings(problems, adapters.get().joinToString("") { "  ${it.id}: Minecraft ${it.minecraft}, Java ${java.get()}\n" })
    }

    override fun ownEntry(entry: String): Boolean = adapters.get().any {
        entry.startsWith(NeoForgeModLayout.internalName(NeoForgeModLayout.relocatedRoot(it.id)) + "/") ||
            entry == NeoForgeModLayout.mixinConfig(it.id) || entry == NeoForgeModLayout.mixinList(it.id)
    }
}
