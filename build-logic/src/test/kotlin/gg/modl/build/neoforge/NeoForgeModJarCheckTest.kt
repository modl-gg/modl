package gg.modl.build.neoforge

import gg.modl.build.jar.TestJars
import gg.modl.build.mods.ForgeFamilyExpectations
import gg.modl.build.mods.ModAdapter
import gg.modl.build.mods.ModLoader
import gg.modl.build.mods.ModsToml
import gg.modl.build.mods.ModsTomlDependency
import gg.modl.build.mods.ModsTomlDialect
import gg.modl.build.mods.VoiceChatPluginCheck
import groovy.json.JsonOutput
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NeoForgeModJarCheckTest {
    private val check = NeoForgeModJarCheck(ForgeFamilyExpectations(MOD_ID, VERSION, ADAPTERS, JAVA, emptySet()))

    @Test
    fun theLayoutNeoForgeLoadsPasses() {
        assertEquals(emptyList<String>(), check.check(TestJars.archive(layout())))
    }

    @Test
    fun aMissingMixinConfigurationInTheModsTomlIsRefused() {
        val problems = check.check(TestJars.archive(layout() + (NeoForgeModLayout.MOD_METADATA to modsToml(ADAPTERS.take(1)))))

        assertTrue(problems.any { it.contains("lists the mixin configurations") }, problems.toString())
        assertTrue(problems.any { it.contains("must require Minecraft [1.21.1],[26.4]") }, problems.toString())
    }

    @Test
    fun theVoiceChatPluginMustBeAnnotatedAndItsModsOptional() {
        val entries = layout() + TestJars.voicePlugin(JAVA, annotated = false) +
            (NeoForgeModLayout.MOD_METADATA to modsToml(ADAPTERS, voiceDependencies = emptyList()))

        val problems = check.check(TestJars.archive(entries))

        assertTrue(problems.any { it.contains("ForgeVoicechatPlugin") }, problems.toString())
        assertTrue(problems.any { it.contains("voicechat as an optional dependency") }, problems.toString())
        assertTrue(problems.any { it.contains("plasmovoice as an optional dependency") }, problems.toString())
    }

    @Test
    fun anAdapterThatWasNotRelocatedIsRefused() {
        val unrelocated = "${NeoForgeModLayout.ADAPTER_SOURCE_PACKAGE}.${NeoForgeModLayout.ADAPTER_CLASS_NAME}"
        val problems = check.check(TestJars.archive(layout() + (TestJars.classEntry(unrelocated) to TestJars.classFile(unrelocated, JAVA))))

        assertTrue(problems.any { it.contains("was not relocated") }, problems.toString())
    }

    @Test
    fun theOuterModMustNotReachMinecraft() {
        val outer = "gg.modl.minecraft.core.Example"
        val entries = layout() + (TestJars.classEntry(outer) to TestJars.classFile(outer, JAVA, references = listOf("net.minecraft.server.MinecraftServer")))

        val problems = check.check(TestJars.archive(entries))

        assertEquals(listOf("the outer mod: gg/modl/minecraft/core/Example.class references net/minecraft/; only the Minecraft adapters may"), problems)
    }

    @Test
    fun aMixinListNamingAMissingClassIsRefused() {
        val problems = check.check(TestJars.archive(layout() + (NeoForgeModLayout.mixinList("v26_4") to "GoneMixin\n".toByteArray())))

        assertTrue(problems.any { it.contains("GoneMixin.class, which is not in the jar") }, problems.toString())
    }

    @Test
    fun aMixinTheAdapterDoesNotListIsRefused() {
        val forgotten = "${NeoForgeModLayout.mixinPackage("v26_4")}.ForgottenMixin"
        val problems = check.check(TestJars.archive(layout() + (TestJars.classEntry(forgotten) to TestJars.classFile(forgotten, JAVA))))

        assertEquals(listOf("${NeoForgeModLayout.mixinList("v26_4")} does not list ${TestJars.classEntry(forgotten)}, so no server applies it"), problems)
    }

    @Test
    fun aMixinConfigurationForAnotherJavaIsRefused() {
        val config = JsonOutput.toJson(WriteNeoForgeAdapterMixins.mixinConfig("v26_4", 25)).toByteArray()
        val problems = check.check(TestJars.archive(layout() + (NeoForgeModLayout.mixinConfig("v26_4") to config)))

        assertEquals(listOf("${NeoForgeModLayout.mixinConfig("v26_4")} must set compatibilityLevel to JAVA_21"), problems)
    }

    private fun layout(): Map<String, ByteArray> {
        val entries = linkedMapOf(
            NeoForgeModLayout.MOD_METADATA to modsToml(ADAPTERS),
            TestJars.classEntry(NeoForgeModLayout.MOD_CLASS) to TestJars.classFile(NeoForgeModLayout.MOD_CLASS, JAVA),
            TestJars.classEntry(NeoForgeModLayout.MIXIN_PLUGIN) to TestJars.classFile(NeoForgeModLayout.MIXIN_PLUGIN, JAVA),
            TestJars.classEntry(NeoForgeModLayout.ADAPTERS_CLASS) to TestJars.classFile(NeoForgeModLayout.ADAPTERS_CLASS, JAVA,
                strings = ADAPTERS.flatMap { listOf(it.minecraft, NeoForgeModLayout.adapterClass(it.id)) }),
            TestJars.voicePlugin(JAVA),
        )
        ADAPTERS.forEach { adapter ->
            val adapterClass = NeoForgeModLayout.adapterClass(adapter.id)
            val mixin = "${NeoForgeModLayout.mixinPackage(adapter.id)}.ExampleMixin"
            entries[TestJars.classEntry(adapterClass)] = TestJars.classFile(adapterClass, JAVA, interfaces = listOf(NeoForgeModLayout.ADAPTER_INTERFACE),
                references = listOf("net.minecraft.server.MinecraftServer"))
            entries[TestJars.classEntry(mixin)] = TestJars.classFile(mixin, JAVA)
            entries[NeoForgeModLayout.mixinConfig(adapter.id)] = JsonOutput.toJson(WriteNeoForgeAdapterMixins.mixinConfig(adapter.id, JAVA)).toByteArray()
            entries[NeoForgeModLayout.mixinList(adapter.id)] = "ExampleMixin\n".toByteArray()
        }
        return entries
    }

    private fun modsToml(adapters: List<ModAdapter>, voiceDependencies: List<ModsTomlDependency> = VoiceChatPluginCheck.dependencies()): ByteArray = ModsToml(
        dialect = ModsTomlDialect.NEOFORGE,
        loaderVersion = "[4,)",
        license = ModLoader.LICENSE,
        modId = MOD_ID,
        version = VERSION,
        displayName = "modl",
        description = "moderation",
        authors = "byteful",
        url = "https://example.invalid",
        mixinConfigs = adapters.map { NeoForgeModLayout.mixinConfig(it.id) },
        dependencies = listOf(
            ModsTomlDependency(NeoForgeModLayout.LOADER_MOD, required = true, versionRange = "[21.1.268,)"),
            ModsTomlDependency(NeoForgeModLayout.MINECRAFT_MOD, required = true, versionRange = ModsToml.exactVersions(adapters.map { it.minecraft })),
        ) + voiceDependencies,
    ).write().toByteArray()

    private companion object {
        const val MOD_ID = "modl"
        const val VERSION = "3.0.0"
        const val JAVA = 21
        val ADAPTERS = listOf(ModAdapter("v1_21_1", "1.21.1", 21), ModAdapter("v26_4", "26.4", 25))
    }
}
