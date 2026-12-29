package gg.modl.build.license

import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.util.jar.JarFile
import gg.modl.build.dependency.MavenCoordinates
import gg.modl.build.dependency.ResolvedLibrariesTask
import gg.modl.build.jar.ClassPaths
import gg.modl.build.jar.JarContents

@CacheableTask
abstract class VerifyLibraryLicenses : ResolvedLibrariesTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val licenseTexts: DirectoryProperty

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun verify() {
        val libraries = filesByLibrary().mapNotNull { (library, file) -> library.downloadFrom?.let { it to file } }
        val problems = problems(libraries, ServerLibraryLicense.textsByModule(), licenseTexts.get().asFile)
        if (problems.isNotEmpty()) {
            throw GradleException(
                "The server jar would ship libraries without their license text (map them in ServerLibraryLicense):\n" +
                    problems.joinToString("\n") { "  $it" }
            )
        }
        report.get().asFile.writeText("${libraries.size} libraries carry their license text\n")
    }

    companion object {
        private val LICENSE_FILE = Regex("(?i)(?:LICEN[SC]E|COPYING)(?:[._-].*)?")

        internal fun problems(
            libraries: List<Pair<MavenCoordinates, File>>,
            textsByModule: Map<String, String?>,
            licenseTexts: File,
        ): List<String> {
            val unlicensed = libraries.filterNot { (coordinates, _) -> moduleOf(coordinates) in textsByModule }
                .filterNot { (_, jar) -> JarContents.isMetadataOnly(jar) || carriesItsLicense(jar) }
                .map { (coordinates, _) -> "$coordinates has no license file in its jar and no text in ${LegalNotices.LICENSE_TEXTS}/" }
            val missingTexts = textsByModule.values.filterNotNull().distinct()
                .filterNot { licenseTexts.resolve(it).isFile }
                .map { "${LegalNotices.LICENSE_TEXTS}/$it is missing" }
            val stale = (textsByModule.keys - libraries.map { (coordinates, _) -> moduleOf(coordinates) }.toSet())
                .map { "$it is mapped to a license text, but the server does not use it" }
            return (unlicensed + missingTexts + stale).sorted()
        }

        private fun moduleOf(coordinates: MavenCoordinates): String = "${coordinates.group}:${coordinates.artifact}"

        private fun carriesItsLicense(jar: File): Boolean = JarFile(jar).use { archive ->
            archive.entries().asSequence().filterNot { it.isDirectory || it.name.endsWith(ClassPaths.CLASS_SUFFIX) }
                .any { LICENSE_FILE.matches(it.name.substringAfterLast('/')) }
        }
    }
}
