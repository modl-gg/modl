package gg.modl.build

import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import org.gradle.api.artifacts.Configuration
import org.gradle.api.file.Directory
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider

object DistributionJarLayout {
    fun pack(
        jar: ShadowJar,
        repositoryRoot: Directory,
        relocations: List<PackageRelocation>,
        payloadPin: Provider<Directory>,
        runtimeClasspath: Configuration,
        bundledLibraries: Configuration,
    ) {
        relocations.forEach { jar.relocate(it.pattern, it.destination) }
        jar.exclude(PluginJarContents.EXCLUDED_PATTERNS)
        jar.from(LegalNotices.noticeFiles(repositoryRoot))
        jar.from(vendoredLicenseTexts(repositoryRoot, runtimeClasspath, bundledLibraries)) {
            into(LegalNotices.JAR_LICENSE_TEXTS)
        }
        jar.from(payloadPin) {
            into(PluginJarContents.EMBEDDED_PAYLOAD_DIRECTORY)
        }
        jar.from(bundledLibraries) {
            into(PluginJarContents.BUNDLED_LIBRARIES_DIRECTORY)
        }
    }

    private fun vendoredLicenseTexts(repositoryRoot: Directory, vararg packed: Configuration): Provider<List<RegularFile>> {
        val texts = repositoryRoot.dir(LegalNotices.LICENSE_TEXTS)
        return packed.map { it.incoming.artifacts.resolvedArtifacts }
            .reduce { all, next -> all.zip(next) { left, right -> left + right } }
            .map { artifacts -> VendoredComponent.declaredBy(artifacts).map { texts.file(it.license) } }
    }
}
