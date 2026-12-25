package gg.modl.build.linkage

import gg.modl.build.mods.TestJars
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipException

class ClassIndexTest {
    @TempDir
    lateinit var directory: File

    @Test
    fun aReachedClassIsParsedFromItsJar() {
        val jar = jar("app.jar", "app/Entry.class" to SyntheticClass("app/Entry").declaring("start", "()V").bytes())

        ClassIndex.open(listOf(jar)).use { index ->
            val entry = requireNotNull(index["app/Entry"])

            assertEquals("app/Entry", entry.name)
            assertTrue(Member("start", "()V") in entry.declaredMembers)
        }
    }

    @Test
    fun aClassNoJarHoldsIsMissing() {
        val jar = jar("app.jar", "app/Entry.class" to SyntheticClass("app/Entry").bytes())

        ClassIndex.open(listOf(jar)).use { index ->
            assertFalse("app/Missing" in index)
            assertNull(index["app/Missing"])
        }
    }

    @Test
    fun anUnreadableClassFailsOnlyWhenItIsReached() {
        val jar = jar(
            "app.jar",
            "app/Entry.class" to SyntheticClass("app/Entry").bytes(),
            "app/Broken.class" to NOT_A_CLASS,
        )

        ClassIndex.open(listOf(jar)).use { index ->
            assertEquals("app/Entry", index["app/Entry"]?.name)
            assertTrue("app/Broken" in index)
            assertThrows<RuntimeException> { index["app/Broken"] }
        }
    }

    @Test
    fun aClassFiledUnderAnotherNameFailsWhenItIsReached() {
        val jar = jar("app.jar", "app/Renamed.class" to SyntheticClass("app/Original").bytes())

        ClassIndex.open(listOf(jar)).use { index ->
            val failure = assertThrows<IllegalStateException> { index["app/Renamed"] }

            val message = failure.message.orEmpty()
            assertTrue(message.startsWith("app/Renamed.class in "), message)
            assertTrue(message.endsWith("app.jar holds the class app/Original"), message)
        }
    }

    @Test
    fun theFirstJarThatHoldsAClassProvidesIt() {
        val first = jar("first.jar", "app/Shared.class" to SyntheticClass("app/Shared").declaring("first", "()V").bytes())
        val second = jar(
            "second.jar",
            "app/Shared.class" to SyntheticClass("app/Shared").declaring("second", "()V").bytes(),
            "app/Own.class" to SyntheticClass("app/Own").bytes(),
        )

        ClassIndex.open(listOf(first, second)).use { index ->
            assertTrue(Member("first", "()V") in requireNotNull(index["app/Shared"]).declaredMembers)
            assertTrue("app/Own" in index)
        }
    }

    @Test
    fun theFirstOfTwoParsedClassesWithOneNameWins() {
        val index = ClassIndex(
            listOf(
                SyntheticClass("app/Shared").declaring("first", "()V").toClassFile(),
                SyntheticClass("app/Shared").declaring("second", "()V").toClassFile(),
            )
        )

        assertTrue(Member("first", "()V") in requireNotNull(index["app/Shared"]).declaredMembers)
    }

    @Test
    fun leftOutPackagesAreMissingAndTheRestStaysReadable() {
        val jar = jar(
            "library.jar",
            "lib/json/Parser.class" to SyntheticClass("lib/json/Parser").bytes(),
            "lib/json/internal/Reader.class" to SyntheticClass("lib/json/internal/Reader").bytes(),
        )

        ClassIndex.open(listOf(jar)).use { index ->
            val visible = index.without(PackageSet(listOf("lib.json.internal")))

            assertFalse("lib/json/internal/Reader" in visible)
            assertNull(visible["lib/json/internal/Reader"])
            assertEquals("lib/json/Parser", visible["lib/json/Parser"]?.name)
            assertTrue("lib/json/internal/Reader" in index)
        }
    }

    @Test
    fun metadataAndModuleDescriptorsAreNotClassesOnTheClassPath() {
        val jar = jar(
            "app.jar",
            "module-info.class" to NOT_A_CLASS,
            "META-INF/versions/21/app/Entry.class" to NOT_A_CLASS,
            "app/readme.txt" to NOT_A_CLASS,
        )

        ClassIndex.open(listOf(jar)).use { index ->
            listOf("module-info", "META-INF/versions/21/app/Entry", "app/readme.txt", "app/readme").forEach { name ->
                assertFalse(name in index, name)
            }
        }
    }

    @Test
    fun aFileThatIsNoJarCannotBeOpened() {
        val jar = jar("app.jar", "app/Entry.class" to SyntheticClass("app/Entry").bytes())
        val damaged = directory.resolve("damaged.jar").apply { writeBytes(NOT_A_CLASS) }

        assertThrows<ZipException> { ClassIndex.open(listOf(jar, damaged)) }
    }

    private fun jar(name: String, vararg entries: Pair<String, ByteArray>): File =
        TestJars.write(directory.resolve(name), mapOf(*entries))

    private companion object {
        val NOT_A_CLASS = "this is not a class file".toByteArray()
    }
}
