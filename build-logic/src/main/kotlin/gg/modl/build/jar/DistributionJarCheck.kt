package gg.modl.build.jar

import gg.modl.build.license.LegalNotices
import gg.modl.build.license.ThirdPartyData
import gg.modl.build.license.VendoredComponent
import gg.modl.build.linkage.ClassFile
import gg.modl.build.payload.EmbeddedPayloadPin
import gg.modl.build.sha256
import gg.modl.build.toHex

class DistributionJarCheck(private val expected: Expectations) {
    data class Expectations(
        val hosts: Set<ModuleHost>,
        val modules: List<Module>,
        val bundledLibraries: List<BundledLibrary>,
        val payload: EmbeddedPayloadPin,
        val runtimeLoaded: List<PackageRelocation>,
        val shaded: List<PackageRelocation>,
        val shadedLibraries: Set<ShadedLibrary> = emptySet(),
    )

    class Module(
        val component: String,
        val host: ModuleHost?,
        val vendored: Set<VendoredComponent>,
        val entries: ArchiveEntries,
        val thirdPartyData: Set<ThirdPartyData> = emptySet(),
    )

    class BundledLibrary(
        val component: String,
        val vendored: Set<VendoredComponent>,
        val sha256: String,
        val entries: ArchiveEntries,
        val thirdPartyData: Set<ThirdPartyData> = emptySet(),
    )

    private val relocations = (expected.runtimeLoaded + expected.shaded).map { ClassPaths.packagePath(it.pattern) to ClassPaths.packagePath(it.destination) }
    private val unrelocatedPackages = relocations.map { it.first }
    private val runtimeLoadedPackages = expected.runtimeLoaded.map { ClassPaths.packagePath(it.destination) }
    private val servedDescriptors = expected.hosts.mapNotNull(ModuleHost::descriptor).toSet()
    private val moduleEntries: Map<String, String> = expected.modules.flatMap { module ->
        module.entries.files.filterNot { it == PluginJarContents.MANIFEST || PluginJarContents.isExcluded(it) }
            .map { relocated(it) to module.component }
    }.toMap()

    fun check(jar: ArchiveEntries, ownEntry: (String) -> Boolean): List<String> =
        hostProblems() + undeclaredCodeProblems() + moduleEntryProblems(jar, ownEntry) + descriptorProblems(jar) + retiredPackageProblems(jar) +
            bundledLibraryProblems(jar) + payloadProblems(jar) + relocationProblems(jar) + requiredEntryProblems(jar) +
            licenseProblems(jar)

    private fun hostProblems(): List<String> = expected.modules.flatMap { module ->
        when (val host = module.host) {
            null -> shadedLibraryProblems(module)
            else -> if (host.isServedBy(expected.hosts)) emptyList()
                else listOf("${module.component} is a $host module, but this jar serves ${expected.hosts.sorted()}")
        }
    }

    private fun shadedLibraryProblems(module: Module): List<String> {
        val library = ShadedLibrary.of(module.component)?.takeIf { it in expected.shadedLibraries && it.relocation in expected.shaded }
            ?: return listOf("${module.component} is not a modl module; runtime libraries load through Libby or come from the server, never shaded")
        val pattern = ClassPaths.packagePath(library.relocation.pattern)
        return module.entries.classes().keys.filterNot { it.startsWith(pattern) || PluginJarContents.isExcluded(it) }
            .map(::packageOf).toSortedSet()
            .map { "${module.component} packs $it, outside the relocated ${library.relocation.pattern}" }
    }

    private fun undeclaredCodeProblems(): List<String> =
        expected.modules.filter { it.host != null }.flatMap { undeclaredCodeProblems(it.component, it.vendored, it.entries) } +
            expected.bundledLibraries.flatMap { undeclaredCodeProblems(it.component, it.vendored, it.entries) }

    private fun undeclaredCodeProblems(component: String, vendored: Set<VendoredComponent>, entries: ArchiveEntries): List<String> =
        entries.classes().keys.filterNot { entry ->
            entry.startsWith(MODL_PACKAGE) || entry.startsWith(META_INF) || PluginJarContents.isExcluded(entry) || vendored.any { entry in it }
        }.map(::packageOf).toSortedSet().map { packagePath ->
            "$component packs $packagePath, which is neither modl code nor vendored code it declares (modlJava { vendored })"
        }

    private fun moduleEntryProblems(jar: ArchiveEntries, ownEntry: (String) -> Boolean): List<String> {
        val missing = moduleEntries.filterKeys { !jar.has(it) }.map { (entry, component) -> "missing $entry of $component" }
        val unexplained = jar.files.filterNot { it in moduleEntries || PluginJarContents.isLayoutEntry(it) || it in servedDescriptors || ownEntry(it) }
            .map { "$it comes from no module this jar packs" }
        return missing + unexplained
    }

    private fun descriptorProblems(jar: ArchiveEntries): List<String> =
        servedDescriptors.filterNot(jar::has).map { "missing the ${ModuleHost.DESCRIPTORS[it]} descriptor $it" } +
            ModuleHost.DESCRIPTORS.filterKeys { it !in servedDescriptors && jar.has(it) }
                .map { (descriptor, host) -> "$descriptor belongs to $host, which this jar does not serve" }

    private fun retiredPackageProblems(jar: ArchiveEntries): List<String> =
        PluginJarContents.RETIRED_PACKAGES.filter { (prefix, _) -> jar.names.any { it.startsWith(prefix) } }
            .map { (prefix, label) -> "$label ($prefix) must not ship" }

    private fun bundledLibraryProblems(jar: ArchiveEntries): List<String> {
        val directory = "${PluginJarContents.BUNDLED_LIBRARIES_DIRECTORY}/"
        val shipped = jar.files.filter { it.startsWith(directory) }.toSet()
        val problems = mutableListOf<String>()
        expected.bundledLibraries.forEach { library ->
            val entry = directory + library.entries.name
            val bytes = jar.bytes(entry)
            when {
                bytes == null -> problems += "the jar loads $entry at runtime, but does not bundle it"
                bytes.inputStream().use { it.sha256().toHex() } != library.sha256 -> problems += "$entry is not the library pinned for loading at runtime"
            }
        }
        val bundled = expected.bundledLibraries.map { directory + it.entries.name }.toSet()
        (shipped - bundled).sorted().forEach { problems += "$it is not a library loaded at runtime" }
        val classes = jar.classes().keys
        expected.bundledLibraries.flatMap { it.entries.classes().keys }.filter { '/' in it }
            .map { it.substringBeforeLast('/') + "/" }.toSortedSet()
            .filter { prefix -> classes.any { it.startsWith(prefix) } }
            .forEach { problems += "$it belongs to a library bundled in $directory and must not ship as classes" }
        return problems
    }

    private fun payloadProblems(jar: ArchiveEntries): List<String> {
        val pinEntry = PluginJarContents.EMBEDDED_PAYLOAD_PIN
        val strays = jar.files.filter { it.startsWith("${PluginJarContents.EMBEDDED_PAYLOAD_DIRECTORY}/") && it != pinEntry }
            .map { "$it must not ship; the embedded server comes from ${expected.payload.fileName}" }
        val content = jar.text(pinEntry) ?: return strays + "missing $pinEntry"
        val pin = runCatching { EmbeddedPayloadPin.parse(content) }.getOrElse { return strays + "$pinEntry: ${it.message}" }
        return if (pin == expected.payload) strays
        else strays + "$pinEntry pins ${pin.fileName} ${pin.sha256} (${pin.size} bytes), not the built ${expected.payload.fileName}"
    }

    private fun relocationProblems(jar: ArchiveEntries): List<String> {
        val shippedPackages = (unrelocatedPackages + runtimeLoadedPackages).filter { prefix -> jar.names.any { it.startsWith(prefix) } }
            .map { "the jar ships $it; it must be relocated, and runtime-loaded libraries must not ship" }
        val references = jar.classes().flatMap { (entry, bytes) ->
            val parsed = runCatching { ClassFile.parse(bytes) }.getOrElse { return@flatMap listOf("$entry is not a readable class") }
            parsed.referencesInto(unrelocatedPackages).map { "$entry references the unrelocated $it" }
        }
        return shippedPackages + references
    }

    private fun requiredEntryProblems(jar: ArchiveEntries): List<String> =
        PluginJarContents.REQUIRED_ENTRIES.filterNot(jar::has).map { "missing $it" }

    private fun licenseProblems(jar: ArchiveEntries): List<String> {
        val vendored = (expected.modules.flatMap { it.vendored } + expected.bundledLibraries.flatMap { it.vendored }).toSortedSet()
            .map { it.license to it.packageName }
        val data = expected.modules.flatMap { module -> module.thirdPartyData.map { it.license to "data of ${module.component}" } } +
            expected.bundledLibraries.flatMap { library -> library.thirdPartyData.map { it.license to "data of ${library.component}" } }
        val shadedLibraries = expected.modules.filter { it.host == null }.mapNotNull { ShadedLibrary.of(it.component) }
            .map { it.license to it.module }
        return (vendored + data + shadedLibraries).distinct()
            .filterNot { (license, _) -> jar.has("${LegalNotices.JAR_LICENSE_TEXTS}/$license") }
            .map { (license, packed) -> "missing the license text ${LegalNotices.JAR_LICENSE_TEXTS}/$license of the packed $packed " +
                "(add it under ${LegalNotices.LICENSE_TEXTS}/ at the repository root)" }
    }

    private fun relocated(entry: String): String =
        relocations.firstOrNull { (pattern, _) -> entry.startsWith(pattern) }?.let { (pattern, destination) -> destination + entry.removePrefix(pattern) }
            ?: entry

    private fun packageOf(entry: String): String = if ('/' in entry) entry.substringBeforeLast('/') + "/" else entry

    private companion object {
        val MODL_PACKAGE = ClassPaths.packagePath(ModlPackages.ROOT)
        const val META_INF = "META-INF/"
    }
}
