package gg.modl.build.jar

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PluginJarContentsTest {
    @Test
    fun theShadowPatternsAndTheVerifierExcludeTheSameEntries() {
        assertEquals(listOf("**/module-info.class", "META-INF/maven/**", "META-INF/proguard/**", "META-INF/versions/**", "google/protobuf/**",
            "META-INF/*.kotlin_module"), PluginJarContents.EXCLUDED_PATTERNS)
        listOf("module-info.class", "META-INF/versions/9/module-info.class", "META-INF/versions/9/org/yaml/Logger.class",
            "META-INF/maven/a/b/pom.xml", "META-INF/proguard/x.pro", "google/protobuf/any.proto", "META-INF/core.kotlin_module").forEach { assertTrue(PluginJarContents.isExcluded(it), it) }
        listOf("gg/modl/Module.class", "META-INF/services/x", "META-INF/sub/core.kotlin_module")
            .forEach { assertFalse(PluginJarContents.isExcluded(it), it) }
    }

    @Test
    fun theLayoutHoldsTheNoticesTheLicenseTextsThePinTheRequirementsAndTheBundledLibraries() {
        listOf(PluginJarContents.MANIFEST, "LICENSE", "THIRD_PARTY_NOTICES.md", "META-INF/licenses/libby-MIT.txt",
            "modl-server/payload.txt", "modl-update/requirements.txt", "modl-libs/proto-3.0.0.jar").forEach { assertTrue(PluginJarContents.isLayoutEntry(it), it) }
        assertFalse(PluginJarContents.isLayoutEntry("gg/modl/Module.class"))
        assertFalse(PluginJarContents.isLayoutEntry("modl-update/other.txt"))
    }
}
