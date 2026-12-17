package gg.modl.build

import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import org.gradle.api.file.Directory

object DistributionJarLayout {
    fun pack(jar: ShadowJar, repositoryRoot: Directory, relocations: List<PackageRelocation>, payloadPin: Any, bundledLibraries: Any) {
        relocations.forEach { jar.relocate(it.pattern, it.destination) }
        jar.exclude(PluginJarContents.EXCLUDED_PATTERNS)
        jar.from(LegalNotices.noticeFiles(repositoryRoot))
        jar.from(LegalNotices.licenseTexts(repositoryRoot)) {
            include(VendoredCode.LICENSES)
            into(LegalNotices.JAR_LICENSE_TEXTS)
        }
        jar.from(payloadPin) {
            into(PluginJarContents.EMBEDDED_PAYLOAD_DIRECTORY)
        }
        jar.from(bundledLibraries) {
            into(PluginJarContents.BUNDLED_LIBRARIES_DIRECTORY)
        }
    }
}
