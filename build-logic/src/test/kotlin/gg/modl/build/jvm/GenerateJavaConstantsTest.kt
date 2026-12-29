package gg.modl.build.jvm

import gg.modl.build.jar.PluginJarContents
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GenerateJavaConstantsTest {
    @Test
    fun writesSortedStringConstantsInAFinalClass() {
        val source = JavaConstantsSource.render("gg.modl.example.Layout", linkedMapOf("SECOND" to "b", "FIRST" to "a"))

        assertEquals(
            """
            package gg.modl.example;

            public final class Layout {
                public static final String FIRST = "a";
                public static final String SECOND = "b";

                private Layout() {
                }
            }

            """.trimIndent(),
            source,
        )
    }

    @Test
    fun escapesEveryCharacterAJavaStringLiteralCannotHoldAsItIs() {
        assertEquals("\"a\\\\b\"", JavaConstantsSource.javaString("a\\b"))
        assertEquals("\"b\\\"c\"", JavaConstantsSource.javaString("b\"c"))
        assertEquals("\"1\\n2\\r3\\t4\"", JavaConstantsSource.javaString("1\n2\r3\t4"))
        assertEquals("\"\\u0000\\u001b\\u007f\"", JavaConstantsSource.javaString("\u0000\u001b\u007f"))
        assertEquals("\"\\\\u0041\"", JavaConstantsSource.javaString("\\u0041"))
        assertEquals("\"modl-server/payload.txt\"", JavaConstantsSource.javaString("modl-server/payload.txt"))
    }

    @Test
    fun theRuntimeLayoutNamesThePinAndTheBundledLibrariesTheVerifiersCheck() {
        assertEquals(
            mapOf("BUNDLED_LIBRARIES_DIRECTORY" to "modl-libs", "EMBEDDED_PAYLOAD_PIN" to "modl-server/payload.txt"),
            PluginJarContents.RUNTIME_LAYOUT_CONSTANTS,
        )
    }
}
