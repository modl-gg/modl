package gg.modl.build.unicode

import gg.modl.build.PinnedGzipFile
import org.gradle.api.GradleException
import java.io.File
import java.io.Serializable

enum class UnicodeSource(val fileName: String) : Serializable {
    UNICODE_DATA("UnicodeData.txt"),
    CASE_FOLDING("CaseFolding.txt"),
    PROP_LIST("PropList.txt"),
    DERIVED_CORE_PROPERTIES("DerivedCoreProperties.txt"),
    SCRIPTS("Scripts.txt"),
    SCRIPT_EXTENSIONS("ScriptExtensions.txt"),
    PROPERTY_VALUE_ALIASES("PropertyValueAliases.txt"),
    COMPOSITION_EXCLUSIONS("CompositionExclusions.txt"),
    CONFUSABLES("confusables.txt");

    val storedName: String
        get() = "$fileName${PinnedGzipFile.SUFFIX}"

    companion object {
        fun readPinned(directory: File, checksums: Map<UnicodeSource, String>): Map<UnicodeSource, String> {
            val unpinned = entries.filter { it !in checksums }
            if (unpinned.isNotEmpty()) {
                throw GradleException("No SHA-256 is pinned for ${unpinned.joinToString { it.fileName }}")
            }
            return entries.associateWith { source -> PinnedGzipFile.read(directory.resolve(source.storedName), checksums.getValue(source)) }
        }
    }
}
