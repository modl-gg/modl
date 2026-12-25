package gg.modl.build

import gg.modl.build.linkage.SyntheticClass
import gg.modl.build.mods.TestJars
import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File

class VerifyPlatformLinkageTest {
    @TempDir
    lateinit var directory: File

    @Test
    fun writesAReportWhenEveryReachedClassLinks() {
        val task = verifyTask(
            classEntry(SyntheticClass(ENTRY).calling(HELPER, "help", "()V"), ENTRY),
            classEntry(SyntheticClass(HELPER), HELPER),
        )

        task.verify()

        assertEquals(
            "plugin.yml: $ENTRY (Java 8, 2 classes), 0 references into server libraries (none declared) checked\n",
            report().readText(),
        )
    }

    @Test
    fun failsWhenAReachedClassIsMissingFromTheJar() {
        val task = verifyTask(classEntry(SyntheticClass(ENTRY).calling(HELPER, "help", "()V"), ENTRY))

        val failure = assertThrows<GradleException> { task.verify() }

        val message = failure.message.orEmpty()
        assertTrue(message.contains("$ENTRY uses class $HELPER, which is neither in the plugin jar nor in a library loaded at runtime"), message)
        assertFalse(report().exists())
    }

    @Test
    fun aLibraryLoadedAtRuntimeProvidesItsClasses() {
        val library = jar("library.jar", classEntry(SyntheticClass(HELPER), HELPER))
        val task = verifyTask(classEntry(SyntheticClass(ENTRY).calling(HELPER, "help", "()V"), ENTRY))
        task.runtimeLoadedLibraries.from(library)

        task.verify()

        assertTrue(report().readText().contains("$ENTRY (Java 8, 2 classes)"), report().readText())
    }

    @Test
    fun failsWhenTheServerLibrariesLackAReachedClassOrMember() {
        val library = jar("json.jar", classEntry(SyntheticClass("lib/json/Parser").declaring("parse", "()V"), "lib/json/Parser"))
        val entry = SyntheticClass(ENTRY)
            .calling("lib/json/Parser", "parse", "()V")
            .calling("lib/json/Parser", "stringify", "()V")
            .calling("lib/json/Writer", "write", "()V")
        val task = verifyTask(classEntry(entry, ENTRY)) {
            serverLibraryPackages.add("lib.json")
            serverLibraries.from(library)
        }

        val message = assertThrows<GradleException> { task.verify() }.message.orEmpty()

        assertTrue(message.contains("$ENTRY uses lib/json/Parser.stringify()V, which the server libraries (json.jar) do not provide"), message)
        assertTrue(message.contains("$ENTRY uses class lib/json/Writer, which the server libraries (json.jar) do not provide"), message)
        assertFalse(message.contains("Parser.parse"), message)
    }

    @Test
    fun aDamagedClassFailsTheCheckWhenAPlatformReachesIt() {
        val damaged = "$HELPER.class" to "damaged class file".toByteArray()

        verifyTask(classEntry(SyntheticClass(ENTRY), ENTRY), damaged).verify()
        val reaching = verifyTask(classEntry(SyntheticClass(ENTRY).calling(HELPER, "help", "()V"), ENTRY), damaged)

        assertThrows<RuntimeException> { reaching.verify() }
    }

    private fun verifyTask(
        vararg classes: Pair<String, ByteArray>,
        configure: VerifyPlatformLinkage.Platform.() -> Unit = {},
    ): VerifyPlatformLinkage {
        val project = ProjectBuilder.builder().withProjectDir(directory).build()
        val task = project.tasks.register("verifyPlatformLinkage", VerifyPlatformLinkage::class.java).get()
        task.pluginJar.set(jar("plugin.jar", DESCRIPTOR to "main: gg.modl.app.Entry\n".toByteArray(), *classes))
        task.platform(DESCRIPTOR, OLDEST_JAVA) { configure(this) }
        task.report.set(report())
        return task
    }

    private fun jar(name: String, vararg entries: Pair<String, ByteArray>): File =
        TestJars.write(directory.resolve(name), mapOf(*entries))

    private fun classEntry(content: SyntheticClass, name: String): Pair<String, ByteArray> = "$name.class" to content.bytes()

    private fun report(): File = directory.resolve("report.txt")

    private companion object {
        const val DESCRIPTOR = "plugin.yml"
        const val OLDEST_JAVA = 8
        const val ENTRY = "gg/modl/app/Entry"
        const val HELPER = "gg/modl/app/Helper"
    }
}
