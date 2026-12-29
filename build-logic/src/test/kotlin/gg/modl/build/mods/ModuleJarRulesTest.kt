package gg.modl.build.mods

import gg.modl.build.jar.ArchiveEntries
import gg.modl.build.jar.TestJars
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ModuleJarRulesTest {
    @Test
    fun onlyDirectoriesNamedLikePackagesOutsideModlAreRefused() {
        val jar = TestJars.archive(mapOf(
            "gg/modl/minecraft/core/locale/en_US.yml" to byteArrayOf(),
            "locale/en_US.yml" to byteArrayOf(),
            "modl-server/payload.txt" to byteArrayOf(),
            "META-INF/licenses/x.txt" to byteArrayOf(),
            "config.yml" to byteArrayOf(),
        ))

        val problems = ModuleJarRules.packageProblems(jar, ModLoader.NEOFORGE)

        assertEquals(1, problems.size, problems.toString())
        assertTrue(problems.single().startsWith("locale/ is outside gg/modl/"))
    }

    @Test
    fun aClassNewerThanTheLowestJavaIsRefused() {
        val jar = TestJars.archive(mapOf(
            TestJars.classEntry("gg.modl.Old") to TestJars.classFile("gg.modl.Old", java = 21),
            TestJars.classEntry("gg.modl.New") to TestJars.classFile("gg.modl.New", java = 25),
        ))

        val problems = ModuleJarRules.classVersionProblems(jar, ModLoader.NEOFORGE, 21)

        assertEquals(listOf("gg/modl/New.class needs Java 25, but NeoForge reads every class of the mod with Java 21"), problems)
    }

    @Test
    fun aMixinListMustNameExactlyTheMixinsOfTheJar() {
        val jar = mixinJar("LoginMixin", "LoginMixin${'$'}State", "network.PacketMixin", "network.ForgottenMixin")

        val problems = ModuleJarRules.mixinProblems(LIST, jar, MIXIN_PACKAGE, listOf("LoginMixin", "network.PacketMixin", "GoneMixin"))

        assertEquals(listOf(
            "$LIST lists gg/modl/mixin/GoneMixin.class, which is not in the jar",
            "$LIST does not list gg/modl/mixin/network/ForgottenMixin.class, so no server applies it",
        ), problems)
    }

    @Test
    fun aMatchingMixinListHasNoProblems() {
        val jar = mixinJar("LoginMixin", "LoginMixin${'$'}State", "network.PacketMixin")

        assertEquals(emptyList<String>(), ModuleJarRules.mixinProblems(LIST, jar, MIXIN_PACKAGE, listOf("LoginMixin", "network.PacketMixin")))
    }

    @Test
    fun anEmptyMixinListIsRefused() {
        assertEquals(listOf("$LIST lists no mixins"), ModuleJarRules.mixinProblems(LIST, mixinJar(), MIXIN_PACKAGE, emptyList()))
    }

    private fun mixinJar(vararg mixins: String): ArchiveEntries = TestJars.archive(
        mixins.associate { TestJars.classEntry("$MIXIN_PACKAGE.$it") to TestJars.classFile("$MIXIN_PACKAGE.$it") } +
            (TestJars.classEntry("gg.modl.Other") to TestJars.classFile("gg.modl.Other")))

    private companion object {
        const val LIST = "mixins.txt"
        const val MIXIN_PACKAGE = "gg.modl.mixin"
    }
}
