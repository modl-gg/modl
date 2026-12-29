package gg.modl.build.forge

import gg.modl.build.jar.PluginJarContents
import gg.modl.build.jar.TestJars
import gg.modl.build.mods.ForgeFamilyExpectations
import gg.modl.build.mods.ModAdapter
import gg.modl.build.mods.ModLoader
import gg.modl.build.mods.ModdedLayout
import gg.modl.build.mods.ModsToml
import gg.modl.build.mods.ModsTomlDependency
import gg.modl.build.mods.ModsTomlDialect
import gg.modl.build.mods.VoiceChatPluginCheck
import groovy.json.JsonOutput
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ForgeModJarCheckTest {
    private val check = ForgeModJarCheck(ForgeFamilyExpectations(MOD_ID, VERSION, listOf(ModAdapter("v1_20_1", MINECRAFT, JAVA)), JAVA, setOf(MIXIN_EXTRAS)))

    @Test
    fun theLayoutForgeLoadsPasses() {
        assertEquals(emptyList<String>(), check.check(TestJars.archive(layout())))
    }

    @Test
    fun mixinsWithoutTheManifestAttributeOrRefmapAreRefused() {
        val problems = check.check(TestJars.archive(layout() - ForgeModLayout.REFMAP + (PluginJarContents.MANIFEST to "Manifest-Version: 1.0\n".toByteArray())))

        assertTrue(problems.any { it.contains(ForgeModLayout.MIXIN_CONFIGS_ATTRIBUTE) }, problems.toString())
        assertTrue(problems.any { it.contains("missing ${ForgeModLayout.REFMAP}") }, problems.toString())
    }

    @Test
    fun aMixinTheConfigurationDoesNotListIsRefused() {
        val forgotten = "${ForgeModLayout.MIXIN_PACKAGE}.ForgottenMixin"
        val problems = check.check(TestJars.archive(layout() + (TestJars.classEntry(forgotten) to TestJars.classFile(forgotten, JAVA))))

        assertEquals(listOf("${ForgeModLayout.MIXIN_CONFIG} does not list ${TestJars.classEntry(forgotten)}, so no server applies it"), problems)
    }

    @Test
    fun anEmptyMixinListIsRefusedTogetherWithTheMissingRefmap() {
        val config = JsonOutput.toJson(WriteForgeMixinConfig.mixinConfig(JAVA, emptyList())).toByteArray()
        val problems = check.check(TestJars.archive(layout() - ForgeModLayout.REFMAP + (ForgeModLayout.MIXIN_CONFIG to config)))

        assertTrue(problems.any { it == "${ForgeModLayout.MIXIN_CONFIG} lists no mixins" }, problems.toString())
        assertTrue(problems.any { it.contains("missing ${ForgeModLayout.REFMAP}") }, problems.toString())
    }

    @Test
    fun aModWithoutPackMetadataOrNestedMixinExtrasIsRefused() {
        val problems = check.check(TestJars.archive(layout() - ModsToml.PACK_METADATA - ForgeModLayout.JAR_IN_JAR_METADATA))

        assertTrue(problems.any { it.contains("missing ${ModsToml.PACK_METADATA}") }, problems.toString())
        assertTrue(problems.any { it.contains("missing ${ForgeModLayout.JAR_IN_JAR_METADATA}") }, problems.toString())
    }

    @Test
    fun aVoiceChatPluginWithoutItsAnnotationIsRefused() {
        val problems = check.check(TestJars.archive(layout() + TestJars.voicePlugin(JAVA, annotated = false)))

        assertEquals(listOf("${ModdedLayout.SIMPLE_VOICE_CHAT_PLUGIN} must carry de.maxhenkel.voicechat.api.ForgeVoicechatPlugin so Simple Voice Chat finds it"), problems)
    }

    @Test
    fun classesNewerThanJava17AreRefused() {
        val problems = check.check(TestJars.archive(layout() + (TestJars.classEntry(ForgeModLayout.MOD_CLASS) to TestJars.classFile(ForgeModLayout.MOD_CLASS, 21))))

        assertEquals(listOf("gg/modl/minecraft/forge/ForgeMod.class needs Java 21, but Forge reads every class of the mod with Java 17"), problems)
    }

    private fun layout(): Map<String, ByteArray> {
        val mixin = "${ForgeModLayout.MIXIN_PACKAGE}.ExampleMixin"
        val toml = ModsToml(
            dialect = ModsTomlDialect.FORGE,
            loaderVersion = ForgeModLayout.LOADER_VERSION_RANGE,
            license = ModLoader.LICENSE,
            modId = MOD_ID,
            version = VERSION,
            displayName = "modl",
            description = "moderation",
            authors = "byteful",
            url = "https://example.invalid",
            mixinConfigs = emptyList(),
            dependencies = listOf(
                ModsTomlDependency(ForgeModLayout.LOADER_MOD, required = true, versionRange = "[47.4.29,)"),
                ModsTomlDependency(ForgeModLayout.MINECRAFT_MOD, required = true, versionRange = ModsToml.exactVersions(listOf(MINECRAFT))),
            ) + VoiceChatPluginCheck.dependencies(),
        )
        val jarJar = mapOf("jars" to listOf(mapOf("identifier" to mapOf("group" to "io.github.llamalad7", "artifact" to "mixinextras-forge"),
            "path" to "META-INF/jarjar/mixinextras-forge-0.5.5.jar")))
        return linkedMapOf(
            ForgeModLayout.MOD_METADATA to toml.write().toByteArray(),
            ModsToml.PACK_METADATA to toml.packMetadata().orEmpty().toByteArray(),
            PluginJarContents.MANIFEST to "Manifest-Version: 1.0\n${ForgeModLayout.MIXIN_CONFIGS_ATTRIBUTE}: ${ForgeModLayout.MIXIN_CONFIG}\n".toByteArray(),
            TestJars.classEntry(ForgeModLayout.MOD_CLASS) to TestJars.classFile(ForgeModLayout.MOD_CLASS, JAVA),
            TestJars.classEntry(ModdedLayout.MIXIN_TARGET_PLUGIN) to TestJars.classFile(ModdedLayout.MIXIN_TARGET_PLUGIN, JAVA),
            TestJars.classEntry(mixin) to TestJars.classFile(mixin, JAVA),
            ForgeModLayout.MIXIN_CONFIG to JsonOutput.toJson(WriteForgeMixinConfig.mixinConfig(JAVA, listOf("ExampleMixin"))).toByteArray(),
            ForgeModLayout.REFMAP to "{}".toByteArray(),
            ForgeModLayout.JAR_IN_JAR_METADATA to JsonOutput.toJson(jarJar).toByteArray(),
            "META-INF/jarjar/mixinextras-forge-0.5.5.jar" to byteArrayOf(),
            TestJars.voicePlugin(JAVA),
        )
    }

    private companion object {
        const val MOD_ID = "modl"
        const val VERSION = "3.0.0"
        const val MINECRAFT = "1.20.1"
        const val JAVA = 17
        const val MIXIN_EXTRAS = "io.github.llamalad7:mixinextras-forge"
    }
}
