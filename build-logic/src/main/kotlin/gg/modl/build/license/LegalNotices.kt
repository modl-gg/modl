package gg.modl.build.license

import org.gradle.api.file.CopySpec
import org.gradle.api.file.Directory
import org.gradle.api.file.RegularFile

object LegalNotices {
    const val JAR_ROOT = ""
    const val META_INF = "META-INF"
    const val LICENSE_TEXTS = "licenses"
    const val JAR_LICENSE_TEXTS = "$META_INF/$LICENSE_TEXTS"

    val NOTICES = listOf("LICENSE", "THIRD_PARTY_NOTICES.md")

    fun noticeEntries(directory: String): List<String> =
        NOTICES.map { if (directory == JAR_ROOT) it else "$directory/$it" }

    fun noticeFiles(repositoryRoot: Directory): List<RegularFile> = NOTICES.map(repositoryRoot::file)

    fun licenseTexts(repositoryRoot: Directory): Directory = repositoryRoot.dir(LICENSE_TEXTS)

    fun metaInf(spec: CopySpec, repositoryRoot: Directory) {
        spec.from(noticeFiles(repositoryRoot))
        spec.into(LICENSE_TEXTS) {
            from(licenseTexts(repositoryRoot))
        }
    }
}
