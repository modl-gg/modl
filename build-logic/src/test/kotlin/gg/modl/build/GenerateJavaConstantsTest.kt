package gg.modl.build

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GenerateJavaConstantsTest {
    @Test
    fun writesSortedStringConstantsInAFinalClass() {
        val source = GenerateJavaConstants.source("gg.modl.example.Layout", mapOf("SECOND" to "b\"c", "FIRST" to "a\\b"))

        assertEquals(
            """
            package gg.modl.example;

            public final class Layout {
                public static final String FIRST = "a\\b";
                public static final String SECOND = "b\"c";

                private Layout() {}
            }

            """.trimIndent(),
            source,
        )
    }

    @Test
    fun theRuntimeLayoutNamesThePinAndTheBundledLibrariesTheVerifiersCheck() {
        assertEquals(
            mapOf("BUNDLED_LIBRARIES_DIRECTORY" to "modl-libs", "EMBEDDED_PAYLOAD_PIN" to "modl-server/payload.txt"),
            PluginJarContents.RUNTIME_LAYOUT_CONSTANTS,
        )
    }
}
