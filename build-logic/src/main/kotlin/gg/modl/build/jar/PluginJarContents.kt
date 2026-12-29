package gg.modl.build.jar

import gg.modl.build.license.LegalNotices
import gg.modl.build.payload.EmbeddedPayloadPin
import gg.modl.build.release.ReleaseKeysResource
import gg.modl.build.requirements.PluginRequirements

object PluginJarContents {
    const val UPLOAD_BUDGET_BYTES = 15_300_000L
    const val MANIFEST = "META-INF/MANIFEST.MF"
    const val BUNDLED_LIBRARIES_DIRECTORY = "modl-libs"
    const val EMBEDDED_PAYLOAD_DIRECTORY = "modl-server"
    const val EMBEDDED_PAYLOAD_PIN = "$EMBEDDED_PAYLOAD_DIRECTORY/${EmbeddedPayloadPin.FILE_NAME}"
    const val RELEASE_KEYS = ReleaseKeysResource.PATH
    const val RUNTIME_LAYOUT_CLASS = "gg.modl.minecraft.core.PluginJarLayout"

    private val EXCLUDED_FILE_NAMES = setOf("module-info.class")
    private val EXCLUDED_DIRECTORIES = listOf("META-INF/maven", "META-INF/proguard", "META-INF/versions", "google/protobuf")
    private val EXCLUDED_META_INF_SUFFIXES = listOf(".kotlin_module")
    private val LAYOUT_DIRECTORIES = listOf(LegalNotices.JAR_LICENSE_TEXTS, EMBEDDED_PAYLOAD_DIRECTORY, BUNDLED_LIBRARIES_DIRECTORY)

    val RUNTIME_LAYOUT_CONSTANTS = mapOf(
        "BUNDLED_LIBRARIES_DIRECTORY" to BUNDLED_LIBRARIES_DIRECTORY,
        "EMBEDDED_PAYLOAD_PIN" to EMBEDDED_PAYLOAD_PIN,
    )

    val REQUIRED_ENTRIES = LegalNotices.noticeEntries(LegalNotices.JAR_ROOT) + RELEASE_KEYS

    val RETIRED_PACKAGES = listOf(
        "gg/modl/minecraft/core/query/" to "classes of the removed TCP bridge server",
        "gg/modl/minecraft/core/bridge/" to "classes of the removed TCP bridge protocol",
        "gg/modl/minecraft/features/query/" to "classes of the removed TCP bridge client",
    )

    val EXCLUDED_PATTERNS: List<String> = EXCLUDED_FILE_NAMES.map { "**/$it" } +
        EXCLUDED_DIRECTORIES.map { "$it/**" } + EXCLUDED_META_INF_SUFFIXES.map { "${LegalNotices.META_INF}/*$it" }

    fun isExcluded(entry: String): Boolean =
        entry.substringAfterLast('/') in EXCLUDED_FILE_NAMES ||
            EXCLUDED_DIRECTORIES.any { entry.startsWith("$it/") } ||
            EXCLUDED_META_INF_SUFFIXES.any { entry.endsWith(it) && entry.substringBeforeLast('/') == LegalNotices.META_INF }

    fun isLayoutEntry(entry: String): Boolean =
        entry == MANIFEST || entry == PluginRequirements.ENTRY || entry in REQUIRED_ENTRIES || LAYOUT_DIRECTORIES.any { entry.startsWith("$it/") }
}
