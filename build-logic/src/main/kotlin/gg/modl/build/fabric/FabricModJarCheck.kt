package gg.modl.build.fabric

import gg.modl.build.EmbeddedPayloadPin
import gg.modl.build.ModlPackages
import gg.modl.build.PackageRelocation
import gg.modl.build.linkage.ClassFile

class FabricModJarCheck(private val expected: Expectations) {
    data class Expectations(
        val modId: String,
        val version: String,
        val adapterIds: Set<String>,
        val bundledLibraries: Set<String>,
        val bundledLibraryClasses: Set<String>,
        val requiredFiles: List<String>,
        val payload: EmbeddedPayloadPin,
        val runtimeLoaded: List<PackageRelocation>,
        val shaded: List<PackageRelocation>,
    )

    class Result(val problems: List<String>, val adapters: List<FabricAdapterJar>)

    private val unrelocatedPackages = (expected.runtimeLoaded + expected.shaded).map { pathOf(it.pattern) }
    private val runtimeLoadedPackages = expected.runtimeLoaded.map { pathOf(it.destination) }
    private val shadedPackages = expected.shaded.map { pathOf(it.destination) }
    private val bundledLibraryPackages = expected.bundledLibraryClasses.filter { '/' in it }.map { it.substringBeforeLast('/') + "/" }.toSet()

    fun check(mod: ArchiveEntries): Result {
        val metadata = mod.json(FabricModLayout.MOD_METADATA)
            ?: return Result(listOf("missing or unreadable ${FabricModLayout.MOD_METADATA}"), emptyList())
        val problems = mutableListOf<String>()
        val nested = nestedAdapters(mod, problems)
        val adapters = nested.mapNotNull { it.second }
        problems += outerMetadataProblems(metadata, mod, nested)
        val outerClasses = parsedClasses(OUTER_LABEL, mod, problems)
        problems += outerContentProblems(mod, outerClasses)
        problems += relocationProblems(OUTER_LABEL, mod, outerClasses)
        nested.forEach { (archive, adapter) -> problems += adapterProblems(archive, adapter, mod) }
        problems += overlapProblems(adapters)
        val ids = adapters.map { it.id }.toSet()
        if (ids != expected.adapterIds) {
            problems += "the nested adapters are ${ids.sorted()}, but the build has ${expected.adapterIds.sorted()}"
        }
        return Result(problems, adapters.sortedWith(FabricAdapterJar.RELEASE_ORDER))
    }

    private fun relocationProblems(label: String, archive: ArchiveEntries, classes: Map<String, ClassFile>): List<String> {
        val problems = mutableListOf<String>()
        (unrelocatedPackages + runtimeLoadedPackages).forEach { prefix ->
            if (archive.names.any { it.startsWith(prefix) }) problems += "$label ships $prefix; it must be relocated, and runtime-loaded libraries must not ship"
        }
        classes.forEach { (entry, parsed) ->
            unrelocatedPackages.filter { prefix -> parsed.referencedClasses.any { it.startsWith(prefix) } }
                .forEach { problems += "$label: $entry references the unrelocated $it" }
        }
        return problems
    }

    private fun nestedAdapters(mod: ArchiveEntries, problems: MutableList<String>): List<Pair<ArchiveEntries, FabricAdapterJar?>> =
        mod.files.filter { it.startsWith(NESTED_PREFIX) }.sorted().mapNotNull { entry ->
            if (!entry.endsWith(JAR_SUFFIX) || entry.removePrefix(NESTED_PREFIX).contains('/')) {
                problems += "$entry is not a jar directly in ${FabricModLayout.NESTED_JARS_DIRECTORY}"
                return@mapNotNull null
            }
            val bytes = mod.bytes(entry) ?: return@mapNotNull null
            val archive = runCatching { ArchiveEntries.read(entry.removePrefix(NESTED_PREFIX), bytes) }.getOrElse {
                problems += "$entry is not a readable jar"
                return@mapNotNull null
            }
            archive to FabricAdapterJar.of(archive)
        }

    private fun outerMetadataProblems(
        metadata: Map<*, *>,
        mod: ArchiveEntries,
        nested: List<Pair<ArchiveEntries, FabricAdapterJar?>>,
    ): List<String> {
        val problems = mutableListOf<String>()
        val label = FabricModLayout.MOD_METADATA
        if (metadata["id"] != expected.modId) problems += "$label must have the id ${expected.modId}"
        if (metadata["version"] != expected.version) problems += "$label version is not ${expected.version}"
        if (metadata["environment"] != "server") problems += "$label must declare environment server"
        if ("mixins" in metadata) problems += "$label must not list mixins; each Minecraft adapter carries its own"
        if ("provides" in metadata) problems += "$label must not provide anything; the adapters provide ${FabricModLayout.ADAPTER_CAPABILITY}"
        val entrypoints = metadata["entrypoints"] as? Map<*, *> ?: emptyMap<Any, Any>()
        if (entrypoints.keys != setOf(SERVER_KEY) || entrypoints[SERVER_KEY] != listOf(FabricModLayout.SERVER_ENTRYPOINT)) {
            problems += "$label must name ${FabricModLayout.SERVER_ENTRYPOINT} as its only entrypoint"
        }
        val serverEntrypoint = mod.bytes(classEntry(FabricModLayout.SERVER_ENTRYPOINT))?.let { runCatching { ClassFile.parse(it) }.getOrNull() }
        if (serverEntrypoint == null) {
            problems += "the server entrypoint ${FabricModLayout.SERVER_ENTRYPOINT} is not a readable class in the jar"
        } else if (FabricModLayout.ADAPTER_ENTRYPOINT_KEY !in serverEntrypoint.stringConstants) {
            problems += "${FabricModLayout.SERVER_ENTRYPOINT} does not look up the ${FabricModLayout.ADAPTER_ENTRYPOINT_KEY} entrypoint the adapters declare"
        }

        val listed = (metadata["jars"] as? List<*>).orEmpty().map { (it as? Map<*, *>)?.get("file") }
        val present = nested.map { NESTED_PREFIX + it.first.name }
        if (listed.toSet() != present.toSet() || listed.size != present.size) {
            problems += "$label lists the nested jars $listed, but the jar holds $present"
        }

        val adapters = nested.mapNotNull { it.second }
        val depends = metadata["depends"] as? Map<*, *> ?: emptyMap<Any, Any>()
        if (depends[FabricModLayout.ADAPTER_CAPABILITY] != expected.version) {
            problems += "$label must depend on ${FabricModLayout.ADAPTER_CAPABILITY} ${expected.version}"
        }
        if (depends[FabricModLayout.LOADER_MOD] !is String) problems += "$label must depend on a Fabric Loader version"
        if (FabricModLayout.FABRIC_API_MOD !in depends) {
            problems += "$label must depend on ${FabricModLayout.FABRIC_API_MOD}, so Fabric Loader names it when it is missing"
        }
        val minecraft = (depends[FabricModLayout.MINECRAFT_MOD] as? List<*>).orEmpty()
        if (minecraft.toSet() != adapters.map { it.minecraft }.toSet() || minecraft.size != adapters.size) {
            problems += "$label supports Minecraft $minecraft, but the adapters cover ${adapters.map { it.minecraft }}"
        }
        val lowestJava = adapters.minOfOrNull { it.java }
        if (lowestJava != null && depends[FabricModLayout.JAVA_MOD] != ">=$lowestJava") {
            problems += "$label must require Java $lowestJava, the lowest floor of its adapters"
        }
        if (FabricModLayout.PACKET_EVENTS_MOD in depends) {
            problems += "$label must not hard-depend on PacketEvents; modl offers text menus without it"
        }
        return problems
    }

    private fun outerContentProblems(mod: ArchiveEntries, classes: Map<String, ClassFile>): List<String> {
        val problems = mutableListOf<String>()
        val classNames = mod.classes().keys
        classNames.filter { it.startsWith(MIXIN_PATH) }.forEach { problems += "$it is a mixin; only the Minecraft adapters carry mixins" }
        classes.forEach { (entry, parsed) ->
            GAME_PACKAGES.filter { prefix -> parsed.referencedClasses.any { it.startsWith(prefix) } }
                .forEach { problems += "$entry references $it; only the Minecraft adapters may" }
        }
        problems += payloadPinProblems(mod.text("${FabricModLayout.PAYLOAD_PIN_DIRECTORY}/${EmbeddedPayloadPin.FILE_NAME}"))
        mod.files.filter { it.startsWith("${FabricModLayout.PAYLOAD_PIN_DIRECTORY}/") }
            .filter { it != "${FabricModLayout.PAYLOAD_PIN_DIRECTORY}/${EmbeddedPayloadPin.FILE_NAME}" }
            .forEach { problems += "$it must not ship; the embedded server is downloaded" }
        val bundled = mod.files.filter { it.startsWith("${FabricModLayout.BUNDLED_LIBRARIES_DIRECTORY}/") }
            .map { it.removePrefix("${FabricModLayout.BUNDLED_LIBRARIES_DIRECTORY}/") }.toSet()
        if (bundled != expected.bundledLibraries) {
            problems += "${FabricModLayout.BUNDLED_LIBRARIES_DIRECTORY}/ holds ${bundled.sorted()}, not the runtime-loaded ${expected.bundledLibraries.sorted()}"
        }
        classNames.filterNot { it.startsWith(MODL_PATH) }
            .forEach { problems += "$it is not a modl class; the Fabric mod ships only modl's own and relocated classes, the server and other mods provide the rest" }
        bundledLibraryPackages.filter { prefix -> classNames.any { it.startsWith(prefix) } }
            .forEach { problems += "$it belongs to a library bundled in ${FabricModLayout.BUNDLED_LIBRARIES_DIRECTORY}/ and must not ship as classes" }
        OTHER_MODULES.forEach { (prefix, label) ->
            if (mod.names.any { it.startsWith(prefix) }) problems += "$label ($prefix) must not ship in the Fabric mod"
        }
        shadedPackages.filterNot { prefix -> mod.files.any { it.startsWith(prefix) && it.endsWith(CLASS_SUFFIX) } }
            .forEach { problems += "the outer jar holds no shaded classes under $it" }
        (REQUIRED_ENTRIES + expected.requiredFiles).filterNot(mod::has).forEach { problems += "missing $it" }
        return problems
    }

    private fun adapterProblems(archive: ArchiveEntries, adapter: FabricAdapterJar?, mod: ArchiveEntries): List<String> {
        val label = "${FabricModLayout.NESTED_JARS_DIRECTORY}/${archive.name}"
        if (adapter == null) return listOf("$label has no ${FabricModLayout.MOD_METADATA} naming its id, Minecraft version, and Java floor")
        val problems = mutableListOf<String>()
        val metadata = archive.json(FabricModLayout.MOD_METADATA) ?: emptyMap<Any, Any>()
        if (!ADAPTER_ID.matches(adapter.id)) problems += "$label has the id ${adapter.id}, not ${FabricModLayout.ADAPTER_ID_PREFIX}<version>"
        if (metadata["version"] != expected.version) problems += "$label version is not ${expected.version}"
        if (metadata["environment"] != "server") problems += "$label must declare environment server"
        if (metadata["provides"] != listOf(FabricModLayout.ADAPTER_CAPABILITY)) {
            problems += "$label must provide ${FabricModLayout.ADAPTER_CAPABILITY}"
        }
        if (!EXACT_RELEASE.matches(adapter.minecraft)) problems += "$label must depend on one exact Minecraft release, not ${adapter.minecraft}"
        if ("jars" in metadata) problems += "$label must not nest jars"
        val depends = metadata["depends"] as? Map<*, *> ?: emptyMap<Any, Any>()
        if (FabricModLayout.FABRIC_API_MOD !in depends) problems += "$label must depend on ${FabricModLayout.FABRIC_API_MOD}"
        if (FabricModLayout.PACKET_EVENTS_MOD in depends) {
            problems += "$label must not hard-depend on PacketEvents; modl offers text menus without it"
        }
        problems += entrypointProblems(label, archive, metadata)
        problems += mixinProblems(label, archive, adapter, metadata)
        archive.files.filterNot { allowedInAdapter(it, adapter.id) }
            .forEach { problems += "$label holds $it; an adapter carries only Fabric adapter classes and its mixin configuration" }
        archive.classes().keys.filter(mod::has).forEach { problems += "$label repeats $it from the outer jar" }
        problems += relocationProblems(label, archive, parsedClasses(label, archive, problems))
        return problems
    }

    private fun entrypointProblems(label: String, archive: ArchiveEntries, metadata: Map<*, *>): List<String> {
        val entrypoints = metadata["entrypoints"] as? Map<*, *> ?: emptyMap<Any, Any>()
        val declared = (entrypoints[FabricModLayout.ADAPTER_ENTRYPOINT_KEY] as? List<*>).orEmpty()
        val entrypoint = declared.singleOrNull() as? String
        if (entrypoints.keys != setOf(FabricModLayout.ADAPTER_ENTRYPOINT_KEY) || entrypoint == null) {
            return listOf("$label must name one class as its only ${FabricModLayout.ADAPTER_ENTRYPOINT_KEY} entrypoint")
        }
        val parsed = archive.bytes(classEntry(entrypoint))?.let { runCatching { ClassFile.parse(it) }.getOrNull() }
            ?: return listOf("$label lacks its ${FabricModLayout.ADAPTER_ENTRYPOINT_KEY} entrypoint $entrypoint")
        return if (ADAPTER_INTERFACE_NAME in parsed.interfaces) emptyList()
        else listOf("$label entrypoint $entrypoint does not implement ${FabricModLayout.ADAPTER_INTERFACE}")
    }

    private fun mixinProblems(label: String, archive: ArchiveEntries, adapter: FabricAdapterJar, metadata: Map<*, *>): List<String> {
        val config = FabricModLayout.mixinConfig(adapter.id)
        if (metadata["mixins"] != listOf(config)) return listOf("$label must list its own mixin configuration $config")
        val mixins = archive.json(config) ?: return listOf("$label lacks $config")
        val problems = mutableListOf<String>()
        if (mixins["package"] != FabricModLayout.MIXIN_PACKAGE) problems += "$label $config must use package ${FabricModLayout.MIXIN_PACKAGE}"
        if (mixins["compatibilityLevel"] != "JAVA_${adapter.java}") problems += "$label $config must target JAVA_${adapter.java}"
        val classes = (mixins["server"] as? List<*>).orEmpty()
        if (classes.isEmpty()) problems += "$label $config lists no server mixins"
        classes.filterIsInstance<String>().map { classEntry("${FabricModLayout.MIXIN_PACKAGE}.$it") }
            .filterNot(archive::has)
            .forEach { problems += "$label $config lists $it, which is not in the adapter" }
        val refmap = mixins["refmap"]
        if (refmap != null && (refmap != FabricModLayout.refmap(adapter.id) || !archive.has(refmap.toString()))) {
            problems += "$label $config names the refmap $refmap, but the adapter must carry ${FabricModLayout.refmap(adapter.id)}"
        }
        return problems
    }

    private fun overlapProblems(adapters: List<FabricAdapterJar>): List<String> =
        adapters.groupBy { releaseOf(it.minecraft) }.filterValues { it.size > 1 }.map { (minecraft, claiming) ->
            "the adapters ${claiming.map { it.id }.sorted()} all claim Minecraft $minecraft"
        } + adapters.groupBy { it.id }.filterValues { it.size > 1 }.keys.map { "two nested adapters share the id $it" }

    private fun payloadPinProblems(content: String?): List<String> {
        val pinPath = "${FabricModLayout.PAYLOAD_PIN_DIRECTORY}/${EmbeddedPayloadPin.FILE_NAME}"
        if (content == null) return listOf("missing $pinPath")
        val pin = runCatching { EmbeddedPayloadPin.parse(content) }.getOrElse { return listOf("$pinPath: ${it.message}") }
        return if (pin == expected.payload) emptyList() else listOf("$pinPath pins ${pin.fileName} ${pin.sha256}, not the built ${expected.payload.fileName}")
    }

    private fun parsedClasses(label: String, archive: ArchiveEntries, problems: MutableList<String>): Map<String, ClassFile> =
        archive.classes().mapNotNull { (entry, bytes) ->
            runCatching { entry to ClassFile.parse(bytes) }.getOrElse {
                problems += "$label: $entry is not a readable class"
                null
            }
        }.toMap()

    private fun releaseOf(minecraft: String): String = minecraft.replace(TRAILING_ZEROS, "")

    private fun pathOf(packageName: String): String = packageName.replace('.', '/') + "/"

    private fun allowedInAdapter(entry: String, adapterId: String): Boolean =
        entry.startsWith(ADAPTER_CLASSES) || entry == MANIFEST || entry == FabricModLayout.MOD_METADATA ||
            entry == FabricModLayout.mixinConfig(adapterId) || entry == FabricModLayout.refmap(adapterId)

    private fun classEntry(binaryName: String): String = binaryName.replace('.', '/') + ".class"

    private companion object {
        const val SERVER_KEY = "server"
        const val JAR_SUFFIX = ".jar"
        const val MANIFEST = "META-INF/MANIFEST.MF"
        const val CLASS_SUFFIX = ".class"
        const val OUTER_LABEL = "the outer jar"
        val TRAILING_ZEROS = Regex("(\\.0)+$")
        val ADAPTER_INTERFACE_NAME = FabricModLayout.internalName(FabricModLayout.ADAPTER_INTERFACE)
        val ADAPTER_CLASSES = ADAPTER_INTERFACE_NAME.substringBeforeLast('/') + "/"
        val MODL_PATH = FabricModLayout.internalName(ModlPackages.ROOT) + "/"
        val NESTED_PREFIX = "${FabricModLayout.NESTED_JARS_DIRECTORY}/"
        val MIXIN_PATH = FabricModLayout.MIXIN_PACKAGE.replace('.', '/') + "/"
        val ADAPTER_ID = Regex(Regex.escape(FabricModLayout.ADAPTER_ID_PREFIX) + "[0-9]+(_[0-9]+)+")
        val EXACT_RELEASE = Regex("[0-9]+(\\.[0-9]+)+")
        val GAME_PACKAGES = listOf("net/minecraft/", "net/fabricmc/fabric/", "org/spongepowered/")

        val OTHER_MODULES = listOf(
            "gg/modl/backend/" to "embedded server classes",
            "gg/modl/minecraft/spigot/" to "Spigot platform classes",
            "gg/modl/minecraft/velocity/" to "Velocity platform classes",
            "gg/modl/minecraft/bungee/" to "BungeeCord platform classes",
            "gg/modl/minecraft/replay/recording/" to "the replay recorder (Fabric servers record no replays)",
        )

        val REQUIRED_ENTRIES = listOf(
            "gg/modl/minecraft/core/boot/PluginLifecycle.class",
            FabricModLayout.internalName(FabricModLayout.ADAPTER_INTERFACE) + ".class",
            "gg/modl/update/release-keys.txt",
            "LICENSE",
            "THIRD_PARTY_NOTICES.md",
        )
    }
}
